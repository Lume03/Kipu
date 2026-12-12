package com.kipu.app.feature.accounts.data

import com.kipu.app.feature.accounts.data.local.CreditInstallmentEntity
import com.kipu.app.feature.accounts.data.remote.StatementBillDto
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import com.kipu.app.feature.accounts.domain.model.InstallmentScheduleItem

internal fun StatementInstallment.toDto() = StatementBillDto(number, closingDate.toString(), dueDate?.toString(),
    principalMinor, interestMinor, amountMinor, teaBps)

/** Use bank amounts as posted and adjust the remaining estimates against the printed principal. */
internal fun reconcileStatementSchedule(
    schedule: List<CreditInstallmentEntity>,
    bill: StatementInstallment,
    purchasePrincipalMinor: Long,
    estimatedTerms: List<InstallmentScheduleItem> = emptyList(),
): List<CreditInstallmentEntity> {
    require(schedule.size == bill.count)
    val billedAt = bill.closingDate.toEpochDay()
    val observed = schedule.single { it.installmentNumber == bill.number }
    if (observed.statementAmountVerified) {
        require(observed.statementBilledAt == billedAt &&
            (bill.principalMinor == null || (observed.principalMinor == bill.principalMinor &&
                observed.interestMinor == bill.interestMinor)) &&
            (bill.teaBps == null || observed.teaBps == bill.terms.teaBps)) {
            "Statement installment does not match the previously verified amount"
        }
        val due = bill.dueDate?.toEpochDay() ?: return schedule
        if (observed.dueDate == due) return schedule
        return schedule.map { row ->
            if (row.installmentNumber == bill.number) row.copy(dueDate = due) else row
        }
    }
    val terms = bill.terms
    val latestBilled = schedule.mapNotNull { it.statementBilledAt }.maxOrNull()
    val scheduleFromThisBill = latestBilled == null || billedAt >= latestBilled
    val result = schedule.map { row ->
        val offset = (row.installmentNumber - bill.number).toLong()
        val closing = bill.closingDate.plusMonths(offset).toEpochDay()
        val due = bill.dueDate?.let { it.plusMonths(offset).toEpochDay() }
        val target = offset == 0L
        val estimate = estimatedTerms.getOrNull(row.installmentNumber - 1)?.takeUnless { row.statementAmountVerified }
        val useBankTerms = bill.teaBps != null && !row.statementAmountVerified
        row.copy(
            dueDate = if ((target || (scheduleFromThisBill && !row.statementAmountVerified)) && due != null) due else row.dueDate,
            billingClosingDate = if (target || (scheduleFromThisBill && !row.statementAmountVerified)) closing else row.billingClosingDate,
            statementBilledAt = if (offset <= 0) row.statementBilledAt.takeUnless { target } ?: closing else row.statementBilledAt,
            statementAmountVerified = row.statementAmountVerified || (target && bill.principalMinor != null),
            principalMinor = bill.principalMinor.takeIf { target } ?: estimate?.principalPortion?.minorUnits ?: row.principalMinor,
            interestMinor = bill.interestMinor.takeIf { target } ?: estimate?.interestPortion?.minorUnits ?: row.interestMinor,
            financing = if (useBankTerms) terms.financing.name else row.financing,
            teaBps = if (useBankTerms) terms.teaBps else row.teaBps,
            rateSource = if (useBankTerms) terms.rateSource?.name else row.rateSource,
        )
    }.toMutableList()
    var residual = purchasePrincipalMinor - result.sumOf { it.principalMinor }
    for (index in result.indices.reversed()) {
        val row = result[index]
        if (residual == 0L) break
        if (row.statementAmountVerified) continue
        val adjustment = residual.coerceAtLeast(-row.principalMinor)
        result[index] = row.copy(principalMinor = row.principalMinor + adjustment)
        residual -= adjustment
    }
    return result
}
