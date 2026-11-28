package com.kipu.app.feature.budgets.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.movements.domain.ActionProposal
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BudgetActionHandoffTest {
    private val dispatcher = StandardTestDispatcher()
    private val handoff = mockk<ActionDraftHandoff>()
    private val kit = BudgetTestKit()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(state: SavedStateHandle, owner: String = TEST_OWNER) = BudgetFormViewModel(
        state, fakeSession(owner), kit.repository, kit.create, kit.edit, FakeCategoryOptions(), TEST_ZONE, handoff,
    )

    private fun BudgetFormViewModel.input() = (state.value as BudgetFormUiState.Content).form.input

    @Test fun `custom range prefills and restores edited inputs without consuming again`() = runTest {
        val state = SavedStateHandle(mapOf("draft" to "budget"))
        every { handoff.take("budget", TEST_OWNER) } returns ActionProposal.Budget(
            Currency.USD, 60_000, "Comida", listOf("cat-food"), BudgetPeriodType.CUSTOM_RANGE, LocalDate.of(2026, 12, 1),
        )
        val vm = viewModel(state)
        advanceUntilIdle()
        val initial = vm.input()
        assertEquals("Comida", initial.name)
        assertEquals("600.00", initial.limitText)
        assertEquals("USD", initial.currency)
        assertEquals("cat-food", initial.categoryId)
        assertEquals(BudgetPeriodType.CUSTOM_RANGE, initial.periodType)
        assertEquals("2026-12-01", initial.rangeStartText)
        assertEquals("", initial.rangeEndText)

        vm.update { it.copy(name = "Mercado", rangeEndText = "2026-12-15") }
        val edited = vm.input()
        val restored = viewModel(SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) }))
        advanceUntilIdle()
        assertEquals(edited, restored.input())
        verify(exactly = 1) { handoff.take("budget", TEST_OWNER) }
    }

    @Test fun `unavailable draft opens a blank budget form`() = runTest {
        every { handoff.take("expired", TEST_OWNER) } returns null
        every { handoff.take("other", "different-owner") } returns null
        for ((id, owner) in listOf("expired" to TEST_OWNER, "other" to "different-owner")) {
            val vm = viewModel(SavedStateHandle(mapOf("draft" to id)), owner)
            advanceUntilIdle()
            assertEquals("", vm.input().name)
            assertEquals("", vm.input().limitText)
            assertNull(vm.input().categoryId)
        }
    }
}
