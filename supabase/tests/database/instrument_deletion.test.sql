BEGIN;
SELECT plan(12);

INSERT INTO auth.users(id,email) VALUES
  ('54d10000-0000-0000-0000-000000000001','instrument-owner@kipu.test'),
  ('54d10000-0000-0000-0000-000000000002','instrument-other@kipu.test');

INSERT INTO public.accounts(id,user_id,creation_operation_id,name,account_type,currency_code,preset_id,initial_balance_minor_units)
VALUES
  ('54d20000-0000-0000-0000-000000000001','54d10000-0000-0000-0000-000000000001','54d30000-0000-0000-0000-000000000001','Opening only','BANK','PEN','BCP',500),
  ('54d20000-0000-0000-0000-000000000002','54d10000-0000-0000-0000-000000000001','54d30000-0000-0000-0000-000000000002','Movement history','BANK','PEN','BCP',0),
  ('54d20000-0000-0000-0000-000000000003','54d10000-0000-0000-0000-000000000001','54d30000-0000-0000-0000-000000000003','Affiliated bank','BANK','PEN','BCP',0);

INSERT INTO public.accounts(id,user_id,creation_operation_id,name,account_type,currency_code,preset_id,linked_account_id)
VALUES ('54d20000-0000-0000-0000-000000000004','54d10000-0000-0000-0000-000000000001',
  '54d30000-0000-0000-0000-000000000004','Wallet','WALLET','PEN','YAPE','54d20000-0000-0000-0000-000000000003');

INSERT INTO public.financial_movements(id,user_id,operation_id,kind,amount_minor_units,currency,account_id,opening_account_id)
VALUES ('54d40000-0000-0000-0000-000000000001','54d10000-0000-0000-0000-000000000001',
  '54d30000-0000-0000-0000-000000000001','OPENING',500,'PEN',
  '54d20000-0000-0000-0000-000000000001','54d20000-0000-0000-0000-000000000001');

INSERT INTO public.cards(id,user_id,account_id,alias,last4,network,currency_code,issuer)
VALUES
  ('54d50000-0000-0000-0000-000000000001','54d10000-0000-0000-0000-000000000001',
   '54d20000-0000-0000-0000-000000000002','Used card','3412','VISA','PEN','BCP'),
  ('54d50000-0000-0000-0000-000000000002','54d10000-0000-0000-0000-000000000001',
   '54d20000-0000-0000-0000-000000000002','Unused card','3413','VISA','PEN','BCP');

INSERT INTO public.transactions(id,user_id,account_id,card_id,transaction_type,amount_minor,currency_code)
VALUES ('54d60000-0000-0000-0000-000000000001','54d10000-0000-0000-0000-000000000001',
  '54d20000-0000-0000-0000-000000000002','54d50000-0000-0000-0000-000000000001','INCOME',100,'PEN');

CREATE FUNCTION pg_temp.delete_instrument(p_id uuid,p_operation uuid,p_type text DEFAULT 'ACCOUNT')
RETURNS jsonb LANGUAGE sql AS $$
  SELECT public.delete_financial_instrument_v1(jsonb_build_object(
    'operation_id',p_operation,'instrument_id',p_id,'instrument_type',p_type))
$$;

GRANT EXECUTE ON FUNCTION pg_temp.delete_instrument(uuid,uuid,text) TO authenticated;

SET LOCAL ROLE authenticated;
SET LOCAL "request.jwt.claim.sub" = '54d10000-0000-0000-0000-000000000002';
SELECT is(pg_temp.delete_instrument('54d20000-0000-0000-0000-000000000001','54d70000-0000-0000-0000-000000000001')->>'error',
  'INSTRUMENT_NOT_FOUND','Another owner cannot delete the account');
SET LOCAL "request.jwt.claim.sub" = '54d10000-0000-0000-0000-000000000001';

SELECT is(pg_temp.delete_instrument('54d20000-0000-0000-0000-000000000003','54d70000-0000-0000-0000-000000000002')->>'error',
  'ACCOUNT_HAS_ACTIVE_AFFILIATED_WALLETS','An active affiliated wallet blocks bank deletion');
SELECT is(pg_temp.delete_instrument('54d20000-0000-0000-0000-000000000001','54d70000-0000-0000-0000-000000000003')->>'delete_outcome',
  'PHYSICAL','A registration opening does not count as history');
SELECT is(pg_temp.delete_instrument('54d20000-0000-0000-0000-000000000001','54d70000-0000-0000-0000-000000000003')->>'delete_outcome',
  'PHYSICAL','Repeating the operation returns its stored result');
SELECT is(pg_temp.delete_instrument('54d50000-0000-0000-0000-000000000002','54d70000-0000-0000-0000-000000000004','CARD')->>'delete_outcome',
  'PHYSICAL','The unused card is physically deleted independently of its parent');
SELECT is(pg_temp.delete_instrument('54d50000-0000-0000-0000-000000000001','54d70000-0000-0000-0000-000000000005','CARD')->>'delete_outcome',
  'HIDDEN','Server history preserves a used card');
SELECT is(pg_temp.delete_instrument('54d20000-0000-0000-0000-000000000002','54d70000-0000-0000-0000-000000000006')->>'delete_outcome',
  'HIDDEN','Server history preserves a used account');

SELECT throws_ok($$
  SELECT public.set_instrument_archived_v1('{"operation_id":"54d70000-0000-0000-0000-000000000007",
    "instrument_id":"54d50000-0000-0000-0000-000000000001","instrument_type":"CARD","is_archived":false}')
$$,'P0001','INSTRUMENT_ALREADY_DELETED','A hidden card cannot be reactivated');

SELECT ok(EXISTS(SELECT 1 FROM jsonb_array_elements(public.pull_financial_changes_v1(1,0,500)->'changes') c
  WHERE c->>'entity_id'='54d20000-0000-0000-0000-000000000001' AND c->>'operation'='DELETE'),
  'Pull emits a physical account deletion');
SELECT ok(EXISTS(SELECT 1 FROM jsonb_array_elements(public.pull_financial_changes_v1(1,0,500)->'changes') c
  WHERE c->>'entity_id'='54d50000-0000-0000-0000-000000000001' AND c->>'operation'='UPSERT'
    AND c->'payload'->>'deleted_at' IS NOT NULL),
  'Pull emits the hidden card snapshot for another device');

RESET ROLE;
SELECT ok(NOT EXISTS(SELECT 1 FROM internal.ledger_entries WHERE account_id='54d20000-0000-0000-0000-000000000001'),
  'Physical deletion cleans up the opening ledger');
SELECT ok(EXISTS(SELECT 1 FROM public.transactions t JOIN public.accounts a ON a.id=t.account_id
  JOIN public.cards c ON c.id=t.card_id WHERE t.id='54d60000-0000-0000-0000-000000000001'
    AND a.name='Movement history' AND c.alias='Used card'),
  'The historical movement still resolves the account and card names');

SELECT * FROM finish();
ROLLBACK;
