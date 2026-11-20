package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft
import com.kipu.app.feature.recurrences.domain.customIntervalRange
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Recurrence settings edited inside the quick expense form; null day fields follow the movement date. */
data class QuickRecurrenceConfig(
    val frequency: String = "MONTHLY",
    val weekday: Int? = null,
    val dayOfMonth: Int? = null,
    val customInterval: Int = 1,
    val customUnit: String = "WEEK",
    val amountMode: String = "FIXED",
    val reminderLeadDays: Int = 2,
) {
    val customMax get() = customIntervalRange(customUnit).last.toInt()
}

/** [anchor] is the unclamped start of the sequence; [due] is its first occurrence after the movement. */
data class QuickRecurrenceSchedule(val anchor: LocalDate, val due: LocalDate)

/** Schedule strictly after [movementDate], validated against the real sequence; null when invalid. */
fun quickRecurrenceSchedule(config: QuickRecurrenceConfig, movementDate: LocalDate): QuickRecurrenceSchedule? {
    if (config.reminderLeadDays !in 0..30) return null
    val custom = config.frequency == "CUSTOM"
    if (custom && config.customInterval !in 1..config.customMax) return null
    val interval = if (custom) config.customInterval.toLong() else 1L
    val unit = if (custom) config.customUnit else null
    return try {
        val (anchor, due) = when (config.frequency) {
            "WEEKLY" -> {
                val next = movementDate.with(TemporalAdjusters.next(DayOfWeek.of((config.weekday ?: movementDate.dayOfWeek.value).coerceIn(1, 7))))
                next to next
            }
            "MONTHLY" -> {
                val day = (config.dayOfMonth ?: movementDate.dayOfMonth).coerceIn(1, 31)
                val thisMonth = movementDate.withDayOfMonth(day.coerceAtMost(movementDate.lengthOfMonth()))
                val due = if (thisMonth > movementDate) thisMonth else {
                    val month = YearMonth.from(movementDate).plusMonths(1)
                    month.atDay(day.coerceAtMost(month.lengthOfMonth()))
                }
                // Latest month up to the due one that really has the chosen day, so 31 survives short months.
                var month = YearMonth.from(due)
                while (month.lengthOfMonth() < day) month = month.minusMonths(1)
                month.atDay(day) to due
            }
            // The movement date is the first occurrence; the calculator keeps its day through short months and leap years.
            else -> movementDate to RecurrenceScheduleCalculator.occurrenceAt(movementDate, config.frequency, interval, unit, 1)
        }
        QuickRecurrenceSchedule(anchor, due).takeIf {
            it.due > movementDate && RecurrenceScheduleCalculator.isOccurrence(it.anchor, config.frequency, interval, unit, it.due)
        }
    } catch (_: IllegalArgumentException) { null }
}

fun nextRecurrenceDueDate(config: QuickRecurrenceConfig, movementDate: LocalDate): LocalDate? =
    quickRecurrenceSchedule(config, movementDate)?.due

fun buildQuickRecurrenceDraft(
    config: QuickRecurrenceConfig,
    schedule: QuickRecurrenceSchedule,
    concept: String,
    type: String,
    amountMinor: Long,
    currency: String,
    sourceAccountId: String?,
    destinationAccountId: String?,
    categoryId: String?,
    merchantId: String?,
    merchantProvisionalText: String?,
    recurrenceId: String,
): RecurrenceDraft = buildRecurrenceDraft(
    concept, type, amountMinor, currency, sourceAccountId, destinationAccountId, categoryId, merchantId, merchantProvisionalText,
    config.amountMode, config.frequency, config.customInterval.toLong(), config.customUnit,
    schedule.anchor, schedule.due, config.reminderLeadDays, recurrenceId,
)
