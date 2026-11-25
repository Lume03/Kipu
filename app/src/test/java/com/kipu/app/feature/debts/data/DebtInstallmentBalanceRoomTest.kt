package com.kipu.app.feature.debts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebtInstallmentBalanceRoomTest {
    @Test fun `remaining excludes voided payments`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01"))
            dao.insertInstallments(listOf(DebtInstallmentEntity("installment", "owner", "debt", 1, "2026-02-01", 1000)))
            db.movementDao().insertTransactions(listOf(
                TransactionEntity("active", "owner", "EXPENSE", 300, "PEN", occurredAt = 1),
                TransactionEntity("void", "owner", "EXPENSE", 200, "PEN", occurredAt = 2, status = "VOIDED"),
            ))
            dao.insertEvents(listOf(
                DebtEventEntity("a", "owner", "debt", transactionId = "active", installmentId = "installment", eventType = "PAYMENT", amountMinor = 300, occurredAt = 1),
                DebtEventEntity("b", "owner", "debt", transactionId = "void", installmentId = "installment", eventType = "PAYMENT", amountMinor = 200, occurredAt = 2),
            ))
            assertEquals(700L, dao.getInstallmentRemaining("owner", "debt", "installment"))
        } finally { db.close() }
    }

    @Test fun `remaining planned interest excludes interest on a voided partial payment`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01"))
            dao.insertInstallments(listOf(
                DebtInstallmentEntity("first", "owner", "debt", 7, "2026-02-01", 1000, status = "PARTIAL", plannedInterestMinor = 75),
            ))
            db.movementDao().insertTransactions(listOf(
                TransactionEntity("principal", "owner", "EXPENSE", 300, "PEN", occurredAt = 1),
                TransactionEntity("interest", "owner", "EXPENSE", 20, "PEN", occurredAt = 1),
                TransactionEntity("void-principal", "owner", "EXPENSE", 200, "PEN", occurredAt = 2, status = "VOIDED"),
                TransactionEntity("void-interest", "owner", "EXPENSE", 60, "PEN", occurredAt = 2, status = "VOIDED"),
            ))
            dao.insertEvents(listOf(
                DebtEventEntity("a", "owner", "debt", "principal", "interest", "first", "PAYMENT", 300, occurredAt = 1),
                DebtEventEntity("b", "owner", "debt", "void-principal", "void-interest", "first", "PAYMENT", 200, occurredAt = 2),
            ))
            val balance = dao.observeDueBalances("owner").first().single()
            assertEquals(700L, balance.remainingMinor)
            assertEquals(55L, balance.remainingPlannedInterestMinor)
        } finally { db.close() }
    }

    @Test fun `recalculating fixed loan repairs cancelled installments and preserves stable installment ids`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val localDataSource = com.kipu.app.feature.debts.data.local.DebtLocalDataSource(
                database = db,
                debtDao = db.debtDao(),
                debtOutboxDao = db.debtOutboxDao(),
                movementDao = db.movementDao(),
                accountDao = db.accountDao(),
                financialMovementDao = db.financialMovementDao(),
                categoryDao = db.categoryDao(),
            )
            val nextDue = java.time.LocalDate.of(2026, 12, 15)
            val loan = requireNotNull(com.kipu.app.feature.debts.domain.calculateFixedInstallmentLoan(200_000, 9, 26_844, 6, nextDue))
            val debtId = "11111111-1111-4111-8111-111111111111"
            val userId = "22222222-2222-4222-8222-222222222222"
            val i7Id = "77777777-7777-4777-8777-777777777777"
            val i8Id = "88888888-8888-4888-8888-888888888888"
            val i9Id = "99999999-9999-4999-8999-999999999999"

            db.debtDao().insertDebt(
                DebtEntity(
                    id = debtId,
                    userId = userId,
                    obligationType = "PAYABLE",
                    counterpartyName = "Yape Crédito",
                    totalMinor = 74_557L,
                    currencyCode = "PEN",
                    openedOn = "2026-11-25",
                    dueDate = "2026-12-15",
                    openingMode = "HISTORICAL",
                    originalLoanPrincipalMinor = 200_000L,
                    fixedPaymentMinor = 26_844L,
                    loanPeriodicRate = loan.periodicRate,
                    loanInstallmentCount = 9,
                    loanPreviouslyPaid = 6,
                    loanFrequency = "MONTHLY",
                    revision = 2L,
                ),
            )
            db.debtDao().insertInstallments(
                listOf(
                    DebtInstallmentEntity(i7Id, userId, debtId, 7, "2026-12-15", 23_895L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 2_949L),
                    DebtInstallmentEntity(i8Id, userId, debtId, 8, "2027-01-15", 24_840L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 2_004L),
                    DebtInstallmentEntity(i9Id, userId, debtId, 9, "2027-02-15", 25_822L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 1_021L),
                ),
            )

            val command = com.kipu.app.feature.debts.domain.model.SetDebtScheduleCommand(
                identity = com.kipu.app.feature.debts.domain.model.DebtCommandIdentity(
                    operationId = "33333333-3333-4333-8333-333333333333",
                    requestHash = com.kipu.app.feature.debts.domain.DebtCommandHasher.sha256("recalc-fixed-loan-test"),
                ),
                debtId = debtId,
                expectedRevision = 2L,
                reminderLeadDays = 2,
                installments = loan.pending.map { item ->
                    com.kipu.app.feature.debts.domain.model.DebtScheduleItem(
                        id = java.util.UUID.randomUUID().toString(),
                        installmentNumber = item.number,
                        dueDate = item.dueDate,
                        principalMinor = item.principalMinor,
                        plannedInterestMinor = item.interestMinor,
                    )
                },
                fixedLoan = loan,
                nextDueDate = nextDue,
            )
            val result = localDataSource.setDebtSchedule(userId, command)
            org.junit.Assert.assertTrue(result is com.kipu.app.feature.debts.domain.model.DebtCommandResult.Applied)

            val repaired = db.debtDao().getInstallments(userId, debtId)
            assertEquals(listOf(7, 8, 9), repaired.map { it.installmentNumber })
            assertEquals(listOf(i7Id, i8Id, i9Id), repaired.map { it.id })
            assertEquals(listOf("PENDING", "PENDING", "PENDING"), repaired.map { it.status })
            assertEquals(listOf(3L, 3L, 3L), repaired.map { it.revision })
            assertEquals(listOf(2_949L, 2_004L, 1_021L), repaired.map { it.plannedInterestMinor })
        } finally { db.close() }
    }
}
