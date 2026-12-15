package com.kipu.app.feature.debts.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DebtAmountParserTest {
    @Test fun moneyMaximumIsInclusive() {
        assertEquals(com.kipu.app.core.finance.domain.model.Money.MAX_MONEY_MINOR, DebtAmountParser.toMinorUnits("999999999999.99"))
        assertNull(DebtAmountParser.toMinorUnits("1000000000000.00"))
        assertNull(DebtAmountParser.toNonNegativeMinorUnits("1000000000000.00"))
    }

    @Test
    fun parsesDecimalAndSpanishCommaIntoMinorUnits() {
        assertEquals(12_500L, DebtAmountParser.toMinorUnits("125.00"))
        assertEquals(12_550L, DebtAmountParser.toMinorUnits("125,50"))
        assertEquals(1L, DebtAmountParser.toMinorUnits("0.01"))
        assertEquals(5_000L, DebtAmountParser.toMinorUnits("50."))
    }

    @Test
    fun rejectsZeroNegativeExcessPrecisionAndOverflow() {
        assertNull(DebtAmountParser.toMinorUnits("0"))
        assertNull(DebtAmountParser.toMinorUnits("-1.00"))
        assertNull(DebtAmountParser.toMinorUnits("1.001"))
        assertNull(DebtAmountParser.toMinorUnits("999999999999999999999999"))
        assertEquals(123_456L, DebtAmountParser.toMinorUnits("1,234.56"))
        assertNull(DebtAmountParser.toMinorUnits("50.000"))
    }

    @Test
    fun acceptsZeroForOptionalInterestWithoutAllowingItAsPrincipal() {
        assertEquals(0L, DebtAmountParser.toNonNegativeMinorUnits("0"))
        assertEquals(0L, DebtAmountParser.toNonNegativeMinorUnits("0,00"))
        assertEquals(125L, DebtAmountParser.toNonNegativeMinorUnits("1,25"))
        assertNull(DebtAmountParser.toNonNegativeMinorUnits("-1"))
        assertNull(DebtAmountParser.toNonNegativeMinorUnits("1.001"))
        assertNull(DebtAmountParser.toMinorUnits("0"))
    }
}
