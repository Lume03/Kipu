package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository
import com.kipu.app.feature.categories.domain.MerchantSearchCandidate
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.data.MovementAiQuota
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class TextMovementError { UNRECOGNIZED, LOAD_FAILED, SAVE_FAILED }

internal data class TextMovementState(
    val phrase: String = "",
    val captureSource: MovementSource = MovementSource.TEXT,
    val drafts: List<MovementDraft> = emptyList(),
    val context: MovementDraftContext? = null,
    val busy: Boolean = false,
    val submitted: Boolean = false,
    val possibleDuplicate: Boolean = false,
    val error: TextMovementError? = null,
    val interpretationStatus: InterpretationStatus = InterpretationStatus.LOCAL,
    val aiQuota: MovementAiQuota? = null,
    val requestingAi: Boolean = false,
) {
    val blockingField: DraftField?
        get() = drafts.firstNotNullOfOrNull { it.blockingField }

    val searchingMerchant: Boolean get() = drafts.any { it.merchantDiscovery == DraftMerchantDiscovery.Searching }
    val choosingMerchant: Boolean get() = drafts.any { it.merchantDiscovery is DraftMerchantDiscovery.Choices }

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
) : ViewModel() {
    private val _state = MutableStateFlow(TextMovementState())
    internal val state = _state.asStateFlow()

    private val _undo = MutableStateFlow<TextMovementUndo?>(null)
    val undo = _undo.asStateFlow()

    private val _undoFailed = MutableStateFlow(false)
    val undoFailed = _undoFailed.asStateFlow()

    private var expiry: Job? = null
    private var interpreting: Job? = null
    private var discovering: Job? = null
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
                    interpreting?.cancel()
                    discovering?.cancel()
                    _undo.value = null
                    _undoFailed.value = false
                    if (lastOwner != null) _state.value = TextMovementState()
                    lastOwner = current
                }
                if (access !is LocalAccess.Available) {
                    interpreting?.cancel()
                    discovering?.cancel()
                    _state.value = TextMovementState()
                }
            }
        }
    }

    fun changePhrase(phrase: String) {
        if (!_state.value.busy) _state.update {
            it.copy(phrase = phrase, error = null, interpretationStatus = InterpretationStatus.LOCAL, aiQuota = null)
        }
    }

    fun interpretVoice(phrase: String) {
        if (_state.value.busy) return
        _state.update { it.copy(phrase = phrase, captureSource = MovementSource.VOICE, error = null) }
        interpret()
    }

    fun interpret() {
        val current = _state.value
        val user = owner ?: return
        if (current.busy || current.phrase.isBlank()) return
        discovering?.cancel()
        _state.update { it.copy(busy = true, error = null, interpretationStatus = InterpretationStatus.LOCAL,
            aiQuota = null, requestingAi = false) }
        interpreting = viewModelScope.launch {
            try {
                val context = store.loadContext(user)
                if (user != owner) return@launch
                val result = interpretation.interpret(user, current.phrase, context, onRequestingAi = {
                    if (user == owner) _state.update { it.copy(requestingAi = true) }
                }) { user == owner }
                if (user != owner) return@launch
                val drafts = result.drafts.map { draft ->
                    if (draft.merchantId == null && draft.merchantProvisionalText == null) draft
                    else draft.copy(merchantDiscovery = DraftMerchantDiscovery.Searching)
                }
                _state.update {
                    it.copy(context = context, drafts = drafts, possibleDuplicate = false,
                        error = TextMovementError.UNRECOGNIZED.takeIf { result.drafts.isEmpty() },
                        interpretationStatus = result.status,
                        aiQuota = result.quota.takeIf { result.status == InterpretationStatus.AI })
                }
                discoverMerchants(user, drafts)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (user == owner) _state.update { it.copy(error = TextMovementError.LOAD_FAILED) }
            } finally {
                if (user == owner) _state.update { it.copy(busy = false, requestingAi = false) }
            }
        }
    }

    fun editPhrase() {
        if (_state.value.busy) return
        discovering?.cancel()
        _state.update { it.copy(drafts = emptyList(), possibleDuplicate = false, error = null,
            interpretationStatus = InterpretationStatus.LOCAL, aiQuota = null) }
    }

    fun discard() {
        if (_state.value.busy) return
        discovering?.cancel()
        _state.value = TextMovementState()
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
                        updated.type != draft.type) updated.copy(rememberCategory = false, merchantDiscovery = choice) else updated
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
    fun selectMerchant(index: Int, merchantId: String?, merchantName: String?) {
        val context = _state.value.context ?: return
        updateDraft(index) { draft ->
            if (merchantId == null) return@updateDraft draft.copy(
                merchantId = null,
                merchantProvisionalText = merchantName?.trim()?.takeIf(String::isNotEmpty),
                merchantDiscovery = null,
            )
            val suggested = merchantName?.let { context.resolveMerchant(it, draft.type) }?.categoryId
                ?.takeIf { id -> context.categories.any { it.id == id && (it.type == null || it.type == draft.type) } }
            val fillCategory = draft.categoryId == null && suggested != null
            draft.copy(
                merchantId = merchantId,
                merchantProvisionalText = null,
                merchantDiscovery = null,
                categoryId = if (fillCategory) suggested else draft.categoryId,
                categoryAlternatives = if (fillCategory) emptyList() else draft.categoryAlternatives,
                note = draft.note.ifBlank { merchantName.orEmpty() },
            )
        }
    }

    private fun discoverMerchants(user: String, drafts: List<MovementDraft>) {
        discovering = viewModelScope.launch {
            coroutineScope {
                drafts.filter { it.merchantDiscovery == DraftMerchantDiscovery.Searching }
                    .distinctBy { it.merchantId to it.merchantProvisionalText }
                    .forEach { original -> launch {
                        val result = try {
                            withTimeoutOrNull(9_000) { lookupMerchant(original) }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                        if (owner == user) _state.update { current ->
                            current.copy(drafts = current.drafts.map { draft ->
                                if (draft.merchantDiscovery == DraftMerchantDiscovery.Searching &&
                                    draft.merchantId == original.merchantId &&
                                    draft.merchantProvisionalText == original.merchantProvisionalText
                                ) draft.copy(merchantDiscovery = result) else draft
                            })
                        }
                    } }
            }
        }
    }

    private suspend fun lookupMerchant(draft: MovementDraft): DraftMerchantDiscovery? {
        val known = draft.merchantId?.let { categories.getMerchantById(MerchantId(it)) }
        if (draft.merchantId != null && (known?.domain == null || known.logoUrl != null ||
                known.logoDarkUrl != null || known.logoKey != null)) return null
        val query = known?.name ?: draft.merchantProvisionalText ?: return null
        if (query.length !in 2..60 || sensitiveMerchant.containsMatchIn(query)) return null
        val candidates = discovery.searchInternet(query)
        if (known != null) {
            return candidates.singleOrNull { it.domain == known.domain && it.merchantId == known.id.value }
                ?.let { DraftMerchantDiscovery.Selected(it) }
        }
        if (candidates.isEmpty()) return DraftMerchantDiscovery.Private
        val candidate = candidates.singleOrNull()?.takeIf {
            it.logoUrl != null && CategoryRules.normalizeText(it.name) == CategoryRules.normalizeText(query)
        }
        return candidate?.let { DraftMerchantDiscovery.Selected(it) } ?: DraftMerchantDiscovery.Choices(candidates)
    }

    internal fun chooseMerchantLogo(index: Int, candidate: MerchantSearchCandidate) = updateDraft(index) {
        it.copy(merchantId = candidate.merchantId, merchantProvisionalText = candidate.name.takeIf { candidate.merchantId == null },
            merchantDiscovery = DraftMerchantDiscovery.Selected(candidate))
    }

    internal fun choosePrivateMerchant(index: Int, name: String) = updateDraft(index) {
        it.copy(merchantId = null, merchantProvisionalText = name.trim(), merchantDiscovery = DraftMerchantDiscovery.Private)
    }

    internal suspend fun canRemember(draft: MovementDraft, merchantName: String?, categoryName: String?): Boolean {
        val user = owner ?: return false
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
        updateDraft(index) { draft ->
            if (account.isCredit && draft.type != MovementType.EXPENSE) return@updateDraft draft
            draft.copy(accountId = account.id, currency = account.currency, accountAlternatives = emptyList())
        }
    }

    fun correct(index: Int, text: String): Boolean {
        val context = _state.value.context ?: return false
        val original = _state.value.drafts.getOrNull(index) ?: return false
        if (_state.value.busy) return false
        val corrected = parser.correct(text, original, context)
        if (corrected == original) return false
        updateDraft(index) { corrected }
        return true
    }

    fun save(allowDuplicate: Boolean = false) {
        val current = _state.value
        val user = owner ?: return
        if (current.busy || current.submitted || current.drafts.isEmpty() || current.blockingField != null ||
            current.searchingMerchant || current.choosingMerchant || current.possibleDuplicate != allowDuplicate) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val drafts = current.drafts.map { draft ->
                    check(owner == user)
                    val merchant = when (val choice = draft.merchantDiscovery) {
                        is DraftMerchantDiscovery.Selected -> discovery.add(choice.candidate)
                        DraftMerchantDiscovery.Private -> try {
                            discovery.createPrivate(requireNotNull(draft.merchantProvisionalText))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null // Keep provisional text if the connection drops before saving.
                        }
                        else -> null
                    }
                    if (merchant == null) draft else draft.copy(
                        merchantId = merchant.id.value, merchantProvisionalText = null, merchantDiscovery = null,
                    )
                }
                check(owner == user)
                _state.update { it.copy(drafts = drafts) }
                val ids = store.save(user, drafts, allowDuplicate, current.captureSource)
                if (user != owner) return@launch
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
                        val category = draft.categoryId ?: continue
                        learnRememberedCategory(
                            UserId(user), RememberOption("", true, merchant, category),
                            categories, setMerchantCategoryPreference,
                        )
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
                _state.update { it.copy(busy = false) }
            }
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
