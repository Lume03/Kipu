package com.kipu.app.feature.assistant

import android.content.Context
import android.net.Uri
import com.kipu.app.R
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    @Test fun receiptSendMovesAttachmentsFromDraftToBubbleAndRestoresOnlyBeforeRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        mockkStatic(::prepareReceiptAttachment)
        try {
            val owner = "owner"
            val chat = AssistantConversation("chat", owner, "Boletas", 1, System.currentTimeMillis(), "movimientos")
            val session = mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            }
            val files = List(2) { mockk<Uri>() }
            val payload = AgentReceiptImage("image/jpeg", "image", null)
            val attachments = files.map { uri ->
                mockk<ReceiptAttachment> {
                    every { payload() } returns payload
                    every { isAvailable() } returns true
                }.also { attachment -> every { prepareReceiptAttachment(any(), uri, any()) } returns attachment }
            }
            val context = mockk<Context> {
                every { cacheDir } returns File("cache")
                every { contentResolver } returns mockk()
                every { getString(R.string.assistant_receipts_attached, 2) } returns "2 boletas adjuntas"
            }
            val records = MutableStateFlow<List<AssistantMessageEntity>>(emptyList())
            val history = mockk<AssistantHistory> {
                every { list(owner) } returns flowOf(listOf(chat))
                every { open(owner, chat.id) } returns records
                coEvery { get(owner, chat.id) } returns chat
                coEvery { append(owner, any()) } coAnswers { records.value += secondArg<AssistantMessageEntity>() }
                coEvery { recentContext(owner, chat.id, any()) } returns emptyList()
                coEvery { status(owner, any(), any()) } coAnswers {
                    val id = secondArg<String>()
                    records.value = records.value.map { if (it.id == id) it.copy(status = thirdArg()) else it }
                }
                coEvery { finishReceiptBatch(owner, any(), any()) } coAnswers {
                    val id = secondArg<String>()
                    records.value = records.value.map { if (it.id == id) it.copy(status = "ready") else it } +
                        thirdArg<List<AssistantMessageEntity>>()
                }
            }
            val entered = Channel<Unit>(Channel.UNLIMITED)
            val replies = Channel<AssistantTurn>()
            val quota = AssistantQuota(0, 20)
            val agent = mockk<KipuAgentSession> {
                every { observeConsent(owner) } returns flowOf(true)
                coEvery { quota(owner) } returns QuotaCheck(quota)
                coEvery { turn(owner, any(), any(), null, listOf(payload, payload), any()) } coAnswers {
                    entered.send(Unit)
                    replies.receive()
                }
            }
            fun openChat() = AssistantViewModel(SavedStateHandle(), context, session, agent, history, mockk())
            val vm = openChat()
            runCurrent()
            suspend fun selectFiles() {
                vm.addReceiptAttachments(files)
                assertEquals(attachments, vm.receiptDraft.first { !it.preparing }.attachments)
            }
            suspend fun sendFiles() {
                vm.sendReceipt("Almuerzo")
                assertTrue(vm.receiptDraft.value.attachments.isEmpty())
                entered.receive()
                runCurrent()
                val bubble = vm.state.value.messages.last()
                assertEquals("2 boletas adjuntas · Almuerzo", bubble.text)
                assertEquals(attachments, bubble.attachments)
            }

            selectFiles()
            sendFiles()
            replies.send(AssistantTurn.Failed(AssistantError.OFFLINE, null, null, failedBeforeRequest = true))
            runCurrent()
            assertEquals(attachments, vm.receiptDraft.value.attachments)
            assertTrue(vm.state.value.messages.last().attachments.isEmpty())

            sendFiles()
            replies.send(AssistantTurn.Failed(AssistantError.TIMEOUT, null, null))
            runCurrent()
            assertTrue(vm.receiptDraft.value.attachments.isEmpty())
            assertEquals(attachments, vm.state.value.messages.last().attachments)

            selectFiles()
            sendFiles()
            replies.send(AssistantTurn.Answer(emptyList(), emptyList(), quota))
            runCurrent()
            assertTrue(vm.receiptDraft.value.attachments.isEmpty())
            assertEquals(attachments, vm.state.value.messages.last().attachments)
            vm.openConversation(chat.id)
            runCurrent()
            assertEquals(attachments, vm.state.value.messages.last().attachments)

            val reopened = openChat()
            runCurrent()
            assertEquals("2 boletas adjuntas · Almuerzo", reopened.state.value.messages.last().text)
            assertTrue(reopened.state.value.messages.last().attachments.isEmpty())
        } finally {
            unmockkStatic(::prepareReceiptAttachment)
            Dispatchers.resetMain()
        }
    }

    @Test fun receiptSelectionAboveFiveIsRejectedBeforeOpeningFiles() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val session = mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.NoOwner)
            }
            val context = mockk<Context>()
            val vm = AssistantViewModel(SavedStateHandle(), context, session, mockk(), mockk(), mockk())
            runCurrent()
            vm.addReceiptAttachments(List(6) { mockk<Uri>() })
            assertEquals(R.string.assistant_receipt_limit, vm.receiptDraft.value.errorRes)
            assertTrue(vm.receiptDraft.value.attachments.isEmpty())
            assertFalse(vm.receiptDraft.value.preparing)
            verify { context wasNot Called }
        } finally {
            Dispatchers.resetMain()
        }
    }


    @Test fun budgetSuggestionBecomesAnInlineActionAndStaysConsumedAfterHistoryReopens() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = "owner"
            val chat = AssistantConversation("chat", owner, "Presupuesto", 1, System.currentTimeMillis(), "planificacion")
            val session = mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            }
            val suggestion = AssistantInsightBudget("food", "Comida", "PEN", AssistantMoney(14_000), AssistantMoney(14_500))
            val snapshot = ToolSnapshot("budgets", BUDGET_INSIGHT, AssistantInsightData.Budgets(
                listOf(suggestion), listOf(AssistantInsightHistory("PEN", 3)), emptyMap(),
            ))
            val source = AssistantMessageEntity(
                "suggestions", chat.id, "asistente", "", """[{"tipo":"presupuestos_sugeridos","id_llamada":"budgets"}]""",
                agentJson.encodeToString(listOf(snapshot)), 1, "ready",
            )
            val records = MutableStateFlow(listOf(source))
            val history = mockk<AssistantHistory> {
                every { list(owner) } returns flowOf(listOf(chat))
                every { open(owner, chat.id) } returns records
                coEvery { get(owner, chat.id) } returns chat
                coEvery { append(owner, any()) } coAnswers { records.value += secondArg<AssistantMessageEntity>() }
            }
            val agent = mockk<KipuAgentSession> {
                every { observeConsent(owner) } returns flowOf(true)
                coEvery { quota(owner) } returns QuotaCheck(AssistantQuota(0, 20))
            }
            val id = AssistantProposalId(suggestion.proposalId(source.id), 0)
            val actions = mockk<AssistantActionExecutor> {
                coEvery { editRoute(owner, any(), "", id.messageId) } returns AssistantActionResult.Navigate("budgets/new?draft=test")
                coEvery { confirm(owner, any(), "", id.messageId, null) } coAnswers {
                    records.value = records.value.map { if (it.id == id.messageId) it.copy(status = "action_done") else it }
                    AssistantActionResult.Done
                }
            }
            val vm = AssistantViewModel(SavedStateHandle(), mockk(), session, agent, history, actions)
            runCurrent()
            repeat(2) { vm.proposeInsightBudget(AssistantProposalId(source.id, 0), suggestion) }
            runCurrent()
            assertEquals(listOf(source.id), vm.state.value.messages.map { it.id })
            assertEquals(AssistantProposalState.Idle, vm.state.value.proposals[id])
            coVerify(exactly = 1) { history.append(owner, match { it.role == SUGGESTED_BUDGET_ROLE }) }
            vm.editAction(id)
            runCurrent()
            assertEquals(AssistantEvent.Navigate("budgets/new?draft=test"), vm.events.first())
            assertEquals(AssistantProposalState.Idle, vm.state.value.proposals[id])

            repeat(2) { vm.confirmAction(id) }
            runCurrent()
            vm.openConversation(chat.id)
            runCurrent()
            assertEquals(listOf(source.id), vm.state.value.messages.map { it.id })
            assertEquals(AssistantProposalState.Done, vm.state.value.proposals[id])
            vm.confirmAction(id)
            runCurrent()
            coVerify(exactly = 1) { actions.confirm(owner, any(), "", id.messageId, null) }
            coVerify(exactly = 0) { agent.turn(any(), any(), any(), any(), any(), any()) }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun guidedReceiptContinuesLocallyAcrossHistoryReopen() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = "owner"
            val chat = AssistantConversation("chat", owner, "Boleta", 1, System.currentTimeMillis(), "movimientos")
            val session = mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            }
            val history = mockk<AssistantHistory>()
            val actions = mockk<AssistantActionExecutor>()
            val agent = mockk<KipuAgentSession> {
                every { observeConsent(owner) } returns flowOf(true)
                coEvery { quota(owner) } returns QuotaCheck(AssistantQuota(20, 20))
            }
            val raw = agentJson.decodeFromString<JsonObject>(
                """{"tipo":"propuesta_accion","accion":"movimientos","resumen":"Boleta",
                    "movimientos":[{"tipo":"gasto","monto":30}],
                    "boleta":{"moneda":"PEN","items":[{"description":"Pan","quantity":2,"amount_minor":3000}]}}"""
            )
            val creation = (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action as AssistantAction.Creation
            val guidance = ProposalGuidance("Boleta adjunta", question = ProposalQuestion(
                FollowUpField.ACCOUNT, 0, listOf(FollowUpOption("cash", "Efectivo")),
            ))
            val preview = CreationPreview(creation.payload, missingMovementField = "ACCOUNT", guidance = guidance)
            val first = AssistantMessageEntity("receipt", chat.id, "asistente", "", agentJson.encodeToString(listOf(
                JsonObject(raw + ("borrador_local" to agentJson.encodeToJsonElement(preview))),
            )), "[]", 1, "ready")
            val records = MutableStateFlow(listOf(first))
            every { history.list(owner) } returns flowOf(listOf(chat))
            every { history.open(owner, chat.id) } returns records
            coEvery { history.get(owner, chat.id) } returns chat
            coEvery { history.followProposal(owner, any(), any(), any()) } coAnswers {
                records.value = records.value.map {
                    if (it.id == secondArg<String>()) it.copy(status = "action_followed") else it
                } + thirdArg<AssistantMessageEntity>() + arg<AssistantMessageEntity>(3)
                true
            }
            coEvery { actions.prepareCreation(owner, any(), "Boleta adjunta", any()) } coAnswers {
                val answer = arg<ProposalGuidance>(3)
                val question = ProposalQuestion(FollowUpField.MERCHANT, 0).takeIf { answer.answers.size == 1 }
                CreationPreview(creation.payload, missingMovementField = "MERCHANT".takeIf { question != null },
                    guidance = answer.copy(question = question))
            }
            val vm = AssistantViewModel(SavedStateHandle(), mockk(), session, agent, history, actions)
            runCurrent()
            val questionId = AssistantProposalId(first.id, 0)
            vm.answerProposal(questionId, "cash")
            runCurrent()
            assertEquals(AssistantProposalState.Followed, vm.state.value.proposals[questionId])
            assertEquals(FollowUpField.MERCHANT, vm.state.value.activeFollowUp?.second?.field)

            vm.newConversation()
            vm.openConversation(chat.id)
            runCurrent()
            vm.sendText("Chifa Central")
            runCurrent()
            assertNull(vm.state.value.activeFollowUp)
            assertEquals(listOf("Efectivo", "Chifa Central"), vm.state.value.messages.filter { it.role == AssistantRole.USER }.map { it.text })
            val summary = (vm.state.value.messages.last().blocks.single() as AssistantBlock.Proposal).action
                as AssistantAction.Creation
            assertEquals(creation.receipt?.items, summary.receipt?.items)
            assertEquals(listOf("cash", "Chifa Central"), summary.preview?.guidance?.answers?.map { it.value })
            coVerify(exactly = 0) { agent.turn(any(), any(), any(), any(), any(), any()) }
        } finally {
            Dispatchers.resetMain()
        }
    }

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
            coEvery { history.recentContext(owner, chat.id, any()) } coAnswers {
                record.value.filter { it.id != thirdArg<String>() && it.status in setOf("ready", "action_done") }.takeLast(11)
            }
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
            val snapshot = ToolSnapshot("lookup", "buscar_movimientos", AssistantToolData.Movements(
                listOf(Movement("movement", "Taxi QA", "2026-11-30", "gasto", "PEN", AssistantMoney(300))),
            ))
            val reviewed = ProposalReview("Taxi QA", "PEN", 300, "2026-11-30", 1)
            coEvery { agent.turn(owner, AssistantOrigin.MOVIMIENTOS, capture(requests), null, null, any()) } returns
                AssistantTurn.Answer(listOf(raw), listOf(snapshot), AssistantQuota(1, 20))
            val actions = mockk<AssistantActionExecutor>()
            coEvery { actions.prepareReview(owner, AssistantAction.VoidMovement("movement"), listOf(snapshot)) } returns reviewed
            coEvery { actions.editRoute(owner, AssistantAction.VoidMovement("movement"), "Ver gastos", any()) } returns
                AssistantActionResult.Navigate("movements/editor/movement")
            coEvery { actions.confirm(owner, AssistantAction.VoidMovement("movement"), "Ver gastos", any(), reviewed) } returns AssistantActionResult.Done
            val context = mockk<Context>()
            val vm = AssistantViewModel(SavedStateHandle(mapOf(AssistantViewModel.ARG_ORIGIN to chat.origin)),
                context, coordinator, agent, history, actions)
            assertFalse(vm.state.value.historyReady)
            runCurrent()
            assertTrue(vm.state.value.historyReady)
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
            assertEquals(listOf(snapshot), agentJson.decodeFromString<List<ToolSnapshot>>(record.value.last().toolResultsJson))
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
            coVerify(exactly = 1) { actions.confirm(owner, any(), any(), id.messageId, reviewed) }
            vm.newConversation()
            assertNull(vm.state.value.conversationId)
            vm.openConversation(chat.id)
            runCurrent()
            assertEquals(AssistantProposalState.Done, vm.state.value.proposals[id])
            assertEquals(reviewed, (vm.state.value.messages.last().blocks.single() as AssistantBlock.Proposal).review)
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
            assertFalse(vm.state.value.historyReady)
            assertTrue(vm.state.value.history.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }
}
