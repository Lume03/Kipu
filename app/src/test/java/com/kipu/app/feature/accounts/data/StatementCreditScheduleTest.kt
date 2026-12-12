package com.kipu.app.feature.accounts.data

import com.kipu.app.feature.accounts.data.local.CreditInstallmentEntity
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class StatementCreditScheduleTest {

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

        val reconciled = reconcileStatementSchedule(schedule, bill, purchasePrincipalMinor = 10_000L)

        assertEquals(newDue.toEpochDay(), reconciled[0].dueDate)
        assertEquals(5_000L, reconciled[0].principalMinor)
        assertEquals(300L, reconciled[0].interestMinor)
        assertEquals(oldDue.plusMonths(1).toEpochDay(), reconciled[1].dueDate)
    }
}
