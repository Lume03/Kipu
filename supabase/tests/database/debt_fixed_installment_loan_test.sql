BEGIN;
SELECT plan(24);

INSERT INTO auth.users (id, email) VALUES
    ('71000000-0000-4000-8000-000000000001', 'owner@fixed-debt.kipu.test'),
    ('71000000-0000-4000-8000-000000000002', 'other@fixed-debt.kipu.test');
INSERT INTO public.accounts (id, user_id, name, account_type, currency_code, preset_id) VALUES
    ('71000000-0000-4000-8000-000000000003', '71000000-0000-4000-8000-000000000001', 'Yape', 'SAVINGS', 'PEN', 'GENERIC');
INSERT INTO public.categories (id, user_id, name, category_type, origin, is_active) VALUES
    ('71000000-0000-4000-8000-000000000004', '71000000-0000-4000-8000-000000000001', 'Interés', 'EXPENSE', 'CUSTOM', true);

CREATE TEMP TABLE fixed_loan_request AS
SELECT '{
    "contract_version": 1,
    "operation_id": "71000000-0000-4000-8000-000000000005",
    "event_id": "71000000-0000-4000-8000-000000000006",
    "debt_id": "71000000-0000-4000-8000-000000000007",
    "obligation_type": "PAYABLE",
    "counterparty_name": "Yape Crédito",
    "total_minor": 74557,
    "currency_code": "PEN",
    "opened_on": "2026-11-25",
    "opening_mode": "HISTORICAL",
    "due_date": "2026-12-15",
    "reminder_lead_days": 1,
    "fixed_loan": {
        "original_principal_minor": 200000,
        "fixed_payment_minor": 26844,
        "periodic_rate": 0.03955433456478351,
        "installment_count": 9,
        "previously_paid": 6,
        "frequency": "MONTHLY",
        "installments": [
            {"id": "71000000-0000-4000-8000-000000000008", "installment_number": 7,
             "due_date": "2026-12-15", "principal_minor": 23895, "interest_minor": 2949},
            {"id": "71000000-0000-4000-8000-000000000009", "installment_number": 8,
             "due_date": "2027-01-15", "principal_minor": 24840, "interest_minor": 2004},
            {"id": "71000000-0000-4000-8000-000000000010", "installment_number": 9,
             "due_date": "2027-02-15", "principal_minor": 25822, "interest_minor": 1021}
        ]
    }
}'::jsonb || jsonb_build_object('request_hash', repeat('a', 64)) AS body;
GRANT SELECT ON fixed_loan_request TO authenticated;

SELECT ok(NOT has_function_privilege('anon', 'public.open_fixed_debt_v1(jsonb)', 'EXECUTE'), 'only authenticated clients can call the fixed-loan RPC');

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '71000000-0000-4000-8000-000000000001', true);

SELECT is((SELECT public.open_fixed_debt_v1(body)->>'status' FROM fixed_loan_request), 'APPLIED', 'opens historical fixed loan');
SELECT is((SELECT public.open_fixed_debt_v1(body)->>'status' FROM fixed_loan_request), 'DUPLICATE', 'the same command does not add rows');
SELECT throws_ok($$ SELECT public.open_fixed_debt_v1(jsonb_set(body, '{fixed_loan,periodic_rate}', '0.05')) FROM fixed_loan_request $$,
    'P0001', 'IDEMPOTENCY_KEY_REUSED', 'terms participate in idempotency');
SELECT is((SELECT jsonb_build_array(total_minor, original_loan_principal_minor, fixed_payment_minor, loan_installment_count, loan_previously_paid)
    FROM public.debts WHERE counterparty_name = 'Yape Crédito'), '[74557,200000,26844,9,6]'::jsonb, 'stores opening capital and original terms');
SELECT is((SELECT array_agg(installment_number::integer ORDER BY installment_number) FROM public.debt_installments),
    ARRAY[7, 8, 9], 'creates only pending contractual numbers');
SELECT is((SELECT sum(amount_minor) FROM public.debt_installments), 74557::numeric, 'pending capital totals exactly');
SELECT is((SELECT count(*) FROM public.transactions WHERE user_id = auth.uid()), 0::bigint, 'historical opening and planned interest do not move cash');

RESET ROLE;
SELECT is((SELECT array_agg((payload->>'planned_interest_minor')::integer ORDER BY (payload->>'installment_number')::integer)
    FROM internal.sync_changes WHERE user_id = '71000000-0000-4000-8000-000000000001' AND entity_type = 'DEBT_INSTALLMENT'),
    ARRAY[2949, 2004, 1021], 'publishes planned interest on installment snapshots');

SET LOCAL ROLE authenticated;
SELECT is(public.settle_debt_v1(jsonb_build_object(
    'contract_version', 1, 'operation_id', '71000000-0000-4000-8000-000000000011', 'request_hash', repeat('b', 64),
    'debt_id', '71000000-0000-4000-8000-000000000007', 'expected_revision', 1,
    'account_id', '71000000-0000-4000-8000-000000000003', 'interest_category_id', '71000000-0000-4000-8000-000000000004',
    'installment_id', '71000000-0000-4000-8000-000000000008', 'principal_minor', 23895,
    'interest_minor', 2949, 'occurred_at', now() - interval '1 second'
))->>'remaining_minor', '50662', 'paying the installment reduces only its principal');
SELECT is((SELECT jsonb_build_array(status, planned_interest_minor) FROM public.debt_installments WHERE installment_number = 7),
    '["PAID",2949]'::jsonb, 'payment marks the installment and preserves its plan');
SELECT is((SELECT amount_minor FROM public.transactions WHERE user_id = auth.uid() AND operation_kind = 'DEBT_AMORTIZATION'),
    2949::bigint, 'only confirmed interest becomes an operational expense');

-- Simulate a broken/cancelled schedule for installments 8 and 9 and verify recalculate_fixed_debt_schedule_v1 repairs them atomically
RESET ROLE;
UPDATE public.debt_installments SET status = 'CANCELLED', planned_interest_minor = NULL
WHERE debt_id = '71000000-0000-4000-8000-000000000007' AND installment_number IN (8, 9);
SET LOCAL ROLE authenticated;

SELECT is(public.recalculate_fixed_debt_schedule_v1(jsonb_build_object(
    'contract_version', 1,
    'operation_id', '71000000-0000-4000-8000-000000000019',
    'request_hash', repeat('d', 64),
    'debt_id', '71000000-0000-4000-8000-000000000007',
    'expected_revision', (SELECT revision FROM public.debts WHERE id = '71000000-0000-4000-8000-000000000007'),
    'total_minor', 74557,
    'due_date', '2027-01-15',
    'reminder_lead_days', 1,
    'fixed_loan', jsonb_build_object(
        'original_principal_minor', 200000,
        'fixed_payment_minor', 26844,
        'periodic_rate', 0.03955433456478351,
        'installment_count', 9,
        'previously_paid', 6,
        'frequency', 'MONTHLY',
        'installments', jsonb_build_array(
            jsonb_build_object('id', '71000000-0000-4000-8000-000000000009', 'installment_number', 8,
                'due_date', '2027-01-15', 'principal_minor', 24840, 'interest_minor', 2004),
            jsonb_build_object('id', '71000000-0000-4000-8000-000000000010', 'installment_number', 9,
                'due_date', '2027-02-15', 'principal_minor', 25822, 'interest_minor', 1021)
        )
    )
))->>'status', 'APPLIED', 'recalculate_fixed_debt_schedule_v1 repairs cancelled pending installments');
SELECT is((SELECT array_agg(status::text ORDER BY installment_number) FROM public.debt_installments WHERE debt_id = '71000000-0000-4000-8000-000000000007'),
    ARRAY['PAID', 'PENDING', 'PENDING'], 'keeps paid installment 7 and restores installments 8 and 9 to PENDING');
SELECT is((SELECT array_agg(planned_interest_minor::integer ORDER BY installment_number) FROM public.debt_installments WHERE debt_id = '71000000-0000-4000-8000-000000000007'),
    ARRAY[2949, 2004, 1021], 'restores planned interest breakdown on repaired installments');

-- A partially paid installment must not be overwritten or cancelled by recalculation.
SELECT public.settle_debt_v1(jsonb_build_object(
    'contract_version',1,'operation_id','71000000-0000-4000-8000-000000000021',
    'request_hash',repeat('e',64),'debt_id','71000000-0000-4000-8000-000000000007',
    'expected_revision',(SELECT revision FROM public.debts WHERE id='71000000-0000-4000-8000-000000000007'),
    'account_id','71000000-0000-4000-8000-000000000003',
    'installment_id','71000000-0000-4000-8000-000000000009',
    'principal_minor',100,'interest_minor',0,'occurred_at',now()-interval '1 second'));
RESET ROLE;
CREATE TEMP TABLE partial_before AS SELECT to_jsonb(i) AS row_data,
  (SELECT jsonb_agg(to_jsonb(e) ORDER BY e.id) FROM public.debt_events e WHERE e.installment_id=i.id) AS events
FROM public.debt_installments i WHERE id='71000000-0000-4000-8000-000000000009';
GRANT SELECT ON partial_before TO authenticated;
SET LOCAL ROLE authenticated;
SELECT throws_ok($$ SELECT public.recalculate_fixed_debt_schedule_v1(body || jsonb_build_object(
  'operation_id','71000000-0000-4000-8000-000000000020',
  'expected_revision',(SELECT revision FROM public.debts WHERE id='71000000-0000-4000-8000-000000000007'))) FROM fixed_loan_request $$,
  'P0001','PARTIAL_INSTALLMENT_RECALCULATION_UNSUPPORTED','partial installments reject recalculation explicitly');
SELECT ok((SELECT i.status='PARTIAL' AND to_jsonb(i)=p.row_data AND
  (SELECT jsonb_agg(to_jsonb(e) ORDER BY e.id) FROM public.debt_events e WHERE e.installment_id=i.id)=p.events
  FROM public.debt_installments i CROSS JOIN partial_before p WHERE i.id='71000000-0000-4000-8000-000000000009'),
  'rejected recalculation preserves partial installment and recorded payment');

SELECT throws_ok($$ SELECT public.open_fixed_debt_v1(
        (body - 'debt_id' - 'operation_id' - 'event_id') || jsonb_build_object(
            'debt_id', '71000000-0000-4000-8000-000000000012',
            'operation_id', '71000000-0000-4000-8000-000000000013',
            'event_id', '71000000-0000-4000-8000-000000000014',
            'total_minor', 74558
        )
    ) FROM fixed_loan_request $$,
    '22023', 'INVALID_FIXED_LOAN_SCHEDULE', 'rejects mismatched capital after validating opening');
SELECT is((SELECT count(*) FROM public.debts WHERE user_id = auth.uid()), 1::bigint, 'failed schedule rolls back the entire opening');

SELECT is(public.open_fixed_debt_v1('{
    "contract_version": 1,
    "operation_id": "71000000-0000-4000-8000-000000000015",
    "event_id": "71000000-0000-4000-8000-000000000016",
    "debt_id": "71000000-0000-4000-8000-000000000017",
    "obligation_type": "PAYABLE",
    "counterparty_name": "Nuevo préstamo",
    "total_minor": 5000,
    "currency_code": "PEN",
    "opened_on": "2026-11-25",
    "opening_mode": "NEW_CASH_FLOW",
    "account_id": "71000000-0000-4000-8000-000000000003",
    "due_date": "2026-12-15",
    "fixed_loan": {
        "original_principal_minor": 5000, "fixed_payment_minor": 5000, "periodic_rate": 0,
        "installment_count": 1, "previously_paid": 0, "frequency": "MONTHLY",
        "installments": [{"id": "71000000-0000-4000-8000-000000000018", "installment_number": 1,
            "due_date": "2026-12-15", "principal_minor": 5000, "interest_minor": 0}]
    }
}'::jsonb || jsonb_build_object('request_hash', repeat('c', 64)))->>'status',
    'APPLIED', 'a new loan also opens atomically with its schedule');
SELECT is((SELECT amount_minor FROM public.transactions WHERE id = '71000000-0000-4000-8000-000000000015'
    AND operation_kind = 'DEBT_DISBURSEMENT'), 5000::bigint, 'the new loan posts the full cash disbursement');
SELECT is((SELECT planned_interest_minor FROM public.debt_installments WHERE id = '71000000-0000-4000-8000-000000000018'),
    0::bigint, 'a no-interest loan preserves an explicit zero in its planned installment');

SELECT set_config('request.jwt.claim.sub', '71000000-0000-4000-8000-000000000002', true);
SELECT is((SELECT count(*) FROM public.debt_installments), 0::bigint, 'a second user cannot read the installments');
SELECT is((SELECT count(*) FROM public.debts), 0::bigint, 'a second user cannot read the loan terms');

SELECT * FROM finish();
ROLLBACK;
