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
    /** Principal of this row covered by unassigned (general) payments in the debt-level FIFO projection. */
    val generalCoveredMinor: Long = 0L,
)

/**
 * Debt-level FIFO adjustment shared by detail, schedule, calendar, upcoming dues and settlement.
 * Unassigned reductions (sum of per-row linked remaining minus the debt balance) cover the oldest
 * open rows first; a fully covered row shows neither principal nor planned interest. Idempotent:
 * once applied, the rows already add up to the debt balance. Stored data is never changed.
 */
fun List<DebtDueBalance>.applyGeneralPayments(debt: DebtSummary): List<DebtDueBalance> {
    val scheduled = filter { it.debtId == debt.debtId && it.installmentId != null && it.dueDate != null }
    if (scheduled.isEmpty()) return this
    val scheduleRemaining = scheduled.fold(0L) { sum, item ->
        Math.addExact(sum, item.remainingMinor?.coerceAtLeast(0L) ?: 0L)
    }
    var reduction = (scheduleRemaining - debt.remainingPrincipalMinor.coerceAtLeast(0L)).coerceAtLeast(0L)
    if (reduction == 0L) return this
    val adjusted = HashMap<String, DebtDueBalance>()
    scheduled.sortedWith(compareBy({ it.dueDate }, { it.installmentNumber }, { it.installmentId })).forEach { item ->
        val linked = item.remainingMinor?.coerceAtLeast(0L) ?: 0L
        val applied = minOf(reduction, linked)
        if (applied == 0L) return@forEach
        reduction -= applied
        val remaining = linked - applied
        adjusted[requireNotNull(item.installmentId)] = item.copy(
            remainingMinor = remaining,
            remainingPlannedInterestMinor = if (remaining == 0L) 0L.takeIf { item.remainingPlannedInterestMinor != null } else item.remainingPlannedInterestMinor,
            generalCoveredMinor = item.generalCoveredMinor + applied,
        )
    }
    return map { item -> item.installmentId?.takeIf { item.debtId == debt.debtId }?.let(adjusted::get) ?: item }
}

fun List<DebtDueBalance>.applyGeneralPayments(debts: List<DebtSummary>): List<DebtDueBalance> =
    debts.fold(this) { balances, debt -> balances.applyGeneralPayments(debt) }

/**
 * Applies remaining principal and remaining planned interest from [balance] to an open installment.
 * PAID and CANCELLED installments keep their historical planned amounts. An open installment whose
 * remaining principal and planned interest reach zero after FIFO projection is projected as PAID.
 */
fun DebtScheduleItem.withDueBalance(balance: DebtDueBalance?): DebtScheduleItem {
    if (balance == null || status == "PAID" || status == "CANCELLED") {
        return this
    }
    val remainingPrincipal = (balance.remainingMinor ?: principalMinor).coerceAtLeast(0L)
    val remainingInterest = balance.remainingPlannedInterestMinor?.coerceAtLeast(0L) ?: plannedInterestMinor
    val covered = balance.isCovered() || (remainingPrincipal == 0L && (remainingInterest ?: 0L).coerceAtLeast(0L) == 0L)
    return copy(
        principalMinor = remainingPrincipal,
        plannedInterestMinor = remainingInterest,
        status = if (covered) "PAID" else status,
        coveredByGeneralPayment = covered && balance.generalCoveredMinor > 0L,
    )
}

/** Applies matching [balances] by installment id to every open installment in the list. */
fun List<DebtScheduleItem>.applyDueBalances(balances: List<DebtDueBalance>): List<DebtScheduleItem> {
    if (isEmpty() || balances.isEmpty()) return this
    val byId = balances.associateBy { it.installmentId }
    return map { it.withDueBalance(byId[it.id]) }
}

/** Same as above, after the shared debt-level FIFO adjustment of general payments for [debt]. */
fun List<DebtScheduleItem>.applyDueBalances(balances: List<DebtDueBalance>, debt: DebtSummary?): List<DebtScheduleItem> =
    applyDueBalances(if (debt == null) balances else balances.applyGeneralPayments(debt))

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

/** True when a scheduled installment has no remaining principal or planned interest after FIFO. */
fun DebtDueBalance.isCovered(): Boolean =
    installmentId != null && installmentOutstandingMinor() == 0L
