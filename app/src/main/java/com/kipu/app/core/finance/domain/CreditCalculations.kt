package com.kipu.app.core.finance.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import java.time.LocalDate
import java.time.Month
import java.time.Year

data class CreditMetrics(
    val creditLimit: Money,
    val debt: Money,
    val availableCredit: Money,
    val overLimit: Money,
    val utilizationPercentage: Double,
)

object CreditCalculations {

    /**
     * Calculates effective day in a given month, handling short months (28, 29, 30 days)
     * for preferred days 29, 30, or 31.
     */
    fun calculateEffectiveDay(preferredDay: Int, year: Int, month: Month): Int {
        require(preferredDay in 1..31) { "Preferred day must be between 1 and 31: $preferredDay" }
        val maxDaysInMonth = month.length(Year.isLeap(year.toLong()))
        return minOf(preferredDay, maxDaysInMonth)
    }

    /**
     * Calculates the effective date for a given year and month according to the preferred day.
     */
    fun calculateEffectiveDate(preferredDay: Int, year: Int, month: Month): LocalDate {
        val effectiveDay = calculateEffectiveDay(preferredDay, year, month)
        return LocalDate.of(year, month, effectiveDay)
    }

    /**
     * Calculates the next calendar date for a cut-off or due day preference from a reference date.
     */
    fun calculateNextDate(preferredDay: Int, referenceDate: LocalDate = LocalDate.now(LIMA_BUSINESS_ZONE)): LocalDate {
        val currentMonthEffectiveDay = calculateEffectiveDay(preferredDay, referenceDate.year, referenceDate.month)
        val candidateDate = LocalDate.of(referenceDate.year, referenceDate.month, currentMonthEffectiveDay)

        return if (!candidateDate.isBefore(referenceDate)) {
            candidateDate
        } else {
            val nextMonth = referenceDate.plusMonths(1)
            val nextEffectiveDay = calculateEffectiveDay(preferredDay, nextMonth.year, nextMonth.month)
            LocalDate.of(nextMonth.year, nextMonth.month, nextEffectiveDay)
        }
    }

    /** Resolves the first due date using the card's calendar rules (Qore by default). */
    fun calculateFirstInstallmentDueDate(
        purchaseDate: LocalDate,
        preferredClosingDay: Int,
        preferredDueDay: Int,
        closingDayInclusive: Boolean = false,
        cycleDateBasis: CycleDateBasis = CycleDateBasis.OPERATION,
        processingDate: LocalDate? = null,
    ): LocalDate = BillingCycleCalculator.cycleForPurchase(
        configuration = BillingCycleConfiguration(
            closingDay = preferredClosingDay,
            dueDay = preferredDueDay,
            closingDayInclusive = closingDayInclusive,
            cycleDateBasis = cycleDateBasis,
        ),
        operationDate = purchaseDate,
        processingDate = processingDate,
    ).dueDate

    /**
     * Calculates credit utilization and available limits.
     */
    fun calculateCreditMetrics(
        creditLimitMinorUnits: Long,
        debtMinorUnits: Long,
        currency: Currency,
    ): CreditMetrics {
        require(creditLimitMinorUnits >= 0L) { "Credit limit cannot be negative" }
        require(debtMinorUnits >= 0L) { "Debt cannot be negative" }

        val availableMinorUnits = maxOf(0L, creditLimitMinorUnits - debtMinorUnits)
        val overLimitMinorUnits = maxOf(0L, debtMinorUnits - creditLimitMinorUnits)
        val utilization = if (creditLimitMinorUnits > 0L) {
            (debtMinorUnits.toDouble() / creditLimitMinorUnits.toDouble()) * 100.0
        } else {
            0.0
        }

        return CreditMetrics(
            creditLimit = Money(creditLimitMinorUnits, currency),
            debt = Money(debtMinorUnits, currency),
            availableCredit = Money(availableMinorUnits, currency),
            overLimit = Money(overLimitMinorUnits, currency),
            utilizationPercentage = utilization,
        )
    }
}
