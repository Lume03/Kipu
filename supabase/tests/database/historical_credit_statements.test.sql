BEGIN;
SET LOCAL search_path = public, extensions;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT plan(52);

INSERT INTO auth.users(id,email) VALUES
 ('a9130000-0000-4000-8000-000000000001','statements-owner@kipu.test'),
 ('a9130000-0000-4000-8000-000000000002','statements-other@kipu.test');
INSERT INTO public.accounts(id,user_id,name,account_type,currency_code,opened_at)
VALUES ('a9130000-0000-4000-8000-000000000010','a9130000-0000-4000-8000-000000000001',
 'Statement liability','CREDIT_LIABILITY','PEN','2026-07-01T17:00:00Z');
INSERT INTO public.cards(id,user_id,account_id,alias,network,last4,is_credit,currency_code,issuer,closing_day,due_day,credit_limit_minor,created_at)
VALUES ('a9130000-0000-4000-8000-000000000011','a9130000-0000-4000-8000-000000000001',
 'a9130000-0000-4000-8000-000000000010','Statement card','VISA','1000',true,'PEN','BCP',26,19,200000,'2026-07-01T17:00:00Z');
INSERT INTO public.categories(id,user_id,name,origin,category_type)
VALUES ('a9130000-0000-4000-8000-000000000012','a9130000-0000-4000-8000-000000000001','Statement expense','CUSTOM','EXPENSE');

CREATE FUNCTION pg_temp.statement_command(p_number integer DEFAULT 3) RETURNS jsonb LANGUAGE sql AS $$
 SELECT jsonb_build_object('contract_version',3,'idempotency_key',md5('statement-operation-'||p_number)::uuid,'request_hash','synthetic',
    'transaction',jsonb_build_object('id','a9130000-0000-4000-8000-000000000013','card_id','a9130000-0000-4000-8000-000000000011',
        'category_id','a9130000-0000-4000-8000-000000000012','merchant_provisional_text','Synthetic store',
        'currency_code','PEN','type','EXPENSE','operation_kind',CASE WHEN p_number=3 THEN 'CARD_PURCHASE' ELSE 'STATEMENT_INSTALLMENT' END,
        'statement_historical',p_number=3,'occurred_at','2026-03-22T17:00:00Z','installment_count',6,'amount_minor',60000,
        'purchase_type','INSTALLMENTS','financing','WITH_INTEREST','tea_bps',9189,'rate_source','USER_ENTERED',
        'statement_bill',jsonb_build_object('number',p_number,'closing_date',CASE WHEN p_number=3 THEN '2026-05-26' ELSE '2026-06-26' END,
            'due_date',CASE WHEN p_number=3 THEN '2026-06-19' ELSE '2026-07-19' END,'principal_minor',10000,
            'amount_minor',CASE WHEN p_number=3 THEN 12345 ELSE 12000 END,
            'interest_minor',CASE WHEN p_number=3 THEN 2345 ELSE 2000 END,'tea_bps',9189)))
$$;
GRANT EXECUTE ON FUNCTION pg_temp.statement_command(integer) TO authenticated;
SELECT ok(NOT has_function_privilege('anon','public.register_transaction_v1(jsonb)','EXECUTE'),'anonymous cannot register historical charges');

SET LOCAL request.jwt.claim.sub = 'a9130000-0000-4000-8000-000000000001';
SELECT is(internal.register_transaction_pre_statement_v1(pg_temp.statement_command())->'error'->>'code',
 'INVALID_CONTRACT_VERSION','a pre-migration backend refuses historical commands without posting them');
SET LOCAL ROLE authenticated;
SELECT is(public.register_transaction_v1(jsonb_set(pg_temp.statement_command(),'{contract_version}','1'))->'error'->>'code',
 'INVALID_CONTRACT_VERSION','historical imports require the versioned statement contract');
SELECT is(public.register_transaction_v1(pg_temp.statement_command())->>'status','APPLIED','historical third bill creates the purchase');
SELECT is(public.register_transaction_v1(pg_temp.statement_command())->>'status','DUPLICATE','historical command is retry safe');
SELECT is(public.register_transaction_v1(jsonb_set(pg_temp.statement_command(),'{transaction,amount_minor}','60001'))->>'status',
 'CONFLICT','same key with different content conflicts');
SELECT is((SELECT count(*) FROM public.transactions WHERE statement_historical),1::bigint,'owner sees the movement in history');
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id='a9130000-0000-4000-8000-000000000011'),
 0::numeric,'historical pending installments leave card debt unchanged');
SELECT is((SELECT count(*) FROM public.credit_installments WHERE statement_billed_at IS NOT NULL),3::bigint,'earlier installments are billed');
SELECT is((SELECT count(*) FROM public.credit_installments WHERE statement_amount_verified),1::bigint,'only the quote from the bank is verified');
SELECT is((SELECT interest_minor FROM public.credit_installments WHERE statement_amount_verified),2345::bigint,'the bill keeps the exact bank interest');
SELECT is(public.register_transaction_v1(pg_temp.statement_command(4))->>'status','APPLIED','a later statement reconciles the same purchase');
SELECT is(public.register_transaction_v1(pg_temp.statement_command(4))->>'status','DUPLICATE','a later statement is retry safe');
SELECT is((SELECT sum(principal_minor)::bigint FROM public.credit_installments),60000::bigint,'schedule preserves principal after reconciliation');
SELECT is((SELECT count(*) FROM public.credit_installments WHERE statement_billed_at IS NOT NULL),4::bigint,'later statement bills the next installment');
SELECT is(public.register_transaction_v1(jsonb_set(jsonb_set(pg_temp.statement_command(4),'{idempotency_key}',
 to_jsonb(md5('bad-statement-amount')::uuid)), '{transaction,statement_bill,amount_minor}','12001'))->>'status',
 'REJECTED','inconsistent amounts are rejected');

CREATE FUNCTION pg_temp.capitalized_bill(p_principal bigint DEFAULT 50000) RETURNS jsonb LANGUAGE sql AS $$
 SELECT jsonb_set(pg_temp.statement_command(5),'{transaction,statement_bill}',
  jsonb_build_object('number',5,'closing_date','2026-07-26','principal_minor',p_principal,
    'interest_minor',400,'amount_minor',p_principal+400,'tea_bps',9000))
 || jsonb_build_object('idempotency_key',md5('statement-capitalized-' || p_principal)::uuid)
$$;
SELECT is(public.register_transaction_v1(pg_temp.capitalized_bill())->>'status','APPLIED','capitalized principal can exceed the printed price');
SELECT is((SELECT principal_minor+interest_minor FROM public.credit_installments
 WHERE transaction_id='a9130000-0000-4000-8000-000000000013' AND installment_number=5 AND statement_amount_verified),
 50400::bigint,'capitalized bill retains all of the bank amount');
SELECT is((SELECT sum(principal_minor)::bigint FROM public.credit_installments
 WHERE transaction_id='a9130000-0000-4000-8000-000000000013'),70000::bigint,'remaining principal estimates have a zero floor');
SELECT is((SELECT tea_bps FROM public.credit_installments
 WHERE transaction_id='a9130000-0000-4000-8000-000000000013' AND installment_number=4),9189,
 'later bills preserve earlier verified terms');
SELECT is(public.register_transaction_v1(pg_temp.capitalized_bill(50001))->'error'->>'code',
 'STATEMENT_INSTALLMENT_MISMATCH','a different amount for a verified bill is rejected');

CREATE FUNCTION pg_temp.statement_refund() RETURNS jsonb LANGUAGE sql AS $$
 SELECT jsonb_build_object('contract_version',3,'idempotency_key',md5('statement-refund')::uuid,'request_hash','synthetic',
    'transaction',jsonb_build_object('id','a9130000-0000-4000-8000-000000000014','card_id','a9130000-0000-4000-8000-000000000011',
        'refund_purchase_id','a9130000-0000-4000-8000-000000000013','currency_code','PEN','type','INCOME','operation_kind','REFUND',
        'statement_historical',true,'occurred_at','2026-04-21T17:00:00Z','installment_count',1,'amount_minor',2500))
$$;
SELECT is(public.register_transaction_v1(pg_temp.statement_refund())->>'status','APPLIED','historical refunds link to their historical purchase');
SELECT is((SELECT count(*) FROM public.transaction_links WHERE link_type='REFUND'),1::bigint,'refund linkage is persisted');
SELECT is(public.register_transaction_v1(pg_temp.statement_refund())->>'status','DUPLICATE','historical refund retry does not recreate the link');

CREATE FUNCTION pg_temp.current_purchase() RETURNS jsonb LANGUAGE sql AS $$
 SELECT (pg_temp.statement_command() || jsonb_build_object('idempotency_key',md5('statement-current')::uuid))
    || jsonb_build_object('transaction',(pg_temp.statement_command()->'transaction') ||
        jsonb_build_object('id','a9130000-0000-4000-8000-000000000015','occurred_at','2026-07-02T17:00:00Z','statement_historical',false,
            'statement_bill',(pg_temp.statement_command()->'transaction'->'statement_bill') ||
                jsonb_build_object('number',1,'closing_date','2026-07-26','due_date','2026-08-19')))
$$;
SELECT is(public.register_transaction_v1(pg_temp.current_purchase())->>'status','APPLIED','post-opening purchase still adds to the live ledger');
SELECT is(public.register_transaction_v1(pg_temp.current_purchase())->>'status','DUPLICATE','post-opening bill and purchase retry together');
RESET ROLE;
INSERT INTO public.categories(id,user_id,name,origin,category_type)
VALUES ('a9130000-0000-4000-8000-000000000018','a9130000-0000-4000-8000-000000000001','Statement income','CUSTOM','INCOME');
SET LOCAL ROLE authenticated;
SELECT throws_ok($query$
 SELECT public.register_transaction_v1(jsonb_set(jsonb_set(jsonb_set(pg_temp.current_purchase(),'{idempotency_key}',
   to_jsonb(md5('statement-live-integrity')::uuid)), '{transaction,id}','"a9130000-0000-4000-8000-000000000019"'),
   '{transaction,category_id}','"a9130000-0000-4000-8000-000000000018"'))
$query$, '23514', NULL, 'a delegated live purchase preserves the category integrity SQLSTATE');
SELECT ok((SELECT used_credit_minor > 60000 FROM public.v_credit_summary WHERE card_id='a9130000-0000-4000-8000-000000000011'),
 'only the post-opening purchase contributes to debt');

CREATE FUNCTION pg_temp.manual_plan(p_link boolean DEFAULT false) RETURNS jsonb LANGUAGE sql AS $$
 SELECT (pg_temp.current_purchase() || jsonb_build_object('idempotency_key',md5('statement-manual-'||p_link)::uuid,
     'contract_version',CASE WHEN p_link THEN 3 ELSE 1 END))
    || jsonb_build_object('transaction',
        ((pg_temp.current_purchase()->'transaction') || jsonb_build_object(
            'id','a9130000-0000-4000-8000-000000000016',
            'operation_kind',CASE WHEN p_link THEN 'STATEMENT_INSTALLMENT' ELSE 'CARD_PURCHASE' END,
            'financing',CASE WHEN p_link THEN 'WITH_INTEREST' ELSE 'INTEREST_FREE' END))
        - CASE WHEN p_link THEN ARRAY[]::text[] ELSE ARRAY['statement_bill','tea_bps','rate_source'] END)
$$;
SELECT is(public.register_transaction_v1(pg_temp.manual_plan())->>'status','APPLIED','manual interest-free plan uses the existing registration path');
SELECT is(public.register_transaction_v1(pg_temp.manual_plan(true))->>'status','APPLIED','manual plan can adopt confirmed bank terms');
SELECT ok((SELECT bool_and(tea_bps=9189 AND interest_minor>0) FROM public.credit_installments
 WHERE transaction_id='a9130000-0000-4000-8000-000000000016'), 'later installments estimate interest from the confirmed rate');
SELECT is(public.register_transaction_v1((pg_temp.statement_command() ||
    jsonb_build_object('idempotency_key',md5('statement-foreign')::uuid))
    || jsonb_build_object('transaction',(pg_temp.statement_command()->'transaction') ||
        jsonb_build_object('id','a9130000-0000-4000-8000-000000000017','currency_code','USD')))->>'status',
 'APPLIED','foreign-currency historical schedules are recorded without changing the card currency');
SELECT is((SELECT currency_code::text FROM public.transactions WHERE id='a9130000-0000-4000-8000-000000000017'),
 'USD','the analysis movement retains the original currency');

SET LOCAL request.jwt.claim.sub = 'a9130000-0000-4000-8000-000000000002';
SELECT is((SELECT count(*) FROM public.transactions WHERE statement_historical),0::bigint,'another owner cannot read statement history');
SELECT is(public.register_transaction_v1(pg_temp.statement_command(4))->>'status','REJECTED','another owner cannot update an installment');
RESET ROLE;
SELECT is((SELECT count(*) FROM internal.ledger_entries
 WHERE transaction_id IN ('a9130000-0000-4000-8000-000000000013','a9130000-0000-4000-8000-000000000014','a9130000-0000-4000-8000-000000000017')),
 0::bigint,'historical movements have no ledger entries');
SELECT is((SELECT count(*) FROM internal.ledger_entries WHERE transaction_id='a9130000-0000-4000-8000-000000000015'),
 1::bigint,'a post-opening purchase has its normal liability posting');
SELECT is((SELECT count(*) FROM internal.ledger_entries WHERE transaction_id='a9130000-0000-4000-8000-000000000016'),
 1::bigint,'updating a manual plan preserves its principal posting');
SELECT ok((SELECT (payload->>'statement_historical')::boolean AND jsonb_array_length(payload->'installments')=6 FROM internal.sync_changes
 WHERE entity_id='a9130000-0000-4000-8000-000000000013' AND entity_type='TRANSACTION' ORDER BY revision DESC LIMIT 1),
 'the pull feed carries the historical flag and full schedule');

CREATE FUNCTION pg_temp.opening_card(p_currency text, p_debt bigint) RETURNS jsonb LANGUAGE sql AS $$
 SELECT jsonb_build_object('type','CREDIT','currency',p_currency,'network','VISA','issuer','BCP',
   'last_four_digits','0550','credit_limit_minor_units',100000,'billing_day',26,'due_day',19,
   'card_id',md5('opening-card:'||p_currency)::uuid,'operation_id',md5('opening-operation:'||p_currency)::uuid,
   'account_id',internal.credit_liability_identity_v1('account','a9130000-0000-4000-8000-000000000001',
       md5('opening-card:'||p_currency)::uuid),
   'payload_hash','test','opened_at','2026-07-01T17:00:00Z','opening_debt_minor',p_debt)
$$;
CREATE TEMP TABLE opening_commands AS SELECT * FROM (VALUES
 ('PEN',pg_temp.opening_card('PEN',25000)),('USD',pg_temp.opening_card('USD',3400))) AS t(currency,command);
GRANT SELECT ON opening_commands TO authenticated;
INSERT INTO public.accounts(id,user_id,name,account_type,currency_code,initial_balance_minor_units,opened_at,preset_id)
VALUES ('a9130000-0000-4000-8000-000000000020','a9130000-0000-4000-8000-000000000001',
 'Opening test savings','SAVINGS','PEN',50000,'2026-07-01T17:00:00Z','BCP');
INSERT INTO public.financial_movements(id,operation_id,user_id,kind,amount_minor_units,currency,
    account_id,opening_account_id,effective_at)
VALUES (md5('opening-test-savings-fact')::uuid,md5('opening-test-savings-op')::uuid,
    'a9130000-0000-4000-8000-000000000001','OPENING',50000,'PEN',
    'a9130000-0000-4000-8000-000000000020','a9130000-0000-4000-8000-000000000020','2026-07-01T17:00:00Z');

SET LOCAL request.jwt.claim.sub = 'a9130000-0000-4000-8000-000000000001';
SET LOCAL ROLE authenticated;
SELECT is(public.register_card_with_opening_v1(command)->>'status','APPLIED','PEN liability opens atomically') FROM opening_commands WHERE currency='PEN';
SELECT is(public.register_card_with_opening_v1(command)->>'status','APPLIED','USD liability opens atomically') FROM opening_commands WHERE currency='USD';
SELECT is(public.register_card_with_opening_v1(command)->>'status','APPLIED','retry returns the original card receipt') FROM opening_commands WHERE currency='PEN';
SELECT is((SELECT count(*) FROM public.financial_movements m JOIN opening_commands o ON m.opening_account_id=(o.command->>'account_id')::uuid
    WHERE m.kind='OPENING' AND m.effective_at='2026-07-01T17:00:00Z'),2::bigint,'one opening fact per liability on the creation date');
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=md5('opening-card:PEN')::uuid),
    25000::numeric,'PEN debt includes its own opening');
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=md5('opening-card:USD')::uuid),
    3400::numeric,'USD debt remains independently denominated');
SELECT throws_ok($query$
  SELECT public.set_instrument_archived_v1(jsonb_build_object(
    'operation_id',md5('opening-archive')::uuid,'instrument_id',md5('opening-card:USD')::uuid,
    'instrument_type','CARD','is_archived',true))
$query$,'P0001','CARD_HAS_OUTSTANDING_DEBT: Debes liquidar la deuda de la tarjeta antes de archivarla.',
  'a card with only opening debt cannot be archived');
SELECT is(public.record_credit_opening_adjustment_v1(jsonb_build_object(
    'operation_id',md5('credit-opening-adjustment')::uuid,'account_id',command->>'account_id',
    'reversal_movement_id',md5('credit-opening-reversal')::uuid,'adjustment_movement_id',md5('credit-opening-new')::uuid,
    'new_amount_minor_units',20000,'new_effective_at','2026-07-01T17:00:00Z'))->>'status',
    'APPLIED','an explicit adjustment replaces the effective opening') FROM opening_commands WHERE currency='PEN';
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=md5('opening-card:PEN')::uuid),
    20000::numeric,'the adjustment changes the debt by the opening delta');
SELECT is(public.allocate_credit_payment_v1(jsonb_build_object('contract_version',1,
    'idempotency_key',md5('opening-card-payment')::uuid,'request_hash','test',
    'transaction',jsonb_build_object('id',md5('opening-payment-tx')::uuid,'type','TRANSFER',
        'operation_kind','CARD_PAYMENT','card_id',md5('opening-card:PEN')::uuid,'currency_code','PEN',
        'source_account_id','a9130000-0000-4000-8000-000000000020','amount_minor',5000,
        'occurred_at','2026-07-02T17:00:00Z')))->>'status',
    'APPLIED','opening debt can be paid with no installment allocations');
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=md5('opening-card:PEN')::uuid),
    15000::numeric,'payment reduces opening debt exactly once');
RESET ROLE;
SELECT is((SELECT sum(signed_amount_minor)::bigint FROM internal.ledger_entries le JOIN opening_commands o
    ON le.account_id=(o.command->>'account_id')::uuid WHERE o.currency='PEN'), -15000::bigint,
    'opening, adjustment and payment produce a net liability posting');
SELECT ok((SELECT jsonb_array_length(sc.payload->'opening_movements')=3 FROM internal.sync_changes sc
    JOIN opening_commands o ON sc.entity_id=(o.command->>'account_id')::uuid
    WHERE o.currency='PEN' AND sc.entity_type='ACCOUNT' ORDER BY sc.revision DESC LIMIT 1),
    'the pull feed carries the full opening adjustment chain');

SELECT * FROM finish();
ROLLBACK;

