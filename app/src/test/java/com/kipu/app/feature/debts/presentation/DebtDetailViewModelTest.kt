package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtDueBalance
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtScheduleItem
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.dueAmountMinor
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.VoidTransaction
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DebtDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `partial installment reflects remaining principal and planned interest while paid installment keeps historical values`() = runTest(dispatcher) {
        val owner = "owner-1"
        val debtId = "debt-1"
        val due1 = LocalDate.of(2026, 11, 15)
        val due2 = LocalDate.of(2026, 12, 15)
        val debt = DebtSummary(
            debtId = debtId,
            userId = owner,
            obligationType = DebtObligationType.PAYABLE,
            counterpartyName = "Banco",
            principalMinor = 50_000L,
            remainingPrincipalMinor = 35_000L,
            currencyCode = "PEN",
            openedOn = LocalDate.of(2026, 10, 1),
            dueDate = due2,
            reminderLeadDays = 2,
            notes = null,
            status = DebtLifecycleStatus.ACTIVE,
            syncState = "SYNCED",
            revision = 1L,
        )
        val rawInstallments = listOf(
            DebtScheduleItem("i1", 1, due1, 20_000L, status = "PAID", plannedInterestMinor = 2_000L),
            DebtScheduleItem("i2", 2, due2, 30_000L, status = "PARTIAL", plannedInterestMinor = 3_000L),
        )
        val dueBalances = listOf(
            DebtDueBalance(
                debtId = debtId,
                installmentId = "i1",
                installmentNumber = 1,
                dueDate = due1,
                plannedMinor = 20_000L,
                remainingMinor = 0L,
                lastSettlementAt = Instant.parse("2026-11-15T12:00:00Z"),
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 0L,
            ),
            DebtDueBalance(
                debtId = debtId,
                installmentId = "i2",
                installmentNumber = 2,
                dueDate = due2,
                plannedMinor = 30_000L,
                remainingMinor = 15_000L,
                lastSettlementAt = Instant.parse("2026-12-01T12:00:00Z"),
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 1_200L,
            ),
        )

        val repository = mockk<DebtRepository>()
        val dao = mockk<DebtDao>()
        val session = mockk<SessionCoordinator>()
        val maintenance = mockk<MovementMaintenanceRepository>(relaxed = true)
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { repository.observeDebt(owner, debtId) } returns flowOf(debt)
        every { repository.observeInstallments(owner, debtId) } returns flowOf(rawInstallments)
        every { repository.observeDueBalances(owner) } returns flowOf(dueBalances)
        every { dao.observeHasFinancialHistory(owner, debtId) } returns flowOf(true)
        every { dao.observeSettlementActivities(owner, debtId) } returns flowOf(emptyList())
        every { dao.observeEvents(owner, debtId) } returns flowOf(emptyList())

        val vm = DebtDetailViewModel(
            SavedStateHandle(mapOf("debtId" to debtId)),
            repository,
            dao,
            session,
            maintenance,
            VoidTransaction(maintenance),
        )
        advanceUntilIdle()

        val loaded = vm.state.value.installments
        assertEquals(2, loaded.size)

        val paidRow = loaded.first { it.id == "i1" }
        assertEquals(20_000L, paidRow.principalMinor)
        assertEquals(2_000L, paidRow.plannedInterestMinor)
        assertEquals(false, paidRow.coveredByGeneralPayment)

        val partialRow = loaded.first { it.id == "i2" }
        assertEquals(15_000L, partialRow.principalMinor)
        assertEquals(1_200L, partialRow.plannedInterestMinor)
        assertEquals(16_200L, partialRow.dueAmountMinor())
    }

    @Test
    fun `reopened installment covered to zero by general payment projects as PAID in detail`() = runTest(dispatcher) {
        val owner = "owner-1"
        val debtId = "debt-1"
        val due1 = LocalDate.of(2026, 12, 15)
        val due2 = LocalDate.of(2027, 1, 15)
        val debt = DebtSummary(
            debtId = debtId,
            userId = owner,
            obligationType = DebtObligationType.PAYABLE,
            counterpartyName = "QA95_YAPECREDITO",
            principalMinor = 150_000L,
            remainingPrincipalMinor = 120_000L,
            currencyCode = "PEN",
            openedOn = LocalDate.of(2026, 12, 15),
            dueDate = due1,
            reminderLeadDays = 1,
            notes = null,
            status = DebtLifecycleStatus.ACTIVE,
            syncState = "SYNCED",
            revision = 2L,
            loanInstallmentCount = 6,
        )
        val rawInstallments = listOf(
            DebtScheduleItem("i1", 1, due1, 23_736L, status = "PENDING", plannedInterestMinor = 3_108L),
            DebtScheduleItem("i2", 2, due2, 126_264L, status = "PENDING", plannedInterestMinor = 2_616L),
        )
        val dueBalances = listOf(
            DebtDueBalance(debtId, "i1", 1, due1, 23_736L, 23_736L, null, Instant.parse("2026-12-16T12:00:00Z"), 3_108L),
            DebtDueBalance(debtId, "i2", 2, due2, 126_264L, 126_264L, null, Instant.parse("2026-12-16T12:00:00Z"), 2_616L),
        )
        val repository = mockk<DebtRepository>()
        val dao = mockk<DebtDao>()
        val session = mockk<SessionCoordinator>()
        val maintenance = mockk<MovementMaintenanceRepository>(relaxed = true)
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { repository.observeDebt(owner, debtId) } returns flowOf(debt)
        every { repository.observeInstallments(owner, debtId) } returns flowOf(rawInstallments)
        every { repository.observeDueBalances(owner) } returns flowOf(dueBalances)
        every { dao.observeHasFinancialHistory(owner, debtId) } returns flowOf(true)
        every { dao.observeSettlementActivities(owner, debtId) } returns flowOf(emptyList())
        every { dao.observeEvents(owner, debtId) } returns flowOf(emptyList())

        val vm = DebtDetailViewModel(
            SavedStateHandle(mapOf("debtId" to debtId)),
            repository,
            dao,
            session,
            maintenance,
            VoidTransaction(maintenance),
        )
        advanceUntilIdle()

        val first = vm.state.value.installments.first { it.id == "i1" }
        val second = vm.state.value.installments.first { it.id == "i2" }
        assertEquals("PAID", first.status)
        assertEquals(true, first.coveredByGeneralPayment)
        assertEquals(0L, first.dueAmountMinor())
        assertEquals("PENDING", second.status)
        assertEquals(false, second.coveredByGeneralPayment)
        assertEquals(120_000L, second.principalMinor)
    }

    @Test
    fun `payment activity resolves linked installment number from debt events`() = runTest(dispatcher) {
        val owner = "owner-1"
        val debtId = "debt-1"
        val due1 = LocalDate.of(2026, 12, 15)
        val debt = DebtSummary(
            debtId = debtId,
            userId = owner,
            obligationType = DebtObligationType.PAYABLE,
            counterpartyName = "Banco",
            principalMinor = 150_000L,
            remainingPrincipalMinor = 126_264L,
            currencyCode = "PEN",
            openedOn = LocalDate.of(2026, 11, 15),
            dueDate = due1,
            reminderLeadDays = 2,
            notes = null,
            status = DebtLifecycleStatus.ACTIVE,
            syncState = "SYNCED",
            revision = 2L,
            loanInstallmentCount = 6,
        )
        val rawInstallments = listOf(
            DebtScheduleItem("i1", 1, due1, 23_736L, status = "PAID", plannedInterestMinor = 3_108L),
        )
        val activityRows = listOf(
            com.kipu.app.feature.debts.data.local.DebtSettlementActivityRow(
                eventId = "ev-1",
                principalMinor = 23_736L,
                interestMinor = 3_108L,
                occurredAt = 1_791_000_000_000L,
                isVoided = false,
                eventType = "PAYMENT",
                principalDeltaMinor = -23_736L,
                transactionId = "tx-1",
                syncStatus = "SYNCED",
            ),
            com.kipu.app.feature.debts.data.local.DebtSettlementActivityRow(
                eventId = "ev-2",
                principalMinor = 10_000L,
                interestMinor = 0L,
                occurredAt = 1_791_000_100_000L,
                isVoided = false,
                eventType = "PAYMENT",
                principalDeltaMinor = -10_000L,
                transactionId = "tx-2",
                syncStatus = "SYNCED",
            ),
        )
        val eventEntities = listOf(
            com.kipu.app.feature.debts.data.local.DebtEventEntity(
                id = "ev-1",
                userId = owner,
                debtId = debtId,
                transactionId = "tx-1",
                installmentId = "i1",
                eventType = "PAYMENT",
                amountMinor = 23_736L,
                principalDeltaMinor = -23_736L,
                occurredAt = 1_791_000_000_000L,
            ),
            com.kipu.app.feature.debts.data.local.DebtEventEntity(
                id = "ev-2",
                userId = owner,
                debtId = debtId,
                transactionId = "tx-2",
                installmentId = null,
                eventType = "PAYMENT",
                amountMinor = 10_000L,
                principalDeltaMinor = -10_000L,
                occurredAt = 1_791_000_100_000L,
            ),
        )

        val repository = mockk<DebtRepository>()
        val dao = mockk<DebtDao>()
        val session = mockk<SessionCoordinator>()
        val maintenance = mockk<MovementMaintenanceRepository>(relaxed = true)
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { repository.observeDebt(owner, debtId) } returns flowOf(debt)
        every { repository.observeInstallments(owner, debtId) } returns flowOf(rawInstallments)
        every { repository.observeDueBalances(owner) } returns flowOf(emptyList())
        every { dao.observeHasFinancialHistory(owner, debtId) } returns flowOf(true)
        every { dao.observeSettlementActivities(owner, debtId) } returns flowOf(activityRows)
        every { dao.observeEvents(owner, debtId) } returns flowOf(eventEntities)

        val vm = DebtDetailViewModel(
            SavedStateHandle(mapOf("debtId" to debtId)),
            repository,
            dao,
            session,
            maintenance,
            VoidTransaction(maintenance),
        )
        advanceUntilIdle()

        val loaded = vm.state.value.activities
        assertEquals(2, loaded.size)
        assertEquals(1, loaded.first { it.eventId == "ev-1" }.installmentNumber)
        assertEquals(null, loaded.first { it.eventId == "ev-2" }.installmentNumber)
    }
}
