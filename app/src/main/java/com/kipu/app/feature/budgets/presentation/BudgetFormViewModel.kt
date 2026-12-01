package com.kipu.app.feature.budgets.presentation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.AssistantHistory
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetError
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.CreateBudget
import com.kipu.app.feature.budgets.domain.CreateBudgetCommand
import com.kipu.app.feature.budgets.domain.EditBudget
import com.kipu.app.feature.budgets.domain.EditBudgetCommand
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.AssistantFinancialDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado editable del formulario de alta/edicion. */
data class BudgetFormState(
    val isEdit: Boolean,
    val input: BudgetFormInput,
    val original: BudgetFormInput?,
    val categories: List<BudgetCategoryOption>,
    val fieldErrors: Map<BudgetFormField, String> = emptyMap(),
    val generalError: String? = null,
    val isSaving: Boolean = false,
    /** Si no es null, se muestra la explicacion del cupo Free (valor = tope de presupuestos activos). */
    val quotaLimitDialog: Int? = null,
) {
    /** Cambiar alcance o calendario de un presupuesto existente aplica desde el siguiente periodo. */
    val scopeOrScheduleChanged: Boolean
        get() = original != null && (
            input.scopeKind != original.scopeKind ||
                input.categoryId != original.categoryId ||
                input.periodType != original.periodType ||
                input.rangeStartText != original.rangeStartText ||
                input.rangeEndText != original.rangeEndText
            )
}

sealed interface BudgetFormUiState {
    data object Loading : BudgetFormUiState
    data class Content(val form: BudgetFormState) : BudgetFormUiState
    data object NotFound : BudgetFormUiState
    data class Error(val message: String) : BudgetFormUiState
}

sealed interface BudgetFormEvent {
    data class Saved(val budgetId: String) : BudgetFormEvent
}

@HiltViewModel
class BudgetFormViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val session: SessionCoordinator,
    private val repository: BudgetRepository,
    private val createBudget: CreateBudget,
    private val editBudget: EditBudget,
    private val categories: BudgetCategoryOptionsSource,
    private val zone: ZoneId,
    private val actionDraftHandoff: ActionDraftHandoff,
    private val assistantHistory: AssistantHistory,
    private val appearance: BudgetAppearanceStore? = null,
) : ViewModel() {
    /** null = alta; con id = edicion. */
    private val editingId: String? = savedStateHandle.get<String>(ARG_BUDGET_ID)?.takeIf { it.isNotBlank() }
    private val draftId: String? = savedStateHandle.get<String>("draft").takeIf { editingId == null }
    internal val draftAccess = session.localAccess.takeIf { draftId != null }
    internal val draftOwner: String? get() = savedStateHandle[DRAFT_OWNER]

    internal var todayProvider: () -> LocalDate = { LocalDate.now(zone) }
    internal var idGenerator: () -> String = { UUID.randomUUID().toString() }

    private val _state = MutableStateFlow<BudgetFormUiState>(BudgetFormUiState.Loading)
    val state: StateFlow<BudgetFormUiState> = _state.asStateFlow()
    private val _events = Channel<BudgetFormEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        _state.value = BudgetFormUiState.Loading
        viewModelScope.launch {
            try {
                val owner = session.ownerIds().first { it != null || draftId == null }
                val ownerAtOpen = draftOwner
                if (owner == null || (ownerAtOpen != null && ownerAtOpen != owner)) {
                    _state.value = BudgetFormUiState.Error(SESSION_REQUIRED_MESSAGE)
                    return@launch
                }
                val options = categories.observe(owner).first()
                if (editingId == null) {
                    val idea = BudgetIdea.fromKey(savedStateHandle.get<String>(ARG_IDEA))
                    val initial = idea?.toInput(options) ?: BudgetFormInput()
                    _state.value = BudgetFormUiState.Content(
                        BudgetFormState(isEdit = false, input = restoreActionDraft(owner, initial, options), original = null, categories = options),
                    )
                    return@launch
                }
                val budget = repository.getBudget(owner, editingId)
                _state.value = when {
                    budget == null -> BudgetFormUiState.NotFound
                    !budget.isActive -> BudgetFormUiState.Error(BudgetTexts.error(BudgetError.BudgetFinished))
                    else -> {
                        val input = BudgetFormInput.from(budget).copy(iconId = appearance?.icon(owner, budget.id))
                        BudgetFormUiState.Content(BudgetFormState(true, input, input, options))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = BudgetFormUiState.Error("No se pudo cargar el formulario.")
            }
        }
    }

    fun update(transform: (BudgetFormInput) -> BudgetFormInput) {
        updateForm { form ->
            val input = transform(form.input)
            if (draftId != null) persistDraftForm(input)
            form.copy(input = input, fieldErrors = emptyMap(), generalError = null)
        }
    }

    fun dismissQuotaDialog() = updateForm { it.copy(quotaLimitDialog = null) }

    fun save() {
        val form = (_state.value as? BudgetFormUiState.Content)?.form ?: return
        if (form.isSaving) return
        val parsed = when (val result = BudgetFormParser.parse(form.input)) {
            is BudgetFormParseResult.Invalid -> {
                updateForm { it.copy(fieldErrors = result.errors, generalError = null) }
                return
            }
            is BudgetFormParseResult.Valid -> result.value
        }
        updateForm { it.copy(isSaving = true, fieldErrors = emptyMap(), generalError = null) }
        viewModelScope.launch {
            val outcome = try {
                val owner = session.ownerIds().first() ?: run {
                    fail(SESSION_REQUIRED_MESSAGE)
                    return@launch
                }
                val ownerAtOpen = draftOwner
                if (ownerAtOpen != null && owner != ownerAtOpen) {
                    fail(SESSION_REQUIRED_MESSAGE)
                    return@launch
                }
                if (editingId == null) {
                    val proposalId = savedStateHandle.get<String>(SUGGESTED_BUDGET_PROPOSAL)
                    val command = CreateBudgetCommand(
                        id = proposalId ?: idGenerator(), ownerId = owner, name = parsed.name, scope = parsed.scope,
                        limitMinor = parsed.limitMinor, currency = parsed.currency, schedule = parsed.schedule,
                        thresholdsBps = parsed.thresholdsBps, today = todayProvider(),
                    )
                    if (proposalId == null) createBudget(command)
                    else assistantHistory.createSuggestedBudget(owner, proposalId) { createBudget(command) }
                } else {
                    editBudget(buildEdit(owner, editingId, form, parsed))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("No se pudo guardar el presupuesto. Puedes intentarlo de nuevo.")
                return@launch
            }
            when (outcome) {
                is BudgetOutcome.Success<Budget> -> {
                    appearance?.saveIcon(outcome.value.ownerId, outcome.value.id, form.input.iconId)
                    updateForm { it.copy(isSaving = false) }
                    _events.send(BudgetFormEvent.Saved(outcome.value.id))
                }
                is BudgetOutcome.Rejected -> reject(outcome.errors)
            }
        }
    }

    private fun restoreActionDraft(
        owner: String,
        initial: BudgetFormInput,
        options: List<BudgetCategoryOption>,
    ): BudgetFormInput {
        val id = draftId ?: return initial
        if (draftOwner == owner) {
            return savedStateHandle.get<Bundle>(DRAFT_FORM)?.let(::restoreDraftForm) ?: initial
        }
        savedStateHandle[DRAFT_OWNER] = owner
        val draft = when (val handedOff = actionDraftHandoff.take(id, owner)) {
            is AssistantFinancialDraft -> {
                val budget = handedOff.draft as? ActionProposal.Budget ?: return initial
                savedStateHandle[SUGGESTED_BUDGET_PROPOSAL] = handedOff.proposalId
                budget
            }
            is ActionProposal.Budget -> handedOff
            else -> return initial
        }
        val categoryId = draft.categoryIds.singleOrNull()?.takeIf { category -> options.any { it.id == category } }
        return BudgetFormInput(
            name = draft.name.orEmpty(),
            limitText = draft.amountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
            currency = draft.currency.name,
            scopeKind = if (draft.categoryIds.isEmpty()) BudgetScopeKind.TOTAL else BudgetScopeKind.CATEGORY,
            categoryId = categoryId,
            periodType = draft.period ?: if (draft.start == null) initial.periodType else BudgetPeriodType.CUSTOM_RANGE,
            rangeStartText = draft.start?.toString().orEmpty(),
        ).also(::persistDraftForm)
    }

    private fun persistDraftForm(input: BudgetFormInput) {
        savedStateHandle[DRAFT_FORM] = Bundle().apply {
            putString("name", input.name)
            putString("limitText", input.limitText)
            putString("currency", input.currency)
            putString("scopeKind", input.scopeKind.name)
            putString("categoryId", input.categoryId)
            putString("periodType", input.periodType.name)
            putString("rangeStartText", input.rangeStartText)
            putString("rangeEndText", input.rangeEndText)
            putString("thresholdsText", input.thresholdsText)
            putString("iconId", input.iconId)
        }
    }

    private fun restoreDraftForm(bundle: Bundle) = BudgetFormInput(
        name = bundle.getString("name").orEmpty(),
        limitText = bundle.getString("limitText").orEmpty(),
        currency = bundle.getString("currency", "PEN"),
        scopeKind = BudgetScopeKind.entries.firstOrNull { it.name == bundle.getString("scopeKind") } ?: BudgetScopeKind.TOTAL,
        categoryId = bundle.getString("categoryId"),
        periodType = BudgetPeriodType.entries.firstOrNull { it.name == bundle.getString("periodType") } ?: BudgetPeriodType.MONTHLY,
        rangeStartText = bundle.getString("rangeStartText").orEmpty(),
        rangeEndText = bundle.getString("rangeEndText").orEmpty(),
        thresholdsText = bundle.getString("thresholdsText", BudgetFormInput.DEFAULT_THRESHOLDS_TEXT),
        iconId = bundle.getString("iconId"),
    )

    private fun buildEdit(owner: String, id: String, form: BudgetFormState, parsed: ParsedBudgetForm): EditBudgetCommand {
        val original = form.original ?: form.input
        val originalParsed = (BudgetFormParser.parse(original) as? BudgetFormParseResult.Valid)?.value
        val scopeChanged = originalParsed == null || originalParsed.scope != parsed.scope
        val scheduleChanged = originalParsed == null || originalParsed.schedule != parsed.schedule
        return EditBudgetCommand(
            ownerId = owner,
            budgetId = id,
            today = todayProvider(),
            name = parsed.name,
            limitMinor = parsed.limitMinor,
            thresholdsBps = parsed.thresholdsBps,
            scope = parsed.scope.takeIf { scopeChanged },
            schedule = parsed.schedule.takeIf { scheduleChanged },
        )
    }

    private fun reject(errors: List<BudgetError>) {
        val quota = errors.filterIsInstance<BudgetError.FreeQuotaExceeded>().firstOrNull()
        val byField = linkedMapOf<BudgetFormField, String>()
        val general = mutableListOf<String>()
        errors.filter { it !is BudgetError.FreeQuotaExceeded }.forEach { error ->
            val field = error.field()
            if (field == null) general += BudgetTexts.error(error) else byField.putIfAbsent(field, BudgetTexts.error(error))
        }
        updateForm {
            it.copy(
                isSaving = false,
                fieldErrors = byField,
                generalError = general.firstOrNull(),
                quotaLimitDialog = quota?.limit,
            )
        }
    }

    private fun fail(message: String) = updateForm { it.copy(isSaving = false, generalError = message) }

    private fun updateForm(transform: (BudgetFormState) -> BudgetFormState) {
        _state.update { current ->
            if (current is BudgetFormUiState.Content) BudgetFormUiState.Content(transform(current.form)) else current
        }
    }

    companion object {
        const val ARG_BUDGET_ID = "budgetId"
        internal const val ARG_IDEA = "idea"
        private const val DRAFT_OWNER = "budget.actionDraftOwner"
        private const val DRAFT_FORM = "budget.actionDraftForm"
        private const val SUGGESTED_BUDGET_PROPOSAL = "budget.suggestedBudgetProposal"
    }
}
