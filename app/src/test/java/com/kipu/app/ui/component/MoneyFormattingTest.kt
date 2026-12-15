package com.kipu.app.ui.component

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyFormattingTest {
    @Test
    fun currencyEnumSymbolsUsePeruvianSolesAndDollarSignForUsd() {
        assertEquals("S/", Currency.PEN.symbol())
        assertEquals("$", Currency.USD.symbol())
    }

    @Test
    fun currencyCodeHelperMapsKnownCodesAndReturnsUnknownCodesVerbatim() {
        assertEquals("S/", currencySymbol("PEN"))
        assertEquals("S/", currencySymbol(" pen "))
        assertEquals("$", currencySymbol("USD"))
        assertEquals("$", currencySymbol("usd"))
        assertEquals("EUR", currencySymbol("EUR"))
        assertEquals("CLP", currencySymbol(" CLP "))
        assertEquals("", currencySymbol(""))
        assertEquals("", currencySymbol("   "))
    }

    @Test
    fun sharedFormatterFormatsPositiveZeroNegativeAndLargeAmounts() {
        assertEquals("S/ 1,234.50", Money(123_450L, Currency.PEN).toDisplay())
        assertEquals("$ 15.99", Money(1_599L, Currency.USD).toDisplay())
        assertEquals("S/ 0.00", Money(0L, Currency.PEN).toDisplay())
        assertEquals("-S/ 45.50", Money(-4_550L, Currency.PEN).toDisplay())
        assertEquals("-$ 200.00", Money(-20_000L, Currency.USD).toDisplay())
        assertEquals("EUR 99.95", formatMoney(9_995L, "EUR"))
        assertEquals("-EUR 99.95", formatMoney(-9_995L, "EUR"))
        // Large minor units beyond IEEE-754 Double exact integer range must keep exact cents.
        assertEquals("S/ 900,719,925,474,099.01", formatMoney(90_071_992_547_409_901L, Currency.PEN))
    }

    @Test
    fun sharedFormatterAlwaysMasksWithSixBullets() {
        assertEquals("••••••", MASKED_AMOUNT)
        assertEquals("S/ ••••••", Money(123_450L, Currency.PEN).toDisplay(isMasked = true))
        assertEquals("$ ••••••", Money(1_599L, Currency.USD).toDisplay(isMasked = true))
        assertEquals("S/ ••••••", Money(-4_550L, Currency.PEN).toDisplay(isMasked = true))
        assertEquals("EUR ••••••", formatMoney(9_995L, "EUR", isMasked = true))
        assertEquals("••••••", formatMoney(1_000L, currencyCode = null, isMasked = true))
    }
}
