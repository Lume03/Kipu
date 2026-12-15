package com.kipu.app.feature.accounts.domain.model

import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import com.kipu.app.core.finance.domain.model.Money

data class AccountWithBalance(
    val account: Account,
    val balance: Money,
    val linkedDebitCards: List<DebitCard> = emptyList(),
)

data class CreditCardWithSummary(
    val card: CreditCard,
    val debt: Money,
    val availableCredit: Money,
    val utilizationPercentage: Double,
)

fun CreditCard.toSummary(debt: Money): CreditCardWithSummary {
    val availableMinor = Math.max(0L, creditLimitMinorUnits - debt.minorUnits)
    val utilization = if (creditLimitMinorUnits > 0L) {
        (debt.minorUnits.toDouble() / creditLimitMinorUnits.toDouble()) * 100.0
    } else {
        0.0
    }
    return CreditCardWithSummary(
        card = this,
        debt = debt,
        availableCredit = Money(availableMinor, currency),
        utilizationPercentage = utilization,
    )
}

data class FinancialDashboardData(
    val totalPen: Money,
    val totalUsd: Money,
    val liquidAccounts: List<AccountWithBalance>,
    val creditCards: List<CreditCardWithSummary>,
    val activeComputableCount: Int,
    val maxFreeQuota: Int = FreePlanLimits().instruments,
    val hasStoredInstruments: Boolean = false,
)
