package com.kipu.app.ui.component

import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class KipuDatePickerConversionTest {
    @Test
    fun utcMidnightMillisConvertsToSameLocalDateWithoutDayShiftInLima() {
        val original = TimeZone.getDefault()
        try {
            for (zone in listOf("America/Lima", "America/Los_Angeles", "Pacific/Kiritimati", "UTC")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val dates = listOf(
                    LocalDate.of(2026, 12, 15),
                    LocalDate.of(2026, 1, 1),
                    LocalDate.of(2028, 2, 29),
                    LocalDate.of(2026, 9, 30),
                )
                for (date in dates) {
                    val millis = localDateToUtcMidnightMillis(date)
                    assertEquals("$date in $zone", date, utcMidnightMillisToLocalDate(millis))
                }
                val dec15Utc = Instant.parse("2026-12-15T00:00:00Z").toEpochMilli()
                assertEquals("2026-12-15 in $zone", LocalDate.of(2026, 12, 15), utcMidnightMillisToLocalDate(dec15Utc))
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
