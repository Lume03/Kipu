package com.kipu.app.feature.movements.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovementRefundAmountParserTest {
    @Test
    fun `accepts trailing separator and mixed grouping while rejecting ambiguous or extra decimals`() {
        assertEquals(5_000L, parseRefundAmount("50."))
        assertEquals(125_000L, parseRefundAmount("1.250,00"))
        assertNull(parseRefundAmount("0."))
        assertNull(parseRefundAmount("50.000"))
        assertNull(parseRefundAmount("50.005"))
    }
}
