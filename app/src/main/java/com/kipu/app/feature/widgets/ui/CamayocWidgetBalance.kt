package com.kipu.app.feature.widgets.ui

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.widgets.data.WidgetState

internal fun WidgetState.camayocBalanceText(wide: Boolean): String? {
    val data = (this as? WidgetState.Ready)?.data ?: return null
    return data.free
        .takeIf { wide && data.accounts.isNotEmpty() && it.currency == Currency.PEN }
        ?.text(hide = data.hideAmounts, decimals = true)
}
