package com.kipu.app.feature.accounts.data

import com.kipu.app.feature.accounts.data.local.CreditInstallmentEntity
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class StatementCreditScheduleTest {

    @Test
    fun statementInShortMonthsDoesNotShiftNominalDays() {
        val closing = LocalDate.of(2026, 2, 28)
        val due = LocalDate.of(2026, 4, 30)
        val schedule = (1..3).map { number ->
            CreditInstallmentEntity(
                id = "inst-$number", userId = "user", transactionId = "purchase",
                installmentNumber = number, dueDate = due.toEpochDay(),
                principalMinor = 1_000, interestMinor = 0, status = "PENDING",
                revision = 1, createdAt = 1, updatedAt = 1, installmentsCount = 3,
            )
        }
        val bill = StatementInstallment(
            number = 2, count = 3, closingDate = closing, dueDate = due,
            principalMinor = 1_000, interestMinor = 0, amountMinor = 1_000, teaBps = 0,
        )

        val rows = reconcileStatementSchedule(schedule, bill, purchasePrincipalMinor = 3_000, closingDay = 31, dueDay = 31)

        assertEquals(listOf(LocalDate.of(2026, 1, 31), closing, LocalDate.of(2026, 3, 31)).map { it.toEpochDay() },
            rows.map { it.billingClosingDate })
        assertEquals(listOf(LocalDate.of(2026, 3, 31), due, LocalDate.of(2026, 5, 31)).map { it.toEpochDay() },
            rows.map { it.dueDate })
        assertEquals(LocalDate.of(2026, 1, 31).toEpochDay(), rows.first().statementBilledAt)
    }

    @Test
    fun verifiedInstallmentUpdatesDueDateWhenStatementProvidesNewDate() {
        val closing = LocalDate.of(2026, 5, 25)
        val oldDue = LocalDate.of(2026, 6, 15)
        val newDue = LocalDate.of(2026, 6, 18)

        val schedule = listOf(
            CreditInstallmentEntity(
                id = "inst-1",
                userId = "user-1",
                transactionId = "tx-1",
                installmentNumber = 1,
                dueDate = oldDue.toEpochDay(),
                principalMinor = 5_000L,
                interestMinor = 300L,
                status = "PENDING",
                revision = 1L,
                createdAt = 1L,
                updatedAt = 1L,
                installmentsCount = 2,
                teaBps = 4_500,
                billingClosingDate = closing.toEpochDay(),
                statementBilledAt = closing.toEpochDay(),
                statementAmountVerified = true,
            ),
            CreditInstallmentEntity(
                id = "inst-2",
                userId = "user-1",
                transactionId = "tx-1",
                installmentNumber = 2,
                dueDate = oldDue.plusMonths(1).toEpochDay(),
                principalMinor = 5_000L,
                interestMinor = 250L,
                status = "PENDING",
                revision = 1L,
                createdAt = 1L,
                updatedAt = 1L,
                installmentsCount = 2,
                teaBps = 4_500,
                billingClosingDate = closing.plusMonths(1).toEpochDay(),
                statementBilledAt = null,
                statementAmountVerified = false,
            ),
        )

        val bill = StatementInstallment(
            number = 1,
            count = 2,
            closingDate = closing,
            dueDate = newDue,
            principalMinor = 5_000L,
            interestMinor = 300L,
            amountMinor = 5_300L,
            teaBps = 4_500,
        )

        val reconciled = reconcileStatementSchedule(schedule, bill, purchasePrincipalMinor = 10_000L, closingDay = 25, dueDay = 15)

        assertEquals(newDue.toEpochDay(), reconciled[0].dueDate)
        assertEquals(5_000L, reconciled[0].principalMinor)
        assertEquals(300L, reconciled[0].interestMinor)
        assertEquals(oldDue.plusMonths(1).toEpochDay(), reconciled[1].dueDate)
    }
}
