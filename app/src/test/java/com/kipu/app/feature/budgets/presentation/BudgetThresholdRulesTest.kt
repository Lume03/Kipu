package com.kipu.app.feature.budgets.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetThresholdRulesTest {
    @Test fun `editable thresholds exclude the fixed one hundred percent`() {
        assertEquals(listOf(50, 80), BudgetThresholdRules.editablePercents("50, 80, 100"))
        assertEquals(listOf(50, 80), BudgetThresholdRules.editablePercents(""))
        assertEquals(listOf(30, 70), BudgetThresholdRules.editablePercents("70, 30, 100"))
    }

    @Test fun `each threshold stays strictly between its neighbours`() {
        val editable = listOf(50, 80)
        assertEquals(1..79, BudgetThresholdRules.bounds(editable, 0))
        assertEquals(51..99, BudgetThresholdRules.bounds(editable, 1))
    }

    @Test fun `updating one threshold keeps the others and appends one hundred`() {
        assertEquals("60, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 60))
        assertEquals("50, 95, 100", BudgetThresholdRules.update(listOf(50, 80), 1, 95))
    }

    @Test fun `out of range values are clamped to the allowed bounds`() {
        assertEquals("79, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 85))
        assertEquals("50, 99, 100", BudgetThresholdRules.update(listOf(50, 80), 1, 100))
        assertEquals("1, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 0))
    }
}
