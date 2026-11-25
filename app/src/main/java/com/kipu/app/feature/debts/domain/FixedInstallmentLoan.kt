package com.kipu.app.feature.debts.domain

import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import java.time.LocalDate
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.roundToLong

enum class LoanFrequency(val label: String) {
    MONTHLY("Mensual"),
    EVERY_TWO_WEEKS("Quincenal"),
    WEEKLY("Semanal");

    internal fun dueDate(first: LocalDate, offset: Long): LocalDate = when (this) {
        MONTHLY -> first.plusMonths(offset)
        EVERY_TWO_WEEKS -> first.plusWeeks(2 * offset)
        WEEKLY -> first.plusWeeks(offset)
    }

    internal val periodsPerYear: Double get() = when (this) {
        MONTHLY -> 12.0
        EVERY_TWO_WEEKS -> 26.0
        WEEKLY -> 52.0
    }
}

data class FixedLoanInstallment(
    val number: Int,
    val dueDate: LocalDate,
    val principalMinor: Long,
    val interestMinor: Long,
) {
    val totalMinor: Long get() = principalMinor + interestMinor
}

data class FixedInstallmentLoan(
    val originalPrincipalMinor: Long,
    val totalInstallments: Int,
    val fixedPaymentMinor: Long,
    val previouslyPaid: Int,
    val periodicRate: Double,
    val frequency: LoanFrequency,
    val pending: List<FixedLoanInstallment>,
    val preKipu: List<FixedLoanInstallment> = emptyList(),
) {
    val remainingPrincipalMinor: Long get() = pending.sumOf { it.principalMinor }
    val pendingInterestMinor: Long get() = pending.sumOf { it.interestMinor }
    val pendingTotalMinor: Long get() = remainingPrincipalMinor + pendingInterestMinor
    val preKipuPrincipalMinor: Long get() = preKipu.sumOf { it.principalMinor }
    val preKipuInterestMinor: Long get() = preKipu.sumOf { it.interestMinor }
    val allInstallments: List<FixedLoanInstallment> get() = preKipu + pending
    val approximateTeaPercent: Double get() = approximateLoanTeaPercent(periodicRate, frequency)
}

internal fun approximateLoanTeaPercent(
    periodicRate: Double,
    frequency: LoanFrequency = LoanFrequency.MONTHLY,
): Double {
    if (periodicRate <= 0.0 || !periodicRate.isFinite()) return 0.0
    return ((1.0 + periodicRate).pow(frequency.periodsPerYear) - 1.0) * 100.0
}

internal fun calculateFixedInstallmentLoan(
    principalMinor: Long,
    totalInstallments: Int,
    fixedPaymentMinor: Long,
    previouslyPaid: Int,
    nextDueDate: LocalDate,
    frequency: LoanFrequency = LoanFrequency.MONTHLY,
): FixedInstallmentLoan? {
    if (principalMinor !in 1..Money.MAX_MONEY_MINOR || fixedPaymentMinor !in 1..Money.MAX_MONEY_MINOR ||
        totalInstallments !in 1..SetDebtSchedule.MAX_INSTALLMENTS || previouslyPaid !in 0 until totalInstallments
    ) return null
    val totalPayments = fixedPaymentMinor * totalInstallments
    if (totalPayments < principalMinor) return null

    val rate = if (totalPayments == principalMinor) 0.0 else {
        var low = 0.0
        var high = fixedPaymentMinor.toDouble() / principalMinor
        repeat(100) {
            val mid = (low + high) / 2
            val payment = principalMinor * mid / -expm1(-totalInstallments * ln1p(mid))
            if (payment < fixedPaymentMinor) low = mid else high = mid
        }
        (low + high) / 2
    }
    val logRate = ln1p(rate)
    var balance = principalMinor
    val preKipu = mutableListOf<FixedLoanInstallment>()
    val pending = buildList {
        for (number in 1..totalInstallments) {
            // The unrounded balance is the present value of the remaining installments.
            val interest = (-fixedPaymentMinor * expm1(-(totalInstallments - number + 1) * logRate)).roundToLong()
            val principal = if (number == totalInstallments) balance else fixedPaymentMinor - interest
            if (principal !in 1..balance || principal + interest > Money.MAX_MONEY_MINOR) return null
            balance -= principal
            val due = frequency.dueDate(nextDueDate, (number - previouslyPaid - 1).toLong())
            if (due.year !in 1..9999) return null
            val item = FixedLoanInstallment(number, due, principal, interest)
            if (number > previouslyPaid) {
                add(item)
            } else {
                preKipu += item
            }
        }
    }
    return FixedInstallmentLoan(
        principalMinor, totalInstallments, fixedPaymentMinor, previouslyPaid, rate, frequency, pending, preKipu,
    )
}

