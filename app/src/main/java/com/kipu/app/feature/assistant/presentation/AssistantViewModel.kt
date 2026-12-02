package com.kipu.app.feature.assistant.presentation

import android.content.Context
import android.net.Uri
import java.io.File
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.R
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.assistant.domain.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

enum class AssistantRole { USER, ASSISTANT }
enum class AssistantMessageStatus { PENDING, READY, FAILED }

private val receiptBatchLabel = Regex("[2-$MAX_RECEIPT_ATTACHMENTS] boletas adjuntas")

internal fun isReceiptMessage(text: String, label: String): Boolean {
    val heading = text.substringBefore(" · ")
    return heading == label || receiptBatchLabel.matches(heading)
}

internal data class AssistantMessage(
    val id: String,
    val role: AssistantRole,
    val text: String,
    val blocks: List<AssistantBlock>,
    val createdAt: Long,
    val status: AssistantMessageStatus,
    val attachments: List<ReceiptAttachment> = emptyList(),
)

data class AssistantProposalId(val messageId: String, val blockIndex: Int)

sealed interface AssistantProposalState {
    data object Idle : AssistantProposalState
    data object Confirming : AssistantProposalState
    data object Done : AssistantProposalState
    data class Registered(val movementId: String) : AssistantProposalState
    data object Followed : AssistantProposalState
    data class Failed(val error: AssistantActionError) : AssistantProposalState
}

internal data class AssistantUiState(
    val origin: AssistantOrigin,
    val conversationId: String? = null,
    val historyReady: Boolean = false,
    val messages: List<AssistantMessage> = emptyList(),
    val progress: AssistantProgress = AssistantProgress.IDLE,
    val error: AssistantError? = null,
    val availabilityError: AssistantError? = null,
    val quota: AssistantQuota? = null,
    val suggestions: List<AssistantSuggestion> = AssistantSuggestions.forOrigin(origin),
    val proposals: Map<AssistantProposalId, AssistantProposalState> = emptyMap(),
    val history: List<AssistantConversation> = emptyList(),
    /** True when retry can use the current turn instead of reserving another monthly unit. */
    val canResumeTurn: Boolean = false,
    val suggestedBudgetDrafts: Map<String, AssistantBlock.Proposal> = emptyMap(),
) {
    val sending get() = progress != AssistantProgress.IDLE

    internal val activeFollowUp: Pair<AssistantProposalId, ProposalQuestion>?
        get() {
            val message = messages.lastOrNull()?.takeIf { it.role == AssistantRole.ASSISTANT } ?: return null
            return message.blocks.withIndex().firstNotNullOfOrNull { (index, block) ->
                val id = AssistantProposalId(message.id, index)
                val action = (block as? AssistantBlock.Proposal)?.action as? AssistantAction.Creation
                action?.preview?.guidance?.question
                    ?.takeIf { proposals[id] == AssistantProposalState.Idle }
                    ?.let { id to it }
            }
        }
}

sealed interface AssistantEvent {
    data class Navigate(val route: String) : AssistantEvent
    data class PrefillInput(val text: String) : AssistantEvent
}

internal data class ReceiptDraft(
    val attachments: List<ReceiptAttachment> = emptyList(),
    val preparing: Boolean = false,
    val errorRes: Int? = null,
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val session: SessionCoordinator,
    private val agent: KipuAgentSession,
    private val history: AssistantHistory,
    private val actions: AssistantActionExecutor,
) : ViewModel() {
    private val initialOrigin = AssistantOrigin.fromWire(savedStateHandle[ARG_ORIGIN])
    internal val noticeQuestion: String? = savedStateHandle[ARG_NOTICE_QUESTION]
    private val _state = MutableStateFlow(AssistantUiState(initialOrigin))
    internal val state = _state.asStateFlow()

    private val _events = Channel<AssistantEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val owner get() = (session.localAccess.value as? LocalAccess.Available)?.userId
    private var messagesJob: Job? = null
    private var quotaJob: Job? = null
    private val _receiptDraft = MutableStateFlow(ReceiptDraft())
    internal val receiptDraft = _receiptDraft.asStateFlow()
    private val sentAttachments = mutableMapOf<String, List<ReceiptAttachment>>()
    private var attachmentJob: Job? = null
    private var turnJob: Job? = null
    private var actionJob: Job? = null
    private var turnGeneration = 0L
    private var retryMessageId: String? = null
    private var continuation: PendingContinuation? = null

    init {
        viewModelScope.launch {
            session.localAccess.map { (it as? LocalAccess.Available)?.userId }
                .distinctUntilChanged().collectLatest { userId ->
                    resetConversation()
                    clearSentAttachments()
                    quotaJob?.cancel()
                    actionJob?.cancel()
                    while (_events.tryReceive().isSuccess) {
                        // Discard events emitted for the previous access state.
                    }
                    _state.value = AssistantUiState(initialOrigin)
                    if (userId == null) return@collectLatest
                    val previous = savedStateHandle.get<String>(ACTIVE_CONVERSATION)
                    val openingGeneration = turnGeneration
                    launch {
                        var restoreOnOpen = true
                        history.list(userId).collect { rows ->
                            if (restoreOnOpen && owner == userId && turnGeneration == openingGeneration) {
                                val recent = rows.firstOrNull()?.takeIf {
                                    val age = System.currentTimeMillis() - it.updatedAt
                                    age in 0..30.minutes.inWholeMilliseconds
                                }
                                val chat = rows.firstOrNull { it.id == previous } ?: recent.takeIf { noticeQuestion == null }
                                if (chat != null) watch(userId, chat.id, AssistantOrigin.fromWire(chat.origin))
                            }
                            restoreOnOpen = false
                            _state.update { it.copy(history = rows, historyReady = true) }
                        }
                    }
                    launch {
                        agent.observeConsent(userId).collect {
                            if (!it) {
                                continuation = null
                                _state.update { state -> state.copy(canResumeTurn = false) }
                            }
                            refreshQuota()
                        }
                    }
                }
        }
    }

    fun refreshQuota() {
        val user = owner ?: return
        quotaJob?.cancel()
        quotaJob = viewModelScope.launch {
            val result = agent.quota(user)
            if (owner == user && !_state.value.sending) {
                _state.update { it.copy(quota = result.quota, availabilityError = result.error) }
            }
        }
    }

    fun useSuggestion(suggestion: AssistantSuggestion) {
        val title = context.getString(suggestion.titleRes)
        if (suggestion.requiresInput) _events.trySend(AssistantEvent.PrefillInput(title.removeSuffix("…")))
        else sendText(title)
    }

    fun sendText(text: String) {
        val message = text.trim()
        if (message.isEmpty()) return
        if (!validAgentText(message, 1200)) {
            _state.update { it.copy(error = AssistantError.INVALID_MESSAGE) }
            return
        }
        val pending = _state.value.activeFollowUp
        if (pending?.second?.field == FollowUpField.MERCHANT) {
            answerProposal(pending.first, message)
            return
        }
        send(message, null)
    }

    fun answerProposal(id: AssistantProposalId, value: String) {
        val user = owner ?: return
        val current = _state.value
        val active = current.activeFollowUp ?: return
        if (active.first != id || current.sending || actionJob?.isActive == true) return
        val conversation = current.conversationId ?: return
        val proposal = current.messages.last().blocks.getOrNull(id.blockIndex) as? AssistantBlock.Proposal ?: return
        val action = proposal.action as? AssistantAction.Creation ?: return
        val guidance = action.preview?.guidance?.answer(value)
        if (guidance == null) {
            _state.update { it.copy(error = AssistantError.INVALID_MESSAGE) }
            return
        }
        val label = active.second.options.firstOrNull { it.id == value }?.label ?: value.trim()
        _state.update { it.copy(progress = AssistantProgress.SENDING, error = null) }
        actionJob = viewModelScope.launch {
            try {
                val preview = actions.prepareCreation(user, action, guidance.originalPhrase, guidance)
                    ?: error("Proposal unavailable")
                val raw = JsonObject(agentJson.encodeToJsonElement(action.payload).jsonObject + buildMap {
                    put("tipo", JsonPrimitive("propuesta_accion"))
                    put("resumen", JsonPrimitive(proposal.summary))
                    put("borrador_local", agentJson.encodeToJsonElement(preview))
                    action.receipt?.let { put("boleta", agentJson.encodeToJsonElement(it)) }
                })
                val answer = message(UUID.randomUUID().toString(), conversation, USER, label, READY)
                val reply = message(UUID.randomUUID().toString(), conversation, ASSISTANT, "", READY)
                    .copy(blocksJson = agentJson.encodeToString(listOf(raw)))
                history.followProposal(user, id.messageId, answer, reply)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (owner == user) _state.update { it.copy(error = AssistantError.UNAVAILABLE) }
            } finally {
                if (owner == user) _state.update { it.copy(progress = AssistantProgress.IDLE) }
            }
        }
    }

    internal fun addReceiptAttachments(uris: List<Uri>, capture: File? = null) {
        val draft = _receiptDraft.value
        when {
            uris.isEmpty() || draft.preparing || _state.value.sending -> {
                capture?.delete()
                return
            }
            uris.size > MAX_RECEIPT_ATTACHMENTS - draft.attachments.size -> {
                capture?.delete()
                receiptError(R.string.assistant_receipt_limit)
                return
            }
        }
        _receiptDraft.value = draft.copy(preparing = true, errorRes = null)
        attachmentJob = viewModelScope.launch {
            val prepared = mutableListOf<ReceiptAttachment>()
            var errorRes: Int? = null
            var added = false
            try {
                withContext(Dispatchers.IO) {
                    val directory = File(context.cacheDir, "assistant-receipts")
                    for (uri in uris) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        try {
                            prepared += prepareReceiptAttachment(context.contentResolver, uri, directory)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            if (errorRes == null) {
                                errorRes = (failure as? ReceiptAttachmentException)?.messageRes
                                    ?: R.string.assistant_receipt_error
                            }
                        }
                    }
                }
                _receiptDraft.value = ReceiptDraft(draft.attachments + prepared, errorRes = errorRes)
                added = true
            } finally {
                capture?.delete()
                if (!added) prepared.forEach(ReceiptAttachment::delete)
            }
        }
    }

    internal fun receiptError(messageRes: Int) {
        _receiptDraft.update { it.copy(errorRes = messageRes) }
    }

    internal fun removeReceiptAttachment(attachment: ReceiptAttachment) {
        if (_receiptDraft.value.preparing || _state.value.sending) return
        _receiptDraft.update { it.copy(attachments = it.attachments - attachment, errorRes = null) }
        attachment.delete()
    }

    private fun clearReceiptDraft() {
        attachmentJob?.cancel()
        val draft = _receiptDraft.value
        _receiptDraft.value = ReceiptDraft()
        draft.attachments.forEach(ReceiptAttachment::delete)
    }

    override fun onCleared() {
        clearReceiptDraft()
        clearSentAttachments()
        super.onCleared()
    }

    private fun clearSentAttachments() {
        sentAttachments.values.flatten().forEach(ReceiptAttachment::delete)
        sentAttachments.clear()
    }

    internal fun sendReceipt(text: String) {
        val draft = _receiptDraft.value
        if (draft.preparing || draft.attachments.isEmpty() || _state.value.sending) return
        if (_state.value.quota?.remaining?.let { it < draft.attachments.size } == true) {
            receiptError(R.string.assistant_receipt_quota)
            return
        }
        val label = if (draft.attachments.size == 1) context.getString(R.string.assistant_receipt_attached)
        else context.getString(R.string.assistant_receipts_attached, draft.attachments.size)
        val caption = text.trim()
        val message = if (caption.isEmpty()) label else "$label · $caption"
        if (!validAgentText(message, 1200)) {
            _state.update { it.copy(error = AssistantError.INVALID_MESSAGE) }
            return
        }
        send(message, null, draft.attachments)
    }

    fun retry() {
        val current = _state.value
        val last = current.messages.lastOrNull()?.takeIf {
            it.role == AssistantRole.USER && it.status != AssistantMessageStatus.READY
        } ?: return
        if (isReceiptMessage(last.text, context.getString(R.string.assistant_receipt_attached))) return
        if (continuation?.expired() == true) {
            continuation = null
            _state.update { it.copy(error = AssistantError.TOKEN_EXPIRED, canResumeTurn = false) }
            return
        }
        send(last.text, last.id)
    }

    private fun send(text: String, replacingId: String?, attachments: List<ReceiptAttachment>? = null) {
        val user = owner ?: return
        val current = _state.value
        if (current.sending || actionJob?.isActive == true) return
        if (replacingId == null || replacingId != retryMessageId) continuation = null
        val retry = continuation
        val generation = ++turnGeneration
        _state.update { it.copy(progress = AssistantProgress.SENDING, error = null, canResumeTurn = false) }
        if (attachments != null) _receiptDraft.value = ReceiptDraft()
        val start = if (attachments == null) CoroutineStart.DEFAULT else CoroutineStart.UNDISPATCHED
        turnJob = viewModelScope.launch(start = start) {
            var messageId = replacingId
            var restoreDraft = true
            var appended = false
            try {
                val payloads = attachments?.let { files ->
                    withContext(Dispatchers.IO) { files.map(ReceiptAttachment::payload) }
                }
                val conversationId = current.conversationId
                    ?: history.create(user, text.title(), current.origin.wireName).id.also { watch(user, it, current.origin) }
                val id = messageId ?: UUID.randomUUID().toString().also { messageId = it }
                if (replacingId == null) {
                    if (attachments != null) sentAttachments[id] = attachments
                    history.append(user, message(id, conversationId, USER, text, PENDING))
                    appended = true
                } else history.status(user, id, PENDING)
                val context = history.recentContext(user, conversationId, id).mapNotNull(::toAgentMessage) + AgentMessage(USER, text)
                restoreDraft = false
                when (val response = agent.turn(user, current.origin, context, retry, payloads) { progress ->
                    _state.update { it.copy(progress = progress) }
                }) {
                    is AssistantTurn.Answer -> {
                        val snapshots = response.results.associateBy { it.id }
                        val proposalTools = mutableSetOf<String>()
                        val blocks = response.blocks.mapNotNull { serverBlock ->
                            val raw = JsonObject(serverBlock - "revision_local" - "borrador_local")
                            when (val block = raw.toBlock(snapshots)) {
                                null -> null
                                is AssistantBlock.Proposal -> {
                                    block.action.targetTool()?.let(proposalTools::add)
                                    val action = block.action
                                    if (action is AssistantAction.Creation) {
                                        val preview = actions.prepareCreation(user, action, text, ProposalGuidance(text))
                                        if (preview == null) raw else JsonObject(raw + ("borrador_local" to agentJson.encodeToJsonElement(preview)))
                                    } else {
                                        val review = actions.prepareReview(user, action, response.results)
                                        if (review == null) raw else JsonObject(raw + ("revision_local" to agentJson.encodeToJsonElement(review)))
                                    }
                                }
                                else -> raw
                            }
                        }
                        val replyGroups = if (attachments != null) {
                            // History claims actions by message ID, so each proposal needs its own row.
                            val groups = mutableListOf<List<JsonObject>>()
                            var group = mutableListOf<JsonObject>()
                            for (block in blocks) {
                                group.add(block)
                                if (block.string("tipo") == "propuesta_accion") {
                                    groups.add(group)
                                    group = mutableListOf()
                                }
                            }
                            if (group.isNotEmpty()) groups.add(group)
                            groups
                        } else listOf(blocks)
                        val replies = replyGroups.map { group ->
                            val replyText = group.filter { it.string("tipo") == "texto" }
                                .mapNotNull { it.string("texto") }.joinToString("\n")
                            message(UUID.randomUUID().toString(), conversationId, ASSISTANT, replyText, READY).copy(
                                blocksJson = agentJson.encodeToString(group),
                                toolResultsJson = agentJson.encodeToString(response.results.filter { snapshot ->
                                    snapshot.tool in proposalTools || group.any { it.string("id_llamada") == snapshot.id }
                                }),
                            )
                        }
                        if (attachments == null) history.finishTurn(user, id, replies.single())
                        else history.finishReceiptBatch(user, id, replies)
                        continuation = null
                        retryMessageId = null
                        _state.update { it.copy(quota = response.quota, availabilityError = null) }
                    }
                    is AssistantTurn.Failed -> {
                        restoreDraft = response.failedBeforeRequest
                        history.status(user, id, FAILED)
                        retryMessageId = id
                        continuation = response.continuation
                        _state.update {
                            it.copy(error = response.error, quota = response.quota ?: it.quota, canResumeTurn = continuation != null)
                        }
                    }
                }
            } catch (error: CancellationException) {
                withContext(NonCancellable) {
                    messageId?.let { runCatching { history.failPendingTurn(user, it) } }
                }
                throw error
            } catch (_: Exception) {
                if (owner == user && turnGeneration == generation) {
                    messageId?.let { runCatching { history.status(user, it, FAILED) } }
                    _state.update { it.copy(error = AssistantError.UNAVAILABLE) }
                }
            } finally {
                if (attachments != null) {
                    if (restoreDraft && owner == user && turnGeneration == generation) {
                        sentAttachments.remove(messageId)
                        _receiptDraft.value = ReceiptDraft(attachments)
                        _state.update { state ->
                            state.copy(messages = state.messages.map {
                                if (it.id == messageId) it.copy(attachments = emptyList()) else it
                            })
                        }
                    } else if (!appended) {
                        sentAttachments.remove(messageId)
                        attachments.forEach(ReceiptAttachment::delete)
                    }
                }
                if (owner == user && turnGeneration == generation) _state.update { it.copy(progress = AssistantProgress.IDLE) }
            }
        }
    }

    fun confirmAction(id: AssistantProposalId) = act(id, confirm = true)
    fun editAction(id: AssistantProposalId) = act(id, confirm = false)
    fun splitReceipt(id: AssistantProposalId) = act(id, confirm = false, split = true)

    internal fun proposeInsightBudget(source: AssistantProposalId, selected: AssistantInsightBudget) {
        val user = owner ?: return
        val current = _state.value
        val conversationId = current.conversationId ?: return
        if (current.sending || actionJob?.isActive == true) return
        val sourceMessage = current.messages.firstOrNull { it.id == source.messageId } ?: return
        val card = sourceMessage.blocks.getOrNull(source.blockIndex) as? AssistantBlock.Card ?: return
        val suggestions = (card.data as? AssistantInsightData.Budgets)?.sugerencias ?: return
        val entry = suggestions.firstOrNull { it == selected } ?: return
        val id = entry.proposalId(source.messageId)
        if (id in current.suggestedBudgetDrafts) return

        actionJob = viewModelScope.launch {
            try {
                val block = entry.proposalBlock(entry.nombre)
                history.append(user, message(id, conversationId, SUGGESTED_BUDGET_ROLE, "", READY).copy(
                    blocksJson = agentJson.encodeToString(listOf(block)),
                ))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (owner == user && _state.value.conversationId == conversationId) {
                    _state.update { it.copy(error = AssistantError.UNAVAILABLE) }
                }
            }
        }
    }

    fun openDestination(route: String) {
        val user = owner ?: return
        val conversationId = _state.value.conversationId
        viewModelScope.launch {
            if (conversationId != null) {
                try {
                    history.touch(user, conversationId)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Navigation remains available if the history update fails.
                }
            }
            if (owner == user && _state.value.conversationId == conversationId) {
                _events.send(AssistantEvent.Navigate(route))
            }
        }
    }

    private fun act(id: AssistantProposalId, confirm: Boolean, split: Boolean = false) {
        val user = owner ?: return
        val current = _state.value
        if (current.sending || actionJob?.isActive == true) return
        val messageIndex = current.messages.indexOfFirst { it.id == id.messageId }
        val budgetDraft = current.suggestedBudgetDrafts[id.messageId]?.takeIf { id.blockIndex == 0 }
        val proposal = budgetDraft
            ?: current.messages.getOrNull(messageIndex)?.blocks?.getOrNull(id.blockIndex) as? AssistantBlock.Proposal
            ?: return
        val status = current.proposals[id]
        if (status == AssistantProposalState.Done || status == AssistantProposalState.Confirming ||
            status == AssistantProposalState.Followed || status is AssistantProposalState.Registered) return
        if (confirm && status == AssistantProposalState.Failed(AssistantActionError.INTERRUPTED)) return
        val creation = proposal.action as? AssistantAction.Creation
        val phrase = if (budgetDraft != null) "" else creation?.preview?.guidance?.originalPhrase
            ?: current.messages.take(messageIndex).lastOrNull { it.role == AssistantRole.USER }?.text.orEmpty()
        if (confirm && proposal.confirmBlocker(phrase) != null) return
        proposalStatus(id, AssistantProposalState.Confirming)
        actionJob = viewModelScope.launch {
            var claimed = false
            try {
                // Movement creation claims and consumes the proposal in the same Room transaction as the save.
                if (confirm && budgetDraft == null && creation?.kind != CreationKind.MOVEMENTS) {
                    claimed = history.claimAction(user, id.messageId)
                    if (!claimed) {
                        proposalStatus(id, AssistantProposalState.Failed(AssistantActionError.CHANGED))
                        return@launch
                    }
                }
                val outcome = if (confirm) actions.confirm(user, proposal.action, phrase, id.messageId, proposal.review)
                    else actions.editRoute(user, proposal.action, phrase, id.messageId, split)
                when (outcome) {
                    is AssistantActionResult.Registered ->
                        proposalStatus(id, AssistantProposalState.Registered(outcome.movementId))
                    AssistantActionResult.Done -> {
                        if (budgetDraft == null) history.status(user, id.messageId, ACTION_DONE)
                        proposalStatus(id, AssistantProposalState.Done)
                    }
                    is AssistantActionResult.Navigate -> {
                        if (claimed) history.status(user, id.messageId, READY)
                        proposalStatus(id, AssistantProposalState.Idle)
                        if (owner == user && _state.value.conversationId == current.conversationId) {
                            _events.send(AssistantEvent.Navigate(outcome.route))
                        }
                    }
                    is AssistantActionResult.Failed -> {
                        if (claimed) history.status(user, id.messageId, READY)
                        proposalStatus(id, AssistantProposalState.Failed(outcome.error))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                proposalStatus(id, AssistantProposalState.Failed(AssistantActionError.REJECTED))
            }
        }
    }

    private fun proposalStatus(id: AssistantProposalId, status: AssistantProposalState) =
        _state.update { state ->
            if (state.messages.any { it.id == id.messageId } || id.messageId in state.suggestedBudgetDrafts) {
                state.copy(proposals = state.proposals + (id to status))
            }
            else state
        }

    fun newConversation() {
        if (actionJob?.isActive == true) return
        resetConversation()
        savedStateHandle.remove<String>(ACTIVE_CONVERSATION)
        _state.update { it.copy(
            origin = initialOrigin, conversationId = null, messages = emptyList(), progress = AssistantProgress.IDLE,
            error = null, suggestions = AssistantSuggestions.forOrigin(initialOrigin), proposals = emptyMap(), canResumeTurn = false,
            suggestedBudgetDrafts = emptyMap(),
        ) }
    }

    fun openConversation(id: String) {
        val user = owner ?: return
        if (actionJob?.isActive == true) return
        resetConversation()
        messagesJob = viewModelScope.launch {
            val conversation = history.get(user, id) ?: return@launch
            watch(user, id, AssistantOrigin.fromWire(conversation.origin))
        }
    }

    fun renameConversation(id: String, title: String) {
        val user = owner ?: return
        if (title.isBlank()) return
        viewModelScope.launch { history.rename(user, id, title.title()) }
    }

    fun deleteConversation(id: String) {
        val user = owner ?: return
        if (actionJob?.isActive == true) return
        if (_state.value.conversationId == id) newConversation()
        viewModelScope.launch { history.delete(user, id) }
    }

    fun deleteAllConversations() {
        val user = owner ?: return
        if (actionJob?.isActive == true) return
        newConversation()
        viewModelScope.launch { history.deleteAll(user) }
    }

    private fun watch(owner: String, id: String, origin: AssistantOrigin) {
        messagesJob?.cancel()
        savedStateHandle[ACTIVE_CONVERSATION] = id
        _state.update { it.copy(origin = origin, conversationId = id, messages = emptyList(),
            suggestions = AssistantSuggestions.forOrigin(origin), proposals = emptyMap(), suggestedBudgetDrafts = emptyMap()) }
        messagesJob = viewModelScope.launch {
            history.open(owner, id).collect { rows ->
                val messages = rows.map(::toUiMessage)
                val budgetDrafts = messages.mapNotNull { message -> message.suggestedBudgetDraft()?.let { message.id to it } }.toMap()
                val visibleMessages = rows.zip(messages).mapNotNull { (row, message) ->
                    message.takeUnless { row.role == SUGGESTED_BUDGET_ROLE || it.id in budgetDrafts }
                }
                val stored = rows.zip(messages).flatMap { (row, message) ->
                    message.blocks.mapIndexedNotNull { index, block ->
                        if (block !is AssistantBlock.Proposal) null else AssistantProposalId(row.id, index) to
                            row.proposalState(actionJob?.isActive == true)
                    }
                }.toMap()
                _state.update { current ->
                    val statuses = stored.mapValues { (key, status) ->
                        if (status == AssistantProposalState.Idle) current.proposals[key] ?: status else status
                    }
                    current.copy(
                        messages = visibleMessages,
                        proposals = statuses,
                        suggestedBudgetDrafts = budgetDrafts,
                    )
                }
            }
        }
    }

    private fun resetConversation() {
        clearReceiptDraft()
        turnGeneration++
        turnJob?.cancel()
        messagesJob?.cancel()
        retryMessageId = null
        continuation = null
        _state.update { it.copy(progress = AssistantProgress.IDLE, error = null, canResumeTurn = false) }
    }

    private fun toUiMessage(row: AssistantMessageEntity): AssistantMessage {
        val snapshots = runCatching { agentJson.decodeFromString<List<ToolSnapshot>>(row.toolResultsJson) }
            .getOrDefault(emptyList()).associateBy { it.id }
        val blocks = runCatching { agentJson.decodeFromString<List<JsonObject>>(row.blocksJson) }
            .getOrDefault(emptyList()).mapNotNull { it.toBlock(snapshots) }
        return AssistantMessage(
            row.id, if (row.role == USER) AssistantRole.USER else AssistantRole.ASSISTANT, row.text, blocks, row.createdAt,
            when (row.status) {
                FAILED -> AssistantMessageStatus.FAILED
                PENDING -> if (_state.value.sending) AssistantMessageStatus.PENDING else AssistantMessageStatus.FAILED
                else -> AssistantMessageStatus.READY
            },
            sentAttachments[row.id].orEmpty(),
        )
    }

    private fun toAgentMessage(row: AssistantMessageEntity): AgentMessage? {
        val message = toUiMessage(row)
        if (message.suggestedBudgetDraft() != null) return null
        val summaries = message.blocks.mapNotNull { block ->
            when (block) {
                is AssistantBlock.Card -> block.title ?: block.kind.wireName.replace('_', ' ')
                is AssistantBlock.Proposal -> block.summary
                is AssistantBlock.Help -> "Pasos de ayuda"
                is AssistantBlock.Suggestions -> "Sugerencias de seguimiento"
                is AssistantBlock.Link -> block.label
                is AssistantBlock.Text -> null
            }
        }.filter { validAgentText(it, 180) }.take(8)
        val text = row.text.replace(Regex("[\\r\\n]+"), " ").limit(1200).trim()
        val conversationText = text.takeIf { validAgentText(it, 1200) } ?: summaries.firstOrNull()
        return conversationText?.let { AgentMessage(row.role, it, summaries.takeIf { it.isNotEmpty() }) }
    }

    private fun message(id: String, conversation: String, role: String, text: String, status: String) =
        AssistantMessageEntity(id, conversation, role, text, "[]", "[]", System.currentTimeMillis(), status)

    private fun String.title() = trim().limit(80).trimEnd()
    private fun String.limit(max: Int) = substring(0, offsetByCodePoints(0, codePointCount(0, length).coerceAtMost(max)))

    companion object {
        const val ARG_ORIGIN = "origin"
        internal const val ARG_NOTICE_QUESTION = "noticeQuestion"
        private const val ACTIVE_CONVERSATION = "assistant.conversationId"
        private const val USER = "usuario"
        private const val ASSISTANT = "asistente"
        private const val READY = "ready"
        private const val PENDING = "pending"
        private const val FAILED = "failed"
        private const val ACTION_DONE = "action_done"
    }
}

private fun AssistantMessage.suggestedBudgetDraft(): AssistantBlock.Proposal? =
    (blocks.singleOrNull() as? AssistantBlock.Proposal)?.takeIf {
        (it.action as? AssistantAction.Creation)?.preview?.insightBudget != null
    }

internal fun AssistantMessageEntity.proposalState(actionRunning: Boolean): AssistantProposalState = when (status) {
    "action_done" -> registeredMovementId?.let(AssistantProposalState::Registered) ?: AssistantProposalState.Done
    "action_claimed" -> if (actionRunning) AssistantProposalState.Confirming
        else AssistantProposalState.Failed(AssistantActionError.INTERRUPTED)
    "action_followed" -> AssistantProposalState.Followed
    else -> AssistantProposalState.Idle
}
