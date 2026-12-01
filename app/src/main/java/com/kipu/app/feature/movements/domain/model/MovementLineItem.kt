package com.kipu.app.feature.movements.domain.model

import java.math.BigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MovementLineItem(
    val description: String,
    val quantity: Double,
    @SerialName("amount_minor") val amountMinor: Long,
) {
    val isValid: Boolean get() = description.isNotBlank() &&
        description.codePointCount(0, description.length) <= MAX_DESCRIPTION &&
        description.none(Char::isISOControl) &&
        quantity in 0.000001..100_000.0 &&
        BigDecimal.valueOf(quantity).stripTrailingZeros().scale() <= 6 &&
        amountMinor in -MAX_AMOUNT_MINOR..MAX_AMOUNT_MINOR

    companion object {
        const val MAX_ITEMS = 100
        const val MAX_DESCRIPTION = 120
        const val MAX_AMOUNT_MINOR = 99_999_999_999L
    }
}
