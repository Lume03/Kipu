package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.movements.domain.ActionProposal
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class DebtOpeningViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val handoff = mockk<ActionDraftHandoff>()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.Absent))
    private val session = mockk<SessionCoordinator> { every { localAccess } returns access }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(state: SavedStateHandle) = DebtOpeningViewModel(
        state, mockk(), mockk { every { observeActive(any()) } returns flowOf(emptyList()) },
        mockk { every { observeBalanceProjections(any()) } returns flowOf(emptyList()) },
        session, handoff,
    )

    @Test fun `manual open receives quota event without losing its form`() = runTest(dispatcher) {
        val repository = mockk<com.kipu.app.feature.debts.domain.DebtRepository>()
        io.mockk.coEvery { repository.openDebt("owner", any(), false) } returns
            com.kipu.app.feature.debts.domain.model.DebtCommandResult.Rejected("FREE_DEBT_QUOTA_EXCEEDED")
        every { repository.observeDebts("owner") } returns flowOf(emptyList())
        val vm = DebtOpeningViewModel(
            SavedStateHandle(), repository, mockk { every { observeActive(any()) } returns flowOf(emptyList()) },
            mockk { every { observeBalanceProjections(any()) } returns flowOf(emptyList()) }, session,
            handoff,
        )
        vm.onCounterpartyNameChange("Bank")
        vm.onPrincipalAmountChange("50")
        vm.onOpeningModeChange(DebtOpeningMode.HISTORICAL)
        vm.save()
        advanceUntilIdle()
        assertEquals(DebtOpeningUiEvent.PlanLimitReached(0), vm.events.first())
        assertEquals("50", vm.state.value.principalAmount)
        assertEquals(false, vm.state.value.isSaving)
    }

    @Test fun `save resets isSaving and emits Saved for Applied, Duplicate and Retryable results`() = runTest(dispatcher) {
        val results = listOf(
            com.kipu.app.feature.debts.domain.model.DebtCommandResult.Applied("debt-applied", 1L, 5_000L) to "debt-applied",
            com.kipu.app.feature.debts.domain.model.DebtCommandResult.Duplicate("debt-dup", 1L, 5_000L) to "debt-dup",
            com.kipu.app.feature.debts.domain.model.DebtCommandResult.Retryable("PENDING_SYNC") to null,
        )
        for ((result, expectedId) in results) {
            val repository = mockk<com.kipu.app.feature.debts.domain.DebtRepository>()
            io.mockk.coEvery { repository.openDebt("owner", any(), false) } returns result
            val vm = DebtOpeningViewModel(
                SavedStateHandle(), repository,
                mockk { every { observeActive(any()) } returns flowOf(emptyList()) },
                mockk { every { observeBalanceProjections(any()) } returns flowOf(emptyList()) },
                session, handoff,
            )
            vm.onCounterpartyNameChange("YapeCredito")
            vm.onPrincipalAmountChange("1500")
            vm.onOpeningModeChange(DebtOpeningMode.HISTORICAL)
            vm.save()
            advanceUntilIdle()
            assertFalse(vm.state.value.isSaving)
            assertNull(vm.state.value.errorMessage)
            val event = vm.events.first() as DebtOpeningUiEvent.Saved
            if (expectedId != null) {
                assertEquals(expectedId, event.debtId)
            } else {
                assertEquals(true, event.debtId.isNotBlank())
            }
        }
    }

    @Test fun `loan draft prefills and edits survive restoration without consuming twice`() = runTest {
        val state = SavedStateHandle(mapOf("draft" to "debt", "obligationType" to "RECEIVABLE"))
        every { handoff.take("debt", "owner") } returns ActionProposal.Debt(
            Currency.USD, 500_000, DebtObligationType.PAYABLE, "Banco",
            dueDate = LocalDate.of(2026, 12, 15),
            installments = ActionProposal.Installments(12, 48_000, 11.0, LoanFrequency.EVERY_TWO_WEEKS, 2),
            note = "Préstamo familiar",
        )
        val vm = viewModel(state)
        advanceUntilIdle()
        val form = vm.state.value
        assertEquals(DebtObligationType.PAYABLE, form.obligationType)
        assertEquals("Banco", form.counterpartyName)
        assertEquals("5000.00", form.principalAmount)
        assertEquals("USD", form.currencyCode)
        assertEquals(DebtOpeningMode.HISTORICAL, form.openingMode)
        assertEquals("2026-12-15", form.dueDateInput)
        assertEquals("Préstamo familiar", form.notes)
        requireNotNull(form.fixedLoan).let {
            assertEquals("12", it.installmentCount)
            assertEquals("480.00", it.fixedPayment)
            assertEquals("2", it.previouslyPaid)
            assertEquals(LoanFrequency.EVERY_TWO_WEEKS, it.frequency)
            assertEquals(11.0, it.annualInterestPercent)
        }

        vm.onCounterpartyNameChange("Caja")
        vm.onPrincipalAmountChange("4800")
        val restored = viewModel(SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) }))
        advanceUntilIdle()
        assertEquals(vm.state.value, restored.state.value)
        verify(exactly = 1) { handoff.take("debt", "owner") }
    }

    @Test fun `expired and foreign debt drafts open blank forms`() = runTest {
        every { handoff.take("expired", "owner") } returns null
        every { handoff.take("other", "different-owner") } returns null
        for ((id, owner) in listOf("expired" to "owner", "other" to "different-owner")) {
            access.value = LocalAccess.Available(owner, RemoteSession.Absent)
            val vm = viewModel(SavedStateHandle(mapOf("draft" to id)))
            advanceUntilIdle()
            assertEquals("", vm.state.value.counterpartyName)
            assertEquals("", vm.state.value.principalAmount)
            assertNull(vm.state.value.fixedLoan)
        }
    }
}
