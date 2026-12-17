package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.debts.domain.model.DebtSummary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class DebtScheduleViewModelTest {
    @Test
    fun scheduleLoadsAfterLocalAccessIsRestored() = runTest(dispatcher) {
        val access = MutableStateFlow<LocalAccess>(LocalAccess.NoOwner)
        val session = mockk<SessionCoordinator> { every { localAccess } returns access }
        val repository = mockk<DebtRepository>()
        every { repository.observeDebt("owner", DEBT_ID) } returns flowOf(debt("owner"))
        every { repository.observeInstallments("owner", DEBT_ID) } returns flowOf(emptyList())
        every { repository.observeDueBalances("owner") } returns flowOf(emptyList())
        val vm = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        runCurrent()
        org.junit.Assert.assertNull(vm.state.value.debt)
        access.value = LocalAccess.Available("owner", RemoteSession.Absent)
        runCurrent()
        org.junit.Assert.assertEquals(debt("owner"), vm.state.value.debt)
        org.junit.Assert.assertNull(vm.state.value.errorMessage)
        access.value = LocalAccess.NoOwner
        runCurrent()
        org.junit.Assert.assertNull(vm.state.value.debt)
    }

    @Test
    fun cancelAndCloseSerializeAndRecoverAfterFailure() = runTest(dispatcher) {
        val session = mockk<SessionCoordinator> {
            every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent))
        }
        val repository = mockk<DebtRepository>()
        every { repository.observeDebt("owner", DEBT_ID) } returns flowOf(debt("owner"))
        every { repository.observeInstallments("owner", DEBT_ID) } returns flowOf(emptyList())
        every { repository.observeDueBalances("owner") } returns flowOf(emptyList())
        val gate = CompletableDeferred<Unit>()
        coEvery { repository.setDebtSchedule("owner", any()) } coAnswers {
            gate.await()
            error("Offline")
        }
        coEvery { repository.closeDebt("owner", any()) } returns DebtCommandResult.Applied(DEBT_ID, 2, 0L)
        val vm = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        runCurrent()
        val close = com.kipu.app.feature.debts.domain.model.CloseDebtAction.CANCEL
        vm.cancelSchedule()
        vm.cancelSchedule()
        vm.closeDebt(close, "")
        runCurrent()
        assertTrue(vm.state.value.isSaving)
        coVerify(exactly = 1) { repository.setDebtSchedule("owner", any()) }
        coVerify(exactly = 0) { repository.closeDebt("owner", any()) }
        gate.complete(Unit)
        runCurrent()
        assertFalse(vm.state.value.isSaving)
        assertTrue(vm.state.value.errorMessage != null)
        vm.closeDebt(close, "")
        runCurrent()
        assertFalse(vm.state.value.isSaving)
        coVerify(exactly = 1) { repository.closeDebt("owner", any()) }
    }

    @Test fun adjustmentRequiresAnAmountReasonAndNonnegativeResult() {
        assertFalse(isDebtAdjustmentValid("0", "reason", 100L))
        assertFalse(isDebtAdjustmentValid("1", " ", 100L))
        assertFalse(isDebtAdjustmentValid("-1.01", "reason", 100L))
        assertTrue(isDebtAdjustmentValid("-1.00", "reason", 100L))
    }

    @Test fun scheduleSteppersClampAtDomainLimits() {
        org.junit.Assert.assertEquals(120, scheduleInstallmentCount("120"))
        org.junit.Assert.assertEquals(120, scheduleInstallmentCount("121"))
        org.junit.Assert.assertEquals(1, scheduleInstallmentCount("0"))
        org.junit.Assert.assertEquals(3, scheduleInstallmentCount(""))
        org.junit.Assert.assertEquals(365, nextScheduleReminderDays(364))
        org.junit.Assert.assertEquals(365, nextScheduleReminderDays(365))
    }

    @Test fun historyUsesLimaAcrossTheUtcDateBoundary() {
        val timestamp = java.time.Instant.parse("2026-12-11T02:30:00Z").toEpochMilli()
        val local = debtHistoryTime(timestamp)
        org.junit.Assert.assertEquals(LocalDate.of(2026, 12, 10), local.toLocalDate())
        org.junit.Assert.assertEquals(java.time.LocalTime.of(21, 30), local.toLocalTime())
    }

    @Test fun adjustmentSelectorRewritesExistingAmount() {
        org.junit.Assert.assertEquals("-25.50", signedDebtAdjustment("25.50", true))
        org.junit.Assert.assertEquals("25.50", signedDebtAdjustment("-25.50", false))
        org.junit.Assert.assertEquals("-25.50", signedDebtAdjustment("+25.50", true))
    }

    @Test fun previewUsesTheSameRemainderDistributionAsSavedPlan() {
        val state = DebtScheduleUiState(debt = debt("owner").copy(remainingPrincipalMinor = 10001),
            installmentCount = "3", firstDueDate = "2026-11-10")
        val preview = state.previewSchedule() as com.kipu.app.feature.debts.domain.model.DebtPlanResult.Valid
        org.junit.Assert.assertEquals(listOf(3334L, 3334L, 3333L), preview.value.installments.map { it.principalMinor })
    }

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
    fun overlappingSaveCallbacksEmitOneMutationAndLaterRetryCanRun() = runTest(dispatcher) {
        val userId = "88000000-0000-4000-8000-000000000001"
        val repository = mockk<DebtRepository>(relaxed = true)
        val session = mockk<SessionCoordinator>()
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Absent))
        every { repository.observeDebt(userId, DEBT_ID) } returns flowOf(debt(userId))
        every { repository.observeInstallments(userId, DEBT_ID) } returns flowOf(emptyList())
        every { repository.observeDueBalances(userId) } returns flowOf(emptyList())

        val firstCall = CompletableDeferred<Unit>()
        val firstResult = CompletableDeferred<DebtCommandResult>()
        coEvery { repository.setDebtSchedule(userId, any()) } coAnswers {
            firstCall.complete(Unit)
            firstResult.await()
        } andThen DebtCommandResult.Retryable("offline") andThen DebtCommandResult.Applied(DEBT_ID, 2, 10_000L)

        val viewModel = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        advanceUntilIdle()

        viewModel.saveSchedule()
        viewModel.saveSchedule()
        runCurrent()
        assertTrue(firstCall.isCompleted)
        coVerify(exactly = 1) { repository.setDebtSchedule(userId, any()) }
        assertTrue(viewModel.state.value.isSaving)

        firstResult.complete(DebtCommandResult.Applied(DEBT_ID, 2, 10_000L))
        runCurrent()
        assertFalse(viewModel.state.value.isSaving)
        assertTrue(viewModel.state.value.successMessage.orEmpty().contains("este dispositivo"))

        viewModel.saveSchedule()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isSaving)
        assertTrue(viewModel.state.value.successMessage.orEmpty().contains("sincronizará"))

        viewModel.saveSchedule()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isSaving)
        assertTrue(viewModel.state.value.successMessage.orEmpty().contains("este dispositivo"))
        coVerify(exactly = 3) { repository.setDebtSchedule(userId, any()) }
    }

    @Test
    fun overlappingSaveIsRejectedWhileRepositoryThrowsAndRetrySucceeds() = runTest(dispatcher) {
        val userId = "88000000-0000-4000-8000-000000000001"
        val repository = mockk<DebtRepository>(relaxed = true)
        val session = mockk<SessionCoordinator>()
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Absent))
        every { repository.observeDebt(userId, DEBT_ID) } returns flowOf(debt(userId))
        every { repository.observeInstallments(userId, DEBT_ID) } returns flowOf(emptyList())
        every { repository.observeDueBalances(userId) } returns flowOf(emptyList())

        val firstCall = CompletableDeferred<Unit>()
        val allowFailure = CompletableDeferred<Unit>()
        coEvery { repository.setDebtSchedule(userId, any()) } coAnswers {
            firstCall.complete(Unit)
            allowFailure.await()
            throw IllegalStateException("recoverable repository failure")
        } andThen DebtCommandResult.Applied(DEBT_ID, 2, 10_000L)

        val viewModel = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        advanceUntilIdle()

        viewModel.saveSchedule()
        runCurrent()
        assertTrue(firstCall.isCompleted)
        viewModel.saveSchedule()
        runCurrent()
        coVerify(exactly = 1) { repository.setDebtSchedule(userId, any()) }
        assertTrue(viewModel.state.value.isSaving)

        allowFailure.complete(Unit)
        runCurrent()
        assertFalse(viewModel.state.value.isSaving)
        assertTrue(viewModel.state.value.errorMessage.orEmpty().contains("No se pudo confirmar"))
        coVerify(exactly = 1) { repository.setDebtSchedule(userId, any()) }

        viewModel.saveSchedule()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isSaving)
        assertTrue(viewModel.state.value.successMessage.orEmpty().contains("este dispositivo"))
        coVerify(exactly = 2) { repository.setDebtSchedule(userId, any()) }
    }

    @Test
    fun fixedLoanProjectionBuildsPreKipuAndKipuRowsAndDetectsCancelledSchedule() {
        val nextDue = LocalDate.of(2026, 12, 15)
        val yapeDebt = debt("owner").copy(
            principalMinor = 74_557L,
            remainingPrincipalMinor = 74_557L,
            dueDate = nextDue,
            originalLoanPrincipalMinor = 200_000L,
            fixedPaymentMinor = 26_844L,
            loanPeriodicRate = 0.039554334565,
            loanInstallmentCount = 9,
            loanPreviouslyPaid = 6,
            loanFrequency = "MONTHLY",
        )
        val activeInstallments = listOf(
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i7", 7, nextDue, 23_895L, status = "PENDING", plannedInterestMinor = 2_949L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i8", 8, nextDue.plusMonths(1), 24_840L, status = "PENDING", plannedInterestMinor = 2_004L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i9", 9, nextDue.plusMonths(2), 25_822L, status = "PENDING", plannedInterestMinor = 1_021L),
        )

        val projection = requireNotNull(buildFixedLoanScheduleProjection(yapeDebt, activeInstallments, today = LocalDate.of(2026, 12, 1)))
        org.junit.Assert.assertEquals(6, projection.preKipuRows.size)
        org.junit.Assert.assertTrue(projection.preKipuRows.all { it.status == FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU })
        org.junit.Assert.assertEquals(3, projection.kipuRows.size)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.NEXT, projection.kipuRows[0].status)
        org.junit.Assert.assertTrue(projection.kipuRows[0].isNextActionable)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.PENDING, projection.kipuRows[1].status)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.PENDING, projection.kipuRows[2].status)
        org.junit.Assert.assertEquals(6, projection.paidCount)
        org.junit.Assert.assertEquals(9, projection.totalCount)
        assertFalse(projection.hasInconsistentSchedule)

        // When installment 7 is PAID, installment 8 becomes NEXT and paidCount becomes 7
        val afterFirstPayment = listOf(
            activeInstallments[0].copy(status = "PAID"),
            activeInstallments[1],
            activeInstallments[2],
        )
        val projectionAfterPay = requireNotNull(buildFixedLoanScheduleProjection(yapeDebt.copy(remainingPrincipalMinor = 50_662L), afterFirstPayment, today = LocalDate.of(2026, 12, 16)))
        org.junit.Assert.assertEquals(7, projectionAfterPay.paidCount)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.PAID, projectionAfterPay.kipuRows[0].status)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.NEXT, projectionAfterPay.kipuRows[1].status)
        org.junit.Assert.assertEquals(8, projectionAfterPay.nextRow?.number)

        // When installments 7..9 were cancelled by the old generic planner bug, hasInconsistentSchedule is true
        val cancelledInstallments = activeInstallments.map { it.copy(status = "CANCELLED") }
        val brokenProjection = requireNotNull(buildFixedLoanScheduleProjection(yapeDebt, cancelledInstallments, today = LocalDate.of(2026, 12, 1)))
        assertTrue(brokenProjection.hasInconsistentSchedule)
        org.junit.Assert.assertEquals(0L, brokenProjection.pendingInterestMinor)
        org.junit.Assert.assertEquals(74_557L, brokenProjection.pendingPrincipalMinor)
        org.junit.Assert.assertEquals(74_557L, brokenProjection.pendingTotalMinor)
    }

    @Test
    fun closedFixedLoanWithCancelledRowsReportsZeroPendingTotals() {
        val nextDue = LocalDate.of(2026, 12, 15)
        val closedDebt = debt("owner").copy(
            principalMinor = 74_557L,
            remainingPrincipalMinor = 0L,
            dueDate = nextDue,
            status = DebtLifecycleStatus.SETTLED,
            originalLoanPrincipalMinor = 200_000L,
            fixedPaymentMinor = 26_844L,
            loanPeriodicRate = 0.039554334565,
            loanInstallmentCount = 9,
            loanPreviouslyPaid = 6,
            loanFrequency = "MONTHLY",
        )
        val cancelledRows = listOf(
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i7", 7, nextDue, 23_895L, status = "CANCELLED", plannedInterestMinor = 2_949L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i8", 8, nextDue.plusMonths(1), 24_840L, status = "CANCELLED", plannedInterestMinor = 2_004L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i9", 9, nextDue.plusMonths(2), 25_822L, status = "CANCELLED", plannedInterestMinor = 1_021L),
        )

        val projection = requireNotNull(buildFixedLoanScheduleProjection(closedDebt, cancelledRows, today = LocalDate.of(2026, 12, 1)))
        org.junit.Assert.assertEquals(0L, projection.pendingPrincipalMinor)
        org.junit.Assert.assertEquals(0L, projection.pendingInterestMinor)
        org.junit.Assert.assertEquals(0L, projection.pendingTotalMinor)
        org.junit.Assert.assertNull(projection.nextRow)
    }

    @Test
    fun partialFixedLoanInstallmentUsesRemainingBalanceInViewModelAndProjection() = runTest(dispatcher) {
        val userId = "88000000-0000-4000-8000-000000000001"
        val nextDue = LocalDate.of(2026, 12, 15)
        val partialDebt = debt(userId).copy(
            principalMinor = 74_557L,
            remainingPrincipalMinor = 60_662L,
            dueDate = nextDue,
            originalLoanPrincipalMinor = 200_000L,
            fixedPaymentMinor = 26_844L,
            loanPeriodicRate = 0.039554334565,
            loanInstallmentCount = 9,
            loanPreviouslyPaid = 6,
            loanFrequency = "MONTHLY",
        )
        val rawInstallments = listOf(
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i7", 7, nextDue, 23_895L, status = "PARTIAL", plannedInterestMinor = 2_949L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i8", 8, nextDue.plusMonths(1), 24_840L, status = "PENDING", plannedInterestMinor = 2_004L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i9", 9, nextDue.plusMonths(2), 25_822L, status = "PENDING", plannedInterestMinor = 1_021L),
        )
        val dueBalances = listOf(
            com.kipu.app.feature.debts.domain.model.DebtDueBalance(
                debtId = DEBT_ID,
                installmentId = "i7",
                installmentNumber = 7,
                dueDate = nextDue,
                plannedMinor = 23_895L,
                remainingMinor = 10_000L,
                lastSettlementAt = null,
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 1_000L,
            ),
        )
        val repository = mockk<DebtRepository>()
        val session = mockk<SessionCoordinator> {
            every { localAccess } returns MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Absent))
        }
        every { repository.observeDebt(userId, DEBT_ID) } returns flowOf(partialDebt)
        every { repository.observeInstallments(userId, DEBT_ID) } returns flowOf(rawInstallments)
        every { repository.observeDueBalances(userId) } returns flowOf(dueBalances)

        val vm = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        advanceUntilIdle()

        val stateInstallment7 = vm.state.value.installments.first { it.id == "i7" }
        org.junit.Assert.assertEquals(10_000L, stateInstallment7.principalMinor)
        org.junit.Assert.assertEquals(1_000L, stateInstallment7.plannedInterestMinor)

        val projection = requireNotNull(buildFixedLoanScheduleProjection(partialDebt, vm.state.value.installments, today = LocalDate.of(2026, 12, 1)))
        org.junit.Assert.assertEquals(10_000L, projection.kipuRows[0].principalMinor)
        org.junit.Assert.assertEquals(1_000L, projection.kipuRows[0].interestMinor)
        org.junit.Assert.assertEquals(4_025L, projection.pendingInterestMinor)
        org.junit.Assert.assertEquals(64_687L, projection.pendingTotalMinor)
    }

    @Test
    fun generalPaymentCoveredInstallmentUsesDedicatedStatusInViewModelAndProjection() = runTest(dispatcher) {
        val userId = "88000000-0000-4000-8000-000000000001"
        val nextDue = LocalDate.of(2026, 12, 15)
        val loanDebt = debt(userId).copy(
            principalMinor = 74_557L,
            remainingPrincipalMinor = 25_822L,
            dueDate = nextDue,
            originalLoanPrincipalMinor = 200_000L,
            fixedPaymentMinor = 26_844L,
            loanPeriodicRate = 0.039554334565,
            loanInstallmentCount = 9,
            loanPreviouslyPaid = 6,
            loanFrequency = "MONTHLY",
        )
        val rawInstallments = listOf(
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i7", 7, nextDue, 23_895L, status = "PAID", plannedInterestMinor = 2_949L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i8", 8, nextDue.plusMonths(1), 24_840L, status = "PENDING", plannedInterestMinor = 2_004L),
            com.kipu.app.feature.debts.domain.model.DebtScheduleItem("i9", 9, nextDue.plusMonths(2), 25_822L, status = "PENDING", plannedInterestMinor = 1_021L),
        )
        val dueBalances = listOf(
            com.kipu.app.feature.debts.domain.model.DebtDueBalance(
                debtId = DEBT_ID,
                installmentId = "i7",
                installmentNumber = 7,
                dueDate = nextDue,
                plannedMinor = 23_895L,
                remainingMinor = 0L,
                lastSettlementAt = null,
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 0L,
                generalCoveredMinor = 0L,
            ),
            com.kipu.app.feature.debts.domain.model.DebtDueBalance(
                debtId = DEBT_ID,
                installmentId = "i8",
                installmentNumber = 8,
                dueDate = nextDue.plusMonths(1),
                plannedMinor = 24_840L,
                remainingMinor = 0L,
                lastSettlementAt = null,
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 0L,
                generalCoveredMinor = 24_840L,
            ),
            com.kipu.app.feature.debts.domain.model.DebtDueBalance(
                debtId = DEBT_ID,
                installmentId = "i9",
                installmentNumber = 9,
                dueDate = nextDue.plusMonths(2),
                plannedMinor = 25_822L,
                remainingMinor = 25_822L,
                lastSettlementAt = null,
                lastGeneralSettlementAt = null,
                remainingPlannedInterestMinor = 1_021L,
                generalCoveredMinor = 0L,
            ),
        )
        val repository = mockk<DebtRepository>()
        val session = mockk<SessionCoordinator> {
            every { localAccess } returns MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Absent))
        }
        every { repository.observeDebt(userId, DEBT_ID) } returns flowOf(loanDebt)
        every { repository.observeInstallments(userId, DEBT_ID) } returns flowOf(rawInstallments)
        every { repository.observeDueBalances(userId) } returns flowOf(dueBalances)

        val vm = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        advanceUntilIdle()

        val stateInstallment7 = vm.state.value.installments.first { it.id == "i7" }
        val stateInstallment8 = vm.state.value.installments.first { it.id == "i8" }
        assertFalse(stateInstallment7.coveredByGeneralPayment)
        assertTrue(stateInstallment8.coveredByGeneralPayment)
        org.junit.Assert.assertEquals("PAID", stateInstallment8.status)

        val projection = requireNotNull(buildFixedLoanScheduleProjection(loanDebt, vm.state.value.installments, today = LocalDate.of(2027, 2, 1)))
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.PAID, projection.kipuRows[0].status)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT, projection.kipuRows[1].status)
        org.junit.Assert.assertEquals(FixedLoanInstallmentRowStatus.NEXT, projection.kipuRows[2].status)
        org.junit.Assert.assertEquals(9, projection.nextRow?.number)
        org.junit.Assert.assertEquals(1_021L, projection.pendingInterestMinor)
        org.junit.Assert.assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8), projection.paidRows.map { it.number })
        org.junit.Assert.assertEquals(listOf(9), projection.upcomingRows.map { it.number })
    }

    @Test
    fun recalculateFixedLoanEmitsSetDebtScheduleWithFixedLoanAndPreventsGenericCancel() = runTest(dispatcher) {
        val userId = "88000000-0000-4000-8000-000000000001"
        val nextDue = LocalDate.of(2026, 12, 15)
        val yapeDebt = debt(userId).copy(
            principalMinor = 74_557L,
            remainingPrincipalMinor = 74_557L,
            dueDate = nextDue,
            originalLoanPrincipalMinor = 200_000L,
            fixedPaymentMinor = 26_844L,
            loanPeriodicRate = 0.039554334565,
            loanInstallmentCount = 9,
            loanPreviouslyPaid = 6,
            loanFrequency = "MONTHLY",
        )
        val repository = mockk<DebtRepository>(relaxed = true)
        val session = mockk<SessionCoordinator>()
        every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Absent))
        every { repository.observeDebt(userId, DEBT_ID) } returns flowOf(yapeDebt)
        every { repository.observeInstallments(userId, DEBT_ID) } returns flowOf(emptyList())
        every { repository.observeDueBalances(userId) } returns flowOf(emptyList())
        coEvery { repository.setDebtSchedule(userId, any()) } returns DebtCommandResult.Applied(DEBT_ID, 2, 74_557L)

        val viewModel = DebtScheduleViewModel(SavedStateHandle(mapOf("debtId" to DEBT_ID)), repository, session)
        advanceUntilIdle()

        // cancelSchedule is blocked for fixed loans
        viewModel.cancelSchedule()
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.setDebtSchedule(userId, any()) }

        // openRecalculateLoan prefills Yape Crédito values and recalculateFixedLoan emits fixedLoan command
        viewModel.openRecalculateLoan()
        org.junit.Assert.assertEquals("268.44", viewModel.state.value.recalcFixedPayment)
        org.junit.Assert.assertEquals("9", viewModel.state.value.recalcInstallmentCount)
        org.junit.Assert.assertEquals("6", viewModel.state.value.recalcPreviouslyPaid)

        viewModel.recalculateFixedLoan()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            repository.setDebtSchedule(
                userId,
                match { cmd ->
                    cmd.fixedLoan != null &&
                        cmd.fixedLoan.totalInstallments == 9 &&
                        cmd.fixedLoan.previouslyPaid == 6 &&
                        cmd.installments.map { it.installmentNumber } == listOf(7, 8, 9) &&
                        cmd.installments.sumOf { it.principalMinor } == 74_557L
                },
            )
        }
    }

    private fun debt(userId: String) = DebtSummary(
        debtId = DEBT_ID,
        userId = userId,
        obligationType = DebtObligationType.PAYABLE,
        counterpartyName = "Proveedor",
        principalMinor = 10_000L,
        remainingPrincipalMinor = 10_000L,
        currencyCode = "PEN",
        openedOn = LocalDate.parse("2026-10-01"),
        dueDate = null,
        reminderLeadDays = 2,
        notes = null,
        status = DebtLifecycleStatus.ACTIVE,
        syncState = "PENDING",
        revision = 1L,
        openingMode = DebtOpeningMode.HISTORICAL,
    )

    private companion object {
        const val DEBT_ID = "88000000-0000-4000-8000-000000000002"
    }
}
