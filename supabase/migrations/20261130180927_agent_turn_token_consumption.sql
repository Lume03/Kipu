BEGIN;

CREATE TABLE internal.agent_consumed_turns (
    token_hash text PRIMARY KEY CHECK (token_hash ~ '^[A-Za-z0-9_-]{43}$'),
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL
);
CREATE INDEX agent_consumed_turns_expires_at_idx ON internal.agent_consumed_turns (expires_at);
CREATE INDEX agent_consumed_turns_user_id_idx ON internal.agent_consumed_turns (user_id);

ALTER TABLE internal.agent_consumed_turns ENABLE ROW LEVEL SECURITY;
ALTER TABLE internal.agent_consumed_turns FORCE ROW LEVEL SECURITY;
REVOKE ALL ON internal.agent_consumed_turns FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.consume_agent_turn(p_hash text, p_user uuid, p_expires timestamptz)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    DELETE FROM internal.agent_consumed_turns
    WHERE expires_at <= pg_catalog.statement_timestamp();

    IF p_expires <= pg_catalog.clock_timestamp() THEN
        RETURN false;
    END IF;

    INSERT INTO internal.agent_consumed_turns (token_hash, user_id, expires_at)
    VALUES (p_hash, p_user, p_expires)
    ON CONFLICT (token_hash) DO NOTHING;

    RETURN FOUND AND p_expires > pg_catalog.clock_timestamp();
END;
$$;

REVOKE ALL ON FUNCTION public.consume_agent_turn(text, uuid, timestamptz) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.consume_agent_turn(text, uuid, timestamptz) TO service_role;

COMMIT;
