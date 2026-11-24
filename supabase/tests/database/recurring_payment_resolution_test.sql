BEGIN;
SELECT plan(10);
\ir _recurrence_test_fixture.sql.inc

DO $$
DECLARE
  v_rule uuid := 'a7300000-0000-4000-8000-000000000010';
  v_cmd jsonb;
  v_result jsonb;
BEGIN
  v_cmd := jsonb_build_object('command_type','CREATE_RECURRENCE','contract_version',1,
    'operation_id','a7400000-0000-4000-8000-000000000010','recurrence_id',v_rule,
    'payload',jsonb_build_object(
      'amount_mode','FIXED','frequency','CUSTOM','interval_count',30,'custom_interval_unit','DAY',
      'start_date','2026-11-08','next_due_date','2026-12-08','end_date',NULL,'reminder_lead_days',2,
      'template_transaction',jsonb_build_object('concept','QA subscription','type','EXPENSE',
        'amount_minor',1200,'currency_code','PEN','source_account_id','a7100000-0000-4000-8000-000000000001',
        'destination_account_id',NULL,'category_id','a7200000-0000-4000-8000-000000000001',
        'merchant_id',NULL,'merchant_provisional_text',NULL)));
  v_cmd := v_cmd || jsonb_build_object('request_hash',
    encode(extensions.digest(public._rec_json_canonical(v_cmd-'operation_id'),'sha256'),'hex'));
  v_result := public.create_recurrence_v1(v_cmd);
  IF v_result->>'status' <> 'APPLIED' THEN RAISE EXCEPTION 'CREATE: %',v_result; END IF;
  v_cmd := jsonb_build_object('command_type','UPDATE_RECURRENCE','contract_version',1,
    'operation_id','a7400000-0000-4000-8000-000000000011','recurrence_id',v_rule,'expected_revision',1,
    'payload',jsonb_build_object('frequency','MONTHLY','interval_count',1,'custom_interval_unit',NULL,
      'start_date','2026-12-08','next_due_date','2026-12-08','reminder_lead_days',3));
  v_cmd := v_cmd || jsonb_build_object('request_hash',
    encode(extensions.digest(public._rec_json_canonical(v_cmd-'operation_id'),'sha256'),'hex'));
  v_result := public.update_recurrence_v1(v_cmd);
  IF v_result->>'status' <> 'APPLIED' THEN RAISE EXCEPTION 'UPDATE: %',v_result; END IF;
END;
$$;

SELECT is((SELECT start_date FROM public.recurrences WHERE id='a7300000-0000-4000-8000-000000000010'),
  DATE '2026-12-08','Rule reanchors to the eighth');
SELECT is((SELECT count(*) FROM public.transactions WHERE user_id='a7000000-0000-4000-8000-000000000001'),
  0::bigint,'CREATE and UPDATE register zero movements');

SET LOCAL ROLE authenticated;
SELECT is(public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"SKIPPED","expected_amount_minor":1200,"currency":"PEN"}'
)->>'status','SKIPPED','Owner can skip with no transaction');
SELECT is(public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"SKIPPED","expected_amount_minor":1200,"currency":"PEN"}'
)->>'status','SKIPPED','Skip replay returns the same resolution');
SELECT throws_ok($q$SELECT public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"ATTENDED","transaction_id":"a7500000-0000-4000-8000-000000000010","currency":"PEN"}'
)$q$,'23503','Transaction unavailable','Confirmation waits for its transaction');

RESET ROLE;
INSERT INTO public.transactions
  (id,user_id,transaction_type,amount_minor,currency_code,account_id,category_id)
VALUES ('a7500000-0000-4000-8000-000000000010','a7000000-0000-4000-8000-000000000001',
  'EXPENSE',1200,'PEN','a7100000-0000-4000-8000-000000000001','a7200000-0000-4000-8000-000000000001');
SET LOCAL ROLE authenticated;
SELECT is(public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"ATTENDED","transaction_id":"a7500000-0000-4000-8000-000000000010","currency":"PEN"}'
)->>'transaction_id','a7500000-0000-4000-8000-000000000010','An actual payment supersedes a concurrent skip');
SELECT is(public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"SKIPPED","currency":"PEN"}'
)->>'status','ATTENDED','Skip replay cannot erase attendance');
SELECT ok((public.pull_financial_changes_v1()->'changes') @> '[{"payload":{"resolution":{"status":"ATTENDED"}}}]',
  'New devices receive attendance through the financial feed');
SELECT set_config('request.jwt.claim.sub','a7000000-0000-4000-8000-000000000002',true);
SELECT throws_ok($q$SELECT public.resolve_recurrence_payment_v1(
  '{"recurrence_id":"a7300000-0000-4000-8000-000000000010","due_date":"2026-12-08","status":"SKIPPED","currency":"PEN"}'
)$q$,'42501','Recurrence unavailable','Other owner cannot write a resolution');
SELECT ok(NOT (public.pull_financial_changes_v1()->'changes') @> '[{"payload":{"resolution":{"status":"ATTENDED"}}}]',
  'Other owner does not receive attendance');
SELECT * FROM finish();
ROLLBACK;
