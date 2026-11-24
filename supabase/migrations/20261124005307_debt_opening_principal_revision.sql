-- Apply the existing movement revision machinery inside the debt command's transaction.
BEGIN;

DO $migration$
DECLARE
    definition text := pg_catalog.pg_get_functiondef('internal.apply_movement_revision_v1(jsonb,text)'::regprocedure);
    old_text text;
    new_text text;
BEGIN
    IF pg_catalog.to_regprocedure('internal.apply_movement_revision_v1(jsonb,text,boolean)') IS NOT NULL THEN
        RETURN;
    END IF;
    FOR old_text, new_text IN SELECT * FROM (VALUES
        ('p_command jsonb, p_expected_type text)',
         'p_command jsonb, p_expected_type text, p_debt_principal_correction boolean)'),
        ('v_card_description_only OR',
         'v_card_description_only OR (p_debt_principal_correction AND p_expected_type=''REVISE_TRANSACTION''
            AND v_tx.operation_kind::text=''DEBT_DISBURSEMENT'' AND v_tx.card_id IS NULL
            AND v_tx.transaction_type::text IN (''INCOME'',''EXPENSE'')) OR'),
        ('IF (v_type=''EXPENSE'' AND v_category IS NULL) OR',
         'IF (v_type=''EXPENSE'' AND v_category IS NULL AND NOT p_debt_principal_correction) OR'),
        ('        IF v_card_description_only AND (',
         '        IF p_debt_principal_correction AND (
            v_new_source IS DISTINCT FROM v_tx.account_id OR
            v_new_destination IS NOT NULL OR v_category IS DISTINCT FROM v_tx.category_id OR
            v_merchant IS DISTINCT FROM v_tx.merchant_service_id OR
            v_merchant_text IS DISTINCT FROM v_tx.merchant_provisional_text OR
            v_time IS DISTINCT FROM date_trunc(''milliseconds'',v_tx.occurred_at) OR
            v_note IS DISTINCT FROM v_tx.notes
        ) THEN
            RETURN jsonb_build_object(''status'',''REJECTED'',''error'',jsonb_build_object(''code'',''IMMUTABLE_DEBT_DISBURSEMENT'',''retryable'',false));
        END IF;
        IF v_card_description_only AND (')
    ) AS edits(old_text, new_text) LOOP
        IF pg_catalog.strpos(definition, old_text) = 0 THEN
            RAISE EXCEPTION 'DEBT_MOVEMENT_REVISION_IMPLEMENTATION_CHANGED';
        END IF;
        definition := pg_catalog.replace(definition, old_text, new_text);
    END LOOP;
    EXECUTE definition;
END;
$migration$;

REVOKE ALL ON FUNCTION internal.apply_movement_revision_v1(jsonb,text,boolean)
    FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION internal.apply_movement_revision_v1(p_command jsonb, p_expected_type text)
RETURNS jsonb LANGUAGE sql SECURITY DEFINER SET search_path = '' AS $$
    SELECT internal.apply_movement_revision_v1(p_command, p_expected_type, false);
$$;

CREATE OR REPLACE FUNCTION public.correct_debt_principal_v1(p_payload jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_user uuid := auth.uid();
    v_id uuid := (p_payload->>'debt_id')::uuid;
    v_key uuid := (p_payload->>'operation_id')::uuid;
    v_expected bigint := (p_payload->>'expected_revision')::bigint;
    v_hash text := p_payload->>'request_hash';
    v_body jsonb := p_payload - 'request_hash' - 'user_id';
    v_new bigint := (p_payload->>'principal_minor')::bigint;
    v_previous bigint := (p_payload->>'previous_principal_minor')::bigint;
    v_name text := regexp_replace(btrim(coalesce(p_payload->>'counterparty_name', '')), '[[:space:]]+', ' ', 'g');
    v_due_date date := nullif(p_payload->>'due_date', '')::date;
    v_lead_days smallint := (p_payload->>'reminder_lead_days')::smallint;
    v_receipt internal.command_receipts%ROWTYPE;
    v_debt public.debts%ROWTYPE;
    v_opening_count bigint;
    v_transaction_id uuid;
    v_movement jsonb := p_payload->'movement_revision';
    v_movement_result jsonb;
    v_paid numeric;
    v_remaining numeric;
    v_error text;
    v_response jsonb;
BEGIN
    IF v_user IS NULL THEN RAISE EXCEPTION 'Not authenticated' USING ERRCODE = '28000'; END IF;
    IF v_id IS NULL OR v_key IS NULL OR coalesce(v_expected, 0) < 1 OR v_hash IS NULL
       OR v_hash !~ '^[0-9a-f]{64}$' OR v_new IS NULL OR v_new NOT BETWEEN 1 AND 99999999999999
       OR v_previous IS NULL OR v_new = v_previous OR v_name = '' OR v_lead_days NOT BETWEEN 0 AND 365 THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','INVALID_PRINCIPAL_CORRECTION'));
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended('kipu:debt-command:' || v_user || ':' || v_key, 0));
    SELECT * INTO v_receipt FROM internal.command_receipts WHERE user_id = v_user AND idempotency_key = v_key::text;
    IF FOUND THEN
        IF v_receipt.command_type <> 'CORRECT_DEBT_PRINCIPAL' OR v_receipt.request_hash <> v_hash
           OR v_receipt.command_payload IS DISTINCT FROM v_body THEN
            RETURN jsonb_build_object('status','CONFLICT','error',jsonb_build_object('code','IDEMPOTENCY_KEY_REUSE'));
        END IF;
        RETURN v_receipt.response_payload || jsonb_build_object('status','DUPLICATE');
    END IF;

    -- Settlements, schedules and closure take this same debt lock before changing principal state.
    SELECT * INTO v_debt FROM public.debts
    WHERE id = v_id AND user_id = v_user AND deleted_at IS NULL FOR UPDATE;
    IF NOT FOUND THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','DEBT_NOT_FOUND'));
    END IF;
    IF v_debt.revision <> v_expected OR v_debt.total_minor <> v_previous THEN
        RETURN jsonb_build_object('status','CONFLICT','debt_id',v_id,'current_revision',v_debt.revision,
            'current_debt',to_jsonb(v_debt));
    END IF;

    SELECT coalesce(sum(CASE WHEN e.event_type = 'PAYMENT'
                             THEN greatest(0, -coalesce(e.principal_delta_minor, -e.amount_minor)::numeric)
                             ELSE 0 END), 0),
           v_new + coalesce(sum(coalesce(e.principal_delta_minor,
                                      CASE WHEN e.event_type = 'PAYMENT' THEN -e.amount_minor ELSE 0 END)::numeric), 0)
    INTO v_paid, v_remaining
    FROM public.debt_events e
    LEFT JOIN public.transactions t ON t.user_id = e.user_id AND t.id = e.transaction_id
    WHERE e.user_id = v_user AND e.debt_id = v_id AND (e.transaction_id IS NULL OR t.status <> 'VOIDED');

    v_error := CASE
        WHEN v_new < v_paid THEN 'DEBT_PRINCIPAL_BELOW_PAID'
        WHEN v_debt.status = 'CANCELLED' THEN 'DEBT_CANCELLED'
        WHEN v_debt.status = 'SETTLED' THEN 'DEBT_SETTLED'
        WHEN EXISTS (SELECT 1 FROM public.debt_installments
                     WHERE user_id = v_user AND debt_id = v_id AND deleted_at IS NULL AND status <> 'CANCELLED')
             THEN 'DEBT_HAS_INSTALLMENTS'
        WHEN v_remaining < 0 THEN 'DEBT_PRINCIPAL_BELOW_ADJUSTMENTS'
    END;
    IF v_error IS NOT NULL THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code',v_error,'paid_minor',v_paid),
            'debt_id',v_id,'current_revision',v_debt.revision,'current_debt',to_jsonb(v_debt));
    END IF;

    SELECT count(*), min(transaction_id::text)::uuid INTO v_opening_count, v_transaction_id
    FROM public.debt_events WHERE user_id = v_user AND debt_id = v_id AND event_type = 'DISBURSEMENT';
    IF v_opening_count > 1 OR (v_debt.opening_mode = 'NEW_CASH_FLOW' AND v_transaction_id IS NULL) THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','DEBT_OPENING_NOT_FOUND'));
    END IF;
    IF v_transaction_id IS NOT NULL THEN
        IF jsonb_typeof(v_movement) IS DISTINCT FROM 'object' OR
           v_movement->>'transaction_id' IS DISTINCT FROM v_transaction_id::text OR
           (v_movement->'revised_payload'->>'amount_minor')::bigint IS DISTINCT FROM v_new OR
           NOT EXISTS (SELECT 1 FROM public.transactions t WHERE t.user_id = v_user AND t.id = v_transaction_id
               AND t.operation_kind::text = 'DEBT_DISBURSEMENT' AND t.amount_minor = v_previous
               AND t.currency_code = v_debt.currency_code
               AND t.transaction_type::text = CASE WHEN v_debt.obligation_type::text = 'PAYABLE' THEN 'INCOME' ELSE 'EXPENSE' END) THEN
            RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','DEBT_OPENING_MISMATCH'));
        END IF;
        v_movement_result := internal.apply_movement_revision_v1(v_movement, 'REVISE_TRANSACTION', true);
        IF v_movement_result->>'status' IS DISTINCT FROM 'APPLIED' THEN
            -- Roll back any baseline evidence prepared by the movement planner before it rejected the change.
            RAISE EXCEPTION 'DEBT_MOVEMENT_REVISION_ABORTED' USING ERRCODE = 'PZ001';
        END IF;
    ELSIF v_movement IS NOT NULL THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','DEBT_OPENING_MISMATCH'));
    END IF;

    UPDATE public.debts SET total_minor = v_new, counterparty_name = v_name,
        due_date = v_due_date, reminder_lead_days = v_lead_days, notes = nullif(btrim(p_payload->>'notes'), ''),
        status = CASE WHEN v_remaining = 0 THEN 'SETTLED' ELSE 'ACTIVE' END,
        revision = revision + 1, updated_at = clock_timestamp()
    WHERE id = v_id AND user_id = v_user RETURNING * INTO v_debt;

    INSERT INTO internal.sync_changes(user_id, entity_type, entity_id, revision, operation, payload)
    VALUES(v_user, 'DEBT', v_id, v_debt.revision, 'UPSERT', to_jsonb(v_debt));
    v_response := jsonb_build_object('status','APPLIED','debt_id',v_id,'revision',v_debt.revision,
        'transaction_id',v_transaction_id,'remaining_minor',v_remaining);
    -- For historical openings, this receipt preserves the previous and corrected principal without posting cash.
    INSERT INTO internal.command_receipts(user_id, idempotency_key, command_type, request_hash,
        response_payload, status, command_payload)
    VALUES(v_user,v_key::text,'CORRECT_DEBT_PRINCIPAL',v_hash,v_response,'APPLIED',v_body);
    RETURN v_response;
EXCEPTION WHEN SQLSTATE 'PZ001' THEN
    IF v_movement_result->>'status' = 'DUPLICATE' THEN
        RETURN jsonb_build_object('status','CONFLICT','error',jsonb_build_object('code','IDEMPOTENCY_KEY_REUSE'));
    END IF;
    RETURN jsonb_build_object('status',v_movement_result->>'status','debt_id',v_id,'current_revision',v_debt.revision,
        'current_debt',to_jsonb(v_debt),'error',v_movement_result->'error');
WHEN numeric_value_out_of_range OR invalid_text_representation OR invalid_datetime_format OR datetime_field_overflow THEN
    RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','INVALID_PRINCIPAL_CORRECTION'));
END;
$$;

REVOKE ALL ON FUNCTION public.correct_debt_principal_v1(jsonb) FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.correct_debt_principal_v1(jsonb) TO authenticated;
NOTIFY pgrst, 'reload schema';
COMMIT;
