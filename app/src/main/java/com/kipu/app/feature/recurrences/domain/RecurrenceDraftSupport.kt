package com.kipu.app.feature.recurrences.domain

import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import java.time.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Allowed custom interval for the given unit ("WEEK" or "MONTH"). */
fun customIntervalRange(unit: String?): LongRange = when (unit) {
    "DAY" -> 1L..36400L
    "WEEK" -> 1L..5200L
    else -> 1L..1200L
}

/** Single place that builds the draft shared by the manual registration screen and the quick expense form. */
fun buildRecurrenceDraft(
    concept: String,
    type: String,
    amountMinor: Long,
    currency: String,
    sourceAccountId: String?,
    destinationAccountId: String?,
    categoryId: String?,
    merchantId: String?,
    merchantProvisionalText: String?,
    amountMode: String,
    frequency: String,
    customInterval: Long,
    customUnit: String,
    startDate: LocalDate,
    nextDueDate: LocalDate,
    reminderLeadDays: Int,
    recurrenceId: String? = null,
): RecurrenceDraft {
    val custom = frequency == "CUSTOM"
    return RecurrenceDraft(
        templateTransaction = JsonObject(mapOf(
            "concept" to JsonPrimitive(concept.trim()),
            "type" to JsonPrimitive(type),
            "amount_minor" to JsonPrimitive(amountMinor),
            "currency_code" to JsonPrimitive(currency),
            "source_account_id" to (sourceAccountId?.let(::JsonPrimitive) ?: JsonNull),
            "destination_account_id" to (destinationAccountId?.let(::JsonPrimitive) ?: JsonNull),
            "category_id" to (categoryId?.let(::JsonPrimitive) ?: JsonNull),
            "merchant_id" to (merchantId?.let(::JsonPrimitive) ?: JsonNull),
            "merchant_provisional_text" to (merchantProvisionalText?.let(::JsonPrimitive) ?: JsonNull),
        )),
        amountMode = amountMode,
        frequency = frequency,
        intervalCount = if (custom) customInterval else 1L,
        customIntervalUnit = if (custom) customUnit else null,
        startDate = startDate,
        endDate = null,
        nextDueDate = nextDueDate,
        reminderLeadDays = reminderLeadDays,
        recurrenceId = recurrenceId,
    )
}

internal fun JsonObject.paymentTemplateValue(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun recurrenceFrequencyLabel(rule: RecurrenceRule): String = when (rule.frequency) {
    "WEEKLY" -> "Semanal"
    "BIWEEKLY" -> "Quincenal"
    "MONTHLY" -> "Mensual"
    "ANNUALLY" -> "Anual"
    "CUSTOM" -> when (rule.customIntervalUnit) {
        "DAY" -> if (rule.intervalCount == 1L) "Cada día" else "Cada ${rule.intervalCount} días"
        "WEEK" -> if (rule.intervalCount == 1L) "Cada semana" else "Cada ${rule.intervalCount} semanas"
        "MONTH" -> if (rule.intervalCount == 1L) "Cada mes" else "Cada ${rule.intervalCount} meses"
        else -> "Personalizada"
    }
    else -> rule.frequency
}
