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
