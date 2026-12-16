package com.kipu.app.core.finance

/** Shared predicate for transactions aliased as t in operating-expense projections. */
const val OPERATING_EXPENSE_SQL = """
    t.type = 'EXPENSE'
    AND t.status IN ('ACTIVE', 'CONFIRMED', 'REVISED')
    AND t.sync_status NOT IN ('CONFLICT', 'FAILED_PERMANENT')
    AND (t.operation_kind IS NULL OR UPPER(t.operation_kind) IN ('STANDARD', 'CARD_PURCHASE', 'DEBT_AMORTIZATION'))
    AND COALESCE(UPPER(t.legacy_kind), '') NOT IN ('DEBT_DISBURSEMENT', 'DEBT_PAYMENT', 'GOAL_FUNDING', 'REFUND', 'OPENING', 'ADJUSTMENT', 'REVERSAL', 'CARD_PAYMENT_CASH')
"""
