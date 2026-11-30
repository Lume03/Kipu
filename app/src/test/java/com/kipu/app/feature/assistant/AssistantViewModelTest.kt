package com.kipu.app.feature.assistant

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.assistant.domain.*
import com.kipu.app.feature.assistant.presentation.*
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    @Test fun resumesRecentConversationAcrossEntryPointsAndStartsFreshOnDemand() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = "owner"
            val now = System.currentTimeMillis()
            val chat = AssistantConversation("chat", owner, "Saldos", now, now, "dinero")
            val rows = MutableStateFlow(listOf(chat))
            val coordinator = mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            }
            val history = mockk<AssistantHistory> {
                every { list(owner) } returns rows
                every { open(owner, chat.id) } returns flowOf(emptyList())
            }
            val agent = mockk<KipuAgentSession> {
                every { observeConsent(owner) } returns flowOf(true)
                coEvery { quota(owner) } returns QuotaCheck(AssistantQuota(0, 20))
            }
            fun openChat() = AssistantViewModel(
                SavedStateHandle(mapOf(AssistantViewModel.ARG_ORIGIN to "analisis")),
                mockk(), coordinator, agent, history, mockk(),
            )

            val reopened = openChat()
            runCurrent()
            assertEquals(chat.id, reopened.state.value.conversationId)
            reopened.newConversation()
            assertNull(reopened.state.value.conversationId)
            assertEquals(AssistantOrigin.ANALISIS, reopened.state.value.origin)

            rows.value = listOf(chat.copy(updatedAt = now - 31 * 60_000))
            val expired = openChat()
            runCurrent()
            assertNull(expired.state.value.conversationId)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun sendsSuggestionConfirmsOnceAndRestoresCompletedProposal() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = "owner"
            val access = MutableStateFlow<LocalAccess>(LocalAccess.Available(owner, RemoteSession.Absent))
            val coordinator = mockk<SessionCoordinator> { every { localAccess } returns access }
            val history = mockk<AssistantHistory>()
            val chat = AssistantConversation("chat", owner, "Prueba", 1, 1, "movimientos")
            val record = MutableStateFlow<List<AssistantMessageEntity>>(emptyList())
            every { history.list(owner) } returns flowOf(listOf(chat))
            every { history.open(owner, chat.id) } returns record
            coEvery { history.create(owner, any(), chat.origin) } returns chat
            coEvery { history.get(owner, chat.id) } returns chat
            coEvery { history.append(owner, any()) } coAnswers { record.value += secondArg<AssistantMessageEntity>() }
            coEvery { history.finishTurn(owner, any(), any()) } coAnswers {
                record.value = record.value.map { it.copy(status = "ready") } + thirdArg<AssistantMessageEntity>()
            }
            coEvery { history.claimAction(owner, any()) } returns true
            coEvery { history.status(owner, any(), any()) } coAnswers {
                val id = secondArg<String>()
                record.value = record.value.map { if (it.id == id) it.copy(status = thirdArg()) else it }
            }
            coEvery { history.rename(owner, chat.id, "Renombrado") } just Runs
            coEvery { history.delete(owner, chat.id) } just Runs
            coEvery { history.deleteAll(owner) } just Runs
            val agent = mockk<KipuAgentSession>()
            every { agent.observeConsent(owner) } returns flowOf(true)
            coEvery { agent.quota(owner) } returns QuotaCheck(AssistantQuota(0, 20))
            val raw = agentJson.decodeFromString<JsonObject>(
                """{"tipo":"propuesta_accion","accion":"anular_movimiento","movimiento_id":"movement","resumen":"Anular gasto"}"""
            )
            val requests = mutableListOf<List<AgentMessage>>()
            coEvery { agent.turn(owner, AssistantOrigin.MOVIMIENTOS, capture(requests), null, any()) } returns
                AssistantTurn.Answer(listOf(raw), emptyList(), AssistantQuota(1, 20))
            val actions = mockk<AssistantActionExecutor>()
            every { actions.supports(any()) } returns true
            coEvery { actions.editRoute(owner, AssistantAction.VoidMovement("movement"), "Ver gastos") } returns
                AssistantActionResult.Navigate("movements/editor/movement")
            coEvery { actions.confirm(owner, AssistantAction.VoidMovement("movement"), "Ver gastos", any()) } returns AssistantActionResult.Done
            val context = mockk<Context>()
            val vm = AssistantViewModel(SavedStateHandle(mapOf(AssistantViewModel.ARG_ORIGIN to chat.origin)),
                context, coordinator, agent, history, actions)
            runCurrent()
            assertEquals(listOf(chat), vm.state.value.history)
            val suggestions = vm.state.value.suggestions
            val prefill = suggestions.first { it.requiresInput }
            every { context.getString(prefill.titleRes) } returns "Buscar…"
            vm.useSuggestion(prefill)
            assertEquals(AssistantEvent.PrefillInput("Buscar"), vm.events.first())
            val send = suggestions.first { !it.requiresInput }
            every { context.getString(send.titleRes) } returns "Ver gastos"
            vm.useSuggestion(send)
            assertTrue(vm.state.value.sending)
            runCurrent()
            assertEquals(listOf(AssistantRole.USER, AssistantRole.ASSISTANT), vm.state.value.messages.map { it.role })
            val id = AssistantProposalId(vm.state.value.messages.last().id, 0)
            assertEquals(AssistantProposalState.Idle, vm.state.value.proposals[id])
            vm.editAction(id)
            runCurrent()
            assertEquals(AssistantEvent.Navigate("movements/editor/movement"), vm.events.first())
            assertEquals(AssistantProposalState.Idle, vm.state.value.proposals[id])
            coVerify(exactly = 0) { history.claimAction(any(), any()) }
            vm.confirmAction(id)
            assertEquals(AssistantProposalState.Confirming, vm.state.value.proposals[id])
            vm.confirmAction(id)
            runCurrent()
            assertEquals(AssistantProposalState.Done, vm.state.value.proposals[id])
            coVerify(exactly = 1) { actions.confirm(owner, any(), any(), id.messageId) }
            vm.newConversation()
            assertNull(vm.state.value.conversationId)
            vm.openConversation(chat.id)
            runCurrent()
            assertEquals(AssistantProposalState.Done, vm.state.value.proposals[id])
            vm.sendText("¿Cuál era?")
            runCurrent()
            assertEquals(AgentMessage("asistente", "Anular gasto", listOf("Anular gasto")), requests.last()[1])
            vm.renameConversation(chat.id, "  Renombrado  ")
            vm.deleteConversation(chat.id)
            vm.deleteAllConversations()
            runCurrent()
            assertNull(vm.state.value.conversationId)
            coVerify { history.rename(owner, chat.id, "Renombrado"); history.delete(owner, chat.id); history.deleteAll(owner) }
            access.value = LocalAccess.NoOwner
            runCurrent()
            assertTrue(vm.state.value.history.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }
}
