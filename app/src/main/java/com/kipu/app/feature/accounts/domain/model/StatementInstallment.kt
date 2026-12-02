package com.kipu.app.feature.accounts.domain.model

import java.time.LocalDate

data class StatementInstallment(
    val number: Int,
    val count: Int,
    val closingDate: LocalDate,
    val dueDate: LocalDate?,
    val principalMinor: Long?,
    val interestMinor: Long?,
    val amountMinor: Long?,
    val teaBps: Int?,
) {
    init {
        require(count in 2..36 && number in 1..count)
        require(dueDate == null || dueDate >= closingDate)
        require(teaBps == null || teaBps in 0..100_000)
        require((principalMinor == null && interestMinor == null && amountMinor == null) ||
            (principalMinor != null && principalMinor >= 0 && interestMinor != null && interestMinor >= 0 &&
                amountMinor != null && amountMinor > 0 && Math.addExact(principalMinor, interestMinor) == amountMinor))
        require(interestMinor == null || interestMinor == 0L || (teaBps ?: 0) > 0)
    }

    val terms: PurchaseTerms get() = if ((teaBps ?: 0) > 0) {
        PurchaseTerms(PurchaseType.INSTALLMENTS, Financing.WITH_INTEREST, count, teaBps, PurchaseRateSource.USER_ENTERED)
    } else PurchaseTerms.interestFree(count)
}
