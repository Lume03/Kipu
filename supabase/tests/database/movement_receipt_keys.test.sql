BEGIN;
SET LOCAL search_path = public, extensions;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT plan(9);

INSERT INTO auth.users(id, email) VALUES
    ('a9200000-0000-4000-8000-000000000001', 'receipt-key-owner@kipu.test'),
    ('a9200000-0000-4000-8000-000000000002', 'receipt-key-other@kipu.test');
INSERT INTO public.accounts(id, user_id, name, account_type, currency_code, preset_id)
SELECT id, id, 'Cash fixture', 'CASH', 'PEN', 'CASH'
FROM auth.users WHERE email IN ('receipt-key-owner@kipu.test', 'receipt-key-other@kipu.test');
INSERT INTO public.categories(id, user_id, name, origin, category_type)
SELECT id, id, 'Receipt fixture', 'CUSTOM', 'EXPENSE'
FROM auth.users WHERE email IN ('receipt-key-owner@kipu.test', 'receipt-key-other@kipu.test');
INSERT INTO public.transactions(id, user_id, account_id, category_id, transaction_type, operation_kind, amount_minor, currency_code)
SELECT id, id, id, id, 'EXPENSE', 'STANDARD', 1200, 'PEN'
FROM auth.users WHERE email IN ('receipt-key-owner@kipu.test', 'receipt-key-other@kipu.test');

SELECT ok(NOT has_table_privilege('anon', 'public.movement_receipt_keys', 'SELECT'), 'anonymous read is blocked');
SELECT ok(NOT has_function_privilege('anon', 'public.replace_movement_line_items(uuid,jsonb,uuid,text)', 'EXECUTE'),
          'anonymous write is blocked');
SET LOCAL request.jwt.claim.sub = 'a9200000-0000-4000-8000-000000000001';
SET LOCAL ROLE authenticated;
SELECT is(public.replace_movement_line_items(
    'a9200000-0000-4000-8000-000000000001', '[]', 'a9200000-0000-4000-8000-000000000011',
    '20131312955/B001-123')->>'status', 'APPLIED', 'receipt key survives without product rows');
SELECT is(public.replace_movement_line_items(
    'a9200000-0000-4000-8000-000000000001', '[]', 'a9200000-0000-4000-8000-000000000011',
    '20131312955/B001-123')->>'status', 'DUPLICATE', 'retry is idempotent');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9200000-0000-4000-8000-000000000001', '[]', 'a9200000-0000-4000-8000-000000000012',
    '20131312955/B001-124')$$, '22023', 'receipt key already recorded', 'receipt key cannot be replaced');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9200000-0000-4000-8000-000000000001', '[]', 'a9200000-0000-4000-8000-000000000012',
    'B001-123')$$, '22023', 'invalid receipt key', 'malformed keys are rejected');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9200000-0000-4000-8000-000000000002', '[]', 'a9200000-0000-4000-8000-000000000012',
    '20131312955/B001-123')$$, 'P0002', 'transaction not found', 'cross-owner transaction is rejected');
SELECT is((SELECT receipt_key FROM public.movement_receipt_keys), '20131312955/B001-123', 'owner can look up the key');
SET LOCAL request.jwt.claim.sub = 'a9200000-0000-4000-8000-000000000002';
SELECT is((SELECT count(*) FROM public.movement_receipt_keys), 0::bigint, 'RLS hides other owners keys');
RESET ROLE;
SELECT * FROM finish();
ROLLBACK;
