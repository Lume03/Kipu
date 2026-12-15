BEGIN;
SET LOCAL search_path = public, extensions;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT plan(19);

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

SELECT * FROM finish();
ROLLBACK;
