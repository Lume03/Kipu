package com.kipu.app.feature.debts.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedInstallmentLoanTest {
    private val nextDue = LocalDate.of(2026, 12, 15)

    @Test
    fun yapeCreditKeepsOnlyInstallmentsSevenThroughNine() {
        val loan = requireNotNull(calculateFixedInstallmentLoan(200_000, 9, 26_844, 6, nextDue))
        assertEquals(0.039554334565, loan.periodicRate, 1e-12)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), loan.preKipu.map { it.number })
        assertEquals(125_443L, loan.preKipuPrincipalMinor)
        assertEquals(35_621L, loan.preKipuInterestMinor)
        assertEquals(listOf(7, 8, 9), loan.pending.map { it.number })
        assertEquals(listOf(23_895L, 24_840L, 25_822L), loan.pending.map { it.principalMinor })
        assertEquals(listOf(2_949L, 2_004L, 1_021L), loan.pending.map { it.interestMinor })
        assertEquals(5_974L, loan.pendingInterestMinor)
        assertEquals(80_531L, loan.pendingTotalMinor)
        assertTrue(loan.approximateTeaPercent in 59.0..60.0)
        assertEquals(listOf(nextDue, nextDue.plusMonths(1), nextDue.plusMonths(2)), loan.pending.map { it.dueDate })
        assertEquals(74_557L, loan.remainingPrincipalMinor)
        assertEquals(loan.remainingPrincipalMinor, loan.pending.sumOf { it.principalMinor })
        assertTrue(loan.pending.dropLast(1).all { it.principalMinor + it.interestMinor == 26_844L })
        assertTrue(kotlin.math.abs(loan.pending.last().let { it.principalMinor + it.interestMinor } - 26_844L) <= 3)
    }

    @Test
    fun roundedFinalPrincipalClosesTheLoanExactly() {
        val loan = requireNotNull(calculateFixedInstallmentLoan(1_001, 3, 350, 0, nextDue))
        assertEquals(1_001L, loan.pending.sumOf { it.principalMinor })
        assertEquals(listOf(326L, 334L, 341L), loan.pending.map { it.principalMinor })
        assertEquals(listOf(24L, 16L, 8L), loan.pending.map { it.interestMinor })
        assertEquals(349L, loan.pending.last().let { it.principalMinor + it.interestMinor })
    }

    @Test
    fun zeroRateAndMonthlyDatesUseTheOriginalDay() {
        val january31 = LocalDate.of(2027, 1, 31)
        val loan = requireNotNull(calculateFixedInstallmentLoan(999, 3, 333, 0, january31))
        assertEquals(0.0, loan.periodicRate, 0.0)
        assertEquals(listOf(333L, 333L, 333L), loan.pending.map { it.principalMinor })
        assertTrue(loan.pending.all { it.interestMinor == 0L })
        assertEquals(listOf(31, 28, 31), loan.pending.map { it.dueDate.dayOfMonth })
    }

    @Test
    fun weeklyDatesAdvanceFromTheNextCharge() {
        val loan = requireNotNull(calculateFixedInstallmentLoan(999, 3, 333, 1, nextDue, LoanFrequency.WEEKLY))
        assertEquals(nextDue.plusWeeks(1), loan.pending.last().dueDate)
    }

    @Test
    fun rejectsInsufficientPaymentAndInvalidPaidCount() {
        assertNull(calculateFixedInstallmentLoan(1_000, 3, 333, 0, nextDue))
        assertNull(calculateFixedInstallmentLoan(999, 3, 333, 3, nextDue))
        assertNotNull(calculateFixedInstallmentLoan(999, 3, 333, 2, nextDue))
    }
}
