BEGIN;

CREATE OR REPLACE FUNCTION public.recalculate_fixed_debt_schedule_v1(p_payload jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $recalculate_fixed_debt_schedule$
DECLARE
    v_user_id uuid := auth.uid();
    v_operation_id uuid;
    v_debt_id uuid;
    v_request_hash text;
    v_expected_revision bigint;
    v_reminder_lead_days integer;
    v_total_minor bigint;
    v_first_due date;
    v_loan jsonb;
    v_installments jsonb;
    v_original bigint;
    v_fixed bigint;
    v_rate double precision;
    v_count integer;
    v_previously_paid integer;
    v_frequency text;
    v_command_payload jsonb;
    v_receipt internal.command_receipts%ROWTYPE;
    v_debt public.debts%ROWTYPE;
    v_net_delta numeric := 0;
    v_paid_count integer := 0;
    v_row_count integer := 0;
    v_id_count integer := 0;
    v_number_count integer := 0;
    v_pending_sum numeric := 0;
    v_invalid boolean := false;
    v_revision bigint;
    v_now timestamptz := clock_timestamp();
    v_response jsonb;
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Not authenticated' USING ERRCODE = '28000';
    END IF;
    IF p_payload IS NULL OR jsonb_typeof(p_payload) <> 'object'
       OR COALESCE((p_payload->>'contract_version')::integer, 0) <> 1 THEN
        RAISE EXCEPTION 'INVALID_DEBT_SCHEDULE_COMMAND' USING ERRCODE = '22023';
    END IF;

    v_operation_id := NULLIF(p_payload->>'operation_id', '')::uuid;
    v_debt_id := NULLIF(p_payload->>'debt_id', '')::uuid;
    v_request_hash := lower(NULLIF(p_payload->>'request_hash', ''));
    v_expected_revision := NULLIF(p_payload->>'expected_revision', '')::bigint;
    v_total_minor := NULLIF(p_payload->>'total_minor', '')::bigint;
    v_first_due := NULLIF(p_payload->>'due_date', '')::date;
    v_loan := p_payload->'fixed_loan';
    v_installments := v_loan->'installments';

    IF p_payload ? 'reminder_lead_days' AND jsonb_typeof(p_payload->'reminder_lead_days') <> 'null' THEN
        v_reminder_lead_days := (p_payload->>'reminder_lead_days')::integer;
        IF v_reminder_lead_days NOT BETWEEN 0 AND 365 THEN
            RAISE EXCEPTION 'INVALID_REMINDER_LEAD_DAYS' USING ERRCODE = '22023';
        END IF;
    END IF;

    IF v_operation_id IS NULL OR v_debt_id IS NULL
       OR v_request_hash IS NULL OR v_request_hash !~ '^[0-9a-f]{64}$'
       OR v_expected_revision IS NULL OR v_expected_revision < 1
       OR jsonb_typeof(v_loan) IS DISTINCT FROM 'object'
       OR jsonb_typeof(v_installments) IS DISTINCT FROM 'array'
    THEN
        RAISE EXCEPTION 'INVALID_DEBT_SCHEDULE_COMMAND' USING ERRCODE = '22023';
    END IF;

    v_command_payload := p_payload - 'request_hash' - 'user_id';
    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended('kipu:debt-schedule:' || v_user_id::text || ':' || v_operation_id::text, 0)
    );
    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended('kipu:debt:' || v_user_id::text || ':' || v_debt_id::text, 0)
    );

    SELECT * INTO v_receipt
    FROM internal.command_receipts
    WHERE user_id = v_user_id AND idempotency_key = v_operation_id::text
    FOR UPDATE;
    IF FOUND THEN
        IF v_receipt.command_type <> 'SET_DEBT_SCHEDULE'
           OR v_receipt.request_hash <> v_request_hash
           OR v_receipt.command_payload IS DISTINCT FROM v_command_payload THEN
            RAISE EXCEPTION 'IDEMPOTENCY_KEY_REUSED' USING ERRCODE = 'P0001';
        END IF;
        RETURN v_receipt.response_payload || jsonb_build_object('status', 'DUPLICATE');
    END IF;

    SELECT * INTO v_debt
    FROM public.debts
    WHERE id = v_debt_id AND user_id = v_user_id AND deleted_at IS NULL
    FOR UPDATE;
    IF NOT FOUND THEN
        IF EXISTS (SELECT 1 FROM public.debts WHERE id = v_debt_id AND deleted_at IS NULL) THEN
            RAISE EXCEPTION 'DEBT_NOT_OWNED' USING ERRCODE = '42501';
        END IF;
        RAISE EXCEPTION 'DEBT_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    IF v_debt.revision <> v_expected_revision THEN
        RETURN jsonb_build_object(
            'status', 'CONFLICT',
            'debt_id', v_debt_id,
            'current_revision', v_debt.revision,
            'error', jsonb_build_object('code', 'DEBT_REVISION_CONFLICT')
        );
    END IF;
    IF v_debt.status <> 'ACTIVE' THEN
        RAISE EXCEPTION 'DEBT_NOT_ACTIVE' USING ERRCODE = 'P0001';
    END IF;

    v_original := (v_loan->>'original_principal_minor')::bigint;
    v_fixed := (v_loan->>'fixed_payment_minor')::bigint;
    v_rate := (v_loan->>'periodic_rate')::double precision;
    v_count := (v_loan->>'installment_count')::integer;
    v_previously_paid := (v_loan->>'previously_paid')::integer;
    v_frequency := v_loan->>'frequency';

    IF v_debt.obligation_type <> 'PAYABLE'
       OR v_original IS NULL OR v_original NOT BETWEEN 1 AND 99999999999999
       OR v_fixed IS NULL OR v_fixed NOT BETWEEN 1 AND 99999999999999
       OR v_rate IS NULL OR v_rate < 0 OR v_rate >= 'Infinity'::double precision
       OR v_count IS NULL OR v_count NOT BETWEEN 1 AND 120
       OR v_previously_paid IS NULL OR v_previously_paid NOT BETWEEN 0 AND v_count - 1
       OR v_frequency IS NULL OR v_frequency NOT IN ('MONTHLY', 'EVERY_TWO_WEEKS', 'WEEKLY')
       OR v_first_due IS NULL OR NOT isfinite(v_first_due)
       OR v_total_minor IS NULL OR v_total_minor NOT BETWEEN 1 AND v_original
       OR (v_previously_paid = 0 AND v_total_minor <> v_original)
       OR (v_previously_paid > 0 AND v_total_minor >= v_original)
       OR (v_previously_paid > 0 AND v_debt.opening_mode IS DISTINCT FROM 'HISTORICAL')
       OR (v_debt.opening_mode <> 'HISTORICAL' AND v_total_minor <> v_debt.total_minor)
       OR v_fixed::numeric * v_count < v_original
       OR (v_rate = 0) <> (v_fixed::numeric * v_count = v_original)
       OR v_rate > v_fixed::double precision / NULLIF(v_original, 0)
    THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN' USING ERRCODE = '22023';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.debt_installments p
        WHERE p.user_id = v_user_id AND p.debt_id = v_debt_id
          AND p.deleted_at IS NULL AND p.status = 'PAID'
          AND (p.installment_number <= v_previously_paid OR p.installment_number > v_count)
    ) THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN_SCHEDULE' USING ERRCODE = '22023';
    END IF;

    SELECT count(*)::integer INTO v_paid_count
    FROM public.debt_installments p
    WHERE p.user_id = v_user_id AND p.debt_id = v_debt_id
      AND p.deleted_at IS NULL AND p.status = 'PAID';

    SELECT COALESCE(sum(
        CASE
            WHEN e.principal_delta_minor IS NOT NULL THEN e.principal_delta_minor::numeric
            WHEN e.event_type = 'PAYMENT' THEN -e.amount_minor::numeric
            ELSE 0::numeric
        END
    ), 0::numeric) INTO v_net_delta
    FROM public.debt_events e
    LEFT JOIN public.transactions t ON t.user_id = e.user_id AND t.id = e.transaction_id
    WHERE e.user_id = v_user_id AND e.debt_id = v_debt_id
      AND (e.transaction_id IS NULL OR t.status <> 'VOIDED');

    SELECT count(*)::integer, count(DISTINCT i.id)::integer, count(DISTINCT i.installment_number)::integer,
           COALESCE(sum(i.principal_minor::numeric), 0::numeric),
           bool_or(i.id IS NULL OR i.installment_number IS NULL
               OR i.installment_number NOT BETWEEN v_previously_paid + 1 AND v_count
               OR EXISTS (
                   SELECT 1 FROM public.debt_installments p
                   WHERE p.user_id = v_user_id AND p.debt_id = v_debt_id
                     AND p.deleted_at IS NULL AND p.status = 'PAID'
                     AND p.installment_number = i.installment_number
               )
               OR i.principal_minor IS NULL OR i.principal_minor NOT BETWEEN 1 AND 99999999999999
               OR i.interest_minor IS NULL OR i.interest_minor NOT BETWEEN 0 AND v_fixed
               OR (v_rate = 0 AND (i.interest_minor <> 0 OR i.principal_minor <> v_fixed))
               OR i.principal_minor::numeric + i.interest_minor > 99999999999999
               OR (i.installment_number < v_count AND i.principal_minor::numeric + i.interest_minor <> v_fixed)
               OR (i.installment_number = v_count AND
                    abs(i.principal_minor::numeric + i.interest_minor - v_fixed) > v_count)
               OR i.due_date IS NULL OR NOT isfinite(i.due_date))
    INTO v_row_count, v_id_count, v_number_count, v_pending_sum, v_invalid
    FROM jsonb_to_recordset(v_installments) AS i(
        id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
    );

    IF v_row_count <= 0
       OR v_row_count <> (v_count - v_previously_paid - v_paid_count)
       OR v_id_count <> v_row_count OR v_number_count <> v_row_count
       OR v_invalid
    THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN_SCHEDULE' USING ERRCODE = '22023';
    END IF;

    IF v_pending_sum <> GREATEST(0::numeric, v_total_minor::numeric + v_net_delta) THEN
        RAISE EXCEPTION 'SCHEDULE_TOTAL_MISMATCH' USING ERRCODE = '22023';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM jsonb_to_recordset(v_installments) AS incoming(
            id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
        )
        JOIN public.debt_installments existing ON existing.id = incoming.id
        WHERE existing.user_id <> v_user_id
           OR existing.debt_id <> v_debt_id
           OR existing.installment_number <> incoming.installment_number
    ) THEN
        RAISE EXCEPTION 'INSTALLMENT_ID_REUSED' USING ERRCODE = '22023';
    END IF;

    -- Cancel any PENDING or PARTIAL installments that are no longer in the recalculated active set.
    UPDATE public.debt_installments existing
    SET status = 'CANCELLED',
        revision = existing.revision + 1,
        updated_at = v_now
    WHERE existing.user_id = v_user_id
      AND existing.debt_id = v_debt_id
      AND existing.deleted_at IS NULL
      AND existing.status IN ('PENDING', 'PARTIAL')
      AND NOT EXISTS (
          SELECT 1
          FROM jsonb_to_recordset(v_installments) AS incoming(
              id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
          )
          WHERE incoming.installment_number = existing.installment_number
      );

    -- Upsert recalculated pending installments (reusing row for (debt_id, installment_number) when present).
    INSERT INTO public.debt_installments (
        id, user_id, debt_id, installment_number, due_date, amount_minor, planned_interest_minor,
        status, revision, created_at, updated_at
    )
    SELECT i.id, v_user_id, v_debt_id, i.installment_number::smallint, i.due_date,
           i.principal_minor, i.interest_minor, 'PENDING', 1, v_now, v_now
    FROM jsonb_to_recordset(v_installments) AS i(
        id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
    )
    ON CONFLICT (debt_id, installment_number) DO UPDATE
    SET due_date = EXCLUDED.due_date,
        amount_minor = EXCLUDED.amount_minor,
        planned_interest_minor = EXCLUDED.planned_interest_minor,
        status = 'PENDING',
        deleted_at = NULL,
        revision = public.debt_installments.revision + 1,
        updated_at = v_now
    WHERE public.debt_installments.user_id = v_user_id
      AND public.debt_installments.status <> 'PAID';

    IF v_debt.opening_mode = 'HISTORICAL' AND v_total_minor <> v_debt.total_minor THEN
        UPDATE public.debt_events
        SET amount_minor = v_total_minor
        WHERE user_id = v_user_id
          AND debt_id = v_debt_id
          AND event_type = 'DISBURSEMENT'
          AND transaction_id IS NULL;

        INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
        SELECT v_user_id, 'DEBT_EVENT', e.id, 1, 'UPSERT', to_jsonb(e)
        FROM public.debt_events e
        WHERE e.user_id = v_user_id
          AND e.debt_id = v_debt_id
          AND e.event_type = 'DISBURSEMENT'
          AND e.transaction_id IS NULL;
    END IF;

    v_revision := v_debt.revision + 1;
    UPDATE public.debts
    SET total_minor = v_total_minor,
        due_date = v_first_due,
        reminder_lead_days = v_reminder_lead_days,
        original_loan_principal_minor = v_original,
        fixed_payment_minor = v_fixed,
        loan_periodic_rate = v_rate,
        loan_installment_count = v_count::smallint,
        loan_previously_paid = v_previously_paid::smallint,
        loan_frequency = v_frequency,
        revision = v_revision,
        updated_at = v_now
    WHERE user_id = v_user_id AND id = v_debt_id;

    INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
    SELECT v_user_id, 'DEBT_INSTALLMENT', i.id, i.revision, 'UPSERT', to_jsonb(i)
    FROM public.debt_installments i
    WHERE i.user_id = v_user_id
      AND i.debt_id = v_debt_id
      AND i.updated_at = v_now
    ORDER BY i.installment_number;

    INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
    SELECT v_user_id, 'DEBT', d.id, d.revision, 'UPSERT', to_jsonb(d)
    FROM public.debts d
    WHERE d.user_id = v_user_id AND d.id = v_debt_id;

    v_response := jsonb_build_object(
        'status', 'APPLIED',
        'operation_id', v_operation_id,
        'debt_id', v_debt_id,
        'revision', v_revision,
        'remaining_minor', v_pending_sum::bigint,
        'installments_count', v_row_count,
        'cash_delta_minor', 0
    );

    INSERT INTO internal.command_receipts (
        user_id, idempotency_key, command_type, request_hash, response_payload, status, command_payload
    ) VALUES (
        v_user_id, v_operation_id::text, 'SET_DEBT_SCHEDULE', v_request_hash, v_response, 'APPLIED', v_command_payload
    );

    RETURN v_response;
EXCEPTION
    WHEN numeric_value_out_of_range OR invalid_text_representation OR invalid_datetime_format OR datetime_field_overflow THEN
        RAISE EXCEPTION 'INVALID_DEBT_SCHEDULE_COMMAND' USING ERRCODE = '22023';
    WHEN check_violation OR foreign_key_violation THEN
        RAISE EXCEPTION 'INVALID_DEBT_SCHEDULE_REFERENCE' USING ERRCODE = '22023';
END;
$recalculate_fixed_debt_schedule$;

REVOKE ALL ON FUNCTION public.recalculate_fixed_debt_schedule_v1(jsonb) FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.recalculate_fixed_debt_schedule_v1(jsonb) TO authenticated;

COMMIT;
