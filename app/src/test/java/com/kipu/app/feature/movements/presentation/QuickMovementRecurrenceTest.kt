package com.kipu.app.feature.movements.presentation

import java.time.LocalDate
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickMovementRecurrenceTest {
    private val nov18 = LocalDate.of(2026, 11, 18) // miércoles

    private fun next(config: QuickRecurrenceConfig, date: LocalDate = nov18) = nextRecurrenceDueDate(config, date)

    @Test fun weeklyDefaultsToMovementWeekdayAndIsStrictlyAfter() {
        assertEquals(LocalDate.of(2026, 11, 25), next(QuickRecurrenceConfig(frequency = "WEEKLY")))
        assertEquals(LocalDate.of(2026, 11, 23), next(QuickRecurrenceConfig(frequency = "WEEKLY", weekday = 1)))
    }

    @Test fun biweeklyAddsFourteenDays() =
        assertEquals(LocalDate.of(2026, 12, 2), next(QuickRecurrenceConfig(frequency = "BIWEEKLY")))

    @Test fun monthlyUsesChosenDayAndClampsShortMonths() {
        assertEquals(LocalDate.of(2026, 12, 18), next(QuickRecurrenceConfig()))
        assertEquals(LocalDate.of(2026, 11, 25), next(QuickRecurrenceConfig(dayOfMonth = 25)))
        assertEquals(LocalDate.of(2027, 2, 28), next(QuickRecurrenceConfig(dayOfMonth = 31), LocalDate.of(2027, 1, 31)))
    }

    @Test fun annualClampsLeapDay() =
        assertEquals(LocalDate.of(2025, 2, 28), next(QuickRecurrenceConfig(frequency = "ANNUALLY"), LocalDate.of(2024, 2, 29)))

    @Test fun customWeeksAndMonths() {
        assertEquals(LocalDate.of(2026, 12, 2), next(QuickRecurrenceConfig(frequency = "CUSTOM", customInterval = 2)))
        assertEquals(LocalDate.of(2027, 2, 18), next(QuickRecurrenceConfig(frequency = "CUSTOM", customUnit = "MONTH", customInterval = 3)))
    }

    @Test fun invalidConfigurationHasNoDate() {
        assertNull(next(QuickRecurrenceConfig(frequency = "CUSTOM", customInterval = 0)))
        assertNull(next(QuickRecurrenceConfig(frequency = "CUSTOM", customInterval = 5201)))
        assertNull(next(QuickRecurrenceConfig(reminderLeadDays = 31)))
    }

    private fun sequence(config: QuickRecurrenceConfig, date: LocalDate, count: Int): List<LocalDate> {
        val schedule = quickRecurrenceSchedule(config, date)!!
        val interval = if (config.frequency == "CUSTOM") config.customInterval.toLong() else 1L
        val unit = if (config.frequency == "CUSTOM") config.customUnit else null
        var last = schedule.due
        return List(count) { i ->
            if (i > 0) last = RecurrenceScheduleCalculator.firstOccurrenceAfter(schedule.anchor, config.frequency, interval, unit, last)
            last
        }
    }

    @Test fun day31KeepsItsAnchorThroughShortMonths() {
        val jan31 = LocalDate.of(2027, 1, 31)
        assertEquals(LocalDate.of(2027, 1, 31), quickRecurrenceSchedule(QuickRecurrenceConfig(), jan31)!!.anchor)
        assertEquals(listOf(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30)), sequence(QuickRecurrenceConfig(), jan31, 3))
    }

    @Test fun leapDayAnnualReturnsToFeb29() =
        assertEquals(listOf(LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28), LocalDate.of(2027, 2, 28), LocalDate.of(2028, 2, 29)),
            sequence(QuickRecurrenceConfig(frequency = "ANNUALLY"), LocalDate.of(2024, 2, 29), 4))

    @Test fun customMonthlyDoesNotDrift() =
        assertEquals(listOf(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30)),
            sequence(QuickRecurrenceConfig(frequency = "CUSTOM", customUnit = "MONTH", customInterval = 1), LocalDate.of(2027, 1, 31), 3))
}
