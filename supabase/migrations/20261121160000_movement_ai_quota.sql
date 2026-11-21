BEGIN;

CREATE TABLE internal.movement_ai_limits (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    free_monthly integer NOT NULL DEFAULT 20 CHECK (free_monthly >= 0),
    pro_monthly integer NOT NULL DEFAULT 100 CHECK (pro_monthly >= free_monthly),
    global_daily integer NOT NULL DEFAULT 500 CHECK (global_daily >= 0)
);
INSERT INTO internal.movement_ai_limits DEFAULT VALUES;

CREATE TABLE internal.movement_ai_monthly_usage (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    month_start date NOT NULL,
    used integer NOT NULL CHECK (used > 0),
    PRIMARY KEY (user_id, month_start)
);

CREATE TABLE internal.movement_ai_daily_usage (
    day date PRIMARY KEY,
    used integer NOT NULL CHECK (used > 0)
);

ALTER TABLE internal.movement_ai_limits ENABLE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_ai_monthly_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_ai_daily_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_ai_limits FORCE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_ai_monthly_usage FORCE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_ai_daily_usage FORCE ROW LEVEL SECURITY;
REVOKE ALL ON internal.movement_ai_limits, internal.movement_ai_monthly_usage,
    internal.movement_ai_daily_usage FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.movement_ai_quota(p_user_id uuid, p_action text)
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
    IF p_action IS NULL OR p_action NOT IN ('status', 'consume', 'retry') OR NOT EXISTS (
        SELECT 1 FROM auth.users WHERE id = p_user_id
    ) THEN
        RAISE EXCEPTION 'Invalid quota request' USING ERRCODE = '22023';
    END IF;

    -- Serialize both counters for a provider call. The retry reserves only a daily slot.
    IF p_action <> 'status' THEN
        PERFORM pg_catalog.pg_advisory_xact_lock(
            pg_catalog.hashtextextended('kipu:movement-ai-quota', 0)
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
        WHEN p_action = 'retry' AND v_used = 0 THEN 'QUOTA_EXHAUSTED'
        WHEN p_action <> 'retry' AND v_used >= v_limit THEN 'QUOTA_EXHAUSTED'
        WHEN v_daily >= v_limits.global_daily THEN 'DAILY_LIMIT'
    END;

    IF v_code IS NULL AND p_action <> 'status' THEN
        IF p_action = 'consume' THEN
            v_used := v_used + 1;
            INSERT INTO internal.movement_ai_monthly_usage(user_id, month_start, used)
            VALUES (p_user_id, v_month, v_used)
            ON CONFLICT (user_id, month_start) DO UPDATE SET used = excluded.used;
        END IF;
        INSERT INTO internal.movement_ai_daily_usage(day, used) VALUES (v_day, v_daily + 1)
        ON CONFLICT (day) DO UPDATE SET used = excluded.used;
    END IF;

    RETURN pg_catalog.jsonb_build_object(
        'code', v_code, 'used', v_used, 'limit', v_limit,
        'reset_on', (v_month + interval '1 month')::date
    );
END;
$$;

REVOKE ALL ON FUNCTION public.movement_ai_quota(uuid, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.movement_ai_quota(uuid, text) TO service_role;

COMMIT;
