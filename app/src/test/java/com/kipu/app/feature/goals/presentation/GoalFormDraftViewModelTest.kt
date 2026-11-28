package com.kipu.app.feature.goals.presentation

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.goals.domain.model.GoalBackingAccount
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.ui.theme.KipuTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val goal = ActionProposal.Goal(
    Currency.USD, 300_000, "Viaje a Cusco", LocalDate.of(2027, 7, 31), "trip", "savings",
)

@OptIn(ExperimentalCoroutinesApi::class)
class GoalFormDraftViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.Absent))
    private val session = mockk<SessionCoordinator> { every { localAccess } returns access }
    private val handoff = mockk<ActionDraftHandoff>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `opens with the full proposal and restores the owner without consuming again`() = runTest {
        val state = SavedStateHandle(mapOf("draft" to "goal"))
        every { handoff.take("goal", "owner") } returns goal
        val vm = GoalFormDraftViewModel(state, session, handoff)
        runCurrent()
        assertEquals(GoalFormDraftViewModel.Draft("owner", goal), vm.draft.value)
        val restored = GoalFormDraftViewModel(SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) }),
            session, handoff)
        runCurrent()
        assertEquals(GoalFormDraftViewModel.Draft("owner", null), restored.draft.value)
        verify(exactly = 1) { handoff.take("goal", "owner") }

        access.value = LocalAccess.Available("other", RemoteSession.Absent)
        assertFalse(restored.isCurrentOwner(restored.draft.value?.owner))
    }

    @Test fun `expired and foreign drafts have no goal proposal`() = runTest {
        every { handoff.take("expired", "owner") } returns null
        every { handoff.take("foreign", "owner") } returns null
        for (id in listOf("expired", "foreign")) {
            val vm = GoalFormDraftViewModel(SavedStateHandle(mapOf("draft" to id)), session, handoff)
            runCurrent()
            assertNull(vm.draft.value?.proposal)
            assertEquals("owner", vm.draft.value?.owner)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w375dp-h812dp")
class GoalDraftFormRestorationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `screen restores edited goal fields after the handoff proposal is gone`() {
        val restoration = StateRestorationTester(compose)
        val proposal = mutableStateOf<ActionProposal.Goal?>(goal)
        val zero = Money(0, Currency.USD)
        val accounts = listOf(GoalBackingAccount("savings", "Ahorros USD", Currency.USD, zero, zero, zero, zero))
        val icon = requireNotNull(GoalIdea.fromKey("trip")).iconKey
        var saved: List<Any?> = emptyList()
        restoration.setContent {
            val draft = proposal.value
            KipuTheme {
                GoalFormScreen(
                    existingGoal = null, accounts = accounts, isSaving = false, errorMessage = null,
                    onNavigateBack = {}, initialName = draft?.name.orEmpty(),
                    initialIconKey = GoalIdea.fromKey(draft?.ideaKey)?.iconKey,
                    initialTarget = draft?.amountMinor, initialCurrency = draft?.currency ?: Currency.PEN,
                    initialDate = draft?.deadline, initialAccountId = draft?.accountId,
                    onSave = { _, name, target, date, accountId, _, iconKey ->
                        saved = listOf(name, target, date, accountId, iconKey)
                    },
                )
            }
        }
        val name = compose.onNodeWithTag("goal_form_name")
        name.assertTextContains("Viaje a Cusco")
        name.performTextReplacement("Viaje familiar")
        compose.runOnIdle { proposal.value = null }
        restoration.emulateSavedInstanceStateRestore()
        name.assertTextContains("Viaje familiar")
        compose.onNodeWithTag("goal_save_button").performClick()
        compose.runOnIdle {
            assertEquals(listOf("Viaje familiar", Money(300_000, Currency.USD), goal.deadline, "savings", icon), saved)
        }
    }
}
