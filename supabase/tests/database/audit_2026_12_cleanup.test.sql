BEGIN;
SELECT plan(12);

-- 1. Setup users for quota, turn, merchant search, and plan selection tests
INSERT INTO auth.users(id, email) VALUES
  ('78000000-0000-4000-8000-000000000001', 'cleanup-u1@example.test'),
  ('78000000-0000-4000-8000-000000000002', 'cleanup-u2@example.test');

-- D-07: retry succeeds when v_used = 0 in the current month (e.g. Lima month rollover)
SET LOCAL ROLE service_role;
SELECT is(
  public.movement_ai_quota('78000000-0000-4000-8000-000000000001', 'retry')->>'code',
  NULL,
  'D-07: retry succeeds when v_used = 0 after month rollover'
);

-- D-B3: per-user advisory lock is acquired instead of the global kipu:movement-ai-quota lock
SELECT is(
  (SELECT count(*)::int FROM pg_locks
   WHERE locktype = 'advisory'
     AND pid = pg_backend_pid()
     AND ((classid::bigint << 32) | (objid::bigint & x'ffffffff'::bigint)) = pg_catalog.hashtextextended('kipu:movement-ai-quota', 0)),
  0,
  'D-B3: global advisory lock kipu:movement-ai-quota is no longer acquired'
);
SELECT ok(
  EXISTS (
    SELECT 1 FROM pg_locks
    WHERE locktype = 'advisory'
      AND pid = pg_backend_pid()
      AND ((classid::bigint << 32) | (objid::bigint & x'ffffffff'::bigint)) = pg_catalog.hashtextextended('kipu:movement-ai-quota:78000000-0000-4000-8000-000000000001', 0)
  ),
  'D-B3: per-user advisory lock is acquired for the calling user'
);

-- D-07: release_agent_turn allows re-consuming a turn token after quota failure
SELECT ok(
  public.consume_agent_turn('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', '78000000-0000-4000-8000-000000000001', now() + interval '2 minutes'),
  'consume_agent_turn records token'
);
SELECT public.release_agent_turn('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', '78000000-0000-4000-8000-000000000001');
SELECT ok(
  public.consume_agent_turn('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', '78000000-0000-4000-8000-000000000001', now() + interval '2 minutes'),
  'D-07: release_agent_turn frees token for retry'
);

-- D-10: merchant_search_cache_v1 with p_clear_inflight=true clears inflight lock
SELECT is(
  public.merchant_search_cache_v1('78000000-0000-4000-8000-000000000001', 'cleanup-brand'),
  NULL,
  'initial cache miss acquires inflight lock'
);
SELECT public.merchant_search_cache_v1('78000000-0000-4000-8000-000000000001', 'cleanup-brand', NULL, true);
SELECT is(
  public.merchant_search_cache_v1('78000000-0000-4000-8000-000000000002', 'cleanup-brand'),
  NULL,
  'D-10: p_clear_inflight=true releases inflight lock instead of raising SEARCH_BUSY'
);
RESET ROLE;

-- D-12: apply_plan_selection returns APPLIED then DUPLICATE
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '78000000-0000-4000-8000-000000000001';
SELECT is(
  (SELECT result FROM public.apply_plan_selection(1, '79000000-0000-4000-8000-000000000001', 1, 'FREE', '2026-12-15T12:00:00Z')),
  'APPLIED',
  'D-12: first apply_plan_selection is APPLIED'
);
SELECT is(
  (SELECT result FROM public.apply_plan_selection(1, '79000000-0000-4000-8000-000000000001', 1, 'FREE', '2026-12-15T12:00:00Z')),
  'DUPLICATE',
  'D-12: repeated apply_plan_selection is DUPLICATE'
);
RESET ROLE;

-- Grants & search_path preserved
SELECT ok(
  NOT has_function_privilege('authenticated', 'public.movement_ai_quota(uuid,text,integer)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'public.release_agent_turn(text,uuid)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'public.merchant_search_cache_v1(uuid,text,jsonb,boolean)', 'EXECUTE'),
  'service_role-only RPCs are not executable by authenticated'
);
SELECT ok(
  has_function_privilege('authenticated', 'public.apply_plan_selection(integer,uuid,bigint,text,timestamptz)', 'EXECUTE'),
  'apply_plan_selection remains executable by authenticated'
);
SELECT ok(
  (SELECT bool_and('search_path=""' = ANY(proconfig))
   FROM pg_proc
   WHERE pronamespace = 'public'::regnamespace
     AND proname IN ('movement_ai_quota', 'release_agent_turn', 'merchant_search_cache_v1', 'apply_plan_selection')
     AND proconfig IS NOT NULL),
  'all updated functions keep search_path = '''''
);

SELECT * FROM finish();
ROLLBACK;
