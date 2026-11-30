package com.kipu.app.feature.accounts.domain.usecase

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountWithBalance
import java.math.BigInteger

/** Sums own-money balances by currency; affiliated wallets are excluded because they share a balance. */
internal fun sumByCurrency(accounts: List<AccountWithBalance>, include: (AccountWithBalance) -> Boolean): Map<Currency, Long> {
    val map = linkedMapOf<Currency, BigInteger>()
    accounts.filter(include).forEach { item ->
        val currency = item.balance.currency
        map[currency] = map.getOrDefault(currency, BigInteger.ZERO).add(BigInteger.valueOf(item.balance.minorUnits))
    }
    if (map.isEmpty()) map[Currency.PEN] = BigInteger.ZERO
    return map.mapValues { (_, total) ->
        total.coerceIn(BigInteger.valueOf(Long.MIN_VALUE), BigInteger.valueOf(Long.MAX_VALUE)).toLong()
    }
}

/** Spendable dashboard money uses the active instruments shown in its subtotals.
 * Archived balances remain intact for history and net worth.
 */
internal fun availableMoneyByCurrency(accounts: List<AccountWithBalance>): Map<Currency, Long> =
    sumByCurrency(accounts) { !it.account.isArchived && it.account.linkedAccountId == null }
