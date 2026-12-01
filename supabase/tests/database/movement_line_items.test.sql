BEGIN;
SET LOCAL search_path = public, extensions;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT plan(18);

INSERT INTO auth.users(id, email) VALUES
    ('a9100000-0000-4000-8000-000000000001', 'line-items-owner@kipu.test'),
    ('a9100000-0000-4000-8000-000000000002', 'line-items-other@kipu.test');
INSERT INTO public.accounts(id, user_id, name, account_type, currency_code, preset_id)
SELECT id, id, 'Cash fixture', 'CASH', 'PEN', 'CASH'
FROM auth.users WHERE email IN ('line-items-owner@kipu.test', 'line-items-other@kipu.test');
INSERT INTO public.categories(id, user_id, name, origin, category_type)
SELECT id, id, 'Receipt fixture', 'CUSTOM', 'EXPENSE'
FROM auth.users WHERE email IN ('line-items-owner@kipu.test', 'line-items-other@kipu.test');
INSERT INTO public.transactions(id, user_id, account_id, category_id, transaction_type, operation_kind, amount_minor, currency_code)
SELECT id, id, id, id, 'EXPENSE', 'STANDARD', 1200, 'PEN'
FROM auth.users WHERE email IN ('line-items-owner@kipu.test', 'line-items-other@kipu.test');

SELECT ok(NOT has_table_privilege('anon', 'public.movement_line_items', 'SELECT'), 'anonymous users cannot read');
SELECT ok(NOT has_function_privilege('anon', 'public.replace_movement_line_items(uuid,jsonb,uuid)', 'EXECUTE'), 'anonymous users cannot replace');

CREATE FUNCTION pg_temp.receipt_lines() RETURNS jsonb LANGUAGE sql AS $$
    SELECT '[{"description":"Café","quantity":1.25,"amount_minor":1300,"currency":"PEN"},
             {"description":"Descuento","quantity":1,"amount_minor":-100,"currency":"PEN"}]'::jsonb
$$;
GRANT EXECUTE ON FUNCTION pg_temp.receipt_lines() TO authenticated;

SET LOCAL request.jwt.claim.sub = 'a9100000-0000-4000-8000-000000000001';
SET LOCAL ROLE authenticated;
SELECT is(public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', pg_temp.receipt_lines(),
    'a9100000-0000-4000-8000-000000000011')->>'status', 'APPLIED', 'owner can replace items');
SELECT results_eq(
    $$SELECT position, description, quantity, amount_minor FROM public.movement_line_items ORDER BY position$$,
    $$VALUES (0, 'Café', 1.25::numeric, 1300::bigint), (1, 'Descuento', 1::numeric, -100::bigint)$$,
    'ordered rows preserve fractional quantities and discounts');
SELECT is(public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', pg_temp.receipt_lines(),
    'a9100000-0000-4000-8000-000000000011')->>'status', 'DUPLICATE', 'the same request is idempotent');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', '[]',
    'a9100000-0000-4000-8000-000000000011')$$, '22023', 'request id already used', 'request reuse with different data fails');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000002', pg_temp.receipt_lines(),
    'a9100000-0000-4000-8000-000000000012')$$, 'P0002', 'transaction not found', 'owner cannot replace another transaction');
SELECT throws_ok($$DELETE FROM public.movement_line_items$$, '42501', NULL, 'direct edits require the RPC');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', (SELECT jsonb_agg('{}'::jsonb) FROM generate_series(1, 101)),
    'a9100000-0000-4000-8000-000000000012')$$, '22023', 'at most 100 items allowed', 'item count is bounded');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', jsonb_set(pg_temp.receipt_lines(), '{0,description}', to_jsonb(repeat('x', 121))),
    'a9100000-0000-4000-8000-000000000012')$$, '22023', 'invalid line item', 'description is bounded');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', jsonb_set(pg_temp.receipt_lines(), '{0,quantity}', '0'),
    'a9100000-0000-4000-8000-000000000012')$$, '22023', 'invalid line item', 'quantity must be positive');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', jsonb_set(pg_temp.receipt_lines(), '{0,amount_minor}', '1.5'),
    'a9100000-0000-4000-8000-000000000012')$$, '22023', 'invalid line item', 'amount must be in integer minor units');
SELECT throws_ok($$SELECT public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', jsonb_set(pg_temp.receipt_lines(), '{0,currency}', '"USD"'),
    'a9100000-0000-4000-8000-000000000012')$$, '22023', 'invalid line item', 'currency must match the transaction');
SELECT is((SELECT count(*) FROM public.movement_line_items), 2::bigint, 'invalid replacements preserve the prior rows');

SET LOCAL request.jwt.claim.sub = 'a9100000-0000-4000-8000-000000000002';
SELECT is((SELECT count(*) FROM public.movement_line_items), 0::bigint, 'RLS hides another owner’s lines');
RESET ROLE;

UPDATE public.transactions SET status = 'VOIDED' WHERE id = 'a9100000-0000-4000-8000-000000000001';
SELECT is((SELECT count(*) FROM public.movement_line_items), 2::bigint, 'voiding a transaction retains its lines');

SET LOCAL request.jwt.claim.sub = 'a9100000-0000-4000-8000-000000000001';
SET LOCAL ROLE authenticated;
SELECT is(public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', '[]',
    'a9100000-0000-4000-8000-000000000012')->>'status', 'APPLIED', 'an empty replacement clears rows');
SELECT ok(public.replace_movement_line_items(
    'a9100000-0000-4000-8000-000000000001', pg_temp.receipt_lines(),
    'a9100000-0000-4000-8000-000000000011')->>'status' = 'DUPLICATE'
    AND (SELECT count(*) FROM public.movement_line_items) = 0, 'an old retry does not recreate cleared rows');
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
