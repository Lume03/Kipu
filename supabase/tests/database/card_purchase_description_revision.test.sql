BEGIN;
SELECT no_plan();

INSERT INTO auth.users(id,email) VALUES
 ('a9500000-0000-4000-8000-000000000001','purchase-description@kipu.test'),
 ('a9500000-0000-4000-8000-000000000002','other-description@kipu.test');
INSERT INTO public.accounts(id,user_id,name,account_type,currency_code)
VALUES (internal.credit_liability_identity_v1('account','a9500000-0000-4000-8000-000000000001','a9500000-0000-4000-8000-000000000003'),
 'a9500000-0000-4000-8000-000000000001','QA Liability','CREDIT_LIABILITY','PEN');
INSERT INTO public.cards(id,user_id,creation_operation_id,network,alias,last4,is_credit,
 credit_limit_minor,closing_day,due_day,account_id,currency_code,issuer)
SELECT 'a9500000-0000-4000-8000-000000000003',user_id,'a9500000-0000-4000-8000-000000000004',
 'VISA','QA Compra','4040',true,200000,20,10,id,'PEN','BCP'
FROM public.accounts WHERE name='QA Liability' AND user_id='a9500000-0000-4000-8000-000000000001';
INSERT INTO public.categories(id,user_id,name,origin,category_type) VALUES
 ('a9500000-0000-4000-8000-000000000005','a9500000-0000-4000-8000-000000000001','Categoría inicial','CUSTOM','EXPENSE'),
 ('a9500000-0000-4000-8000-000000000006','a9500000-0000-4000-8000-000000000001','Categoría corregida','CUSTOM','EXPENSE'),
 ('a9500000-0000-4000-8000-000000000007','a9500000-0000-4000-8000-000000000002','Categoría ajena','CUSTOM','EXPENSE');
SET LOCAL request.jwt.claim.sub='a9500000-0000-4000-8000-000000000001';

CREATE TEMP TABLE purchase_fixture(id uuid PRIMARY KEY, installments int);
INSERT INTO purchase_fixture VALUES
 ('a9500000-0000-4000-8000-000000000011',1),
 ('a9500000-0000-4000-8000-000000000012',3);
SELECT is(public.register_transaction_v1(jsonb_build_object(
 'contract_version',1,'idempotency_key',id,'request_hash','purchase-description-'||id,
 'transaction',jsonb_build_object('id',id,'type','EXPENSE','operation_kind','CARD_PURCHASE',
  'amount_minor',1200,'currency_code','PEN','card_id','a9500000-0000-4000-8000-000000000003',
  'category_id','a9500000-0000-4000-8000-000000000005','merchant_provisional_text','Comercio inicial',
  'occurred_at','2026-09-20T12:00:00Z','installment_count',installments,
  'rounding_policy','FIRST_INSTALLMENT_RESIDUAL','interest_mode','NONE')
))->>'status','APPLIED','register real purchase with '||installments||' installment(s)')
FROM purchase_fixture;

CREATE TEMP TABLE before_transaction AS SELECT t.* FROM public.transactions t JOIN purchase_fixture f USING(id);
CREATE TEMP TABLE before_installment AS SELECT i.* FROM public.credit_installments i JOIN purchase_fixture f ON f.id=i.transaction_id;
CREATE TEMP TABLE before_ledger AS SELECT l.* FROM internal.ledger_entries l JOIN purchase_fixture f ON f.id=l.transaction_id;
CREATE TEMP TABLE before_card AS SELECT c.* FROM public.cards c WHERE c.id='a9500000-0000-4000-8000-000000000003';
CREATE TEMP TABLE before_debt AS SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=(SELECT id FROM before_card);

CREATE FUNCTION pg_temp.make_purchase_revision(p_tx uuid,p_patch jsonb DEFAULT '{}'::jsonb)
RETURNS jsonb LANGUAGE sql AS $$
 WITH command AS (
  SELECT jsonb_build_object('contract_version',1,'command_type','REVISE_TRANSACTION',
   'idempotency_key',extensions.gen_random_uuid(),'transaction_id',p_tx,'expected_revision',1,
   'depends_on_command_id',NULL,'reason',NULL,'revised_payload',jsonb_build_object(
    'type','EXPENSE','operation_kind','CARD_PURCHASE','amount_minor',1200,'currency_code','PEN',
    'source_account_id',NULL,'destination_account_id',NULL,'category_id','a9500000-0000-4000-8000-000000000006',
    'merchant_id',NULL,'merchant_provisional_text','Comercio corregido',
    'occurred_at','2026-09-20T12:00:00Z','note','Nota corregida') || p_patch) AS body
 )
 SELECT body || jsonb_build_object('request_hash',internal.movement_revision_hash_v1(body)) FROM command;
$$;

SELECT is(public.revise_transaction_v1(pg_temp.make_purchase_revision(
 'a9500000-0000-4000-8000-000000000011',patch))#>>'{error,code}',reason,label)
FROM (VALUES
 ('{"amount_minor":1201}'::jsonb,'IMMUTABLE_CREDIT_PURCHASE','keeps the purchase amount'),
 ('{"occurred_at":"2026-09-21T12:00:00Z"}','IMMUTABLE_CREDIT_PURCHASE','keeps the billing date'),
 ('{"source_account_id":"a9500000-0000-4000-8000-000000000008"}','IMMUTABLE_CREDIT_PURCHASE','keeps the purchase account'),
 ('{"card_id":"a9500000-0000-4000-8000-000000000008"}','INVALID_PAYLOAD','card is outside the editable contract'),
 ('{"installment_count":7}','INVALID_PAYLOAD','installments are outside the editable contract'),
 ('{"category_id":"a9500000-0000-4000-8000-000000000007"}','INVALID_REFERENCE','requires the owner category')
) AS denied(patch,reason,label);

CREATE TEMP TABLE revisions_to_apply AS SELECT id,pg_temp.make_purchase_revision(id) AS body FROM purchase_fixture;
GRANT SELECT ON revisions_to_apply TO authenticated;
SET LOCAL ROLE authenticated;
SELECT is(public.revise_transaction_v1(body)->>'status','APPLIED','descriptive edit is accepted') FROM revisions_to_apply;
SELECT is(public.revise_transaction_v1(body)->>'status','DUPLICATE','replay is idempotent') FROM revisions_to_apply;
SELECT is(public.revise_transaction_v1(body)->'ledger_effects','[]'::jsonb,'revision produces no ledger effects') FROM revisions_to_apply;
RESET ROLE;

SELECT is(t.revision,b.revision+1,'revision is advanced for card purchase')
FROM public.transactions t JOIN before_transaction b USING(id);
SELECT is(t.category_id,'a9500000-0000-4000-8000-000000000006'::uuid,'category changes')
FROM public.transactions t JOIN before_transaction b USING(id);
SELECT ok(t.notes='Nota corregida' AND t.merchant_provisional_text='Comercio corregido','merchant and note change')
FROM public.transactions t JOIN before_transaction b USING(id);
SELECT is(to_jsonb(t)-ARRAY['category_id','notes','merchant_provisional_text','merchant_service_id','revision','updated_at'],
          to_jsonb(b)-ARRAY['category_id','notes','merchant_provisional_text','merchant_service_id','revision','updated_at'],
          'financial identity and status are unchanged')
FROM public.transactions t JOIN before_transaction b USING(id);
SELECT results_eq(
 $$SELECT to_jsonb(i) FROM public.credit_installments i JOIN purchase_fixture f ON f.id=i.transaction_id ORDER BY i.id$$,
 $$SELECT to_jsonb(i) FROM before_installment i ORDER BY i.id$$,'installments and cycle dates stay byte-equivalent');
SELECT results_eq(
 $$SELECT to_jsonb(l) FROM internal.ledger_entries l JOIN purchase_fixture f ON f.id=l.transaction_id ORDER BY l.id$$,
 $$SELECT to_jsonb(l) FROM before_ledger l ORDER BY l.id$$,'ledger entries stay byte-equivalent');
SELECT is((SELECT to_jsonb(c) FROM public.cards c JOIN before_card b USING(id)),
 (SELECT to_jsonb(b) FROM before_card b),'card identity and revision are unchanged');
SELECT is((SELECT used_credit_minor FROM public.v_credit_summary WHERE card_id=(SELECT id FROM before_card)),
 (SELECT used_credit_minor FROM before_debt),'outstanding debt is unchanged');
SELECT is((SELECT count(*) FROM public.transaction_revisions r JOIN purchase_fixture f ON f.id=r.transaction_id
 WHERE r.command_type='REVISE_TRANSACTION' AND r.revision_number=2),2::bigint,'both edits appear in the audit');
SELECT is((SELECT count(*) FROM internal.sync_changes s JOIN purchase_fixture f ON f.id=s.entity_id
 WHERE s.entity_type='TRANSACTION' AND s.revision=2),2::bigint,'both edits are emitted for sync');
SELECT * FROM finish();
ROLLBACK;
