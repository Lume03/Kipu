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
}
