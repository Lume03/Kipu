BEGIN;

ALTER TABLE public.debts
    ADD COLUMN original_loan_principal_minor bigint,
    ADD COLUMN fixed_payment_minor bigint,
    ADD COLUMN loan_periodic_rate double precision,
    ADD COLUMN loan_installment_count smallint,
    ADD COLUMN loan_previously_paid smallint,
    ADD COLUMN loan_frequency text,
    ADD CONSTRAINT debts_fixed_loan_terms_check CHECK (
        num_nonnulls(original_loan_principal_minor, fixed_payment_minor, loan_periodic_rate,
            loan_installment_count, loan_previously_paid, loan_frequency) = 0
        OR (
            num_nonnulls(original_loan_principal_minor, fixed_payment_minor, loan_periodic_rate,
                loan_installment_count, loan_previously_paid, loan_frequency) = 6
            AND obligation_type = 'PAYABLE'
            AND original_loan_principal_minor BETWEEN 1 AND 99999999999999
            AND fixed_payment_minor BETWEEN 1 AND 99999999999999
            AND loan_installment_count BETWEEN 1 AND 120
            AND loan_previously_paid >= 0 AND loan_previously_paid < loan_installment_count
            AND (opening_mode = 'HISTORICAL' OR loan_previously_paid = 0)
            AND loan_frequency IN ('MONTHLY', 'EVERY_TWO_WEEKS', 'WEEKLY')
            AND loan_periodic_rate >= 0 AND loan_periodic_rate < 'Infinity'::double precision
            AND fixed_payment_minor::numeric * loan_installment_count >= original_loan_principal_minor
            AND (loan_periodic_rate = 0) =
                (fixed_payment_minor::numeric * loan_installment_count = original_loan_principal_minor)
        )
    );

ALTER TABLE public.debt_installments
    ADD COLUMN planned_interest_minor bigint,
    ADD CONSTRAINT debt_installments_planned_interest_check CHECK (
        planned_interest_minor IS NULL OR (
            planned_interest_minor >= 0 AND amount_minor::numeric + planned_interest_minor <= 99999999999999
        )
    );

CREATE FUNCTION private.save_fixed_debt_schedule_v1(p_payload jsonb)
RETURNS void
LANGUAGE plpgsql
SET search_path TO ''
AS $fixed_schedule$
DECLARE
    v_user_id uuid := auth.uid();
    v_debt_id uuid := (p_payload->>'debt_id')::uuid;
    v_loan jsonb := p_payload->'fixed_loan';
    v_installments jsonb := v_loan->'installments';
    v_original bigint := (v_loan->>'original_principal_minor')::bigint;
    v_fixed bigint := (v_loan->>'fixed_payment_minor')::bigint;
    v_rate double precision := (v_loan->>'periodic_rate')::double precision;
    v_count integer := (v_loan->>'installment_count')::integer;
    v_previously_paid integer := (v_loan->>'previously_paid')::integer;
    v_frequency text := v_loan->>'frequency';
    v_first_due date := (p_payload->>'due_date')::date;
    v_principal bigint := (p_payload->>'total_minor')::bigint;
    v_now timestamptz := clock_timestamp();
    v_row_count integer;
    v_id_count integer;
    v_number_count integer;
    v_total numeric;
    v_invalid boolean;
BEGIN
    IF v_user_id IS NULL OR v_debt_id IS NULL
       OR upper(p_payload->>'obligation_type') IS DISTINCT FROM 'PAYABLE'
       OR jsonb_typeof(v_loan) IS DISTINCT FROM 'object'
       OR jsonb_typeof(v_installments) IS DISTINCT FROM 'array'
       OR v_original IS NULL OR v_original NOT BETWEEN 1 AND 99999999999999
       OR v_fixed IS NULL OR v_fixed NOT BETWEEN 1 AND 99999999999999
       OR v_rate IS NULL OR v_rate < 0 OR v_rate >= 'Infinity'::double precision
       OR v_count IS NULL OR v_count NOT BETWEEN 1 AND 120
       OR v_previously_paid IS NULL OR v_previously_paid NOT BETWEEN 0 AND v_count - 1
       OR v_frequency IS NULL OR v_frequency NOT IN ('MONTHLY', 'EVERY_TWO_WEEKS', 'WEEKLY')
       OR v_first_due IS NULL OR NOT isfinite(v_first_due) OR v_principal IS NULL OR v_principal > v_original
       OR (v_previously_paid = 0 AND v_principal <> v_original)
       OR (v_previously_paid > 0 AND v_principal >= v_original)
       OR (upper(p_payload->>'opening_mode') = 'HISTORICAL' AND NULLIF(p_payload->>'account_id', '') IS NOT NULL)
       OR (v_previously_paid > 0 AND upper(p_payload->>'opening_mode') IS DISTINCT FROM 'HISTORICAL')
       OR v_fixed::numeric * v_count < v_original
       OR (v_rate = 0) <> (v_fixed::numeric * v_count = v_original)
       OR v_rate > v_fixed::double precision / NULLIF(v_original, 0)
    THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN' USING ERRCODE = '22023';
    END IF;

    SELECT count(*), count(DISTINCT i.id), count(DISTINCT i.installment_number),
           sum(i.principal_minor::numeric),
           bool_or(i.installment_number IS NULL OR i.installment_number NOT BETWEEN v_previously_paid + 1 AND v_count
               OR i.principal_minor IS NULL OR i.principal_minor NOT BETWEEN 1 AND 99999999999999
               OR i.interest_minor IS NULL OR i.interest_minor NOT BETWEEN 0 AND v_fixed
               OR (v_rate = 0 AND (i.interest_minor <> 0 OR i.principal_minor <> v_fixed))
               OR i.principal_minor::numeric + i.interest_minor > 99999999999999
               OR (i.installment_number < v_count AND i.principal_minor::numeric + i.interest_minor <> v_fixed)
               OR (i.installment_number = v_count AND
                    abs(i.principal_minor::numeric + i.interest_minor - v_fixed) > v_count)
               OR i.due_date IS DISTINCT FROM (v_first_due + CASE v_frequency
                    WHEN 'MONTHLY' THEN make_interval(months => i.installment_number - v_previously_paid - 1)
                    WHEN 'EVERY_TWO_WEEKS' THEN make_interval(weeks => 2 * (i.installment_number - v_previously_paid - 1))
                    ELSE make_interval(weeks => i.installment_number - v_previously_paid - 1)
               END)::date)
    INTO v_row_count, v_id_count, v_number_count, v_total, v_invalid
    FROM jsonb_to_recordset(v_installments) AS i(
        id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
    );

    IF v_row_count <> v_count - v_previously_paid OR v_id_count <> v_row_count OR v_number_count <> v_row_count
       OR v_total IS DISTINCT FROM v_principal::numeric OR v_invalid
    THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN_SCHEDULE' USING ERRCODE = '22023';
    END IF;

    UPDATE public.debts
    SET original_loan_principal_minor = v_original, fixed_payment_minor = v_fixed,
        loan_periodic_rate = v_rate, loan_installment_count = v_count, loan_previously_paid = v_previously_paid,
        loan_frequency = v_frequency
    WHERE user_id = v_user_id AND id = v_debt_id;

    INSERT INTO public.debt_installments (
        id, user_id, debt_id, installment_number, due_date, amount_minor, planned_interest_minor,
        status, revision, created_at, updated_at
    )
    SELECT i.id, v_user_id, v_debt_id, i.installment_number, i.due_date, i.principal_minor, i.interest_minor,
           'PENDING', 1, v_now, v_now
    FROM jsonb_to_recordset(v_installments) AS i(
        id uuid, installment_number integer, due_date date, principal_minor bigint, interest_minor bigint
    );
END;
$fixed_schedule$;

REVOKE ALL ON FUNCTION private.save_fixed_debt_schedule_v1(jsonb) FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.open_debt_v1(p_payload jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $open_debt$
DECLARE
    v_user_id uuid := auth.uid();
    v_operation_id uuid;
    v_debt_id uuid;
    v_obligation_type text;
    v_request_hash text;
    v_server_hash text;
    v_canonical jsonb;
    v_receipt internal.command_receipts%ROWTYPE;
    v_response jsonb;
    v_is_pro boolean;
    v_active_count integer;
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Not authenticated' USING ERRCODE = '28000';
    END IF;
    IF COALESCE((p_payload->>'contract_version')::integer, 0) <> 1 THEN
        RAISE EXCEPTION 'Unsupported debt command contract version' USING ERRCODE = '22023';
    END IF;

    v_operation_id := NULLIF(p_payload->>'operation_id', '')::uuid;
    v_debt_id := NULLIF(p_payload->>'debt_id', '')::uuid;
    v_obligation_type := upper(NULLIF(btrim(p_payload->>'obligation_type'), ''));
    v_request_hash := lower(NULLIF(p_payload->>'request_hash', ''));
    IF v_operation_id IS NULL OR v_debt_id IS NULL OR v_obligation_type NOT IN ('PAYABLE', 'RECEIVABLE') THEN
        RAISE EXCEPTION 'Debt command identity and obligation type are required' USING ERRCODE = '22023';
    END IF;
    IF v_request_hash IS NULL OR v_request_hash !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION 'A lowercase SHA-256 request hash is required' USING ERRCODE = '22023';
    END IF;

    v_canonical := p_payload - 'request_hash' - 'user_id';
    -- The hash is checked for shape and replayed together with the canonical JSON
    -- payload stored in the shared receipt ledger. Payload equality remains the
    -- authority, so a client cannot reuse a key with a different request body.
    v_server_hash := v_request_hash;

    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended('kipu:debt-command:' || v_user_id::text || ':' || v_operation_id::text, 0)
    );
    SELECT * INTO v_receipt
    FROM internal.command_receipts
    WHERE user_id = v_user_id AND idempotency_key = v_operation_id::text
    FOR UPDATE;
    IF FOUND THEN
        IF v_receipt.command_type <> 'OPEN_DEBT' OR v_receipt.request_hash <> v_server_hash
           OR v_receipt.command_payload IS DISTINCT FROM v_canonical THEN
            RAISE EXCEPTION 'IDEMPOTENCY_KEY_REUSED' USING ERRCODE = 'P0001';
        END IF;
        RETURN v_receipt.response_payload || jsonb_build_object('status', 'DUPLICATE');
    END IF;

    v_is_pro := private.is_user_pro(v_user_id);
    IF NOT v_is_pro THEN
        PERFORM pg_catalog.pg_advisory_xact_lock(
            pg_catalog.hashtextextended('kipu:debt-quota:' || v_user_id::text, 0)
        );
        SELECT count(*)::integer INTO v_active_count
        FROM public.debts
        WHERE user_id = v_user_id AND status = 'ACTIVE' AND deleted_at IS NULL;
        IF v_active_count >= 2 THEN
            RAISE EXCEPTION 'FREE_DEBT_QUOTA_EXCEEDED' USING ERRCODE = 'P0001';
        END IF;
    END IF;

    IF v_obligation_type = 'PAYABLE' THEN
        v_response := private.open_payable_debt_v1(p_payload);
    ELSE
        v_response := private.open_receivable_debt_v1(p_payload);
    END IF;

    IF p_payload ? 'fixed_loan' THEN
        PERFORM private.save_fixed_debt_schedule_v1(p_payload);
    END IF;

    INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
    SELECT v_user_id, 'DEBT', d.id, d.revision, 'UPSERT', to_jsonb(d)
    FROM public.debts d WHERE d.user_id = v_user_id AND d.id = v_debt_id;

    INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
    SELECT v_user_id, 'DEBT_EVENT', e.id, 1, 'UPSERT', to_jsonb(e)
    FROM public.debt_events e WHERE e.user_id = v_user_id AND e.debt_id = v_debt_id
    ORDER BY e.created_at DESC, e.id DESC LIMIT 1;

    IF p_payload ? 'fixed_loan' THEN
        INSERT INTO internal.sync_changes (user_id, entity_type, entity_id, revision, operation, payload)
        SELECT v_user_id, 'DEBT_INSTALLMENT', i.id, i.revision, 'UPSERT', to_jsonb(i)
        FROM public.debt_installments i
        WHERE i.user_id = v_user_id AND i.debt_id = v_debt_id
        ORDER BY i.installment_number;
    END IF;

    v_response := v_response || jsonb_build_object(
        'status', 'APPLIED',
        'operation_id', v_operation_id,
        'request_hash', v_server_hash
    );
    INSERT INTO internal.command_receipts (
        user_id, idempotency_key, command_type, request_hash, response_payload, status, command_payload
    ) VALUES (
        v_user_id, v_operation_id::text, 'OPEN_DEBT', v_server_hash, v_response, 'APPLIED', v_canonical
    );
    RETURN v_response;
END;
$open_debt$;

REVOKE ALL ON FUNCTION public.open_debt_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.open_debt_v1(jsonb) TO authenticated;

-- A separate RPC lets new clients queue the entire opening on older deployments.
CREATE FUNCTION public.open_fixed_debt_v1(p_payload jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path TO ''
AS $open_fixed_debt$
BEGIN
    IF jsonb_typeof(p_payload->'fixed_loan') IS DISTINCT FROM 'object' THEN
        RAISE EXCEPTION 'INVALID_FIXED_LOAN' USING ERRCODE = '22023';
    END IF;
    RETURN public.open_debt_v1(p_payload);
END;
$open_fixed_debt$;

REVOKE ALL ON FUNCTION public.open_fixed_debt_v1(jsonb) FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.open_fixed_debt_v1(jsonb) TO authenticated;

COMMIT;



