package com.kipu.app.feature.debts.data.local

data class DebtSummaryRow(
    val debtId: String,
    val userId: String,
    val obligationType: String,
    val counterpartyName: String,
    val principalMinor: Long,
    val remainingPrincipalMinor: Long,
    val currencyCode: String,
    val openedOn: String,
    val openingMode: String,
    val dueDate: String?,
    val reminderLeadDays: Int?,
    val notes: String?,
    val status: String,
    val syncState: String,
    val revision: Long,
    val originalLoanPrincipalMinor: Long? = null,
    val fixedPaymentMinor: Long? = null,
    val loanPeriodicRate: Double? = null,
    val loanInstallmentCount: Int? = null,
    val loanPreviouslyPaid: Int? = null,
    val loanFrequency: String? = null,
)

