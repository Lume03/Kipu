package com.kipu.app.feature.capture.presentation

import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.capture.domain.CaptureCandidateRecord
import com.kipu.app.feature.capture.domain.CaptureConfidenceLevel
import com.kipu.app.feature.capture.domain.CaptureDirection
import com.kipu.app.feature.capture.domain.CaptureProvider
import com.kipu.app.ui.component.formatMoney
import com.kipu.app.ui.component.formatShortSpanishDate
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val CAPTURE_ZONE: ZoneId = com.kipu.app.core.di.LIMA_BUSINESS_ZONE
private val CAPTURE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale("es", "PE"))

internal fun CaptureProvider.displayName(): String = when (this) {
    CaptureProvider.LEMON -> "Lemon Cash"
    CaptureProvider.YAPE -> "Yape"
    CaptureProvider.PLIN -> "Plin"
    CaptureProvider.BCP -> "BCP"
    CaptureProvider.INTERBANK -> "Interbank"
    CaptureProvider.BBVA -> "BBVA"
    CaptureProvider.SCOTIABANK -> "Scotiabank"
    CaptureProvider.GOOGLE_WALLET -> "Google Wallet"
}

internal fun CaptureConfidenceLevel.displayName(): String = when (this) {
    CaptureConfidenceLevel.HIGH -> "Confianza alta"
    CaptureConfidenceLevel.MEDIUM -> "Confianza media"
    CaptureConfidenceLevel.LOW -> "Confianza baja"
}

/** Minor units are exact Longs; formatting goes through BigDecimal, never Double. */
internal fun formatCaptureAmount(amountMinor: Long?, currency: String?): String? =
    amountMinor?.let { formatMoney(it, currency) }

/**
 * Amount tokens as NotificationCaptureParser reads them: optional sign, digits with '.' or ',' separators and
 * space-grouped thousands ("1 250,50"). Redaction covers the complete token, never a partial match.
 */
private const val SNIPPET_NUMBER = """-?\d[\d.,]*(?:[ \t]+\d[\d.,]*)*"""
private val SNIPPET_AMOUNT = Regex(
    """(?i)((?:US\$|S/\.?|\$|USD\b|PEN\b)\s*)$SNIPPET_NUMBER""" +
        """|$SNIPPET_NUMBER(?=\s*(?:PEN\b|USD\b|US\$|S/))""" +
        """|-?(?:\d{1,3}(?:[ \t]\d{3})+|\d+)(?:[.,]\d{3})*[.,]\d{1,2}(?!\d)""",
)

/** Hides amounts inside the raw notification text while balances are masked. */
internal fun maskCaptureSnippetAmounts(snippet: String, isMasked: Boolean): String =
    if (!isMasked) snippet else SNIPPET_AMOUNT.replace(snippet) { match ->
        (match.groups[1]?.value ?: "") + "\u2022\u2022\u2022\u2022"
    }

internal fun formatCaptureDay(millis: Long): String =
    formatShortSpanishDate(Instant.ofEpochMilli(millis).atZone(CAPTURE_ZONE).toLocalDate(), includeYear = true)

/** Parses user input such as "25", "25.5" or "1,250.00" into minor units; null if invalid or over 2 decimals. */
internal fun parseCaptureAmountMinor(text: String): Long? =
    MoneyInputParser.parseMinorUnits(text)?.takeIf { it > 0L }

internal fun amountTextOf(amountMinor: Long?): String =
    amountMinor?.let { BigDecimal.valueOf(it, 2).setScale(2).toPlainString() }.orEmpty()

/** Replaces the calendar day of [millis] (Lima) with [day], keeping the time of day. */
internal fun withCaptureDay(millis: Long, day: LocalDate): Long {
    val time = Instant.ofEpochMilli(millis).atZone(CAPTURE_ZONE).toLocalTime()
    return day.atTime(time).atZone(CAPTURE_ZONE).toInstant().toEpochMilli()
}

/** Data a pending capture still needs before it can be confirmed, in the order the review shows them. */
internal enum class CaptureMissingField(val label: String) {
    AMOUNT("monto"),
    CURRENCY("moneda"),
    DIRECTION("tipo"),
    CATEGORY("categoría"),
    OTHER_TRANSFER_ACCOUNT("otra cuenta"),
    INSTRUMENT("cuenta"),
}

internal fun CaptureCandidateRecord.missingFields(): List<CaptureMissingField> = buildList {
    if (amountMinor == null) add(CaptureMissingField.AMOUNT)
    if (currency == null) add(CaptureMissingField.CURRENCY)
    if (direction == null) add(CaptureMissingField.DIRECTION)
    if (isOwnTransfer) add(CaptureMissingField.OTHER_TRANSFER_ACCOUNT)
    else if (direction != CaptureDirection.INCOME && categoryId == null) add(CaptureMissingField.CATEGORY)
    if (instrumentKind == null || instrumentAmbiguous || (isOwnTransfer && accountId == null)) add(CaptureMissingField.INSTRUMENT)
}

/** "monto, cuenta y categoría". */
internal fun List<CaptureMissingField>.joinLabels(): String = map { it.label }.let { labels ->
    if (labels.size <= 1) labels.joinToString() else labels.dropLast(1).joinToString(", ") + " y " + labels.last()
}

private fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(CAPTURE_ZONE).toLocalDate()

/** "Hoy", "Ayer" or "27 oct". */
internal fun captureRelativeDay(millis: Long, today: LocalDate = LocalDate.now(CAPTURE_ZONE)): String = when (dayOf(millis)) {
    today -> "Hoy"
    today.minusDays(1) -> "Ayer"
    else -> formatShortSpanishDate(dayOf(millis), includeYear = false)
}

/** "Hoy 23:07", "27 oct 18:20". */
internal fun captureRelativeDateTime(millis: Long): String =
    "${captureRelativeDay(millis)} ${CAPTURE_TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(CAPTURE_ZONE))}"

/** "Hoy · 23:07 · 28 oct 2026" style used by the review date row. */
internal fun captureDateRowLabel(millis: Long): String {
    val time = CAPTURE_TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(CAPTURE_ZONE))
    val day = formatCaptureDay(millis).replace(".", "")
    return when (captureRelativeDay(millis)) {
        "Hoy" -> "Hoy · $day · $time"
        "Ayer" -> "Ayer · $day · $time"
        else -> "$day · $time"
    }
}
