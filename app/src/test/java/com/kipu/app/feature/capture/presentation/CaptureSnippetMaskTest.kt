package com.kipu.app.feature.capture.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CaptureSnippetMaskTest {
    @Test fun `masked snippet hides currency amounts and decimals`() {
        val masked = maskCaptureSnippetAmounts("Consumo de S/ 120.00 en PLAZA VEA y US$ 5.50 con 1,250.00", true)
        assertFalse(masked.contains("120"))
        assertFalse(masked.contains("5.50"))
        assertFalse(masked.contains("1,250"))
        assertEquals(true, masked.contains("PLAZA VEA"))
    }

    @Test fun `unmasked snippet is unchanged`() {
        val text = "Consumo de S/ 120.00 en PLAZA VEA"
        assertEquals(text, maskCaptureSnippetAmounts(text, false))
    }

    @Test fun `masked snippet hides space grouped signed and comma decimal amounts completely`() {
        val masked = maskCaptureSnippetAmounts(
            "Pagaste S/ 1 250,50 en TIENDA, devuelto S/ -75,5, saldo 3 400,00, total 1.250,50 y 10,50 PEN", true)
        listOf("1 250", "250,50", "75", "3 400", "400,00", "1.250", "10,50").forEach {
            assertFalse("leaked $it in $masked", masked.contains(it))
        }
        assertEquals(true, masked.contains("TIENDA"))
        assertEquals(true, masked.contains("S/ ••••"))
    }
}
