package com.kipu.app.ui.component

import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val KIPU_SPANISH_LOCALE: Locale = Locale.forLanguageTag("es-PE")

private val SHORT_MONTH_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM", KIPU_SPANISH_LOCALE)

private val LONG_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", KIPU_SPANISH_LOCALE)

/**
 * Normalized short Spanish month abbreviation for Peru (e.g. "ene", "set", "dic"),
 * derived from java.time with [Locale("es", "PE")] and stripped of trailing periods.
 */
fun shortSpanishMonth(month: Month): String =
    SHORT_MONTH_FORMATTER.format(LocalDate.of(2026, month, 1))
        .replace(".", "")
        .lowercase(KIPU_SPANISH_LOCALE)

/** Short Spanish date such as "15 set 2026" or "15 set". */
fun formatShortSpanishDate(date: LocalDate, includeYear: Boolean = true): String {
    val dayMonth = "${date.dayOfMonth} ${shortSpanishMonth(date.month)}"
    return if (includeYear) "$dayMonth ${date.year}" else dayMonth
}

/** Title-cased month and year label such as "Set 2026". */
fun formatSpanishMonthYear(date: LocalDate): String =
    "${shortSpanishMonth(date.month).replaceFirstChar { it.titlecase(KIPU_SPANISH_LOCALE) }} ${date.year}"

/** Full Spanish date such as "15 de septiembre de 2026". */
fun formatLongSpanishDate(date: LocalDate): String =
    LONG_DATE_FORMATTER.format(date)
