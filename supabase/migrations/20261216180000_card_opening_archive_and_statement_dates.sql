-- Restore the opening-inclusive archive guard overwritten by 20261215120000.
-- Payment already uses the same debt helper and posts the full amount to the liability.
-- Keep server statement reconciliations aligned with the app's nominal billing days.
BEGIN;

CREATE OR REPLACE FUNCTION public.set_instrument_archived_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid;
    v_operation_id uuid;
    v_instrument_id uuid;
    v_instrument_type text;
    v_is_archived boolean;
    v_current_revision bigint;
    v_account_type public.account_type;
    v_response jsonb;
    v_hash text;
    v_receipt internal.command_receipts%ROWTYPE;
BEGIN
    v_user_id := auth.uid();
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'UNAUTHORIZED: Authentication required';
    END IF;

    v_operation_id := (p_command->>'operation_id')::uuid;
    v_instrument_id := (p_command->>'instrument_id')::uuid;
    v_instrument_type := p_command->>'instrument_type';
    v_is_archived := (p_command->>'is_archived')::boolean;

    IF v_operation_id IS NULL THEN RAISE EXCEPTION 'INVALID_REQUEST: operation_id is required'; END IF;
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text || ':' || v_operation_id::text, 0));
    v_hash := pg_catalog.encode(extensions.digest(pg_catalog.convert_to((p_command - 'payload_hash')::text, 'UTF8'), 'sha256'), 'hex');
    SELECT * INTO v_receipt FROM internal.command_receipts
      WHERE user_id=v_user_id AND idempotency_key=v_operation_id::text;
    IF FOUND THEN
        IF v_receipt.command_type <> 'SET_ARCHIVED' OR v_receipt.request_hash <> v_hash THEN
            RAISE EXCEPTION 'OPERATION_COLLISION: differing archive request';
        END IF;
        RETURN v_receipt.response_payload;
    END IF;

    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('instrument-quota:' || v_user_id::text, 0));

    IF v_instrument_type = 'ACCOUNT' THEN
        UPDATE public.accounts
        SET is_archived = v_is_archived, revision = revision + 1, updated_at = now()
        WHERE id = v_instrument_id AND user_id = v_user_id
        RETURNING revision, account_type INTO v_current_revision, v_account_type;
        IF NOT FOUND THEN RAISE EXCEPTION 'ACCOUNT_NOT_FOUND'; END IF;
    ELSIF v_instrument_type = 'CARD' THEN
        PERFORM 1 FROM public.cards WHERE id = v_instrument_id AND user_id = v_user_id FOR UPDATE;
        IF v_is_archived AND EXISTS (
            SELECT 1 FROM public.cards c WHERE c.id = v_instrument_id AND c.user_id = v_user_id AND c.is_credit
              AND private.credit_card_debt_minor(v_user_id, v_instrument_id) > 0
        ) THEN
            RAISE EXCEPTION 'CARD_HAS_OUTSTANDING_DEBT: Debes liquidar la deuda de la tarjeta antes de archivarla.';
        END IF;
        UPDATE public.cards
        SET is_archived = v_is_archived, revision = revision + 1, updated_at = now()
        WHERE id = v_instrument_id AND user_id = v_user_id
        RETURNING revision INTO v_current_revision;
        IF NOT FOUND THEN RAISE EXCEPTION 'CARD_NOT_FOUND'; END IF;
    ELSE
        RAISE EXCEPTION 'INVALID_REQUEST: Unknown instrument type %', v_instrument_type;
    END IF;

    -- Check the resulting groups; bank/debit/wallet affiliations share one slot.
    -- An exception rolls back the update and every trigger effect atomically.
    IF NOT v_is_archived AND v_account_type IS DISTINCT FROM 'TRANSPORT_CARD' AND NOT private.is_user_pro(v_user_id)
      AND (SELECT count(DISTINCT quota_id) FROM private.instrument_quota_groups(v_user_id)) > 4 THEN
        RAISE EXCEPTION 'FREE_LIMIT_REACHED: Reactivation would exceed Free tier limit of 4 active instruments';
    END IF;

    v_response := jsonb_build_object(
        'status', 'APPLIED',
        'instrument_id', v_instrument_id,
        'is_archived', v_is_archived,
        'revision', v_current_revision
    );

    INSERT INTO internal.command_receipts(user_id,idempotency_key,command_type,request_hash,response_payload,status)
    VALUES(v_user_id,v_operation_id::text,'SET_ARCHIVED',v_hash,v_response,'APPLIED');
    RETURN v_response;
END;
$$;

CREATE OR REPLACE FUNCTION private.apply_statement_installment(p_purchase public.transactions, p_bill jsonb)
RETURNS boolean LANGUAGE plpgsql SET search_path = '' AS $$
DECLARE
    v_number integer := (p_bill->>'number')::integer;
    v_closing date := (p_bill->>'closing_date')::date;
    v_due date := (p_bill->>'due_date')::date;
    v_principal bigint := (p_bill->>'principal_minor')::bigint;
    v_interest bigint := (p_bill->>'interest_minor')::bigint;
    v_amount bigint := (p_bill->>'amount_minor')::bigint;
    v_tea integer := (p_bill->>'tea_bps')::integer;
    v_terms_tea integer := nullif(v_tea,0);
    v_latest date;
    v_row public.credit_installments;
    v_reestimate boolean;
    v_estimate record;
    v_shift integer;
    v_closing_day integer;
    v_due_day integer;
    v_closing_month date;
    v_due_month date;
    v_row_closing date;
    v_row_due date;
    v_adjustment bigint;
    v_residual bigint;
    v_changed boolean := false;
BEGIN
    IF v_number IS NULL OR v_number NOT BETWEEN 1 AND p_purchase.installment_count
        OR p_purchase.installment_count NOT BETWEEN 2 AND 36 OR v_closing IS NULL
        OR (v_due IS NOT NULL AND v_due < v_closing) OR v_tea NOT BETWEEN 0 AND 100000
        OR (num_nonnulls(v_principal,v_interest,v_amount) NOT IN (0,3))
        OR (v_amount IS NOT NULL AND (v_principal < 0 OR v_interest < 0
            OR v_amount NOT BETWEEN 1 AND 99999999999999 OR v_principal::numeric + v_interest <> v_amount
            OR (v_interest > 0 AND coalesce(v_tea,0)=0)))
    THEN RAISE EXCEPTION 'INVALID_STATEMENT_INSTALLMENT' USING ERRCODE='22023';
    END IF;
    SELECT max(statement_billed_at) INTO v_latest FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND deleted_at IS NULL;
    SELECT * INTO STRICT v_row FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND installment_number=v_number AND deleted_at IS NULL;
    IF v_row.statement_amount_verified THEN
        IF v_row.statement_billed_at IS DISTINCT FROM v_closing
            OR (v_principal IS NOT NULL AND (v_row.principal_minor <> v_principal OR v_row.interest_minor <> v_interest))
            OR (v_tea IS NOT NULL AND v_row.tea_bps IS DISTINCT FROM v_terms_tea)
        THEN RAISE EXCEPTION 'STATEMENT_INSTALLMENT_MISMATCH' USING ERRCODE='22023';
        END IF;
        RETURN false;
    END IF;
    SELECT coalesce(c.closing_day, 1), coalesce(c.due_day, 1)
    INTO STRICT v_closing_day, v_due_day
    FROM public.cards c
    WHERE c.user_id=p_purchase.user_id AND c.id=p_purchase.card_id;

    v_reestimate := v_tea IS NOT NULL AND v_row.tea_bps IS DISTINCT FROM v_terms_tea;

    FOR v_row IN SELECT * FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND deleted_at IS NULL
        ORDER BY installment_number FOR UPDATE
    LOOP
        v_shift := v_row.installment_number-v_number;
        -- Preserve the observed date on its own row; clamp the nominal days only in other months.
        v_closing_month := (date_trunc('month', v_closing::timestamp) + make_interval(months=>v_shift))::date;
        v_due_month := (date_trunc('month', v_due::timestamp) + make_interval(months=>v_shift))::date;
        v_row_closing := CASE WHEN v_shift=0 THEN v_closing ELSE
            v_closing_month + least(v_closing_day, extract(day FROM v_closing_month + interval '1 month - 1 day')::integer) - 1 END;
        v_row_due := CASE WHEN v_shift=0 OR v_due IS NULL THEN v_due ELSE
            v_due_month + least(v_due_day, extract(day FROM v_due_month + interval '1 month - 1 day')::integer) - 1 END;
        IF v_reestimate AND NOT v_row.statement_amount_verified THEN
            SELECT * INTO STRICT v_estimate FROM private.credit_purchase_schedule(
                p_purchase.amount_minor,p_purchase.installment_count,v_terms_tea,v_row.rounding_policy
            ) s WHERE s.installment_number=v_row.installment_number;
            v_row.principal_minor := v_estimate.principal_minor;
            v_row.interest_minor := v_estimate.interest_minor;
        END IF;
        IF v_shift=0 OR ((v_latest IS NULL OR v_closing >= v_latest) AND NOT v_row.statement_amount_verified) THEN
            v_row.billing_closing_date := v_row_closing;
            v_row.due_date := coalesce(v_row_due, v_row.due_date);
        END IF;
        IF v_shift=0 THEN
            v_row.statement_billed_at := v_closing;
            IF v_principal IS NOT NULL THEN
                v_row.principal_minor := v_principal;
                v_row.interest_minor := v_interest;
                v_row.statement_amount_verified := true;
            END IF;
        ELSIF v_shift < 0 AND v_row.statement_billed_at IS NULL THEN
            v_row.statement_billed_at := v_row_closing;
        END IF;
        IF v_tea IS NOT NULL AND (v_shift=0 OR NOT v_row.statement_amount_verified) THEN
            v_row.financing := CASE WHEN v_tea=0 THEN 'INTEREST_FREE' ELSE 'WITH_INTEREST' END;
            v_row.tea_bps := v_terms_tea;
            v_row.rate_source := CASE WHEN v_tea=0 THEN NULL ELSE 'USER_ENTERED' END;
        END IF;
        UPDATE public.credit_installments i SET (
            due_date,billing_closing_date,statement_billed_at,statement_amount_verified,principal_minor,interest_minor,financing,tea_bps,rate_source
        )=(v_row.due_date,v_row.billing_closing_date,v_row.statement_billed_at,v_row.statement_amount_verified,
            v_row.principal_minor,v_row.interest_minor,v_row.financing,v_row.tea_bps,v_row.rate_source)
        WHERE i.user_id=v_row.user_id AND i.id=v_row.id
          AND (i.due_date,i.billing_closing_date,i.statement_billed_at,i.statement_amount_verified,i.principal_minor,i.interest_minor,i.financing,i.tea_bps,i.rate_source)
              IS DISTINCT FROM (v_row.due_date,v_row.billing_closing_date,v_row.statement_billed_at,v_row.statement_amount_verified,
                  v_row.principal_minor,v_row.interest_minor,v_row.financing,v_row.tea_bps,v_row.rate_source);
        IF FOUND THEN v_changed := true; END IF;
    END LOOP;

    SELECT p_purchase.amount_minor-sum(principal_minor) INTO v_residual FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND deleted_at IS NULL;
    FOR v_row IN SELECT * FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND deleted_at IS NULL AND NOT statement_amount_verified
        ORDER BY installment_number DESC
    LOOP
        EXIT WHEN v_residual=0;
        v_adjustment := greatest(v_residual,-v_row.principal_minor);
        UPDATE public.credit_installments SET principal_minor=principal_minor+v_adjustment WHERE id=v_row.id;
        v_residual := v_residual-v_adjustment;
        IF v_adjustment<>0 THEN v_changed := true; END IF;
    END LOOP;
    RETURN v_changed;
END
$$;

COMMIT;
