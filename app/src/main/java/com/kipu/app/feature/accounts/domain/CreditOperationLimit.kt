package com.kipu.app.feature.accounts.domain

import com.kipu.app.core.finance.domain.model.Currency
import java.math.BigDecimal
import java.util.Locale

internal const val MAX_CREDIT_OPERATION_MINOR = 10_000_000L

internal fun creditOperationLimitError(amountMinor: Long?, currency: Currency): String? {
    if (amountMinor == null || amountMinor <= MAX_CREDIT_OPERATION_MINOR) return null
    val symbol = when (currency) {
        Currency.PEN -> "S/"
        Currency.USD -> "$"
    }
    val limit = String.format(Locale.US, "%,.2f", BigDecimal.valueOf(MAX_CREDIT_OPERATION_MINOR, 2))
    return "El monto máximo por operación es $symbol $limit"
}
