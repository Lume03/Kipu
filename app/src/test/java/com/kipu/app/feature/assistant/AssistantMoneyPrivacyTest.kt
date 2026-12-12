package com.kipu.app.feature.assistant

import com.kipu.app.feature.assistant.presentation.currencySymbolOf
import com.kipu.app.feature.assistant.presentation.maskAssistantAmounts
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantMoneyPrivacyTest {
    @Test fun masksAmountPatternsWithTheMoneyTextFormat() {
        val text = "Disponibles −S/ 1,239.50, 10 soles y USD 2.50. Pagaste $30 o 50 dólares (PEN 20)."
        assertEquals(text, maskAssistantAmounts(text, false))
        assertEquals(
            "Disponibles S/ ••••••, S/ •••••• y $ ••••••. Pagaste $ •••••• o $ •••••• (S/ ••••••).",
            maskAssistantAmounts(text, true),
        )
        val nonAmounts = "Tarjeta 4321 · 25 nov 2026 · 15 % · USD y PEN"
        assertEquals(nonAmounts, maskAssistantAmounts(nonAmounts, true))
        assertEquals("S/ •••••• y $ ••••••", maskAssistantAmounts("1 234,50 PEN y US$ 2.0", true))
    }

    @Test fun masksDictationTyposAndAmountsWithoutAUnit() {
        assertEquals("eh gaste S/ •••••• en alimetacion", maskAssistantAmounts("eh gaste 7.65 soless en alimetacion", true))
        assertEquals("Gasté S/ •••••• en Metro. Pagué 6 cuotas.", maskAssistantAmounts("Gasté 7.65 en Metro. Pagué 6 cuotas.", true))
    }

    @Test fun currencySymbolOfFormatsKnownCurrenciesAndKeepsUnknownCode() {
        assertEquals("S/", currencySymbolOf("PEN"))
        assertEquals("$", currencySymbolOf("USD"))
        assertEquals("EUR", currencySymbolOf("EUR"))
        assertEquals("CLP", currencySymbolOf("CLP"))
        assertEquals("S/", currencySymbolOf(null))
        assertEquals("S/", currencySymbolOf("  "))
    }
}
