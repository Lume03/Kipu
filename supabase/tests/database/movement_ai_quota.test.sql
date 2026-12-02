BEGIN;
SELECT no_plan();

INSERT INTO auth.users(id, email) VALUES
  ('74000000-0000-4000-8000-000000000011', 'movement-ai-free@example.test'),
  ('74000000-0000-4000-8000-000000000012', 'movement-ai-pro@example.test');
SELECT internal.grant_developer_plan('74000000-0000-4000-8000-000000000012', 'quota test');

SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'status')->>'limit')::int,
  20, 'Free gets twenty interpretations');
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000012', 'status')->>'limit')::int,
  100, 'developer entitlement gets the same quota as Pro');
INSERT INTO internal.movement_ai_monthly_usage VALUES
  ('74000000-0000-4000-8000-000000000011',
    (date_trunc('month', now() AT TIME ZONE 'America/Lima') - interval '1 month')::date, 20);
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'status')->>'used')::int,
  0, 'previous month is ignored');
SELECT is((SELECT count(*)::int FROM internal.movement_ai_daily_usage), 0, 'status consumes nothing');
UPDATE internal.movement_ai_limits SET free_monthly = 1, global_daily = 2 WHERE singleton;

SET LOCAL ROLE service_role;
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'consume')->>'used')::int,
  1, 'first provider call consumes one monthly slot');
SELECT is(public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'consume')->>'code',
  'QUOTA_EXHAUSTED', 'denial at the monthly limit');
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'retry')->>'used')::int,
  1, 'retry consumes no extra monthly slot');
SELECT is(public.movement_ai_quota('74000000-0000-4000-8000-000000000012', 'consume')->>'code',
  'DAILY_LIMIT', 'retry counts toward the shared daily limit');
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000012', 'status')->>'used')::int,
  0, 'global denial charges no monthly slot');
RESET ROLE;

SELECT is((SELECT used FROM internal.movement_ai_daily_usage WHERE day = (now() AT TIME ZONE 'America/Lima')::date),
  2, 'monthly denial charges no global slot');

UPDATE internal.movement_ai_limits SET free_monthly = 4, global_daily = 5 WHERE singleton;
SET LOCAL ROLE service_role;
SELECT is(public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'consume', 4)->>'code',
  'QUOTA_EXHAUSTED', 'an oversized batch cannot partially consume the monthly balance');
SELECT is(public.movement_ai_quota('74000000-0000-4000-8000-000000000012', 'consume', 4)->>'code',
  'DAILY_LIMIT', 'an oversized batch cannot partially consume the daily balance');
SELECT is((public.movement_ai_quota('74000000-0000-4000-8000-000000000011', 'consume', 3)->>'used')::int,
  4, 'all three units are available and consumed together after the denials');
RESET ROLE;
SELECT is((SELECT used FROM internal.movement_ai_daily_usage WHERE day = (now() AT TIME ZONE 'America/Lima')::date),
  5, 'successful batch reservation also consumes three daily units');
SELECT ok(NOT has_function_privilege('authenticated', 'public.movement_ai_quota(uuid,text,integer)', 'EXECUTE'),
  'JWT clients cannot reserve quota for a batch');
SELECT ok(relrowsecurity AND relforcerowsecurity, relname || ' forces RLS') FROM pg_class WHERE oid IN (
  'internal.movement_ai_monthly_usage'::regclass, 'internal.movement_ai_daily_usage'::regclass,
  'internal.movement_ai_limits'::regclass);
SELECT ok(NOT has_function_privilege('authenticated', 'public.movement_ai_quota(uuid,text)', 'EXECUTE'),
  'JWT clients cannot call quota RPC with arbitrary owner');
SELECT ok(NOT has_function_privilege('anon', 'public.movement_ai_quota(uuid,text)', 'EXECUTE'),
  'anon cannot call quota RPC');
SELECT ok(NOT has_table_privilege('authenticated', 'internal.movement_ai_monthly_usage', 'SELECT,UPDATE'),
  'client has no direct table privileges');

-- Prove RLS holds even if table grants are broadened accidentally.
GRANT USAGE ON SCHEMA internal TO authenticated;
GRANT SELECT, UPDATE ON internal.movement_ai_monthly_usage TO authenticated;
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '74000000-0000-4000-8000-000000000012';
SELECT is((SELECT count(*)::int FROM internal.movement_ai_monthly_usage), 0,
  'an authenticated user cannot see another user’s usage');
WITH changed AS (UPDATE internal.movement_ai_monthly_usage SET used = 2 RETURNING used)
SELECT is((SELECT count(*)::int FROM changed), 0,
  'an authenticated user cannot modify another user’s usage');
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
