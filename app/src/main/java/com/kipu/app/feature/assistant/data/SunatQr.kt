package com.kipu.app.feature.assistant.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlinx.serialization.Serializable

/** Project only receipt fields. Buyer document and signature never leave the scanner. */
@Serializable
internal data class SunatQr(
    val ruc: String, val tipo: String, val serie: String, val numero: String,
    val igv: String, val total: String, val fecha: String,
)

internal fun parseSunatQr(raw: String, today: LocalDate): SunatQr? {
    if (raw.length > 4096) return null
    val fields = raw.trim().split('|').map(String::trim)
    if (fields.size < 9) return null
    val (ruc, type, series, number) = fields
    if (!ruc.matches(Regex("[0-9]{11}"))) return null
    val weights = listOf(5, 4, 3, 2, 7, 6, 5, 4, 3, 2)
    val sum = weights.mapIndexed { i, weight -> ruc[i].digitToInt() * weight }.sum()
    if ((11 - sum % 11) % 10 != ruc.last().digitToInt()) return null
    val prefix = when (type) { "03" -> "B"; "01" -> "F"; else -> return null }
    if (!series.matches(Regex("${prefix}[A-Z0-9]{3}")) || !number.matches(Regex("[0-9]{1,8}")) ||
        number.toInt() == 0) return null
    val amount = Regex("[0-9]{1,9}(?:\\.[0-9]{1,2})?")
    if (!fields[4].matches(amount) || !fields[5].matches(amount)) return null
    val total = fields[5].toBigDecimal()
    if (total.signum() <= 0 || fields[4].toBigDecimal() > total) return null
    val format = if ('/' in fields[6]) DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
        else DateTimeFormatter.ISO_LOCAL_DATE
    val date = runCatching { LocalDate.parse(fields[6], format) }.getOrNull() ?: return null
    if (date.year < 1900 || date > today) return null
    return SunatQr(ruc, type, series, number.toInt().toString(), fields[4], fields[5], date.toString())
}
