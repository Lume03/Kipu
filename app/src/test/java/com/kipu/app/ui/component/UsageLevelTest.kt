package com.kipu.app.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageLevelTest {
    @Test
    fun thresholdsTreatExactlyOneHundredPercentAsNearLimitNotExceeded() {
        assertEquals(UsageLevel.NORMAL, UsageLevel.forPercent(0.0))
        assertEquals(UsageLevel.NORMAL, UsageLevel.forPercent(49.99))
        assertEquals(UsageLevel.ATTENTION, UsageLevel.forPercent(50.0))
        assertEquals(UsageLevel.ATTENTION, UsageLevel.forPercent(79.99))
        assertEquals(UsageLevel.NEAR_LIMIT, UsageLevel.forPercent(80.0))
        assertEquals(UsageLevel.NEAR_LIMIT, UsageLevel.forPercent(99.99))
        assertEquals(UsageLevel.NEAR_LIMIT, UsageLevel.forPercent(100.0))
        assertEquals(UsageLevel.EXCEEDED, UsageLevel.forPercent(100.01))
        assertEquals(UsageLevel.EXCEEDED, UsageLevel.forPercent(150.0))
    }

    @Test
    fun usageLevelLabelsMatchApprovedCopy() {
        assertEquals("En control", UsageLevel.NORMAL.label)
        assertEquals("Atención", UsageLevel.ATTENTION.label)
        assertEquals("Uso alto", UsageLevel.NEAR_LIMIT.label)
        assertEquals("Excedido", UsageLevel.EXCEEDED.label)
    }
}
