package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.core.finance.domain.MoneyInputParser
import java.math.BigDecimal
import kotlinx.serialization.Serializable

@Serializable
data class MovementLineItemInput(
    val description: String = "",
    val quantity: String = "1",
    val amount: String = "",
) {
    internal fun amountMinor(): Long? {
        val value = amount.trim()
        val negative = value.startsWith('-')
        val unsigned = if (negative) value.drop(1) else value
        val minor = MoneyInputParser.parseMinorUnits(unsigned) ?: return null
        return if (negative) -minor else minor
    }

    fun toItem(): MovementLineItem? {
        val units = quantity.decimal() ?: return null
        val minor = amountMinor() ?: return null
        return MovementLineItem(description.trim(), units.toDouble(), minor).takeIf {
            units.stripTrailingZeros().scale() <= 6 && it.isValid
        }
    }

    companion object {
        fun from(item: MovementLineItem) = MovementLineItemInput(
            item.description,
            BigDecimal.valueOf(item.quantity).stripTrailingZeros().toPlainString(),
            BigDecimal.valueOf(item.amountMinor, 2).toPlainString(),
        )
    }
}

private val decimalPattern = Regex("""-?\d+(?:[.,]\d+)?""")

private fun String.decimal(): BigDecimal? = trim().takeIf { it.matches(decimalPattern) }
    ?.replace(',', '.')?.toBigDecimalOrNull()
