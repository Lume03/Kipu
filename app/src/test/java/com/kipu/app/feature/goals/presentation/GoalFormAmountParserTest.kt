package com.kipu.app.feature.goals.presentation

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoalFormAmountParserTest {
    @Test
    fun `accepts trailing separator and mixed grouping while rejecting ambiguous or extra decimals`() {
        assertEquals(Money(5_000L, Currency.PEN), parseGoalTarget("50.", Currency.PEN))
        assertEquals(Money(125_000L, Currency.PEN), parseGoalTarget("1.250,00", Currency.PEN))
        assertNull(parseGoalTarget("0.", Currency.PEN))
        assertNull(parseGoalTarget("50.000", Currency.PEN))
        assertNull(parseGoalTarget("50.005", Currency.PEN))
    }
}
