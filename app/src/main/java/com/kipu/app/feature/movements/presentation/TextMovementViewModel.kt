package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.categories.data.sync.MerchantLogoPrefetcher
import com.kipu.app.feature.categories.data.sync.MerchantPublishRetryScheduler
import com.kipu.app.feature.categories.data.sync.NoOpMerchantLogoPrefetcher
import com.kipu.app.feature.categories.data.sync.NoOpMerchantPublishRetryScheduler
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.MerchantCandidateRanker
import com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository
import com.kipu.app.feature.categories.domain.MerchantSearchCandidate
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.model.SourceMerchantText
import com.kipu.app.feature.categories.domain.usecase.SaveMerchantAliasRule
import com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.data.MovementAiQuota
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.MerchantPhonetics
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementAmountReview
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class TextMovementError { UNRECOGNIZED, LOAD_FAILED, SAVE_FAILED }

internal data class TextMovementState(
    val assistantProposalId: String? = null,
    val receiptSplit: Boolean = false,
    val duplicateReceipt: Boolean = false,
    val phrase: String = "",
    val captureSource: MovementSource = MovementSource.TEXT,
    val drafts: List<MovementDraft> = emptyList(),
    val action: ActionProposal? = null,
    val context: MovementDraftContext? = null,
    val busy: Boolean = false,
    val submitted: Boolean = false,
    val possibleDuplicate: Boolean = false,
    val error: TextMovementError? = null,
    val interpretationStatus: InterpretationStatus = InterpretationStatus.LOCAL,
    val aiQuota: MovementAiQuota? = null,
    val requestingAi: Boolean = false,
    val speechAlternatives: List<SpeechHypothesis> = emptyList(),
) {
    val blockingField: DraftField?
        get() = drafts.firstNotNullOfOrNull { it.blockingField }

    val searchingMerchant: Boolean get() = drafts.any { it.merchantDiscovery == DraftMerchantDiscovery.Searching }
    val choosingMerchant: Boolean
        get() = drafts.any { it.merchantSuggestion != null || it.merchantDiscovery is DraftMerchantDiscovery.Choices }

    val canSave: Boolean
        get() = drafts.isNotEmpty() && !busy && !submitted && !possibleDuplicate && blockingField == null &&
            !searchingMerchant && !choosingMerchant
}

data class TextMovementUndo(
    val owner: String, val ids: List<String>, val captureSource: MovementSource = MovementSource.TEXT,
)

@HiltViewModel
class TextMovementViewModel @Inject constructor(
    private val session: SessionCoordinator,
    private val store: TextMovementStore,
    private val parser: LocalRuleParser,
    private val interpretation: MovementInterpretation,
    private val categories: CategoriesRepository,
    private val setMerchantCategoryPreference: SetMerchantCategoryPreference,
    private val discovery: MerchantDiscoveryRepository,
    private val saveMerchantAliasRule: SaveMerchantAliasRule,
    private val actionDraftHandoff: ActionDraftHandoff,
    private val logoPrefetcher: MerchantLogoPrefetcher = NoOpMerchantLogoPrefetcher,
    private val publishRetryScheduler: MerchantPublishRetryScheduler = NoOpMerchantPublishRetryScheduler,
) : ViewModel() {
    private val _state = MutableStateFlow(TextMovementState())
    internal val state = _state.asStateFlow()

    private val _undo = MutableStateFlow<TextMovementUndo?>(null)
    val undo = _undo.asStateFlow()

    private val _undoFailed = MutableStateFlow(false)
    val undoFailed = _undoFailed.asStateFlow()

    private var expiry: Job? = null
    private var interpreting: Job? = null
    private var saving: Job? = null
    private var discovering: CoroutineScope? = null
    private var reviewOwner: String? = null
    private val owner: String? get() = (session.localAccess.value as? LocalAccess.Available)?.userId

    init {
        viewModelScope.launch {
            var lastOwner: String? = null
            session.localAccess.collect { access ->
                val current = when (access) {
                    is LocalAccess.Available -> access.userId
                    is LocalAccess.Protected -> access.userId
                    LocalAccess.NoOwner -> null
                }
                if (current != lastOwner) {
                    _undo.value = null
                    _undoFailed.value = false
                }
                if (access !is LocalAccess.Available || (lastOwner != null && current != lastOwner) ||
                    (reviewOwner != null && current != reviewOwner)
                ) {
                    interpreting?.cancel()
                    saving?.cancel()
                    discovering?.cancel()
                    reviewOwner = null
                    _state.value = TextMovementState()
                }
                lastOwner = current
            }
        }
    }

    fun changePhrase(phrase: String) {
        val user = owner ?: return
        if (_state.value.busy || (reviewOwner != null && reviewOwner != user)) return
        reviewOwner = user
        _state.update {
            it.copy(phrase = phrase, captureSource = MovementSource.TEXT, speechAlternatives = emptyList(),
                error = null, interpretationStatus = InterpretationStatus.LOCAL, aiQuota = null)
        }
    }

    fun interpretVoice(phrase: String, alternatives: List<SpeechHypothesis> = emptyList()) {
        val user = owner ?: return
        if (_state.value.busy || (reviewOwner != null && reviewOwner != user)) return
        reviewOwner = user
        _state.update {
            it.copy(phrase = phrase, captureSource = MovementSource.VOICE, error = null, speechAlternatives = alternatives)
        }
        interpret()
    }

    fun interpret() {
        val current = _state.value
        val user = owner ?: return
        if (current.busy || current.phrase.isBlank()) return
        if (reviewOwner != null && reviewOwner != user) return
        discovering?.cancel()
        _state.update { it.copy(busy = true, error = null, interpretationStatus = InterpretationStatus.LOCAL,
            aiQuota = null, requestingAi = false) }
        interpreting = viewModelScope.launch {
            val prefetched = LinkedHashMap<String, Deferred<List<MerchantSearchCandidate>?>>()
            try {
                val context = store.loadContext(user)
                if (user != owner) return@launch
                val result = interpretation.interpret(user, current.phrase, context, onRequestingAi = {
                    if (user == owner) {
                        _state.update { it.copy(requestingAi = true) }
                        // Kick off Logo.dev search in parallel with Gemini as soon as local rules know a merchant name.
                        val localPreview = runCatching { parser.parse(current.phrase, context) }.getOrDefault(emptyList())
                        localPreview.forEach { localDraft ->
                            val query = localDraft.merchantProvisionalText?.trim()
                            if (localDraft.merchantId == null && localDraft.merchantSuggestion == null &&
                                query != null && query.length in 2..60 && !sensitiveMerchant.containsMatchIn(query)
                            ) {
                                val key = CategoryRules.normalizeText(query)
                                if (key.isNotBlank() && key !in prefetched) {
                                    prefetched[key] = async {
                                        merchantLookup { discovery.searchInternet(query) }?.also { items ->
                                            val previewRank = MerchantCandidateRanker.rank(
                                                query = query,
                                                candidates = items,
                                                currency = localDraft.currency,
                                                categoryHint = context.categories.firstOrNull { it.id == localDraft.categoryId }?.name
                                                    ?: localDraft.note,
                                            )
                                            logoPrefetcher.prefetch(previewRank.autoSelected?.logoUrl ?: previewRank.ranked.firstOrNull()?.logoUrl)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }) { user == owner }
                if (user != owner) {
                    prefetched.values.forEach { it.cancel() }
                    return@launch
                }
                val reviewed = if (current.captureSource == MovementSource.VOICE) {
                    MovementAmountReview.applyVoice(current.phrase, result.drafts, current.speechAlternatives, context, parser)
                } else result.drafts
                val drafts = reviewed.map { draft ->
                    if (draft.merchantId == null && draft.merchantProvisionalText == null) {
                        draft
                    } else {
                        val ready = resolveFromCompletedPrefetch(draft, context, prefetched)
                        draft.copy(merchantDiscovery = ready ?: DraftMerchantDiscovery.Searching)
                    }
                }
                discovering = CoroutineScope(
                    viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]),
                )
                val action = result.proposal.takeUnless { it is ActionProposal.Movements }
                reviewOwner = user
                _state.update {
                    it.copy(context = context, drafts = drafts, action = action, possibleDuplicate = false,
                        error = TextMovementError.UNRECOGNIZED.takeIf { drafts.isEmpty() && action == null },
                        interpretationStatus = result.status,
                        aiQuota = result.quota.takeIf { result.status == InterpretationStatus.AI })
                }
                discoverMerchants(user, drafts, context, prefetched)
                if (action is ActionProposal.Draft) {
                    verifyActionMerchant(user, action)
                    discoverActionMerchant(user, action, context)
                }
            } catch (error: CancellationException) {
                prefetched.values.forEach { it.cancel() }
                throw error
            } catch (_: Exception) {
                prefetched.values.forEach { it.cancel() }
                if (user == owner) _state.update { it.copy(error = TextMovementError.LOAD_FAILED) }
            } finally {
                if (user == owner) _state.update { it.copy(busy = false, requestingAi = false) }
            }
        }
    }

    fun editPhrase() {
        if (_state.value.busy) return
        discovering?.cancel()
        _state.update { it.copy(drafts = emptyList(), action = null, possibleDuplicate = false, error = null,
            interpretationStatus = InterpretationStatus.LOCAL, aiQuota = null) }
    }

    fun discard() {
        if (_state.value.busy) return
        interpreting?.cancel()
        discovering?.cancel()
        reviewOwner = null
        _state.value = TextMovementState()
    }

    internal fun openAssistantBatch(reference: String) {
        val user = owner ?: return
        val batch = actionDraftHandoff.take(reference, user) as? com.kipu.app.feature.movements.domain.AssistantMovementBatch ?: return
        interpreting?.cancel()
        discovering?.cancel()
        reviewOwner = user
        _state.value = TextMovementState(phrase = batch.phrase, busy = true,
            assistantProposalId = batch.proposalId, receiptSplit = batch.receiptSplit,
            duplicateReceipt = batch.duplicateReceipt, captureSource = if (batch.hasReceipt) MovementSource.OCR else MovementSource.TEXT)
        interpreting = viewModelScope.launch {
            try {
                val context = store.loadContext(user)
                if (owner == user && _state.value.assistantProposalId == batch.proposalId) {
                    _state.update { it.copy(context = context, drafts = batch.drafts, busy = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (owner == user && _state.value.assistantProposalId == batch.proposalId) {
                    _state.update { it.copy(error = TextMovementError.LOAD_FAILED, busy = false) }
                }
            }
        }
    }

    internal fun handOffAction(action: ActionProposal.Draft): String? {
        val current = _state.value
        val user = owner ?: return null
        if (current.action != action ||
            current.busy || reviewOwner != user || action.merchantSuggestion != null) return null
        val id = actionDraftHandoff.put(action, user) ?: return null
        discard()
        return id
    }

    internal fun resolveActionMerchant(action: ActionProposal.Draft, useSuggestion: Boolean) {
        val current = _state.value
        val context = current.context ?: return
        if (current.action != action || current.busy || owner == null || reviewOwner != owner) return
        val suggestion = action.merchantSuggestion?.takeIf { it.verified } ?: return
        val entry = suggestion.catalogEntry
        val id = entry?.id?.value ?: suggestion.candidate?.merchantId
        val name = if (useSuggestion) suggestion.name else suggestion.spoken
        val match = if (useSuggestion) context.resolveMerchant(name, MovementType.EXPENSE) else null
        val merchant = com.kipu.app.feature.movements.domain.DraftMerchant(
            id = id.takeIf { useSuggestion }, name = name,
            categoryId = match?.categoryId ?: entry?.defaultCategoryId?.value?.takeIf { useSuggestion },
        )
        val category = merchant.categoryId?.takeIf { candidate -> context.categories.any {
            it.id == candidate && (it.type == null || it.type == MovementType.EXPENSE)
        } }
        val updatedAction = when (action) {
            is ActionProposal.Subscription -> action.copy(merchant = merchant, categoryId = category ?: action.categoryId, merchantSuggestion = null)
            is ActionProposal.CreditInstallmentPurchase -> action.copy(merchant = merchant, categoryId = category ?: action.categoryId, merchantSuggestion = null)
            else -> action
        }
        _state.value = current.copy(action = updatedAction)
        val pendingCandidate = suggestion.candidate?.takeIf { useSuggestion && id == null }
        if (pendingCandidate != null) {
            val user = owner ?: return
            discovering?.launch {
                val added = merchantLookup { discovery.add(pendingCandidate) } ?: return@launch
                applyResolvedActionMerchant(user, updatedAction, added)
            }
        }
    }

    private fun verifyActionMerchant(user: String, action: ActionProposal.Draft) {
        val pending = action.merchantSuggestion?.takeUnless { it.verified } ?: return
        val suggestedDomain = (action as? ActionProposal.CreditInstallmentPurchase)?.merchantSuggestedDomain
        discovering?.launch {
            val verified = merchantLookup { verifyMerchantSuggestion(pending, suggestedDomain) }
            if (owner == user) _state.update { current ->
                if (current.action != action) current else current.copy(action = when (action) {
                    is ActionProposal.Subscription -> action.copy(merchantSuggestion = verified)
                    is ActionProposal.CreditInstallmentPurchase -> action.copy(merchantSuggestion = verified)
                    else -> action
                })
            }
        }
    }

    private fun discoverActionMerchant(
        user: String,
        action: ActionProposal.Draft,
        context: MovementDraftContext,
    ) {
        if (action !is ActionProposal.CreditInstallmentPurchase &&
            (action !is ActionProposal.Subscription || action.income)
        ) return
        val pending = action.merchant ?: return
        if (pending.id != null || action.merchantSuggestion != null) return
        val query = pending.name.trim()
        if (query.length !in 2..60 || sensitiveMerchant.containsMatchIn(query)) return
        val suggestedDomain = (action as? ActionProposal.CreditInstallmentPurchase)?.merchantSuggestedDomain
        discovering?.launch {
            val normalized = CategoryRules.normalizeText(query)
            val catalogMatch = context.merchantCatalog.firstOrNull {
                it.isActive && CategoryRules.normalizeText(it.name) == normalized
            }
            if (catalogMatch != null) {
                applyResolvedActionMerchant(user, action, catalogMatch)
                return@launch
            }
            val candidates = merchantLookup {
                if (suggestedDomain != null) discovery.searchInternet(query, suggestedDomain)
                else discovery.searchInternet(query)
            }.orEmpty()
            if (candidates.isEmpty()) return@launch
            val categoryHint = when (action) {
                is ActionProposal.CreditInstallmentPurchase ->
                    context.categories.firstOrNull { it.id == action.categoryId }?.name ?: action.note
                is ActionProposal.Subscription ->
                    context.categories.firstOrNull { it.id == action.categoryId }?.name
                is ActionProposal.Transfer, is ActionProposal.Goal, is ActionProposal.Budget, is ActionProposal.Debt -> null
            }
            val ranking = MerchantCandidateRanker.rank(
                query = query,
                candidates = candidates,
                currency = action.currency,
                categoryHint = categoryHint,
                suggestedDomain = suggestedDomain,
            )
            val selected = ranking.autoSelected
                ?: ranking.ranked.firstOrNull { CategoryRules.normalizeText(it.name) == normalized }
                ?: return@launch
            logoPrefetcher.prefetch(selected.logoUrl)
            val existing = selected.merchantId?.let { id ->
                merchantLookup { categories.getMerchantById(MerchantId(id)) }
            }
            val entry = existing ?: merchantLookup { discovery.add(selected) }
            if (entry != null) {
                applyResolvedActionMerchant(user, action, entry)
            } else if (selected.merchantId != null && owner == user) {
                val resolved = com.kipu.app.feature.movements.domain.DraftMerchant(
                    id = selected.merchantId,
                    name = selected.name,
                    categoryId = pending.categoryId,
                )
                _state.update { current ->
                    if (current.action != action) current else current.copy(action = when (action) {
                        is ActionProposal.Subscription -> action.copy(merchant = resolved)
                        is ActionProposal.CreditInstallmentPurchase -> action.copy(merchant = resolved)
                        is ActionProposal.Transfer, is ActionProposal.Goal, is ActionProposal.Budget, is ActionProposal.Debt -> action
                    })
                }
            }
        }
    }

    private fun applyResolvedActionMerchant(
        user: String,
        targetAction: ActionProposal.Draft,
        entry: com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry,
    ) {
        if (owner != user) return
        _state.update { current ->
            if (current.action != targetAction) return@update current
            val ctx = current.context
            val updatedContext = ctx?.let {
                if (it.merchantCatalog.any { item -> item.id == entry.id }) it
                else it.copy(merchantCatalog = it.merchantCatalog + entry)
            }
            val categoryId = entry.defaultCategoryId?.value?.takeIf { id ->
                ctx?.categories?.any { it.id == id && (it.type == null || it.type == MovementType.EXPENSE) } == true
            }
            val resolved = com.kipu.app.feature.movements.domain.DraftMerchant(
                id = entry.id.value,
                name = entry.name,
                categoryId = targetAction.merchant?.categoryId ?: categoryId,
            )
            val updatedAction = when (targetAction) {
                is ActionProposal.Subscription -> targetAction.copy(
                    merchant = resolved,
                    categoryId = targetAction.categoryId ?: categoryId,
                )
                is ActionProposal.CreditInstallmentPurchase -> targetAction.copy(
                    merchant = resolved,
                    categoryId = targetAction.categoryId ?: categoryId,
                )
                else -> targetAction
            }
            current.copy(context = updatedContext, action = updatedAction)
        }
    }

    fun updateDraft(index: Int, transform: (MovementDraft) -> MovementDraft) {
        _state.update { current ->
            if (current.busy || index !in current.drafts.indices) return@update current
            current.copy(drafts = current.drafts.mapIndexed { i, draft ->
                if (i != index) draft else transform(draft).let { updated ->
                    val merchantChanged = updated.merchantId != draft.merchantId ||
                        updated.merchantProvisionalText != draft.merchantProvisionalText
                    val choice = updated.merchantDiscovery.takeUnless { merchantChanged && it == draft.merchantDiscovery }
                    if (merchantChanged || choice != draft.merchantDiscovery || updated.categoryId != draft.categoryId ||
                        updated.type != draft.type || updated.confirmedMerchantAlias != draft.confirmedMerchantAlias ||
                        updated.merchantSuggestion != draft.merchantSuggestion
                    ) updated.copy(rememberCategory = false, merchantDiscovery = choice) else updated
                }
            },
                possibleDuplicate = false, error = null)
        }
    }

    fun removeDraft(index: Int) {
        _state.update { current ->
            if (current.busy || current.drafts.size <= 1) return@update current
            current.copy(drafts = current.drafts.filterIndexed { i, _ -> i != index }, possibleDuplicate = false, error = null)
        }
    }

    /**
     * Sets or clears the merchant. Picking one also fills its usual category when the draft has none
     * yet (or was undecided between alternatives), the same as a merchant read from the phrase.
     */
    fun selectMerchant(index: Int, merchantId: String?, merchantName: String?) =
        selectMerchant(index, merchantId, merchantName, confirmedAlias = null)

    private fun selectMerchant(index: Int, merchantId: String?, merchantName: String?, confirmedAlias: String?) {
        val context = _state.value.context ?: return
        updateDraft(index) { draft ->
            if (merchantId == null) return@updateDraft draft.copy(
                merchantId = null,
                merchantProvisionalText = merchantName?.trim()?.takeIf(String::isNotEmpty),
                merchantDiscovery = null,
                merchantSuggestion = null,
                confirmedMerchantAlias = null,
            )
            val suggested = merchantName?.let { context.resolveMerchant(it, draft.type) }?.categoryId
                ?.takeIf { id -> context.categories.any { it.id == id && (it.type == null || it.type == draft.type) } }
            val fillCategory = draft.categoryId == null && suggested != null
            draft.copy(
                merchantId = merchantId,
                merchantProvisionalText = null,
                merchantDiscovery = null,
                merchantSuggestion = null,
                confirmedMerchantAlias = confirmedAlias,
                categoryId = if (fillCategory) suggested else draft.categoryId,
                categoryAlternatives = if (fillCategory) emptyList() else draft.categoryAlternatives,
                note = draft.note.ifBlank { merchantName.orEmpty() },
            )
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun resolveFromCompletedPrefetch(
        draft: MovementDraft,
        context: MovementDraftContext,
        prefetched: Map<String, Deferred<List<MerchantSearchCandidate>?>>,
    ): DraftMerchantDiscovery? {
        if (draft.merchantId != null || draft.merchantSuggestion != null) return null
        val query = draft.merchantProvisionalText?.trim() ?: return null
        val key = CategoryRules.normalizeText(query)
        val deferred = prefetched[key]?.takeIf { it.isCompleted && !it.isCancelled } ?: return null
        val candidates = runCatching { deferred.getCompleted() }.getOrNull() ?: return null
        val suggested = draft.merchantSuggestedDomain
        // If AI suggested a domain not present in the prefetched results, let discoverMerchants verify it via server.
        if (suggested != null && candidates.none { it.domain.equals(suggested, ignoreCase = true) }) return null
        return rankCandidatesForDraft(query, candidates, draft, context)
    }

    private fun discoverMerchants(
        user: String,
        drafts: List<MovementDraft>,
        context: MovementDraftContext,
        prefetched: Map<String, Deferred<List<MerchantSearchCandidate>?>> = emptyMap(),
    ) {
        val review = discovering ?: return
        drafts.filter { it.merchantDiscovery == DraftMerchantDiscovery.Searching }
            .distinctBy { Triple(it.merchantId, it.merchantProvisionalText, it.merchantSuggestion) }
            .forEach { original -> review.launch {
                val suggestion = original.merchantSuggestion?.let {
                    if (it.verified) it else merchantLookup { verifyMerchantSuggestion(it, original.merchantSuggestedDomain) }
                }
                val result = if (suggestion == null) merchantLookup { lookupMerchant(original, context, prefetched) } else null
                if (owner == user) _state.update { current ->
                    current.copy(drafts = current.drafts.map { draft ->
                        if (draft.merchantDiscovery == DraftMerchantDiscovery.Searching &&
                            draft.merchantId == original.merchantId &&
                            draft.merchantProvisionalText == original.merchantProvisionalText &&
                            draft.merchantSuggestion == original.merchantSuggestion
                        ) draft.copy(merchantDiscovery = result, merchantSuggestion = suggestion) else draft
                    })
                }
            } }
    }

    private suspend fun <T> merchantLookup(lookup: suspend () -> T?): T? = try {
        withTimeoutOrNull(9_000) { lookup() }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private suspend fun verifyMerchantSuggestion(
        suggestion: DraftMerchantSuggestion,
        suggestedDomain: String? = null,
    ): DraftMerchantSuggestion? {
        val name = suggestion.name
        val normalized = CategoryRules.normalizeText(name)
        if (normalized.isBlank()) return null
        val catalog = _state.value.context?.merchantCatalog.orEmpty().filter { it.isActive }
        val known = catalog.filter { CategoryRules.normalizeText(it.name) == normalized }
            .ifEmpty { catalog.filter { MerchantPhonetics.matchesVerifiedBrand(name, it.name) } }
        if (known.isNotEmpty()) {
            val best = known.sortedWith(
                compareByDescending<com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry> {
                    it.logoKey != null || it.logoUrl != null
                }.thenByDescending { it.defaultCategoryId != null }.thenBy { it.name.length },
            ).first()
            if (known.all { MerchantPhonetics.matchesVerifiedBrand(best.name, it.name) }) {
                return suggestion.copy(name = best.name, catalogEntry = best)
            }
            return null
        }
        if (name.length !in 2..60 || sensitiveMerchant.containsMatchIn(name)) return null
        // Logo.dev often lists several companies under one brand name ("JVC" → jvc.com, jvc-america.com…).
        // Prefer the domain named after the brand, then the provider's top-ranked exact name.
        val results = if (suggestedDomain != null) {
            discovery.searchInternet(name, suggestedDomain)
        } else {
            discovery.searchInternet(name)
        }
        val exactNamed = results.filter { CategoryRules.normalizeText(it.name) == normalized }
        val named = exactNamed.ifEmpty {
            results.filter { MerchantPhonetics.matchesVerifiedBrand(name, it.name) }
                .sortedByDescending { CategoryRules.normalizeText(it.name).length }
        }
        val ranked = MerchantCandidateRanker.rank(
            query = name,
            candidates = named,
            suggestedDomain = suggestedDomain,
        ).ranked
        val compact = normalized.replace(" ", "")
        val candidate = ranked.firstOrNull { suggestedDomain != null && it.domain.equals(suggestedDomain, ignoreCase = true) }
            ?: ranked.firstOrNull { it.domain.substringBefore('.').equals(compact, ignoreCase = true) }
            ?: ranked.firstOrNull { candidate ->
                val clean = CategoryRules.normalizeText(candidate.name).replace(" ", "")
                clean.length >= 4 && candidate.domain.substringBefore('.').equals(clean, ignoreCase = true)
            }
            ?: ranked.firstOrNull() ?: return null
        logoPrefetcher.prefetch(candidate.logoUrl)
        return suggestion.copy(name = candidate.name, candidate = candidate)
    }

    private suspend fun lookupMerchant(
        draft: MovementDraft,
        context: MovementDraftContext,
        prefetched: Map<String, Deferred<List<MerchantSearchCandidate>?>>,
    ): DraftMerchantDiscovery? {
        val known = draft.merchantId?.let { categories.getMerchantById(MerchantId(it)) }
        if (draft.merchantId != null && (known?.domain == null || known.logoUrl != null ||
                known.logoDarkUrl != null || known.logoKey != null)) return null
        val query = known?.name ?: draft.merchantProvisionalText ?: return null
        if (query.length !in 2..60 || sensitiveMerchant.containsMatchIn(query)) return null
        val suggested = draft.merchantSuggestedDomain
        val key = CategoryRules.normalizeText(query)
        val prefetchedCandidates = if (known == null) {
            prefetched[key]?.let { deferred -> runCatching { deferred.await() }.getOrNull() }
        } else null
        val candidates = if (prefetchedCandidates != null &&
            (suggested == null || prefetchedCandidates.any { it.domain.equals(suggested, ignoreCase = true) })
        ) {
            prefetchedCandidates
        } else if (suggested != null) {
            discovery.searchInternet(query, suggested)
        } else {
            discovery.searchInternet(query)
        }
        if (known != null) {
            return candidates.singleOrNull { it.domain == known.domain && it.merchantId == known.id.value }
                ?.let {
                    logoPrefetcher.prefetch(it.logoUrl)
                    DraftMerchantDiscovery.Selected(it)
                }
        }
        return rankCandidatesForDraft(query, candidates, draft, context)
    }

    private fun rankCandidatesForDraft(
        query: String,
        candidates: List<MerchantSearchCandidate>,
        draft: MovementDraft,
        context: MovementDraftContext,
    ): DraftMerchantDiscovery {
        if (candidates.isEmpty()) return DraftMerchantDiscovery.Private
        val categoryName = context.categories.firstOrNull { it.id == draft.categoryId }?.name ?: draft.note
        val ranking = MerchantCandidateRanker.rank(
            query = query,
            candidates = candidates,
            currency = draft.currency,
            categoryHint = categoryName,
            suggestedDomain = draft.merchantSuggestedDomain,
        )
        logoPrefetcher.prefetch(ranking.autoSelected?.logoUrl ?: ranking.ranked.firstOrNull()?.logoUrl)
        return ranking.autoSelected?.let { DraftMerchantDiscovery.Selected(it) }
            ?: DraftMerchantDiscovery.Choices(ranking.ranked)
    }

    internal fun chooseMerchantLogo(index: Int, candidate: MerchantSearchCandidate, confirmedAlias: String? = null) = updateDraft(index) {
        it.copy(merchantId = candidate.merchantId, merchantProvisionalText = candidate.name.takeIf { candidate.merchantId == null },
            merchantDiscovery = DraftMerchantDiscovery.Selected(candidate), merchantSuggestion = null,
            confirmedMerchantAlias = confirmedAlias)
    }

    internal fun choosePrivateMerchant(index: Int, name: String) = updateDraft(index) {
        it.copy(merchantId = null, merchantProvisionalText = name.trim(), merchantDiscovery = DraftMerchantDiscovery.Private,
            merchantSuggestion = null, confirmedMerchantAlias = null)
    }

    internal fun chooseMerchantSuggestion(index: Int) {
        val suggestion = _state.value.drafts.getOrNull(index)?.merchantSuggestion ?: return
        suggestion.catalogEntry?.let { selectMerchant(index, it.id.value, it.name, suggestion.spoken) }
            ?: suggestion.candidate?.let { chooseMerchantLogo(index, it, suggestion.spoken) }
    }

    internal fun keepMerchantSuggestion(index: Int) {
        if (owner == null) return
        val current = _state.value
        val suggestion = current.drafts.getOrNull(index)?.merchantSuggestion ?: return
        if (current.busy || !suggestion.verified) return
        choosePrivateMerchant(index, suggestion.spoken)
    }

    internal suspend fun canRemember(draft: MovementDraft, merchantName: String?, categoryName: String?): Boolean {
        val user = owner ?: return false
        if (draft.confirmedMerchantAlias != null) {
            return categories.observePremiumVerified(UserId(user)).first() && owner == user
        }
        if (draft.categoryId == null || merchantName == null) return false
        if (draft.merchantId == null) {
            return (draft.merchantDiscovery is DraftMerchantDiscovery.Selected || draft.merchantDiscovery == DraftMerchantDiscovery.Private) &&
                categories.observePremiumVerified(UserId(user)).first() && owner == user
        }
        return resolveRememberCategory(
            UserId(user), categories,
            RememberCategoryInput(draft.merchantId, merchantName, draft.categoryId, categoryName, draft.type),
            null,
        ) != null && owner == user
    }

    fun selectAccount(index: Int, accountId: String) {
        val account = _state.value.context?.accounts?.firstOrNull { it.id == accountId } ?: return
        if (_state.value.receiptSplit) {
            _state.update { current ->
                if (current.busy || current.drafts.any { it.currency != account.currency }) current
                else current.copy(drafts = current.drafts.map {
                    it.copy(accountId = account.id, accountAlternatives = emptyList())
                }, possibleDuplicate = false, error = null)
            }
            return
        }
        updateDraft(index) { draft ->
            if (account.isCredit && draft.type != MovementType.EXPENSE) return@updateDraft draft
            draft.copy(accountId = account.id, currency = account.currency, accountAlternatives = emptyList())
        }
    }

    fun chooseAmount(index: Int, acceptAlternative: Boolean) {
        updateDraft(index) { draft ->
            val alternative = draft.amountAlternativeMinor ?: return@updateDraft draft
            draft.copy(amountMinor = if (acceptAlternative) alternative else draft.amountMinor, amountAlternativeMinor = null)
        }
    }

    fun correct(index: Int, text: String): Boolean {
        val context = _state.value.context ?: return false
        val original = _state.value.drafts.getOrNull(index) ?: return false
        if (_state.value.busy) return false
        val corrected = parser.correct(text, original, context)
        if (corrected == original) return false
        updateDraft(index) {
            if (corrected.amountMinor == original.amountMinor) corrected else corrected.copy(amountAlternativeMinor = null)
        }
        return true
    }

    fun save(allowDuplicate: Boolean = false) {
        val current = _state.value
        val user = owner ?: return
        if (reviewOwner != user || current.busy || current.submitted || current.drafts.isEmpty() || current.blockingField != null ||
            current.searchingMerchant || current.choosingMerchant || current.possibleDuplicate != allowDuplicate) return
        _state.update { it.copy(busy = true, error = null) }
        saving = viewModelScope.launch {
            try {
                val deferredPublishes = mutableListOf<Pair<Int, MerchantSearchCandidate>>()
                val drafts = current.drafts.mapIndexed { index, draft ->
                    check(owner == user)
                    val merchant = when (val choice = draft.merchantDiscovery) {
                        is DraftMerchantDiscovery.Selected -> try {
                            discovery.add(choice.candidate)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            deferredPublishes += index to choice.candidate
                            null // Save movement with provisional text and retry global publication in background.
                        }
                        DraftMerchantDiscovery.Private -> try {
                            discovery.createPrivate(requireNotNull(draft.merchantProvisionalText))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null // Keep provisional text if the connection drops before saving.
                        }
                        else -> null
                    }
                    val selectedChoice = draft.merchantDiscovery as? DraftMerchantDiscovery.Selected
                    when {
                        merchant != null -> draft.copy(
                            merchantId = merchant.id.value, merchantProvisionalText = null, merchantDiscovery = null,
                        )
                        selectedChoice != null -> draft.copy(
                            merchantId = null,
                            merchantProvisionalText = selectedChoice.candidate.name,
                            merchantDiscovery = null,
                        )
                        else -> draft
                    }
                }
                check(owner == user)
                _state.update { it.copy(drafts = drafts) }
                val ids = store.save(user, drafts, allowDuplicate, current.captureSource, current.assistantProposalId)
                check(ids.isNotEmpty())
                if (user != owner) return@launch
                deferredPublishes.forEach { (draftIndex, candidate) ->
                    val movementId = ids.getOrNull(draftIndex) ?: return@forEach
                    runCatching {
                        publishRetryScheduler.schedule(user, movementId, drafts[draftIndex].categoryId, candidate)
                    }
                }
                _state.update { it.copy(submitted = true, possibleDuplicate = false) }
                val notice = TextMovementUndo(user, ids, current.captureSource)
                expiry?.cancel()
                _undo.value = notice
                expiry = viewModelScope.launch {
                    delay(6000)
                    if (_undo.value == notice) _undo.value = null
                }
                viewModelScope.launch {
                    for (draft in drafts.filter { it.rememberCategory }) {
                        if (owner != user) break
                        val merchant = draft.merchantId ?: continue
                        val alias = draft.confirmedMerchantAlias
                        if (alias != null) {
                            learnRememberedAlias(UserId(user), MerchantId(merchant), alias)
                        } else {
                            val category = draft.categoryId ?: continue
                            learnRememberedCategory(
                                UserId(user), RememberOption("", true, merchant, category),
                                categories, setMerchantCategoryPreference,
                            )
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (user == owner) {
                    val duplicate = (error as? TextMovementWriteException)?.issue == TextMovementWriteIssue.DUPLICATE
                    _state.update { it.copy(possibleDuplicate = duplicate, error = TextMovementError.SAVE_FAILED.takeUnless { duplicate }) }
                }
            } finally {
                if (user == owner && reviewOwner == user) _state.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun learnRememberedAlias(user: UserId, id: MerchantId, spoken: String) {
        try {
            if (!categories.observePremiumVerified(user).first() || owner != user.value) return
            val merchant = categories.getMerchantById(id)?.takeIf { it.isActive } ?: return
            val normalized = MerchantAliasRules.normalize(spoken)
            val existing = categories.observeMerchantAliasRules(user).first().firstOrNull {
                it.ownerId == user && it.deletedAt == null && it.normalizedPattern == normalized
            }
            if (owner == user.value && existing?.merchantId != id) {
                saveMerchantAliasRule(user, SourceMerchantText(spoken), merchant, id, existing).getOrThrow()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            java.util.logging.Logger.getLogger("TextMovement").warning("Could not save merchant alias")
        }
    }

    fun undoSave(notice: TextMovementUndo, reason: String) {
        if (notice != _undo.value || notice.owner != owner) return
        expiry?.cancel()
        _undo.value = null
        viewModelScope.launch {
            try {
                store.undo(notice.owner, notice.ids, reason)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (notice.owner == owner) _undoFailed.value = true
            }
        }
    }

    fun clearUndoError() { _undoFailed.value = false }

    private companion object {
        val sensitiveMerchant = Regex("[@\\p{Cc}]|\\b(?:\\d[ -]?){8,}\\b|(?i:\\b(?:cvv|cvc|pan)\\s*\\d)")
    }

}
