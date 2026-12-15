BEGIN;

-- D-02: Validate category, merchant, and movement ownership/active state while keeping
-- the existing RPC signature, SECURITY DEFINER contract, and authenticated grant.
CREATE OR REPLACE FUNCTION public.update_movement_classification_v1(p_payload jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid := auth.uid();
    v_movement_id uuid := (p_payload->>'movement_id')::uuid;
    v_category_id uuid := NULL;
    v_merchant_id uuid := NULL;
    v_provisional_text text := NULL;
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Not authenticated' USING ERRCODE = '28000';
    END IF;

    IF p_payload ? 'category_id' AND p_payload->>'category_id' IS NOT NULL THEN
        v_category_id := (p_payload->>'category_id')::uuid;
    END IF;

    IF p_payload ? 'merchant_id' AND p_payload->>'merchant_id' IS NOT NULL THEN
        v_merchant_id := (p_payload->>'merchant_id')::uuid;
    END IF;

    IF p_payload ? 'merchant_provisional_text' AND p_payload->>'merchant_provisional_text' IS NOT NULL THEN
        v_provisional_text := pg_catalog.btrim(p_payload->>'merchant_provisional_text');
    END IF;

    IF v_merchant_id IS NOT NULL AND v_provisional_text IS NOT NULL THEN
        RAISE EXCEPTION 'Merchant ID and provisional text cannot coexist' USING ERRCODE = 'P0001';
    END IF;

    IF v_category_id IS NOT NULL AND NOT EXISTS (
        SELECT 1
        FROM public.categories AS c
        WHERE c.id = v_category_id
          AND (c.user_id = v_user_id OR (c.user_id IS NULL AND c.origin = 'SYSTEM'))
          AND c.is_active = true
          AND c.deleted_at IS NULL
    ) THEN
        RAISE EXCEPTION 'CATEGORY_NOT_ACTIVE_OR_OWNED' USING ERRCODE = 'P0001';
    END IF;

    IF v_merchant_id IS NOT NULL AND NOT EXISTS (
        SELECT 1
        FROM public.merchant_services AS m
        WHERE m.id = v_merchant_id
          AND (m.user_id IS NULL OR m.user_id = v_user_id)
          AND m.is_active = true
          AND m.deleted_at IS NULL
    ) THEN
        RAISE EXCEPTION 'MERCHANT_NOT_ACTIVE' USING ERRCODE = 'P0001';
    END IF;

    UPDATE public.financial_movements
    SET category_id = v_category_id,
        merchant_id = v_merchant_id,
        merchant_provisional_text = v_provisional_text
    WHERE id = v_movement_id AND user_id = v_user_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'MOVEMENT_NOT_FOUND' USING ERRCODE = 'P0001';
    END IF;

    RETURN pg_catalog.jsonb_build_object('success', true);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.update_movement_classification_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_movement_classification_v1(jsonb) TO authenticated;

-- D-03: Hash-only acknowledgement-pending sweep for reconcile-billing.
-- Raw purchase tokens are never stored per spec (specs/012-ep-pla-planes-monetizacion/plan.md),
-- so this sweep reclaims stale ACKNOWLEDGING leases back to PENDING and reports pending counts
-- without calling Google Play or mutating entitlements.
CREATE OR REPLACE FUNCTION public.sweep_pending_billing_acknowledgements(p_limit integer)
RETURNS TABLE(reclaimed_ack_count integer, ack_pending_count integer)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_now timestamptz := pg_catalog.clock_timestamp();
    v_reclaimed integer := 0;
    v_pending integer := 0;
BEGIN
    IF p_limit IS NULL OR p_limit < 1 OR p_limit > 500 THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'invalid acknowledgement sweep batch size';
    END IF;

    WITH candidates AS (
        SELECT bp.id
        FROM public.billing_purchases AS bp
        WHERE bp.purchase_state = 'PURCHASED'
          AND bp.acknowledgement_state = 'ACKNOWLEDGING'
          AND bp.acknowledgement_attempted_at < v_now - interval '5 minutes'
        ORDER BY bp.acknowledgement_attempted_at, bp.id
        FOR UPDATE SKIP LOCKED
        LIMIT p_limit
    )
    UPDATE public.billing_purchases AS bp
    SET acknowledgement_state = 'PENDING',
        acknowledgement_attempted_at = NULL,
        updated_at = v_now
    FROM candidates AS c
    WHERE bp.id = c.id;
    GET DIAGNOSTICS v_reclaimed = ROW_COUNT;

    SELECT pg_catalog.count(*)::integer
    INTO v_pending
    FROM public.billing_purchases AS bp
    WHERE bp.purchase_state = 'PURCHASED'
      AND bp.acknowledgement_state IN ('PENDING', 'ACKNOWLEDGING');

    RETURN QUERY SELECT v_reclaimed, v_pending;
END;
$$;

REVOKE ALL ON FUNCTION public.sweep_pending_billing_acknowledgements(integer)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sweep_pending_billing_acknowledgements(integer)
    TO service_role;
GRANT billing_verification_executor TO postgres WITH SET TRUE;
GRANT CREATE ON SCHEMA public TO billing_verification_executor;
ALTER FUNCTION public.sweep_pending_billing_acknowledgements(integer)
    OWNER TO billing_verification_executor;
REVOKE CREATE ON SCHEMA public FROM billing_verification_executor;
REVOKE billing_verification_executor FROM postgres;

-- M4: Never overwrite an active ACKNOWLEDGING lease or regress ACKNOWLEDGED in
-- persist_verified_billing_purchase, and validate the RTDN event lease atomically
-- when persisting a retryable unacknowledged purchase.
GRANT billing_verification_executor TO postgres WITH SET TRUE;
GRANT CREATE ON SCHEMA public TO billing_verification_executor;
SET LOCAL ROLE billing_verification_executor;

CREATE OR REPLACE FUNCTION public.persist_verified_billing_purchase(
    p_user_id uuid,
    p_store_product_id text,
    p_purchase_token_hash text,
    p_order_id text,
    p_purchase_state text,
    p_entitlement_state text,
    p_acknowledgement_state text,
    p_starts_at timestamptz,
    p_expires_at timestamptz,
    p_event_payload jsonb
)
RETURNS TABLE(result text, purchase_id uuid, effective_premium boolean, effective_expires_at timestamptz)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_product public.billing_products%rowtype;
    v_entitlement_state text := p_entitlement_state;
    v_purchase_id uuid;
    v_effective boolean;
    v_effective_expires_at timestamptz;
    v_now timestamptz := pg_catalog.clock_timestamp();
BEGIN
    IF p_user_id IS NULL OR p_purchase_token_hash !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'invalid verified purchase input';
    END IF;
    IF p_purchase_state NOT IN ('PURCHASED','PENDING','CANCELLED') OR
       p_acknowledgement_state NOT IN ('PENDING','ACKNOWLEDGING','ACKNOWLEDGED') THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'invalid provider purchase state';
    END IF;
    IF p_event_payload IS NULL OR pg_catalog.jsonb_typeof(p_event_payload) <> 'object' OR
       p_event_payload ?| ARRAY['purchaseToken','token','accessToken','refreshToken','serviceAccount'] THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'billing event payload must be sanitized';
    END IF;

    SELECT * INTO v_product
    FROM public.billing_products AS p
    WHERE p.store_product_id = p_store_product_id AND p.is_active = true;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'unknown or inactive billing product';
    END IF;

    IF p_purchase_state = 'PENDING' THEN
        v_entitlement_state := NULL;
        p_acknowledgement_state := 'PENDING';
        p_expires_at := NULL;
    ELSIF p_purchase_state = 'PURCHASED' THEN
        IF v_entitlement_state IS NULL OR v_entitlement_state NOT IN
          ('ACTIVE','IN_GRACE_PERIOD','ACCOUNT_HOLD','CANCELED_ACTIVE','EXPIRED','REVOKED','PAUSED') THEN
            RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'verified purchase requires a normalized lifecycle state';
        END IF;
        IF v_product.plan_type = 'PRO_LIFETIME' AND p_expires_at IS NOT NULL THEN
            RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Lifetime cannot have a commercial expiry';
        END IF;
        IF v_product.plan_type <> 'PRO_LIFETIME' AND v_entitlement_state = 'ACTIVE' AND p_expires_at IS NULL THEN
            RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'subscription expiry is required';
        END IF;
    ELSE
        v_entitlement_state := coalesce(v_entitlement_state, 'REVOKED');
    END IF;

    INSERT INTO public.billing_purchases AS existing
        (user_id, order_id, purchase_token_hash, product_id, purchase_state,
         entitlement_state, acknowledgement_state, starts_at, expires_at, verified_at, updated_at)
    VALUES
        (p_user_id, p_order_id, p_purchase_token_hash, v_product.id, p_purchase_state,
         v_entitlement_state, p_acknowledgement_state, coalesce(p_starts_at, v_now), p_expires_at, v_now, v_now)
    ON CONFLICT (purchase_token_hash) DO UPDATE SET
        order_id = EXCLUDED.order_id,
        product_id = EXCLUDED.product_id,
        purchase_state = EXCLUDED.purchase_state,
        entitlement_state = EXCLUDED.entitlement_state,
        acknowledgement_state = CASE
            WHEN existing.acknowledgement_state = 'ACKNOWLEDGED' THEN 'ACKNOWLEDGED'
            WHEN existing.acknowledgement_state = 'ACKNOWLEDGING'
              AND EXCLUDED.acknowledgement_state = 'PENDING' THEN 'ACKNOWLEDGING'
            ELSE EXCLUDED.acknowledgement_state
        END,
        acknowledgement_attempted_at = CASE
            WHEN existing.acknowledgement_state IN ('ACKNOWLEDGING','ACKNOWLEDGED') THEN existing.acknowledgement_attempted_at
            ELSE NULL
        END,
        starts_at = EXCLUDED.starts_at,
        expires_at = EXCLUDED.expires_at,
        verified_at = EXCLUDED.verified_at,
        updated_at = EXCLUDED.updated_at
    WHERE existing.user_id = EXCLUDED.user_id
    RETURNING existing.id INTO v_purchase_id;

    IF v_purchase_id IS NULL THEN
        RETURN QUERY SELECT 'TOKEN_ACCOUNT_CONFLICT'::text, NULL::uuid, false, NULL::timestamptz;
        RETURN;
    END IF;

    INSERT INTO internal.billing_events
        (user_id, purchase_token_hash, event_type, raw_payload, received_at)
    VALUES
        (p_user_id, p_purchase_token_hash, 'VERIFICATION', p_event_payload, v_now);

    SELECT EXISTS (
        SELECT 1
        FROM public.billing_purchases AS p
        JOIN public.billing_products AS product ON product.id = p.product_id
        WHERE p.user_id = p_user_id
          AND (
              (p.purchase_state = 'PURCHASED' AND product.plan_type = 'PRO_LIFETIME'
                AND p.entitlement_state = 'ACTIVE' AND p.expires_at IS NULL)
              OR (p.purchase_state = 'PURCHASED' AND p.entitlement_state IN ('ACTIVE','IN_GRACE_PERIOD') AND p.expires_at > v_now)
              OR (p.purchase_state = 'CANCELLED' AND p.entitlement_state = 'CANCELED_ACTIVE' AND p.expires_at > v_now)
          )
    ) INTO v_effective;

    IF EXISTS (
        SELECT 1
        FROM public.billing_purchases AS p
        JOIN public.billing_products AS product ON product.id = p.product_id
        WHERE p.user_id = p_user_id AND p.purchase_state = 'PURCHASED'
          AND product.plan_type = 'PRO_LIFETIME' AND p.entitlement_state = 'ACTIVE' AND p.expires_at IS NULL
    ) THEN
        v_effective_expires_at := NULL;
    ELSE
        SELECT max(p.expires_at) INTO v_effective_expires_at
        FROM public.billing_purchases AS p
        WHERE p.user_id = p_user_id AND p.expires_at > v_now
          AND ((p.purchase_state = 'PURCHASED' AND p.entitlement_state IN ('ACTIVE','IN_GRACE_PERIOD'))
            OR (p.purchase_state = 'CANCELLED' AND p.entitlement_state = 'CANCELED_ACTIVE'));
    END IF;

    RETURN QUERY SELECT
        CASE WHEN p_purchase_state = 'PENDING' THEN 'PENDING' ELSE 'VERIFIED' END,
        v_purchase_id,
        v_effective,
        v_effective_expires_at;
END;
$$;

CREATE OR REPLACE FUNCTION public.persist_retryable_rtdn_billing_purchase(
    p_user_id uuid,
    p_store_product_id text,
    p_purchase_token_hash text,
    p_order_id text,
    p_purchase_state text,
    p_entitlement_state text,
    p_acknowledgement_state text,
    p_starts_at timestamptz,
    p_expires_at timestamptz,
    p_event_payload jsonb,
    p_receipt_id uuid,
    p_job_id uuid,
    p_lease_owner uuid,
    p_safe_result_code text
)
RETURNS TABLE(result text, purchase_id uuid, effective_premium boolean, effective_expires_at timestamptz)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_result text;
    v_purchase_id uuid;
    v_effective_premium boolean;
    v_effective_expires_at timestamptz;
    v_now timestamptz := pg_catalog.clock_timestamp();
    v_updated integer;
BEGIN
    IF p_user_id IS NULL OR p_receipt_id IS NULL OR p_job_id IS NULL OR p_lease_owner IS NULL
      OR p_purchase_token_hash IS NULL OR p_purchase_token_hash !~ '^[0-9a-f]{64}$'
      OR p_safe_result_code IS NULL OR p_safe_result_code !~ '^[A-Z0-9_]{1,64}$' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'invalid RTDN retryable verification context';
    END IF;

    IF p_purchase_state <> 'PURCHASED' OR p_acknowledgement_state <> 'PENDING' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'retryable RTDN persistence requires an unacknowledged purchase';
    END IF;

    PERFORM 1
    FROM internal.billing_reconciliation_jobs AS j
    JOIN internal.billing_event_receipts AS r ON r.id = p_receipt_id
    WHERE j.id = p_job_id
      AND j.purchase_token_hash = p_purchase_token_hash
      AND j.user_id = p_user_id
      AND j.latest_event_receipt_id = p_receipt_id
      AND j.lease_owner = p_lease_owner
      AND j.lease_expires_at > v_now
      AND r.purchase_token_hash = p_purchase_token_hash
      AND r.user_id = p_user_id
      AND r.receipt_status = 'PROCESSING'
    FOR UPDATE OF j, r;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = '40001', MESSAGE = 'RTDN processing lease is invalid';
    END IF;

    SELECT p.result, p.purchase_id, p.effective_premium, p.effective_expires_at
      INTO v_result, v_purchase_id, v_effective_premium, v_effective_expires_at
    FROM public.persist_verified_billing_purchase(
        p_user_id,
        p_store_product_id,
        p_purchase_token_hash,
        p_order_id,
        p_purchase_state,
        p_entitlement_state,
        p_acknowledgement_state,
        p_starts_at,
        p_expires_at,
        p_event_payload
    ) AS p;

    IF v_result = 'TOKEN_ACCOUNT_CONFLICT' THEN
        UPDATE internal.billing_reconciliation_jobs AS j
        SET job_status = 'REJECTED',
            lease_owner = NULL,
            lease_expires_at = NULL,
            next_attempt_at = NULL,
            last_safe_error_code = v_result,
            updated_at = v_now
        WHERE j.id = p_job_id;
        GET DIAGNOSTICS v_updated = ROW_COUNT;
        IF v_updated <> 1 THEN
            RAISE EXCEPTION USING ERRCODE = '40001', MESSAGE = 'RTDN job finalization failed';
        END IF;

        UPDATE internal.billing_event_receipts AS r
        SET receipt_status = 'REJECTED',
            safe_result_code = v_result,
            completed_at = v_now,
            updated_at = v_now
        WHERE r.id = p_receipt_id;
        GET DIAGNOSTICS v_updated = ROW_COUNT;
        IF v_updated <> 1 THEN
            RAISE EXCEPTION USING ERRCODE = '40001', MESSAGE = 'RTDN receipt finalization failed';
        END IF;
    ELSE
        UPDATE internal.billing_reconciliation_jobs AS j
        SET job_status = 'RETRYABLE',
            lease_owner = NULL,
            lease_expires_at = NULL,
            next_attempt_at = v_now + interval '1 minute',
            last_safe_error_code = p_safe_result_code,
            updated_at = v_now
        WHERE j.id = p_job_id;
        GET DIAGNOSTICS v_updated = ROW_COUNT;
        IF v_updated <> 1 THEN
            RAISE EXCEPTION USING ERRCODE = '40001', MESSAGE = 'RTDN job retry update failed';
        END IF;

        UPDATE internal.billing_event_receipts AS r
        SET receipt_status = 'RETRYABLE',
            safe_result_code = p_safe_result_code,
            completed_at = NULL,
            updated_at = v_now
        WHERE r.id = p_receipt_id;
        GET DIAGNOSTICS v_updated = ROW_COUNT;
        IF v_updated <> 1 THEN
            RAISE EXCEPTION USING ERRCODE = '40001', MESSAGE = 'RTDN receipt retry update failed';
        END IF;
    END IF;

    RETURN QUERY SELECT v_result, v_purchase_id, v_effective_premium, v_effective_expires_at;
END;
$$;

REVOKE ALL ON FUNCTION public.persist_verified_billing_purchase(
    uuid,text,text,text,text,text,text,timestamptz,timestamptz,jsonb
) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.persist_verified_billing_purchase(
    uuid,text,text,text,text,text,text,timestamptz,timestamptz,jsonb
) TO service_role;
REVOKE ALL ON FUNCTION public.persist_retryable_rtdn_billing_purchase(
    uuid,text,text,text,text,text,text,timestamptz,timestamptz,jsonb,uuid,uuid,uuid,text
) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.persist_retryable_rtdn_billing_purchase(
    uuid,text,text,text,text,text,text,timestamptz,timestamptz,jsonb,uuid,uuid,uuid,text
) TO service_role;

RESET ROLE;
REVOKE CREATE ON SCHEMA public FROM billing_verification_executor;
REVOKE billing_verification_executor FROM postgres;

-- D-09: Attach account_deletion_write_guard to every uuid user_id table missing it
-- (covers internal.movement_ai_monthly_usage, internal.recurring_payment_resolutions,
-- and internal.agent_consumed_turns created after 2026-11-03).
DO $$
DECLARE
    t record;
BEGIN
    FOR t IN
        SELECT n.nspname, c.relname
        FROM pg_catalog.pg_class AS c
        JOIN pg_catalog.pg_namespace AS n ON n.oid = c.relnamespace
        JOIN pg_catalog.pg_attribute AS a ON a.attrelid = c.oid
            AND a.attname = 'user_id'
            AND NOT a.attisdropped
        WHERE n.nspname IN ('public', 'private', 'internal')
          AND c.relkind = 'r'
          AND a.atttypid = 'uuid'::regtype
          AND c.relname <> 'account_deletion_requests'
          AND NOT EXISTS (
              SELECT 1
              FROM pg_catalog.pg_trigger AS tg
              WHERE tg.tgrelid = c.oid
                AND tg.tgname = 'account_deletion_write_guard'
                AND NOT tg.tgisinternal
          )
    LOOP
        EXECUTE pg_catalog.format(
            'CREATE TRIGGER account_deletion_write_guard BEFORE INSERT OR UPDATE ON %I.%I FOR EACH ROW EXECUTE FUNCTION private.guard_account_deletion_write()',
            t.nspname,
            t.relname
        );
    END LOOP;
END $$;

COMMIT;
