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

/** Short Spanish date and 24-hour time such as "5 nov 2026, 16:39", consistent with [formatShortSpanishDate]. */
fun formatShortSpanishDateTime(dateTime: java.time.LocalDateTime, includeYear: Boolean = true): String =
    "${formatShortSpanishDate(dateTime.toLocalDate(), includeYear)}, %02d:%02d".format(dateTime.hour, dateTime.minute)

private val KIPU_MONTH_ABBREVIATIONS: Map<Long, String> =
    Month.entries.associate { it.value.toLong() to shortSpanishMonth(it) }

/**
 * Formatter for a pattern with one abbreviated month ("d MMM yyyy", "d MMM · HH:mm") that always
 * writes the Kipu month form ("15 dic 2026"), never "dic." or "Dic." from the platform data.
 */
fun kipuDateFormatter(pattern: String): DateTimeFormatter {
    val index = pattern.indexOf("MMM")
    require(index >= 0 && !pattern.startsWith("MMMM", index)) { "Pattern needs exactly an abbreviated month: $pattern" }
    val builder = java.time.format.DateTimeFormatterBuilder()
    pattern.substring(0, index).takeIf(String::isNotEmpty)?.let(builder::appendPattern)
    builder.appendText(java.time.temporal.ChronoField.MONTH_OF_YEAR, KIPU_MONTH_ABBREVIATIONS)
    pattern.substring(index + 3).takeIf(String::isNotEmpty)?.let(builder::appendPattern)
    return builder.toFormatter(KIPU_SPANISH_LOCALE)
}
