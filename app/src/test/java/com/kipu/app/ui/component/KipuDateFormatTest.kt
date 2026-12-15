package com.kipu.app.ui.component

import java.time.LocalDate
import java.time.Month
import org.junit.Assert.assertEquals
import org.junit.Test

class KipuDateFormatTest {
    @Test
    fun septemberShortMonthIsPinnedToPeruSpanishLocaleOutput() {
        assertEquals("set", shortSpanishMonth(Month.SEPTEMBER))
        val september15 = LocalDate.of(2026, 9, 15)
        assertEquals("15 set 2026", formatShortSpanishDate(september15))
        assertEquals("15 set", formatShortSpanishDate(september15, includeYear = false))
        assertEquals("Set 2026", formatSpanishMonthYear(september15))
    }

    @Test
    fun allTwelveShortMonthsAreNormalizedWithoutTrailingPeriod() {
        val expected = listOf(
            Month.JANUARY to "ene",
            Month.FEBRUARY to "feb",
            Month.MARCH to "mar",
            Month.APRIL to "abr",
            Month.MAY to "may",
            Month.JUNE to "jun",
            Month.JULY to "jul",
            Month.AUGUST to "ago",
            Month.SEPTEMBER to "set",
            Month.OCTOBER to "oct",
            Month.NOVEMBER to "nov",
            Month.DECEMBER to "dic",
        )
        expected.forEach { (month, label) ->
            assertEquals(month.name, label, shortSpanishMonth(month))
        }
    }
}
