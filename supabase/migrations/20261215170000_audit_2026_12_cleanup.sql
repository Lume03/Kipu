BEGIN;

-- D-B3 + D-07: Replace global advisory lock with per-user lock + conditional daily row update,
-- and allow 'retry' across Lima month rollover when v_used = 0.
CREATE OR REPLACE FUNCTION public.movement_ai_quota(p_user_id uuid, p_action text, p_units integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_day date := (pg_catalog.statement_timestamp() AT TIME ZONE 'America/Lima')::date;
    v_month date := pg_catalog.date_trunc('month', v_day::timestamp)::date;
    v_used integer;
    v_daily integer;
    v_limit integer;
    v_limits internal.movement_ai_limits%ROWTYPE;
    v_code text;
BEGIN
    IF p_action IS NULL OR p_action NOT IN ('status', 'consume', 'retry')
        OR p_units IS NULL OR p_units NOT BETWEEN 1 AND 5
        OR (p_action <> 'consume' AND p_units <> 1) OR NOT EXISTS (
        SELECT 1 FROM auth.users WHERE id = p_user_id
    ) THEN
        RAISE EXCEPTION 'Invalid quota request' USING ERRCODE = '22023';
    END IF;

    -- Serialize per-user monthly reads/writes without blocking other users.
    IF p_action <> 'status' THEN
        PERFORM pg_catalog.pg_advisory_xact_lock(
            pg_catalog.hashtextextended('kipu:movement-ai-quota:' || p_user_id::text, 0)
        );
    END IF;

    SELECT * INTO STRICT v_limits FROM internal.movement_ai_limits WHERE singleton;
    v_limit := CASE WHEN private.is_user_pro(p_user_id) THEN v_limits.pro_monthly ELSE v_limits.free_monthly END;
    SELECT used INTO v_used FROM internal.movement_ai_monthly_usage
    WHERE user_id = p_user_id AND month_start = v_month;
    SELECT used INTO v_daily FROM internal.movement_ai_daily_usage WHERE day = v_day;
    v_used := coalesce(v_used, 0);
    v_daily := coalesce(v_daily, 0);

    v_code := CASE
        WHEN p_action = 'consume' AND v_used + p_units > v_limit THEN 'QUOTA_EXHAUSTED'
        WHEN p_action = 'status' AND v_used >= v_limit THEN 'QUOTA_EXHAUSTED'
        WHEN p_action = 'status' AND v_daily + p_units > v_limits.global_daily THEN 'DAILY_LIMIT'
    END;

    IF v_code IS NULL AND p_action <> 'status' THEN
        IF p_units <= v_limits.global_daily THEN
            INSERT INTO internal.movement_ai_daily_usage(day, used) VALUES (v_day, p_units)
            ON CONFLICT (day) DO UPDATE
            SET used = internal.movement_ai_daily_usage.used + p_units
            WHERE internal.movement_ai_daily_usage.used + p_units <= v_limits.global_daily
            RETURNING used INTO v_daily;
        END IF;

        IF p_units > v_limits.global_daily OR NOT FOUND THEN
            v_code := 'DAILY_LIMIT';
        ELSIF p_action = 'consume' THEN
            v_used := v_used + p_units;
            INSERT INTO internal.movement_ai_monthly_usage(user_id, month_start, used)
            VALUES (p_user_id, v_month, v_used)
            ON CONFLICT (user_id, month_start) DO UPDATE SET used = excluded.used;
        END IF;
    END IF;

    RETURN pg_catalog.jsonb_build_object(
        'code', v_code, 'used', v_used, 'limit', v_limit,
        'reset_on', (v_month + interval '1 month')::date
    );
END;
$$;

REVOKE ALL ON FUNCTION public.movement_ai_quota(uuid, text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.movement_ai_quota(uuid, text, integer) TO service_role;

-- D-07: Release a consumed turn token when quota reservation fails on a continuation round.
CREATE OR REPLACE FUNCTION public.release_agent_turn(p_hash text, p_user uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    DELETE FROM internal.agent_consumed_turns
    WHERE token_hash = p_hash AND user_id = p_user;
END;
$$;

REVOKE ALL ON FUNCTION public.release_agent_turn(text, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.release_agent_turn(text, uuid) TO service_role;

-- D-10: Allow clearing the inflight search lock when the external provider fails.
DROP FUNCTION IF EXISTS public.merchant_search_cache_v1(uuid, text, jsonb);

CREATE OR REPLACE FUNCTION public.merchant_search_cache_v1(
    p_user uuid,
    p_query text,
    p_candidates jsonb DEFAULT NULL,
    p_clear_inflight boolean DEFAULT false
)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v jsonb; claimed text;
BEGIN
    IF p_clear_inflight THEN
        DELETE FROM internal.merchant_search_inflight WHERE query = p_query;
        RETURN NULL;
    END IF;
    IF p_candidates IS NULL THEN
        PERFORM internal.merchant_discovery_quota(p_user, 'SEARCH');
    ELSE
        IF jsonb_typeof(p_candidates) <> 'array' OR jsonb_array_length(p_candidates) > 5 THEN
            RAISE EXCEPTION 'INVALID_CANDIDATES';
        END IF;
        INSERT INTO internal.merchant_search_cache(query, candidates) VALUES (p_query, p_candidates)
        ON CONFLICT (query) DO UPDATE SET candidates = excluded.candidates, expires_at = now() + interval '30 days';
        DELETE FROM internal.merchant_search_inflight WHERE query = p_query;
    END IF;
    SELECT candidates INTO v FROM internal.merchant_search_cache WHERE query = p_query AND expires_at > now();
    IF v IS NULL AND p_candidates IS NULL THEN
        INSERT INTO internal.merchant_search_inflight(query, expires_at) VALUES (p_query, now() + interval '30 seconds')
        ON CONFLICT (query) DO UPDATE SET expires_at = excluded.expires_at
        WHERE internal.merchant_search_inflight.expires_at <= now() RETURNING query INTO claimed;
        IF claimed IS NULL THEN RAISE EXCEPTION 'SEARCH_BUSY'; END IF;
    END IF;
    IF v IS NOT NULL THEN
        INSERT INTO internal.merchant_search_access(user_id, query) VALUES (p_user, p_query)
        ON CONFLICT (user_id, query) DO UPDATE SET expires_at = now() + interval '1 hour';
    END IF;
    RETURN v;
END;
$$;

REVOKE ALL ON FUNCTION public.merchant_search_cache_v1(uuid, text, jsonb, boolean) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.merchant_search_cache_v1(uuid, text, jsonb, boolean) TO service_role;

-- D-12: Read known receipt after locking the user's plan_selection_heads row FOR UPDATE.
GRANT plan_selection_executor TO postgres;
GRANT CREATE ON SCHEMA public TO plan_selection_executor;
SET LOCAL ROLE plan_selection_executor;
CREATE OR REPLACE FUNCTION public.apply_plan_selection(
    p_contract_version integer,
    p_operation_id uuid,
    p_selection_revision bigint,
    p_selection text,
    p_selected_at timestamptz
)
RETURNS TABLE(
    contract_version smallint,
    operation_id uuid,
    result text,
    accepted_revision text,
    current_preference jsonb,
    free_limits jsonb,
    server_time text
)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    uid uuid := private.request_user_id();
    head bigint;
    known private.plan_selection_receipts;
    hash bytea;
    outcome text;
    pref public.plan_preferences;
    stamp timestamptz := clock_timestamp();
BEGIN
    IF uid IS NULL THEN RAISE insufficient_privilege; END IF;
    IF p_contract_version <> 1 OR p_selection_revision < 1 OR p_selection NOT IN ('FREE', 'TRIAL_INTENT', 'PREMIUM_INTENT') THEN
        RAISE data_exception;
    END IF;
    hash := private.plan_selection_payload_hash(p_contract_version, p_operation_id, p_selection_revision, p_selection, p_selected_at);
    INSERT INTO private.plan_selection_heads(user_id) VALUES (uid) ON CONFLICT DO NOTHING;
    SELECT h.accepted_revision INTO head FROM private.plan_selection_heads h WHERE h.user_id = uid FOR UPDATE;
    SELECT * INTO known FROM private.plan_selection_receipts r WHERE r.user_id = uid AND r.operation_id = p_operation_id;
    IF FOUND AND known.operation_id IS NOT NULL THEN
        outcome := CASE
            WHEN known.payload_hash = hash AND known.first_result = 'APPLIED' THEN 'DUPLICATE'
            WHEN known.payload_hash = hash THEN known.first_result
            ELSE 'CONFLICT'
        END;
    ELSE
        outcome := CASE
            WHEN p_selection_revision > head THEN 'APPLIED'
            WHEN p_selection_revision < head THEN 'STALE'
            ELSE 'CONFLICT'
        END;
        IF outcome = 'APPLIED' THEN
            INSERT INTO public.plan_preferences(user_id, selection, selected_at, updated_at)
            VALUES (uid, p_selection, p_selected_at, stamp)
            ON CONFLICT (user_id) DO UPDATE SET
                selection = excluded.selection,
                selected_at = excluded.selected_at,
                updated_at = excluded.updated_at;
            UPDATE private.plan_selection_heads
            SET accepted_revision = p_selection_revision, updated_at = stamp
            WHERE user_id = uid;
            head := p_selection_revision;
        END IF;
        INSERT INTO private.plan_selection_receipts
        VALUES (uid, p_operation_id, p_contract_version, p_selection_revision, hash, outcome, head, stamp);
    END IF;
    SELECT * INTO pref FROM public.plan_preferences p WHERE p.user_id = uid;
    RETURN QUERY SELECT
        1::smallint,
        p_operation_id,
        outcome,
        head::text,
        jsonb_build_object('selection', pref.selection, 'selected_at', pref.selected_at, 'updated_at', pref.updated_at),
        jsonb_build_object('policy_version', 1, 'instruments', 4, 'custom_categories', 5, 'debts', 2, 'goals', 2, 'budgets', 2),
        to_char(stamp AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"');
END;
$$;

RESET ROLE;
REVOKE CREATE ON SCHEMA public FROM plan_selection_executor;
REVOKE ALL ON FUNCTION public.apply_plan_selection(integer, uuid, bigint, text, timestamptz) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.apply_plan_selection(integer, uuid, bigint, text, timestamptz) TO authenticated;
REVOKE plan_selection_executor FROM postgres;

COMMIT;
