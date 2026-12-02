BEGIN;

ALTER TABLE public.transactions ADD COLUMN statement_historical boolean NOT NULL DEFAULT false;
ALTER TABLE public.transactions ADD CONSTRAINT transactions_statement_history_kind CHECK (
    NOT statement_historical OR (account_id IS NULL AND card_id IS NOT NULL AND operation_kind IN ('CARD_PURCHASE','REFUND'))
);
ALTER TABLE public.credit_installments
    ADD COLUMN statement_billed_at date,
    ADD COLUMN statement_amount_verified boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT credit_installments_statement_verified CHECK (NOT statement_amount_verified OR statement_billed_at IS NOT NULL);

CREATE FUNCTION internal.guard_statement_history_ledger()
RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.transactions WHERE user_id=NEW.user_id AND id=NEW.transaction_id AND statement_historical)
    THEN RAISE EXCEPTION 'HISTORICAL_STATEMENT_NO_LEDGER' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER guard_statement_history_ledger BEFORE INSERT OR UPDATE OF transaction_id,user_id
    ON internal.ledger_entries FOR EACH ROW EXECUTE FUNCTION internal.guard_statement_history_ledger();

CREATE FUNCTION internal.guard_statement_history_refund()
RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
    IF NEW.link_type='REFUND' AND EXISTS (
        SELECT 1 FROM public.transactions purchase
        JOIN public.transactions refund ON refund.user_id=purchase.user_id AND refund.id=NEW.target_transaction_id
        WHERE purchase.user_id=NEW.user_id AND purchase.id=NEW.source_transaction_id
            AND purchase.statement_historical<>refund.statement_historical
    ) THEN RAISE EXCEPTION 'STATEMENT_REFUND_MODE_MISMATCH' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER guard_statement_history_refund BEFORE INSERT OR UPDATE ON public.transaction_links
    FOR EACH ROW EXECUTE FUNCTION internal.guard_statement_history_refund();

CREATE OR REPLACE FUNCTION private.credit_installment_balances(p_owner uuid,p_card uuid,p_currency bpchar)
RETURNS TABLE(id uuid,transaction_id uuid,installment_number smallint,due_date date,
    principal_minor bigint,interest_minor bigint,paid_minor bigint,refunded_minor bigint,
    outstanding_minor bigint,purchase_occurred_at timestamptz)
LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $$
    WITH base AS (
        SELECT ci.*, purchase.occurred_at AS purchase_occurred_at,
               coalesce(paid.amount,0)::bigint AS paid_minor, coalesce(refunds.amount,0)::bigint AS purchase_refund,
               greatest(ci.principal_minor+CASE WHEN ci.financing='WITH_INTEREST' THEN ci.interest_minor ELSE 0 END-coalesce(paid.amount,0),0)::bigint AS before_refund
        FROM public.credit_installments ci
        JOIN public.transactions purchase ON purchase.user_id=ci.user_id AND purchase.id=ci.transaction_id
        LEFT JOIN LATERAL (
            SELECT sum(a.allocated_minor) AS amount FROM public.credit_payment_allocations a
            JOIN public.transactions payment ON payment.user_id=a.user_id AND payment.id=a.payment_transaction_id
            WHERE a.user_id=ci.user_id AND a.installment_id=ci.id
              AND payment.status IN ('CONFIRMED','REVISED') AND payment.deleted_at IS NULL
        ) paid ON true
        LEFT JOIN LATERAL (
            SELECT sum(refund.amount_minor) AS amount FROM public.transaction_links links
            JOIN public.transactions refund ON refund.user_id=links.user_id AND refund.id=links.target_transaction_id
            WHERE links.user_id=ci.user_id AND links.source_transaction_id=ci.transaction_id AND links.link_type='REFUND'
              AND refund.transaction_type='INCOME' AND refund.operation_kind::text='REFUND'
              AND refund.status IN ('CONFIRMED','REVISED') AND refund.deleted_at IS NULL
              AND refund.refund_of_transaction_id IS NULL
        ) refunds ON true
        WHERE ci.user_id=p_owner AND (p_card IS NULL OR purchase.card_id=p_card)
          AND (p_currency IS NULL OR purchase.currency_code=p_currency)
          AND ci.deleted_at IS NULL AND ci.status<>'VOIDED'
          AND NOT purchase.statement_historical AND purchase.status IN ('CONFIRMED','REVISED') AND purchase.deleted_at IS NULL
    ), credited AS (
        SELECT b.*, least(b.before_refund,greatest(b.purchase_refund-coalesce((
            SELECT sum(prior.before_refund) FROM base prior WHERE prior.transaction_id=b.transaction_id
                AND prior.installment_number<b.installment_number
        ),0),0))::bigint AS refunded_minor FROM base b
    )
    SELECT id,transaction_id,installment_number,due_date,principal_minor,interest_minor,paid_minor,refunded_minor,
           (before_refund-refunded_minor)::bigint,purchase_occurred_at FROM credited
$$;

CREATE OR REPLACE VIEW public.v_credit_summary WITH (security_invoker=true) AS
SELECT c.id AS card_id,c.user_id,c.alias AS card_alias,c.network,c.last4,c.credit_limit_minor,
 c.closing_day,c.due_day,c.style_preset_id,
 used.total AS used_credit_minor,
 CASE WHEN c.credit_limit_minor IS NOT NULL THEN greatest(0,c.credit_limit_minor-used.total)::numeric ELSE NULL::numeric END AS available_credit_minor
FROM public.cards c JOIN public.accounts a ON a.id=c.account_id AND a.user_id=c.user_id
LEFT JOIN LATERAL (SELECT sum(b.outstanding_minor + least(b.paid_minor,b.principal_minor+b.interest_minor)) AS total FROM (

    WITH base AS (
        SELECT ci.*, purchase.occurred_at AS purchase_occurred_at,
               coalesce(paid.amount,0)::bigint AS paid_minor, coalesce(refunds.amount,0)::bigint AS purchase_refund,
               greatest(ci.principal_minor+CASE WHEN ci.financing='WITH_INTEREST' THEN ci.interest_minor ELSE 0 END-coalesce(paid.amount,0),0)::bigint AS before_refund
        FROM public.credit_installments ci
        JOIN public.transactions purchase ON purchase.user_id=ci.user_id AND purchase.id=ci.transaction_id
        LEFT JOIN LATERAL (
            SELECT sum(a.allocated_minor) AS amount FROM public.credit_payment_allocations a
            JOIN public.transactions payment ON payment.user_id=a.user_id AND payment.id=a.payment_transaction_id
            WHERE a.user_id=ci.user_id AND a.installment_id=ci.id
              AND payment.status IN ('CONFIRMED','REVISED') AND payment.deleted_at IS NULL
        ) paid ON true
        LEFT JOIN LATERAL (
            SELECT sum(refund.amount_minor) AS amount FROM public.transaction_links links
            JOIN public.transactions refund ON refund.user_id=links.user_id AND refund.id=links.target_transaction_id
            WHERE links.user_id=ci.user_id AND links.source_transaction_id=ci.transaction_id AND links.link_type='REFUND'
              AND refund.transaction_type='INCOME' AND refund.operation_kind::text='REFUND'
              AND refund.status IN ('CONFIRMED','REVISED') AND refund.deleted_at IS NULL
              AND refund.refund_of_transaction_id IS NULL
        ) refunds ON true
        WHERE ci.user_id=c.user_id AND (c.id IS NULL OR purchase.card_id=c.id)
          AND (NULL::bpchar IS NULL OR purchase.currency_code=NULL::bpchar)
          AND ci.deleted_at IS NULL AND ci.status<>'VOIDED'
          AND NOT purchase.statement_historical AND purchase.status IN ('CONFIRMED','REVISED') AND purchase.deleted_at IS NULL
    ), credited AS (
        SELECT b.*, least(b.before_refund,greatest(b.purchase_refund-coalesce((
            SELECT sum(prior.before_refund) FROM base prior WHERE prior.transaction_id=b.transaction_id
                AND prior.installment_number<b.installment_number
        ),0),0))::bigint AS refunded_minor FROM base b
    )
    SELECT id,transaction_id,installment_number,due_date,principal_minor,interest_minor,paid_minor,refunded_minor,
           (before_refund-refunded_minor)::bigint AS outstanding_minor,purchase_occurred_at FROM credited
) b) debt ON true
LEFT JOIN LATERAL (
    SELECT sum(p.amount_minor) AS total FROM public.transactions p
    WHERE p.user_id=c.user_id AND p.card_id=c.id AND p.currency_code=c.currency_code
      AND p.operation_kind='CARD_PAYMENT' AND p.status IN ('CONFIRMED','REVISED') AND p.deleted_at IS NULL
) payments ON true
CROSS JOIN LATERAL (
    SELECT greatest(0,a.initial_balance_minor_units+coalesce(debt.total,0)-coalesce(payments.total,0))::numeric AS total
) used
WHERE c.is_credit=true AND c.deleted_at IS NULL;

CREATE FUNCTION private.credit_card_debt_minor(p_owner uuid,p_card uuid)
RETURNS bigint LANGUAGE sql STABLE SET search_path='' AS $$
  SELECT coalesce((SELECT used_credit_minor::bigint FROM public.v_credit_summary
    WHERE user_id=p_owner AND card_id=p_card),0)
$$;
REVOKE ALL ON FUNCTION private.credit_card_debt_minor(uuid,uuid) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION internal.credit_transaction_sync_projection_v1(p_transaction public.transactions)
RETURNS jsonb
LANGUAGE sql
STABLE
SET search_path = ''
AS $$
    SELECT jsonb_build_object(
        'id', p_transaction.id,
        'type', p_transaction.transaction_type,
        'operation_kind', p_transaction.operation_kind,
        'amount_minor', p_transaction.amount_minor,
        'currency_code', p_transaction.currency_code,
        'source_account_id', CASE WHEN p_transaction.operation_kind = 'CARD_PAYMENT' THEN p_transaction.account_id ELSE NULL END,
        'destination_account_id', NULL,
        'category_id', p_transaction.category_id,
        'merchant_id', p_transaction.merchant_service_id,
        'merchant_provisional_text', p_transaction.merchant_provisional_text,
        'card_id', p_transaction.card_id,
        'installment_count', CASE WHEN p_transaction.statement_historical AND p_transaction.operation_kind='REFUND' THEN NULL ELSE p_transaction.installment_count END,
        'statement_historical', p_transaction.statement_historical,
        'refund_purchase_id', p_transaction.refund_of_transaction_id,
        'occurred_at', p_transaction.occurred_at, 'processed_at',p_transaction.processed_at,
        'note', p_transaction.notes,
        'status', CASE WHEN p_transaction.status='VOIDED' THEN 'VOIDED' ELSE 'ACTIVE' END,
        'ledger_entries', COALESCE((
            SELECT jsonb_agg(jsonb_build_object(
                'id', le.id, 'account_id', le.account_id, 'role', le.entry_role,
                'signed_amount_minor', le.signed_amount_minor,
                'currency_code', le.currency_code, 'created_at', le.created_at
            ) ORDER BY le.created_at, le.id)
            FROM internal.ledger_entries le
            WHERE le.user_id = p_transaction.user_id AND le.transaction_id = p_transaction.id
        ), '[]'::jsonb),
        'installments', COALESCE((
            SELECT jsonb_agg(jsonb_build_object(
                'id', ci.id, 'installment_number', ci.installment_number,
                'due_date', ci.due_date, 'principal_minor', ci.principal_minor,
                'interest_minor', ci.interest_minor,
                'status', ci.status,
                'outstanding_minor', (SELECT b.outstanding_minor FROM private.credit_installment_balances(p_transaction.user_id,p_transaction.card_id,p_transaction.currency_code) b WHERE b.id=ci.id),
                'billing_closing_date',ci.billing_closing_date,'purchase_type',ci.purchase_type,
                'financing',ci.financing,'installments_count',ci.installments_count,'tea_bps',ci.tea_bps,
                'rate_source',ci.rate_source,'rounding_policy',ci.rounding_policy,
                'statement_billed_at',ci.statement_billed_at,'statement_amount_verified',ci.statement_amount_verified
            ) ORDER BY ci.installment_number, ci.id)
            FROM public.credit_installments ci
            WHERE ci.user_id = p_transaction.user_id AND ci.transaction_id = p_transaction.id AND ci.deleted_at IS NULL
        ), '[]'::jsonb),
        'allocations', COALESCE((
            SELECT jsonb_agg(jsonb_build_object(
                'installment_id', cpa.installment_id, 'amount_minor', cpa.allocated_minor
            ) ORDER BY cpa.created_at, cpa.id)
            FROM public.credit_payment_allocations cpa
            WHERE cpa.user_id = p_transaction.user_id AND cpa.payment_transaction_id = p_transaction.id
        ), '[]'::jsonb)
    )
$$;

CREATE FUNCTION private.apply_statement_installment(p_purchase public.transactions, p_bill jsonb)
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
    v_reestimate := v_tea IS NOT NULL AND v_row.tea_bps IS DISTINCT FROM v_terms_tea;

    FOR v_row IN SELECT * FROM public.credit_installments
        WHERE user_id=p_purchase.user_id AND transaction_id=p_purchase.id AND deleted_at IS NULL
        ORDER BY installment_number FOR UPDATE
    LOOP
        v_shift := v_row.installment_number-v_number;
        IF v_reestimate AND NOT v_row.statement_amount_verified THEN
            SELECT * INTO STRICT v_estimate FROM private.credit_purchase_schedule(
                p_purchase.amount_minor,p_purchase.installment_count,v_terms_tea,v_row.rounding_policy
            ) s WHERE s.installment_number=v_row.installment_number;
            v_row.principal_minor := v_estimate.principal_minor;
            v_row.interest_minor := v_estimate.interest_minor;
        END IF;
        IF v_shift=0 OR ((v_latest IS NULL OR v_closing >= v_latest) AND NOT v_row.statement_amount_verified) THEN
            v_row.billing_closing_date := (v_closing + make_interval(months=>v_shift))::date;
            v_row.due_date := coalesce((v_due + make_interval(months=>v_shift))::date, v_row.due_date);
        END IF;
        IF v_shift=0 THEN
            v_row.statement_billed_at := v_closing;
            IF v_principal IS NOT NULL THEN
                v_row.principal_minor := v_principal;
                v_row.interest_minor := v_interest;
                v_row.statement_amount_verified := true;
            END IF;
        ELSIF v_shift < 0 AND v_row.statement_billed_at IS NULL THEN
            v_row.statement_billed_at := (v_closing + make_interval(months=>v_shift))::date;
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
REVOKE ALL ON FUNCTION private.apply_statement_installment(public.transactions,jsonb) FROM PUBLIC, anon, authenticated;

ALTER FUNCTION public.register_transaction_v1(jsonb) SET SCHEMA internal;
ALTER FUNCTION internal.register_transaction_v1(jsonb) RENAME TO register_transaction_pre_statement_v1;
REVOKE ALL ON FUNCTION internal.register_transaction_pre_statement_v1(jsonb) FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.register_transaction_v1(p_command jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_tx jsonb := p_command->'transaction';
    v_historical boolean := coalesce((v_tx->>'statement_historical')::boolean,false);
    v_bill jsonb := v_tx->'statement_bill';
    v_link boolean := coalesce(v_tx->>'operation_kind'='STATEMENT_INSTALLMENT',false);
    v_refund boolean := v_historical AND coalesce(v_tx->>'operation_kind'='REFUND',false);
    v_owner uuid := auth.uid();
    v_id uuid;
    v_key text := nullif(p_command->>'idempotency_key','');
    v_hash text;
    v_receipt internal.command_receipts;
    v_card public.cards;
    v_purchase public.transactions;
    v_original public.transactions;
    v_currency bpchar;
    v_count integer;
    v_amount bigint;
    v_occurred timestamptz;
    v_processed timestamptz;
    v_category uuid;
    v_merchant uuid;
    v_label text;
    v_tea integer;
    v_rounding text;
    v_response jsonb;
    v_projection jsonb;
    v_changed boolean;
    v_delegating boolean := false;
BEGIN
    IF NOT v_historical AND NOT coalesce(v_link,false) AND v_bill IS NULL THEN
        v_delegating := true;
        RETURN internal.register_transaction_pre_statement_v1(p_command);
    END IF;
    IF v_owner IS NULL THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','UNAUTHORIZED','retryable',false));
    END IF;
    -- An older deployment rejects v3 instead of treating a historical movement as a live purchase.
    IF (p_command->>'contract_version') IS DISTINCT FROM '3' THEN
        RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object('code','INVALID_CONTRACT_VERSION','retryable',false));
    END IF;
    v_id := (v_tx->>'id')::uuid;
    v_count := (v_tx->>'installment_count')::integer;
    v_amount := (v_tx->>'amount_minor')::bigint;
    v_currency := (v_tx->>'currency_code')::bpchar;
    v_occurred := (v_tx->>'occurred_at')::timestamptz;
    v_processed := (v_tx->>'processed_at')::timestamptz;
    v_category := (v_tx->>'category_id')::uuid;
    v_merchant := (v_tx->>'merchant_id')::uuid;
    v_label := nullif(btrim(v_tx->>'merchant_provisional_text'),'');
    v_tea := (v_tx->>'tea_bps')::integer;
    v_rounding := coalesce(v_tx->>'rounding_policy','FIRST_INSTALLMENT_RESIDUAL');
    IF v_key IS NULL OR v_key !~ '^[0-9a-f-]{36}$' OR v_id IS NULL
        OR v_count IS NULL OR v_count NOT BETWEEN 1 AND 36 OR v_amount IS NULL OR v_amount NOT BETWEEN 1 AND 10000000
        OR v_currency IS NULL OR v_currency::text NOT IN ('PEN','USD') OR v_occurred IS NULL
        OR (v_bill IS NOT NULL AND jsonb_typeof(v_bill)<>'object')
        OR (v_link AND (v_historical OR v_bill IS NULL))
        OR (v_refund AND (v_count<>1 OR v_bill IS NOT NULL OR v_tx->>'type' IS DISTINCT FROM 'INCOME'))
        OR (NOT v_link AND NOT v_refund AND
            (v_tx->>'operation_kind' IS DISTINCT FROM 'CARD_PURCHASE' OR v_tx->>'type' IS DISTINCT FROM 'EXPENSE'))
    THEN RAISE EXCEPTION 'INVALID_STATEMENT_COMMAND' USING ERRCODE='22023';
    END IF;
    v_hash := encode(extensions.digest(convert_to(jsonb_build_object('contract_version',3,'transaction',v_tx)::text,'UTF8'),'sha256'),'hex');
    PERFORM pg_advisory_xact_lock(hashtextextended(v_owner::text || ':' || v_key,0));

    IF v_historical OR v_link THEN
        SELECT * INTO v_receipt FROM internal.command_receipts WHERE user_id=v_owner AND idempotency_key=v_key;
        IF FOUND THEN
            IF v_receipt.request_hash IS DISTINCT FROM v_hash THEN
                RETURN jsonb_build_object('status','CONFLICT','error',jsonb_build_object('code','IDEMPOTENCY_CONFLICT','retryable',false));
            END IF;
            RETURN jsonb_set(v_receipt.response_payload,'{status}','"DUPLICATE"'::jsonb);
        END IF;
    END IF;
    SELECT * INTO v_card FROM public.cards WHERE user_id=v_owner AND id=(v_tx->>'card_id')::uuid
        AND is_credit AND NOT is_archived AND deleted_at IS NULL FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'CREDIT_CARD_UNAVAILABLE' USING ERRCODE='22023'; END IF;
    IF (NOT v_historical AND NOT v_link AND v_card.currency_code<>v_currency)
        OR NOT EXISTS (SELECT 1 FROM public.accounts a WHERE a.user_id=v_owner AND a.id=v_card.account_id
            AND a.currency_code=v_card.currency_code AND a.account_type='CREDIT_LIABILITY' AND a.deleted_at IS NULL)
    THEN RAISE EXCEPTION 'CURRENCY_MISMATCH' USING ERRCODE='22023'; END IF;

    IF v_link THEN
        SELECT * INTO v_purchase FROM public.transactions WHERE user_id=v_owner AND id=v_id AND card_id=v_card.id
            AND operation_kind='CARD_PURCHASE' AND status IN ('CONFIRMED','REVISED') AND deleted_at IS NULL
            AND amount_minor=v_amount AND currency_code=v_currency AND installment_count=v_count
            AND occurred_at=v_occurred FOR UPDATE;
        IF NOT FOUND THEN RAISE EXCEPTION 'STATEMENT_PURCHASE_NOT_FOUND' USING ERRCODE='22023'; END IF;
    ELSIF v_refund THEN
        IF (v_occurred AT TIME ZONE 'America/Lima')::date >= (v_card.created_at AT TIME ZONE 'America/Lima')::date THEN
            RAISE EXCEPTION 'INVALID_STATEMENT_REFUND' USING ERRCODE='22023';
        END IF;
        IF v_tx->>'refund_purchase_id' IS NOT NULL THEN
            SELECT * INTO v_original FROM public.transactions
            WHERE user_id=v_owner AND id=(v_tx->>'refund_purchase_id')::uuid AND card_id=v_card.id AND statement_historical
                AND operation_kind='CARD_PURCHASE' AND status IN ('CONFIRMED','REVISED') AND deleted_at IS NULL
                AND currency_code=v_currency AND occurred_at<=v_occurred FOR UPDATE;
            IF NOT FOUND OR v_amount > v_original.amount_minor - (SELECT coalesce(sum(amount_minor),0) FROM public.transactions
                    WHERE user_id=v_owner AND refund_of_transaction_id=v_original.id AND status IN ('CONFIRMED','REVISED') AND deleted_at IS NULL)
            THEN RAISE EXCEPTION 'INVALID_STATEMENT_REFUND' USING ERRCODE='22023'; END IF;
        ELSIF nullif(btrim(v_tx->>'note'),'') IS NULL THEN
            RAISE EXCEPTION 'INVALID_STATEMENT_REFUND' USING ERRCODE='22023';
        END IF;
        INSERT INTO public.transactions (
            id,user_id,card_id,merchant_service_id,merchant_provisional_text,transaction_type,operation_kind,
            amount_minor,currency_code,occurred_at,status,statement_historical,refund_of_transaction_id,notes
        ) VALUES (v_id,v_owner,v_card.id,v_original.merchant_service_id,v_original.merchant_provisional_text,
            'INCOME','REFUND',v_amount,v_currency,v_occurred,'CONFIRMED',true,v_original.id,v_tx->>'note') RETURNING * INTO v_purchase;
        IF v_original.id IS NOT NULL THEN
            INSERT INTO public.transaction_links (user_id,source_transaction_id,target_transaction_id,link_type)
                VALUES (v_owner,v_original.id,v_id,'REFUND');
        END IF;
    ELSIF v_historical THEN
        IF (v_occurred AT TIME ZONE 'America/Lima')::date >= (v_card.created_at AT TIME ZONE 'America/Lima')::date
            OR NOT EXISTS (SELECT 1 FROM public.categories c WHERE c.id=v_category AND c.is_active
                AND (c.user_id IS NULL OR c.user_id=v_owner) AND c.category_type<>'INCOME'
                AND (c.parent_id IS NULL OR EXISTS (SELECT 1 FROM public.categories p WHERE p.id=c.parent_id AND p.is_active)))
            OR (v_merchant IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM public.merchant_services m WHERE m.id=v_merchant AND m.is_active))
            OR (v_merchant IS NULL AND (v_label IS NULL OR char_length(v_label)>120))
            OR (v_merchant IS NOT NULL AND v_label IS NOT NULL)
            OR (v_count>1 AND v_bill IS NULL) OR (v_count=1 AND v_bill IS NOT NULL)
            OR v_tea NOT BETWEEN 1 AND 100000 OR (v_count=1 AND v_tea IS NOT NULL)
            OR v_rounding NOT IN ('FIRST_INSTALLMENT_RESIDUAL','LAST_INSTALLMENT_RESIDUAL')
        THEN RAISE EXCEPTION 'INVALID_STATEMENT_HISTORY' USING ERRCODE='22023'; END IF;
        INSERT INTO public.transactions (
            id,user_id,card_id,category_id,merchant_service_id,merchant_provisional_text,transaction_type,
            operation_kind,amount_minor,currency_code,occurred_at,processed_at,installment_count,notes,status,statement_historical
        ) VALUES (v_id,v_owner,v_card.id,v_category,v_merchant,v_label,'EXPENSE','CARD_PURCHASE',v_amount,v_currency,
            v_occurred,v_processed,v_count,v_tx->>'note','CONFIRMED',true) RETURNING * INTO v_purchase;
        INSERT INTO public.credit_installments (
            user_id,transaction_id,installment_number,due_date,principal_minor,interest_minor,status,purchase_type,
            financing,installments_count,tea_bps,rate_source,rounding_policy,billing_closing_date
        )
        SELECT v_owner,v_id,s.installment_number,
            private.credit_cycle_installment_due_date(v_occurred,v_card.closing_day,v_card.due_day,
                s.installment_number,v_card.closing_day_inclusive,v_card.cycle_date_basis,v_processed),
            s.principal_minor,s.interest_minor,'PENDING',CASE WHEN v_count=1 THEN 'DIRECT' ELSE 'INSTALLMENTS' END,
            CASE WHEN v_tea IS NULL THEN 'INTEREST_FREE' ELSE 'WITH_INTEREST' END,v_count,v_tea,
            CASE WHEN v_tea IS NOT NULL THEN 'USER_ENTERED' END,v_rounding,
            private.credit_cycle_closing_date(v_occurred,v_card.closing_day,s.installment_number,
                v_card.closing_day_inclusive,v_card.cycle_date_basis,v_processed)
        FROM private.credit_purchase_schedule(v_amount,v_count,v_tea,v_rounding) s;
    ELSE
        v_delegating := true;
        v_response := internal.register_transaction_pre_statement_v1(p_command || jsonb_build_object('contract_version',1));
        v_delegating := false;
        IF v_response->>'status' NOT IN ('APPLIED','DUPLICATE') THEN RETURN v_response; END IF;
        SELECT * INTO STRICT v_purchase FROM public.transactions WHERE user_id=v_owner AND id=v_id FOR UPDATE;
    END IF;

    IF v_bill IS NOT NULL THEN
        v_changed := private.apply_statement_installment(v_purchase,v_bill);
    END IF;
    IF v_link AND v_changed THEN
        UPDATE public.transactions SET revision=revision+1,updated_at=now() WHERE user_id=v_owner AND id=v_id
            RETURNING * INTO v_purchase;
    END IF;
    v_projection := internal.credit_transaction_sync_projection_v1(v_purchase);
    IF v_historical OR (v_link AND v_changed) THEN
        INSERT INTO internal.sync_changes(user_id,entity_type,entity_id,revision,operation,payload)
            VALUES(v_owner,'TRANSACTION',v_id,v_purchase.revision,'UPSERT',v_projection);
    ELSIF NOT v_link AND v_response->>'status'='APPLIED' THEN
        UPDATE internal.sync_changes SET payload=v_projection WHERE user_id=v_owner AND entity_type='TRANSACTION'
            AND entity_id=v_id AND revision=v_purchase.revision AND operation='UPSERT';
    END IF;
    IF v_historical OR v_link THEN
        v_response := jsonb_build_object('status','APPLIED','transaction_id',v_id,'installments',v_projection->'installments');
        INSERT INTO internal.command_receipts(user_id,idempotency_key,command_type,request_hash,response_payload,contract_version)
            VALUES(v_owner,v_key,'REGISTER_STATEMENT_CREDIT_V3',v_hash,v_response,3);
    ELSE
        v_response := v_response || jsonb_build_object('installments',v_projection->'installments',
            'remaining_debt_minor',private.credit_card_debt_minor(v_owner,v_card.id));
    END IF;
    RETURN v_response;
EXCEPTION WHEN data_exception OR integrity_constraint_violation OR no_data_found THEN
    IF v_delegating THEN RAISE; END IF;
    RETURN jsonb_build_object('status','REJECTED','error',jsonb_build_object(
        'code',CASE WHEN SQLSTATE='22023' THEN SQLERRM ELSE 'INVALID_STATEMENT_COMMAND' END,'retryable',false));
END
$$;
REVOKE ALL ON FUNCTION public.register_transaction_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.register_transaction_v1(jsonb) TO authenticated, service_role;

ALTER TABLE public.accounts DROP CONSTRAINT accounts_initial_balance_minor_units_check,
    ADD CONSTRAINT accounts_initial_balance_minor_units_check
    CHECK (initial_balance_minor_units >= 0 OR account_type='CREDIT_LIABILITY');

CREATE FUNCTION internal.ensure_credit_opening_v1(p_account public.accounts)
RETURNS void LANGUAGE sql SET search_path='' AS $$
    INSERT INTO public.financial_movements (
        id, operation_id, user_id, kind, amount_minor_units, currency,
        account_id, opening_account_id, effective_at, status
    )
    SELECT internal.credit_liability_identity_v1('opening-movement',p_account.user_id,p_account.id),
        coalesce(p_account.creation_operation_id,p_account.id), p_account.user_id, 'OPENING',
        p_account.initial_balance_minor_units, p_account.currency_code, p_account.id, p_account.id, p_account.opened_at, 'POSTED'
    WHERE p_account.account_type='CREDIT_LIABILITY'
    ON CONFLICT (user_id, opening_account_id) WHERE opening_account_id IS NOT NULL DO NOTHING
$$;
REVOKE ALL ON FUNCTION internal.ensure_credit_opening_v1(public.accounts) FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.register_card_with_opening_v1(p_command jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE
    v_user uuid := auth.uid();
    v_card public.cards;
    v_account public.accounts;
    v_opened_at timestamptz := (p_command->>'opened_at')::timestamptz;
    v_opening bigint := (p_command->>'opening_debt_minor')::bigint;
    v_response jsonb;
BEGIN
    IF v_user IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED: Authentication required'; END IF;
    IF p_command->>'type' IS DISTINCT FROM 'CREDIT'
       OR v_opened_at IS NULL OR v_opened_at>now()+interval '5 minutes'
       OR v_opening IS NULL OR v_opening NOT BETWEEN 0 AND 99999999999999
    THEN RAISE EXCEPTION 'INVALID_REQUEST: Invalid card opening' USING ERRCODE='22023'; END IF;
    v_response := public.register_card_v1(p_command);
    IF NOT EXISTS (SELECT 1 FROM internal.command_receipts
        WHERE user_id=v_user AND idempotency_key=((p_command->>'operation_id')::uuid)::text
          AND command_type='REGISTER_CARD'
          AND request_hash=encode(extensions.digest(convert_to((p_command-'payload_hash')::text,'UTF8'),'sha256'),'hex'))
    THEN RAISE EXCEPTION 'OPERATION_COLLISION: Operation ID reused with differing payload'; END IF;
    SELECT * INTO STRICT v_card FROM public.cards
    WHERE id=(v_response->>'card_id')::uuid AND user_id=v_user AND is_credit FOR UPDATE;
    IF EXISTS (SELECT 1 FROM public.financial_movements
        WHERE user_id=v_user AND opening_account_id=v_card.account_id)
    THEN RETURN v_response; END IF;

    UPDATE public.accounts SET initial_balance_minor_units=v_opening, opened_at=v_opened_at, revision=revision+1
    WHERE user_id=v_user AND id=v_card.account_id AND account_type='CREDIT_LIABILITY'
    RETURNING * INTO STRICT v_account;
    PERFORM internal.ensure_credit_opening_v1(v_account);
    UPDATE public.cards SET created_at=v_opened_at WHERE user_id=v_user AND id=v_card.id RETURNING * INTO v_card;
    UPDATE internal.sync_changes SET payload=internal.card_sync_projection_v1(v_card)
    WHERE user_id=v_user AND entity_type='CARD' AND entity_id=v_card.id AND revision=v_card.revision;
    PERFORM internal.publish_account_state_v1(v_account);
    RETURN v_response;
END
$$;
REVOKE ALL ON FUNCTION public.register_card_with_opening_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.register_card_with_opening_v1(jsonb) TO authenticated, service_role;

CREATE FUNCTION public.record_credit_opening_adjustment_v1(p_command jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
    PERFORM 1 FROM public.cards c
    WHERE c.user_id=auth.uid() AND c.account_id=(p_command->>'account_id')::uuid
      AND c.is_credit AND NOT c.is_archived AND c.deleted_at IS NULL FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'CREDIT_CARD_UNAVAILABLE' USING ERRCODE='22023'; END IF;
    RETURN public.record_opening_adjustment_v1(p_command);
END
$$;
REVOKE ALL ON FUNCTION public.record_credit_opening_adjustment_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.record_credit_opening_adjustment_v1(jsonb) TO authenticated, service_role;

DO $migration$
DECLARE
    signature regprocedure;
    old_text text;
    new_text text;
    definition text;
BEGIN
    FOR signature,old_text,new_text IN SELECT * FROM (VALUES
        ('internal.credit_liability_identity_v1(text,uuid,uuid)'::regprocedure,
            $old$('account', 'create-operation')$old$, $new$('account', 'create-operation', 'opening-movement')$new$),
        ('internal.post_opening_movement_ledger_v1()'::regprocedure,
            'NEW.account_id,NEW.amount_minor_units,NEW.currency',
            'NEW.account_id,CASE WHEN EXISTS (SELECT 1 FROM public.accounts
                WHERE user_id=NEW.user_id AND id=NEW.account_id AND account_type=''CREDIT_LIABILITY'')
                THEN -NEW.amount_minor_units ELSE NEW.amount_minor_units END,NEW.currency'),
        ('public.record_opening_adjustment_v1(jsonb)'::regprocedure,
            'IF v_new_amount < 0 THEN',
            'IF v_new_amount NOT BETWEEN -99999999999999 AND 99999999999999
                OR (v_new_amount < 0 AND v_account.account_type<>''CREDIT_LIABILITY'') THEN'),
        ('public.record_opening_adjustment_v1(jsonb)'::regprocedure,
            'SELECT * INTO v_opening_movement',
            'IF v_account.account_type=''CREDIT_LIABILITY'' THEN
                IF v_account.is_archived THEN RAISE EXCEPTION ''INVALID_REQUEST: Invalid card opening adjustment''; END IF;
                v_new_effective_at := v_account.opened_at;
                PERFORM internal.ensure_credit_opening_v1(v_account);
            END IF;
            SELECT * INTO v_opening_movement'),
        ('public.allocate_credit_payment_v1_pre_liability(jsonb)'::regprocedure,
            'SELECT c.id,c.user_id,c.is_credit,c.is_archived,c.account_id,c.revision INTO v_card',
            'SELECT c.id,c.user_id,c.is_credit,c.is_archived,c.account_id,c.revision,c.currency_code INTO v_card'),
        ('public.allocate_credit_payment_v1_pre_liability(jsonb)'::regprocedure,
            'SELECT coalesce(sum(b.outstanding_minor),0)::bigint INTO v_debt
    FROM private.credit_installment_balances(v_user_id,v_card_id,v_currency) b;',
            'v_debt := CASE WHEN v_card.currency_code=v_currency THEN private.credit_card_debt_minor(v_user_id,v_card_id) ELSE 0 END;'),
        ('public.allocate_credit_payment_v1_pre_liability(jsonb)'::regprocedure,
            $old$IF v_left<>0 OR v_total_allocated<>v_amount THEN
        RAISE EXCEPTION 'Credit payment allocation invariant failed for transaction %',v_tx_id USING ERRCODE='23514';
    END IF;$old$, ''),
        ('public.allocate_credit_payment_v1_pre_liability(jsonb)'::regprocedure,
            'v_remaining_debt := v_debt-v_total_allocated;',
            'v_remaining_debt := v_debt-v_amount;'),
        ('public.delete_financial_instrument_v1(jsonb)'::regprocedure,
            'EXISTS (
            SELECT 1 FROM private.credit_installment_balances(v_user_id,v_id,NULL) b WHERE b.outstanding_minor>0
        )', 'private.credit_card_debt_minor(v_user_id,v_id)>0'),
        ('public.set_instrument_archived_v1(jsonb)'::regprocedure,
            'EXISTS (SELECT 1 FROM private.credit_installment_balances(v_user_id, v_instrument_id, NULL) b WHERE b.outstanding_minor > 0)',
            'private.credit_card_debt_minor(v_user_id,v_instrument_id)>0')
    ) AS edits(signature,old_text,new_text) LOOP
        definition := replace(pg_catalog.pg_get_functiondef(signature),chr(13),'');
        old_text := replace(old_text,chr(13),'');
        new_text := replace(new_text,chr(13),'');
        IF length(definition)-length(replace(definition,old_text,''))<>length(old_text) THEN
            RAISE EXCEPTION 'Unexpected opening debt migration source in % for %',signature,left(old_text,65);
        END IF;
        EXECUTE replace(definition,old_text,new_text);
    END LOOP;
END
$migration$;

COMMIT;

