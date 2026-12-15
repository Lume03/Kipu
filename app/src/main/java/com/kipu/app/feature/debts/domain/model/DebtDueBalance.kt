package com.kipu.app.feature.debts.domain.model

import java.time.Instant
import java.time.LocalDate

/** Read-only installment balances; a null installmentId represents an unscheduled obligation. */
data class DebtDueBalance(
    val debtId: String,
    val installmentId: String?,
    val installmentNumber: Int?,
    val dueDate: LocalDate?,
    val plannedMinor: Long?,
    val remainingMinor: Long?,
    val lastSettlementAt: Instant?,
    val lastGeneralSettlementAt: Instant?,
    val remainingPlannedInterestMinor: Long? = null,
)

/**
 * Applies remaining principal and remaining planned interest from [balance] to an open installment.
 * PAID and CANCELLED installments keep their historical planned amounts.
 */
fun DebtScheduleItem.withDueBalance(balance: DebtDueBalance?): DebtScheduleItem =
    if (balance == null || status == "PAID" || status == "CANCELLED") {
        this
    } else {
        copy(
            principalMinor = balance.remainingMinor ?: principalMinor,
            plannedInterestMinor = balance.remainingPlannedInterestMinor ?: plannedInterestMinor,
        )
    }

/** Applies matching [balances] by installment id to every open installment in the list. */
fun List<DebtScheduleItem>.applyDueBalances(balances: List<DebtDueBalance>): List<DebtScheduleItem> {
    if (isEmpty() || balances.isEmpty()) return this
    val byId = balances.associateBy { it.installmentId }
    return map { it.withDueBalance(byId[it.id]) }
}

/**
 * Total amount due for a single debt installment: principal + planned interest (both already
 * reduced by linked payments after [withDueBalance]).
 */
fun DebtScheduleItem.dueAmountMinor(): Long =
    Math.addExact(principalMinor.coerceAtLeast(0L), (plannedInterestMinor ?: 0L).coerceAtLeast(0L))

/**
 * Total outstanding amount for a scheduled installment balance: remaining principal
 * (optionally capped after unassigned general reductions) plus remaining planned interest.
 */
fun DebtDueBalance.installmentOutstandingMinor(remainingPrincipalMinor: Long = remainingMinor ?: 0L): Long {
    val principal = remainingPrincipalMinor.coerceAtLeast(0L)
    val interest = if (principal == 0L && (remainingMinor ?: 0L) > 0L) {
        0L
    } else {
        (remainingPlannedInterestMinor ?: 0L).coerceAtLeast(0L)
    }
    return Math.addExact(principal, interest)
}
