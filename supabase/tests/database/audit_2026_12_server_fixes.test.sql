BEGIN;
SET LOCAL search_path = public, extensions;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT plan(42);

-- D-02: update_movement_classification_v1 ownership, active status, search_path, and grants
SELECT ok(
  EXISTS (
    SELECT 1
    FROM pg_proc p
    JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public'
      AND p.proname = 'update_movement_classification_v1'
      AND p.prosecdef
      AND p.proconfig @> ARRAY['search_path=""']::text[]
      AND has_function_privilege('authenticated', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('anon', p.oid, 'EXECUTE')
  ),
  'update_movement_classification_v1 stays SECURITY DEFINER with empty search_path and authenticated-only EXECUTE'
);

-- D-03: sweep_pending_billing_acknowledgements privileges and owner
SELECT ok(
  EXISTS (
    SELECT 1
    FROM pg_proc p
    JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public'
      AND p.proname = 'sweep_pending_billing_acknowledgements'
      AND p.proowner = 'billing_verification_executor'::regrole
      AND p.prosecdef
      AND p.proconfig @> ARRAY['search_path=""']::text[]
      AND has_function_privilege('service_role', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('anon', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('authenticated', p.oid, 'EXECUTE')
  ),
  'sweep_pending_billing_acknowledgements is service-only, executor-owned, SECURITY DEFINER with empty search_path'
);

-- D-09: every regular table with user_id uuid (except account_deletion_requests) has account_deletion_write_guard
SELECT is(
  (
    SELECT pg_catalog.string_agg(n.nspname || '.' || c.relname, ', ' ORDER BY n.nspname, c.relname)
    FROM pg_catalog.pg_class c
    JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
    JOIN pg_catalog.pg_attribute a ON a.attrelid = c.oid
      AND a.attname = 'user_id'
      AND NOT a.attisdropped
    WHERE n.nspname IN ('public', 'private', 'internal')
      AND c.relkind = 'r'
      AND a.atttypid = 'uuid'::regtype
      AND c.relname <> 'account_deletion_requests'
      AND NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_trigger tg
        WHERE tg.tgrelid = c.oid
          AND tg.tgname = 'account_deletion_write_guard'
          AND NOT tg.tgisinternal
      )
  ),
  NULL,
  'every uuid user_id table in public, private, and internal has account_deletion_write_guard'
);

-- Fixtures for D-02
INSERT INTO auth.users (id, email) VALUES
  ('d0211111-1111-4111-8111-111111111111', 'd02-a@kipu.test'),
  ('d0211111-1111-4111-8111-111111111112', 'd02-b@kipu.test'),
  ('d0911111-1111-4111-8111-111111111111', 'd09-del@kipu.test'),
  ('d0311111-1111-4111-8111-111111111111', 'd03-ack@kipu.test');

INSERT INTO public.accounts (id, user_id, name, account_type, currency_code, preset_id) VALUES
  ('d0222222-1111-4111-8111-111111111111', 'd0211111-1111-4111-8111-111111111111', 'Acc A', 'CASH', 'PEN', 'CASH'),
  ('d0222222-1111-4111-8111-111111111112', 'd0211111-1111-4111-8111-111111111112', 'Acc B', 'CASH', 'PEN', 'CASH');

INSERT INTO public.financial_movements (id, operation_id, user_id, kind, amount_minor_units, currency, account_id, status, effective_at, created_at) VALUES
  ('d0233333-1111-4111-8111-111111111111', 'd0244444-1111-4111-8111-111111111111', 'd0211111-1111-4111-8111-111111111111', 'ADJUSTMENT', -100, 'PEN', 'd0222222-1111-4111-8111-111111111111', 'POSTED', now(), now()),
  ('d0233333-1111-4111-8111-111111111112', 'd0244444-1111-4111-8111-111111111112', 'd0211111-1111-4111-8111-111111111112', 'ADJUSTMENT', -100, 'PEN', 'd0222222-1111-4111-8111-111111111112', 'POSTED', now(), now());

INSERT INTO public.categories (id, user_id, name, origin, category_type, is_system, is_active) VALUES
  ('d0255555-1111-4111-8111-111111111111', 'd0211111-1111-4111-8111-111111111111', 'A Private', 'CUSTOM', 'EXPENSE', false, true),
  ('d0255555-1111-4111-8111-111111111112', 'd0211111-1111-4111-8111-111111111112', 'B Inactive', 'CUSTOM', 'EXPENSE', false, false);

INSERT INTO public.merchant_services (id, user_id, name, normalized_name, is_system, is_active, version) VALUES
  ('d0266666-1111-4111-8111-111111111111', 'd0211111-1111-4111-8111-111111111111', 'A Merchant', 'a merchant', false, true, 1),
  ('d0266666-1111-4111-8111-111111111112', 'd0211111-1111-4111-8111-111111111112', 'B Merchant Inactive', 'b merchant inactive', false, false, 1),
  ('d0266666-1111-4111-8111-111111111113', 'd0211111-1111-4111-8111-111111111112', 'B Merchant Active', 'b merchant active', false, true, 1),
  ('d0266666-1111-4111-8111-111111111114', NULL, 'Global System Merchant', 'global system merchant', true, true, 1);

SET LOCAL ROLE authenticated;
SET LOCAL "request.jwt.claim.sub" = 'd0211111-1111-4111-8111-111111111112';

SELECT throws_ok(
  $$SELECT public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'category_id', 'd0255555-1111-4111-8111-111111111111'
  ))$$,
  'P0001',
  'CATEGORY_NOT_ACTIVE_OR_OWNED',
  'user B cannot assign user A private category'
);

SELECT throws_ok(
  $$SELECT public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'category_id', 'd0255555-1111-4111-8111-111111111112'
  ))$$,
  'P0001',
  'CATEGORY_NOT_ACTIVE_OR_OWNED',
  'user B cannot assign an inactive category'
);

SELECT throws_ok(
  $$SELECT public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'merchant_id', 'd0266666-1111-4111-8111-111111111111'
  ))$$,
  'P0001',
  'MERCHANT_NOT_ACTIVE',
  'user B cannot assign user A private merchant'
);

SELECT throws_ok(
  $$SELECT public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'merchant_id', 'd0266666-1111-4111-8111-111111111112'
  ))$$,
  'P0001',
  'MERCHANT_NOT_ACTIVE',
  'user B cannot assign an inactive merchant'
);

SELECT throws_ok(
  $$SELECT public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111111',
    'category_id', '00000000-0000-0000-0000-000000000001'
  ))$$,
  'P0001',
  'MOVEMENT_NOT_FOUND',
  'user B cannot update user A movement'
);

SELECT is(
  (public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'category_id', '00000000-0000-0000-0000-000000000001',
    'merchant_id', 'd0266666-1111-4111-8111-111111111114'
  ))->>'success')::boolean,
  true,
  'user B can assign active system category and system merchant'
);

SELECT is(
  (public.update_movement_classification_v1(jsonb_build_object(
    'movement_id', 'd0233333-1111-4111-8111-111111111112',
    'category_id', '00000000-0000-0000-0000-000000000001',
    'merchant_id', 'd0266666-1111-4111-8111-111111111113'
  ))->>'success')::boolean,
  true,
  'user B can assign own active merchant'
);

RESET ROLE;

-- Fixtures for D-03 sweep_pending_billing_acknowledgements
INSERT INTO public.billing_products (id, store_product_id, base_plan_id, name, plan_type)
VALUES ('d03_monthly', 'd03_monthly', 'monthly', 'D03 Monthly', 'PRO_MONTHLY');

INSERT INTO public.billing_purchases (
  id, user_id, purchase_token_hash, product_id, purchase_state, entitlement_state,
  acknowledgement_state, acknowledgement_attempted_at, starts_at, expires_at, verified_at
) VALUES
  ('d0322222-1111-4111-8111-111111111111', 'd0311111-1111-4111-8111-111111111111', repeat('1', 64), 'd03_monthly', 'PURCHASED', 'ACTIVE', 'ACKNOWLEDGING', clock_timestamp() - interval '6 minutes', now(), now() + interval '30 days', now()),
  ('d0322222-1111-4111-8111-111111111112', 'd0311111-1111-4111-8111-111111111111', repeat('2', 64), 'd03_monthly', 'PURCHASED', 'ACTIVE', 'ACKNOWLEDGING', clock_timestamp() - interval '1 minute', now(), now() + interval '30 days', now()),
  ('d0322222-1111-4111-8111-111111111113', 'd0311111-1111-4111-8111-111111111111', repeat('3', 64), 'd03_monthly', 'PURCHASED', 'ACTIVE', 'PENDING', NULL, now(), now() + interval '30 days', now()),
  ('d0322222-1111-4111-8111-111111111114', 'd0311111-1111-4111-8111-111111111111', repeat('4', 64), 'd03_monthly', 'PURCHASED', 'ACTIVE', 'ACKNOWLEDGED', clock_timestamp() - interval '10 minutes', now(), now() + interval '30 days', now());

SET LOCAL ROLE service_role;
CREATE TEMP TABLE d03_sweep AS SELECT * FROM public.sweep_pending_billing_acknowledgements(100);
RESET ROLE;

SELECT is((SELECT reclaimed_ack_count FROM d03_sweep), 1, 'sweep reclaims only stale ACKNOWLEDGING lease');
SELECT ok((SELECT ack_pending_count >= 3 FROM d03_sweep), 'sweep counts PENDING and ACKNOWLEDGING purchased rows');
SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111111'),
  'PENDING',
  'stale ACKNOWLEDGING lease returns to PENDING'
);
SELECT is(
  (SELECT acknowledgement_attempted_at FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111111'),
  NULL::timestamptz,
  'stale ACKNOWLEDGING lease clears attempt timestamp'
);
SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111112'),
  'ACKNOWLEDGING',
  'fresh ACKNOWLEDGING lease is preserved'
);
SELECT is(
  (SELECT entitlement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111111'),
  'ACTIVE',
  'ack sweep does not mutate entitlement state'
);

-- Fixtures for D-09 write-guard enforcement on post-2026-11-03 tables
INSERT INTO public.recurrences (
  id, user_id, template_transaction, amount_mode, frequency, interval_count,
  start_date, next_due_date, reminder_lead_days, status, revision
) VALUES (
  'd0922222-1111-4111-8111-111111111111',
  'd0911111-1111-4111-8111-111111111111',
  '{}'::jsonb,
  'FIXED',
  'MONTHLY',
  1,
  DATE '2026-12-01',
  DATE '2026-12-01',
  0,
  'ACTIVE',
  1
);
INSERT INTO private.account_deletion_requests (request_id, secret_hash, user_id, state, created_at, completed_at)
VALUES ('d0944444-1111-4111-8111-111111111111', repeat('a', 64), 'd0911111-1111-4111-8111-111111111111', 'data_deleted', clock_timestamp(), NULL);

SELECT throws_ok(
  $$INSERT INTO internal.movement_ai_monthly_usage (user_id, month_start, used)
    VALUES ('d0911111-1111-4111-8111-111111111111', DATE '2026-12-01', 1)$$,
  '42501',
  'Account deletion in progress or account absent',
  'movement_ai_monthly_usage blocks writes during data_deleted window'
);

SELECT throws_ok(
  $$INSERT INTO internal.recurring_payment_resolutions (user_id, recurrence_id, due_date, status, transaction_id, expected_amount_minor, currency)
    VALUES ('d0911111-1111-4111-8111-111111111111', 'd0922222-1111-4111-8111-111111111111', DATE '2026-12-01', 'SKIPPED', NULL, 1000, 'PEN')$$,
  '42501',
  'Account deletion in progress or account absent',
  'recurring_payment_resolutions blocks writes during data_deleted window'
);

SELECT throws_ok(
  $$INSERT INTO internal.agent_consumed_turns (token_hash, user_id, expires_at)
    VALUES (repeat('A', 43), 'd0911111-1111-4111-8111-111111111111', now() + interval '1 hour')$$,
  '42501',
  'Account deletion in progress or account absent',
  'agent_consumed_turns blocks writes during data_deleted window'
);

-- M4: persist_verified_billing_purchase and persist_retryable_rtdn_billing_purchase ACLs and owner
SELECT ok(
  EXISTS (
    SELECT 1
    FROM pg_proc p
    JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public'
      AND p.proname = 'persist_verified_billing_purchase'
      AND p.proowner = 'billing_verification_executor'::regrole
      AND p.prosecdef
      AND p.proconfig @> ARRAY['search_path=""']::text[]
      AND has_function_privilege('service_role', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('anon', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('authenticated', p.oid, 'EXECUTE')
  ),
  'persist_verified_billing_purchase retains executor owner, empty search_path, and service-only EXECUTE'
);

SELECT ok(
  EXISTS (
    SELECT 1
    FROM pg_proc p
    JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public'
      AND p.proname = 'persist_retryable_rtdn_billing_purchase'
      AND p.proowner = 'billing_verification_executor'::regrole
      AND p.prosecdef
      AND p.proconfig @> ARRAY['search_path=""']::text[]
      AND has_function_privilege('service_role', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('anon', p.oid, 'EXECUTE')
      AND NOT has_function_privilege('authenticated', p.oid, 'EXECUTE')
  ),
  'persist_retryable_rtdn_billing_purchase is service-only, executor-owned, SECURITY DEFINER with empty search_path'
);

-- M4: Interleaved real SQL claim -> unclaimed RTDN persist -> original completion
INSERT INTO auth.users (id, email) VALUES
  ('d0311111-1111-4111-8111-111111111112', 'd03-ack-other@kipu.test');

INSERT INTO public.billing_purchases (
  id, user_id, order_id, purchase_token_hash, product_id, purchase_state, entitlement_state,
  acknowledgement_state, acknowledgement_attempted_at, starts_at, expires_at, verified_at
) VALUES (
  'd0322222-1111-4111-8111-111111111115',
  'd0311111-1111-4111-8111-111111111111',
  'GPA.M4-ORIG',
  repeat('5', 64),
  'd03_monthly',
  'PURCHASED',
  'ACTIVE',
  'PENDING',
  NULL,
  now(),
  now() + interval '30 days',
  now()
);

SET LOCAL ROLE service_role;
SELECT is(public.claim_billing_purchase_acknowledgement(repeat('5', 64)), true, 'original verifier claims ACKNOWLEDGING lease');
RESET ROLE;
CREATE TEMP TABLE m4_claimed_at AS
  SELECT acknowledgement_attempted_at FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115';
SET LOCAL ROLE service_role;
CREATE TEMP TABLE m4_event_1 AS
  SELECT * FROM public.begin_billing_rtdn_event(repeat('a', 64), 'm4-msg-1', repeat('5', 64), 'SUBSCRIPTION');
SELECT is((SELECT receipt_status FROM m4_event_1), 'PROCESSING', 'RTDN event acquires its event lease');
SELECT is(public.claim_billing_purchase_acknowledgement(repeat('5', 64)), false, 'unclaimed RTDN cannot steal active ACKNOWLEDGING lease');
CREATE TEMP TABLE m4_retry_persist_1 AS
  SELECT * FROM public.persist_retryable_rtdn_billing_purchase(
    'd0311111-1111-4111-8111-111111111111',
    'd03_monthly',
    repeat('5', 64),
    'GPA.M4-RTDN-1',
    'PURCHASED',
    'ACTIVE',
    'PENDING',
    now(),
    now() + interval '31 days',
    '{"provider":"GOOGLE_PLAY","productId":"d03_monthly","purchaseState":"PURCHASED"}'::jsonb,
    (SELECT receipt_id FROM m4_event_1),
    (SELECT job_id FROM m4_event_1),
    (SELECT lease_owner FROM m4_event_1),
    'ACK_PENDING'
  );
RESET ROLE;

SELECT is((SELECT result FROM m4_retry_persist_1), 'VERIFIED', 'unclaimed retryable RTDN persists verified purchase state');
SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'ACKNOWLEDGING',
  'unclaimed RTDN retry preserves active ACKNOWLEDGING lease'
);
SELECT is(
  (SELECT acknowledgement_attempted_at FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  (SELECT acknowledgement_attempted_at FROM m4_claimed_at),
  'unclaimed RTDN retry preserves original acknowledgement_attempted_at'
);
SELECT is(
  (SELECT receipt_status || ':' || safe_result_code || ':' || (completed_at IS NULL)::text
   FROM internal.billing_event_receipts WHERE id = (SELECT receipt_id FROM m4_event_1)),
  'RETRYABLE:ACK_PENDING:true',
  'retryable RTDN receipt stays non-terminal with ACK_PENDING'
);
SELECT is(
  (SELECT job_status || ':' || last_safe_error_code || ':' || (lease_owner IS NULL)::text || ':' || (lease_expires_at IS NULL)::text
   FROM internal.billing_reconciliation_jobs WHERE id = (SELECT job_id FROM m4_event_1)),
  'RETRYABLE:ACK_PENDING:true:true',
  'retryable RTDN job releases its lease and records ACK_PENDING'
);

SET LOCAL ROLE service_role;
SELECT is(public.complete_billing_purchase_acknowledgement(repeat('5', 64)), true, 'original claimant completes acknowledgement after interleaved RTDN persist');
RESET ROLE;

SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'ACKNOWLEDGED',
  'purchase ends in ACKNOWLEDGED after original completion'
);

-- M4: No regression from ACKNOWLEDGED via retryable RTDN or direct upsert
CREATE TEMP TABLE m4_acked_at AS
  SELECT acknowledgement_attempted_at FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115';
SET LOCAL ROLE service_role;
CREATE TEMP TABLE m4_event_2 AS
  SELECT * FROM public.begin_billing_rtdn_event(repeat('b', 64), 'm4-msg-2', repeat('5', 64), 'SUBSCRIPTION');
SELECT * FROM public.persist_retryable_rtdn_billing_purchase(
  'd0311111-1111-4111-8111-111111111111',
  'd03_monthly',
  repeat('5', 64),
  'GPA.M4-RTDN-2',
  'PURCHASED',
  'ACTIVE',
  'PENDING',
  now(),
  now() + interval '32 days',
  '{"provider":"GOOGLE_PLAY","productId":"d03_monthly","purchaseState":"PURCHASED"}'::jsonb,
  (SELECT receipt_id FROM m4_event_2),
  (SELECT job_id FROM m4_event_2),
  (SELECT lease_owner FROM m4_event_2),
  'ACK_PENDING'
);
RESET ROLE;

SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'ACKNOWLEDGED',
  'retryable RTDN PENDING does not regress ACKNOWLEDGED'
);
SELECT is(
  (SELECT acknowledgement_attempted_at FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  (SELECT acknowledgement_attempted_at FROM m4_acked_at),
  'retryable RTDN PENDING preserves acknowledged timestamp'
);

SET LOCAL ROLE service_role;
SELECT * FROM public.persist_verified_billing_purchase(
  'd0311111-1111-4111-8111-111111111111',
  'd03_monthly',
  repeat('5', 64),
  'GPA.M4-DIRECT',
  'PURCHASED',
  'ACTIVE',
  'PENDING',
  now(),
  now() + interval '33 days',
  '{"provider":"GOOGLE_PLAY","productId":"d03_monthly","purchaseState":"PURCHASED"}'::jsonb
);
RESET ROLE;

SELECT is(
  (SELECT acknowledgement_state FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'ACKNOWLEDGED',
  'direct upsert with PENDING does not regress ACKNOWLEDGED'
);

-- M4: Invalid / stale RTDN lease is rejected atomically without mutating purchase, job, or receipt
SET LOCAL ROLE service_role;
CREATE TEMP TABLE m4_event_3 AS
  SELECT * FROM public.begin_billing_rtdn_event(repeat('c', 64), 'm4-msg-3', repeat('5', 64), 'SUBSCRIPTION');
SELECT throws_ok(
  format(
    $$SELECT * FROM public.persist_retryable_rtdn_billing_purchase(
      'd0311111-1111-4111-8111-111111111111',
      'd03_monthly',
      repeat('5', 64),
      'GPA.M4-STALE',
      'PURCHASED',
      'ACTIVE',
      'PENDING',
      now(),
      now() + interval '34 days',
      '{"provider":"GOOGLE_PLAY","productId":"d03_monthly","purchaseState":"PURCHASED"}'::jsonb,
      %L::uuid,
      %L::uuid,
      gen_random_uuid(),
      'ACK_PENDING'
    )$$,
    (SELECT receipt_id FROM m4_event_3),
    (SELECT job_id FROM m4_event_3)
  ),
  '40001',
  'RTDN processing lease is invalid',
  'stale or wrong lease owner is rejected atomically'
);
RESET ROLE;

SELECT is(
  (SELECT receipt_status FROM internal.billing_event_receipts WHERE id = (SELECT receipt_id FROM m4_event_3)),
  'PROCESSING',
  'rejected retryable persist leaves active receipt PROCESSING'
);
SELECT is(
  (SELECT lease_owner FROM internal.billing_reconciliation_jobs WHERE id = (SELECT job_id FROM m4_event_3)),
  (SELECT lease_owner FROM m4_event_3),
  'rejected retryable persist preserves live job lease owner'
);
SELECT is(
  (SELECT order_id FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'GPA.M4-DIRECT',
  'rejected retryable persist does not overwrite purchase state'
);

-- M4: Concurrent owner mismatch on retryable RTDN rejects receipt and job without transferring ownership
UPDATE public.billing_purchases
SET user_id = 'd0311111-1111-4111-8111-111111111112'
WHERE id = 'd0322222-1111-4111-8111-111111111115';

SET LOCAL ROLE service_role;
CREATE TEMP TABLE m4_conflict_result AS
  SELECT * FROM public.persist_retryable_rtdn_billing_purchase(
    'd0311111-1111-4111-8111-111111111111',
    'd03_monthly',
    repeat('5', 64),
    'GPA.M4-CONFLICT',
    'PURCHASED',
    'ACTIVE',
    'PENDING',
    now(),
    now() + interval '35 days',
    '{"provider":"GOOGLE_PLAY","productId":"d03_monthly","purchaseState":"PURCHASED"}'::jsonb,
    (SELECT receipt_id FROM m4_event_3),
    (SELECT job_id FROM m4_event_3),
    (SELECT lease_owner FROM m4_event_3),
    'ACK_PENDING'
  );
RESET ROLE;

SELECT is((SELECT result FROM m4_conflict_result), 'TOKEN_ACCOUNT_CONFLICT', 'retryable RTDN surfaces TOKEN_ACCOUNT_CONFLICT');
SELECT is(
  (SELECT receipt_status || ':' || safe_result_code || ':' || (completed_at IS NOT NULL)::text
   FROM internal.billing_event_receipts WHERE id = (SELECT receipt_id FROM m4_event_3)),
  'REJECTED:TOKEN_ACCOUNT_CONFLICT:true',
  'conflict marks RTDN receipt REJECTED with completed_at'
);
SELECT is(
  (SELECT job_status || ':' || last_safe_error_code || ':' || (lease_owner IS NULL)::text
   FROM internal.billing_reconciliation_jobs WHERE id = (SELECT job_id FROM m4_event_3)),
  'REJECTED:TOKEN_ACCOUNT_CONFLICT:true',
  'conflict marks reconciliation job REJECTED and clears lease'
);
SELECT is(
  (SELECT user_id FROM public.billing_purchases WHERE id = 'd0322222-1111-4111-8111-111111111115'),
  'd0311111-1111-4111-8111-111111111112'::uuid,
  'conflict never reassigns purchase ownership'
);

SELECT * FROM finish();
ROLLBACK;
