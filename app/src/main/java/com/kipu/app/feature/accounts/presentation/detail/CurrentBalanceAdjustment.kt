package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType

internal fun balanceAdjustmentAccount(account: Account?, linkedAccount: Account?, debitAccount: Account?): Account? =
    when {
        account == null -> debitAccount
        account.type == AccountType.CREDIT_LIABILITY -> null
        account.linkedAccountId != null -> linkedAccount?.takeIf { it.id == account.linkedAccountId }
        else -> account
    }

internal data class CurrentBalanceAdjustment(
    val currentMinor: Long,
    val realMinor: Long,
    val effectiveOpeningMinor: Long,
) {
    val differenceMinor: Long get() = realMinor - currentMinor
    val correctedOpeningMinor: Long get() = effectiveOpeningMinor + differenceMinor
}
