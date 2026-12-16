package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.session.*
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.movements.data.MovementDisplayPreferences
import com.kipu.app.feature.movements.domain.*
import com.kipu.app.feature.movements.domain.model.*
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class MovementHistoryDeleteTest {
    private val dispatcher = StandardTestDispatcher()
    private val maintenance = mockk<MovementMaintenanceRepository>()
    private val debtDao = mockk<DebtDao>()
    private val movementRepository = mockk<MovementRepository>(relaxed = true)
    private val display = mockk<MovementDisplayPreferences>()
    private val hidden = MutableStateFlow(emptySet<String>())
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.Absent))
    private val session = mockk<SessionCoordinator>()
    private val item = TransactionItem(Transaction(id = "movement", userId = "owner", type = MovementType.EXPENSE,
        amountMinor = 1500, currency = "PEN", sourceAccountId = "cash", categoryId = "food", occurredAt = 1,
        operationKind = "STANDARD"), merchantName = "MINISO")
    private var head = MovementRevisionHead("movement", "owner", MovementRevisionPayload(MovementType.EXPENSE,
        "STANDARD", 1500, "PEN", "cash", categoryId = "food", occurredAt = 1), MovementFinancialState.CONFIRMED, 1)
    private lateinit var vm: MovementHistoryViewModel

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { session.localAccess } returns access
        every { session.remoteSession } returns MutableStateFlow(RemoteSession.Absent)
        every { display.observe("owner") } returns hidden
        coEvery { display.hide("owner", "movement") } coAnswers { hidden.value += "movement" }
        coEvery { maintenance.getRevisionHead("owner", "movement") } answers { head }
        coEvery { maintenance.void("owner", any()) } coAnswers {
            head = head.copy(financialState = MovementFinancialState.VOIDED, officialRevision = 2)
            MovementMutationResult.Success(head, false)
        }
        vm = MovementHistoryViewModel(movementRepository, session, VoidTransaction(maintenance), maintenance,
            displayPreferences = display, debtDao = debtDao)
    }
    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun activeVoidsExactlyOnceAndHidesAfterExplicitConfirmation() = runTest {
        vm.onSelectTransactionForDelete(item)
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        vm.onConfirmDelete(); vm.onConfirmDelete()
        advanceUntilIdle()
        coVerify(exactly = 1) { maintenance.void("owner", any()) }
        coVerify(exactly = 1) { display.hide("owner", "movement") }
        assertNull(vm.uiState.value.selectedTransactionForDelete)
    }
    @Test fun alreadyVoidedIncludingSpecializedOnlyHides() = runTest {
        head = head.copy(financialState = MovementFinancialState.VOIDED)
        vm.onSelectTransactionForDelete(item.copy(transaction = item.transaction.copy(status = TransactionStatus.VOIDED, operationKind = "REFUND")))
        vm.onConfirmDelete(); advanceUntilIdle()
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        coVerify(exactly = 1) { display.hide("owner", "movement") }
    }
    @Test fun cancelNeverChangesFinancialOrDisplayData() = runTest {
        vm.onSelectTransactionForDelete(item); vm.onDismissDelete(); vm.onConfirmDelete(); advanceUntilIdle()
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        coVerify(exactly = 0) { display.hide(any(), any()) }
    }
    @Test fun hideFailureAfterVoidRetriesWithoutSecondReversal() = runTest {
        coEvery { display.hide(any(), any()) } throws IllegalStateException("disk") andThen Unit
        vm.onSelectTransactionForDelete(item); vm.onConfirmDelete(); advanceUntilIdle()
        assertEquals("disk", vm.uiState.value.deleteError)
        vm.onConfirmDelete(); advanceUntilIdle()
        coVerify(exactly = 1) { maintenance.void(any(), any()) }
        coVerify(exactly = 2) { display.hide(any(), any()) }
        assertNull(vm.uiState.value.selectedTransactionForDelete)
    }
    @Test fun uncertainFailureReusesCommandIdentity() = runTest {
        val keys = mutableListOf<String>()
        coEvery { maintenance.void(any(), any()) } coAnswers {
            keys += secondArg<MovementRevisionCommand.Void>().idempotencyKey
            if (keys.size == 1) error("retry")
            head = head.copy(financialState = MovementFinancialState.VOIDED)
            MovementMutationResult.Success(head, false)
        }
        vm.onSelectTransactionForDelete(item); vm.onConfirmDelete(); advanceUntilIdle()
        coVerify(exactly = 0) { display.hide(any(), any()) }
        vm.onConfirmDelete(); advanceUntilIdle()
        assertEquals(2, keys.size); assertEquals(keys[0], keys[1])
    }
    @Test fun rejectedOrConflictedVoidNeverHides() = runTest {
        coEvery { maintenance.void(any(), any()) } returns MovementMutationResult.Rejected("LEDGER_MISMATCH")
        vm.onSelectTransactionForDelete(item); vm.onConfirmDelete(); advanceUntilIdle()
        assertNotNull(vm.uiState.value.deleteError)
        coEvery { maintenance.void(any(), any()) } returns MovementMutationResult.Conflict(head, "REVISION_CONFLICT")
        vm.onConfirmDelete(); advanceUntilIdle()
        coVerify(exactly = 0) { display.hide(any(), any()) }
        assertNotNull(vm.uiState.value.selectedTransactionForDelete)
    }
    @Test fun specializedActiveFailedAndForeignRowsCannotDelete() = runTest {
        for (tx in listOf(item.transaction.copy(legacyKind = "OPENING"), item.transaction.copy(status = TransactionStatus.FAILED),
            item.transaction.copy(userId = "other"))) {
            vm.onSelectTransactionForDelete(item.copy(transaction = tx)); vm.onConfirmDelete()
        }
        advanceUntilIdle()
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        coVerify(exactly = 0) { display.hide(any(), any()) }
    }
    @Test fun activeDebtPaymentSwipeOpensVoidAndDoesNotHide() = runTest {
        val payment = item.copy(transaction = item.transaction.copy(operationKind = "DEBT_PAYMENT"))
        coEvery { debtDao.getSettlementEventForTransaction("owner", "movement") } returns DebtEventEntity(
            id = "event", userId = "owner", debtId = "debt", transactionId = "movement",
            interestTransactionId = "interest", eventType = "PAYMENT", amountMinor = 1500L, occurredAt = 1L,
        )
        coEvery { movementRepository.getTransactionById("owner", "interest") } returns
            item.transaction.copy(id = "interest", operationKind = "DEBT_AMORTIZATION", amountMinor = 200L)
        assertTrue(canDeleteFromHistory(payment))
        assertFalse(canDeleteFromHistory(payment.copy(voidBlockCode = "BLOCKED")))
        vm.onSelectTransactionForDelete(payment)
        advanceUntilIdle()
        assertEquals(payment, vm.uiState.value.selectedTransactionForVoid)
        assertEquals(1700L, vm.uiState.value.debtVoidTotalMinor)
        assertNull(vm.uiState.value.selectedTransactionForDelete)
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        vm.onConfirmVoid(null)
        advanceUntilIdle()
        coVerify(exactly = 1) { maintenance.void("owner", match { it.transactionId == "movement" && it.expectedRevision == 1L }) }
        coVerify(exactly = 0) { display.hide(any(), any()) }
    }
    @Test fun interestSwipeRoutesToGroupedVoidOnceAndNeverHides() = runTest {
        val interest = item.copy(transaction = item.transaction.copy(operationKind = "DEBT_AMORTIZATION", amountMinor = 200))
        coEvery { debtDao.getSettlementEventForTransaction("owner", "movement") } returns DebtEventEntity(
            id = "event", userId = "owner", debtId = "debt", transactionId = "principal",
            interestTransactionId = "movement", eventType = "PAYMENT", amountMinor = 1500, occurredAt = 1,
        )
        coEvery { movementRepository.getTransactionById("owner", "movement") } returns interest.transaction
        vm.onSelectTransactionForDelete(interest)
        advanceUntilIdle()
        assertEquals(1700L, vm.uiState.value.debtVoidTotalMinor)
        assertEquals(interest, vm.uiState.value.selectedTransactionForVoid)
        vm.onConfirmVoid(null)
        vm.onConfirmVoid(null)
        advanceUntilIdle()
        coVerify(exactly = 1) { maintenance.void("owner", match { it.transactionId == interest.transaction.id }) }
        coVerify(exactly = 0) { display.hide(any(), any()) }
    }

    @Test fun alreadyVoidedDebtPaymentCanBeHiddenWithoutReversal() = runTest {
        head = head.copy(financialState = MovementFinancialState.VOIDED)
        val payment = item.copy(transaction = item.transaction.copy(operationKind = "DEBT_PAYMENT", status = TransactionStatus.VOIDED))
        vm.onSelectTransactionForDelete(payment)
        advanceUntilIdle()
        assertEquals(payment, vm.uiState.value.selectedTransactionForDelete)
        assertNull(vm.uiState.value.selectedTransactionForVoid)
        vm.onConfirmDelete()
        advanceUntilIdle()
        coVerify(exactly = 0) { maintenance.void(any(), any()) }
        coVerify(exactly = 1) { display.hide("owner", "movement") }
    }

    @Test fun legacyOnlyAndOrphanDebtPaymentsCannotSwipe() {
        val legacy = item.copy(transaction = item.transaction.copy(operationKind = null, legacyKind = "DEBT_PAYMENT"))
        assertFalse(canDeleteFromHistory(legacy))
        assertFalse(canVoidMovement(legacy))
        val orphan = item.copy(transaction = item.transaction.copy(operationKind = "DEBT_PAYMENT"),
            voidBlockCode = "SETTLEMENT_EVENT_NOT_FOUND")
        assertFalse(canDeleteFromHistory(orphan))
        assertFalse(canVoidMovement(orphan))
    }

    @Test fun debtPaymentAndInterestRowsIdentifyDebtAndInstallmentInSubtitle() {
        val principal = item.copy(
            transaction = item.transaction.copy(operationKind = "DEBT_PAYMENT", note = "Pago de deuda: QA95_YAPECREDITO"),
            sourceAccountAlias = "QA95_WALLET1",
            debtCounterpartyName = "QA95_YAPECREDITO",
            debtInstallmentNumber = 2,
        )
        assertEquals("Pago QA95_YAPECREDITO · Cuota 2", principal.debtSettlementSubtitle())
        assertEquals("Pago QA95_YAPECREDITO · Cuota 2 · QA95_WALLET1", principal.rowSubtitle)

        val interest = item.copy(
            transaction = item.transaction.copy(operationKind = "DEBT_AMORTIZATION", note = "Interés de deuda: QA95_YAPECREDITO"),
            sourceAccountAlias = "QA95_WALLET1",
            categoryName = "Bancos",
            debtCounterpartyName = "QA95_YAPECREDITO",
            debtInstallmentNumber = 2,
        )
        assertEquals("Interés QA95_YAPECREDITO · Cuota 2", interest.debtSettlementSubtitle())
        assertEquals("Interés QA95_YAPECREDITO · Cuota 2 · QA95_WALLET1", interest.rowSubtitle)

        val generalPayment = principal.copy(debtInstallmentNumber = null)
        assertEquals("Pago QA95_YAPECREDITO", generalPayment.debtSettlementSubtitle())
        assertEquals("Pago QA95_YAPECREDITO · QA95_WALLET1", generalPayment.rowSubtitle)

        val receivable = principal.copy(
            transaction = principal.transaction.copy(type = MovementType.INCOME),
            debtCounterpartyName = "Carlos",
            debtInstallmentNumber = null,
            sourceAccountAlias = null,
        )
        assertEquals("Cobro Carlos", receivable.rowSubtitle)
    }

    @Test fun swipeVoidDismissThresholdKeepsRevealUncoveredBeforeTrigger() {
        // 360dp card (e.g. 1080px at 3x) with 124dp (372px) reveal minimum.
        val threshold = swipeVoidDismissThresholdPx(totalDistance = 1080f, minRevealPx = 372f)
        assertTrue(threshold >= 372f)
        assertTrue(threshold <= 1080f * 0.45f)
    }

    @Test fun ownerChangeDuringVoidDoesNotLeaveConfirmationBusy() = runTest {
        every { display.observe("other") } returns flowOf(emptySet())
        coEvery { maintenance.void("owner", any()) } coAnswers {
            access.value = LocalAccess.Available("other", RemoteSession.Absent)
            MovementMutationResult.Success(head, false)
        }
        vm.onSelectTransactionForVoid(item)
        vm.onConfirmVoid(null)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isVoiding)
        assertNull(vm.uiState.value.selectedTransactionForVoid)
    }

    @Test fun cardPurchaseAndRefundCanDeleteUnlessLocallyBlocked() {
        for (kind in listOf("CARD_PURCHASE", "REFUND")) {
            val candidate = item.copy(transaction = item.transaction.copy(
                type = if (kind == "REFUND") MovementType.INCOME else MovementType.EXPENSE,
                operationKind = kind,
                installmentCount = if (kind == "CARD_PURCHASE") 1 else null,
                sourceAccountId = if (kind == "CARD_PURCHASE") null else item.transaction.sourceAccountId,
                cardId = if (kind == "CARD_PURCHASE") "card" else null,
            ))
            assertTrue(canDeleteFromHistory(candidate))
            assertTrue(canVoidMovement(candidate))
            assertFalse(canDeleteFromHistory(candidate.copy(voidBlockCode = "CARD_PURCHASE_HAS_PAYMENTS")))
            assertFalse(canVoidMovement(candidate.copy(voidBlockCode = "PURCHASE_HAS_ACTIVE_REFUNDS")))
        }
        assertEquals("Esta compra ya tiene pagos aplicados. Si el banco te la devolvió, registra un reembolso",
            movementVoidError("CARD_PURCHASE_HAS_PAYMENTS"))
    }
    @Test fun revisedAndLegacyActiveStandardRemainEligible() {
        assertTrue(canDeleteFromHistory(item))
        assertTrue(canDeleteFromHistory(item.copy(transaction = item.transaction.copy(status = TransactionStatus.REVISED))))
    }
}
