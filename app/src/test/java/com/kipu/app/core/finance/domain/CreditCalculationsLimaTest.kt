package com.kipu.app.core.finance.domain

import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class CreditCalculationsLimaTest {
    @Test fun defaultReferenceDateFollowsLimaRatherThanDeviceZone() {
        val original = TimeZone.getDefault()
        try {
            val today = LocalDate.now(LIMA_BUSINESS_ZONE)
            val (zone, preferredDay) = sequenceOf(14, -12).map(ZoneOffset::ofHours).flatMap { zone ->
                (1..31).asSequence().filter { day ->
                    CreditCalculations.calculateNextDate(day, LocalDate.now(zone)) !=
                        CreditCalculations.calculateNextDate(day, today)
                }.map { zone to it }
            }.first()
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            assertEquals(CreditCalculations.calculateNextDate(preferredDay, today),
                CreditCalculations.calculateNextDate(preferredDay))
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
