package com.kipu.app.feature.recurrences.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.MerchantPreferenceResolution
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.usecase.ResolvePreferredCategory
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.RecurrenceUpdate
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import java.time.LocalDate
import com.kipu.app.feature.recurrences.domain.RecurrenceLifecycleUseCase
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.RecurrenceResumePreview
import com.kipu.app.feature.recurrences.domain.model.RecurrenceCommandResult
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecurrencePresentationState(
    val recurrences: List<RecurrenceRule> = emptyList(),
    val expectedPayments: List<ExpectedPayment> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val savedRule: RecurrenceRule? = null,
    val resumePreview: RecurrenceResumePreview? = null,
)

@HiltViewModel
class RecurrencePresentationViewModel @Inject constructor(
    private val repository: RecurrenceRepository,
    private val lifecycle: RecurrenceLifecycleUseCase,
    private val sessionCoordinator: SessionCoordinator,
    private val expectedPayments: ExpectedPaymentStore,
    private val resolveExpectedPayment: ResolveExpectedPayment,
) : ViewModel() {
    private val _state = MutableStateFlow(RecurrencePresentationState())
    val state = _state.asStateFlow()
    private var activeUserId: String? = null

    init {
        viewModelScope.launch {
            sessionCoordinator.localAccess.collectLatest { access ->
                val userId = (access as? LocalAccess.Available)?.userId
                activeUserId = userId
                _state.value = RecurrencePresentationState(isLoading = userId != null)
                if (userId != null) combine(repository.observeAll(userId), expectedPayments.observeByOwner(userId)) { rules, payments -> rules to payments }
                    .collectLatest { (rules, payments) ->
                        if (activeUserId == userId) _state.update { it.copy(recurrences = rules, expectedPayments = payments, isLoading = false) }
                    }
            }
        }
    }

    /** [ownerUserId] is the owner of the expense the rule comes from; a different active user is refused. */
    fun create(draft: RecurrenceDraft, ownerUserId: String? = null) {
        if (_state.value.isSaving || _state.value.savedRule != null) return
        _state.update { it.copy(isSaving = true, errorMessage = null, savedRule = null) }
        viewModelScope.launch { performCreate(draft, ownerUserId) }
    }

    /** Creates the rule and returns its own result (null on success), independent of the shared state. */
    suspend fun createAndAwait(draft: RecurrenceDraft, ownerUserId: String): String? {
        _state.update { it.copy(isSaving = true, errorMessage = null, savedRule = null) }
        return performCreate(draft, ownerUserId)
    }

    private suspend fun performCreate(draft: RecurrenceDraft, ownerUserId: String?): String? {
        val userId = activeUserId
        val fallback = "No se pudo guardar la recurrencia"
        val error = if (userId == null || (ownerUserId != null && ownerUserId != userId)) fallback else try {
            when (val result = repository.create(userId, draft)) {
                is RecurrenceCommandResult.Pending -> { _state.update { it.copy(savedRule = result.recurrence) }; null }
                is RecurrenceCommandResult.Synced -> { _state.update { it.copy(savedRule = result.recurrence) }; null }
                is RecurrenceCommandResult.Conflict -> "Conflicto de revisión; vuelve a cargar la lista."
                is RecurrenceCommandResult.Rejected -> result.message
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { error.message ?: fallback }
        _state.update { it.copy(isSaving = false, errorMessage = error) }
        return error
    }

    fun edit(rule: RecurrenceRule, draft: RecurrenceDraft) {
        if (_state.value.isSaving || activeUserId != rule.userId) return
        _state.update { it.copy(isSaving = true, errorMessage = null, savedRule = null) }
        viewModelScope.launch {
            try {
                val result = repository.update(rule.userId, rule.id, rule.revision, RecurrenceUpdate(
                    draft.templateTransaction, draft.amountMode, draft.frequency, draft.intervalCount,
                    draft.customIntervalUnit, rule.endDate, draft.nextDueDate, draft.reminderLeadDays,
                    draft.startDate.takeIf { it != rule.startDate },
                ))
                val saved = when (result) {
                    is RecurrenceCommandResult.Pending -> result.recurrence
                    is RecurrenceCommandResult.Synced -> result.recurrence
                    else -> null
                }
                _state.update { it.copy(isSaving = false, savedRule = saved, errorMessage = result.toError()) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _state.update { it.copy(isSaving = false, errorMessage = error.message ?: "No se pudo editar la recurrencia") } }
        }
    }

    fun resolve(payment: ExpectedPayment, amount: Long?, date: LocalDate, onSuccess: () -> Unit) {
        val owner = activeUserId ?: return
        if (_state.value.isSaving || owner != payment.ownerId) return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                resolveExpectedPayment(owner, payment, amount, date)
                _state.update { it.copy(isSaving = false) }
                onSuccess()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _state.update { it.copy(isSaving = false, errorMessage = error.message ?: "No se pudo aplicar el pago") } }
        }
    }

    fun pause(rule: RecurrenceRule) = runCommand("No se pudo pausar la recurrencia") { lifecycle.pause(rule) }

    fun requestResume(rule: RecurrenceRule) {
        try {
            val preview = lifecycle.previewResume(rule)
            _state.update { it.copy(resumePreview = preview, errorMessage = null) }
        } catch (error: Exception) {
            _state.update { it.copy(errorMessage = error.message ?: "No se pudo calcular la próxima fecha") }
        }
    }

    fun confirmResume() {
        if (_state.value.isSaving) return
        val preview = _state.value.resumePreview ?: return
        val rule = _state.value.recurrences.firstOrNull { it.id == preview.recurrenceId } ?: return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = lifecycle.resume(rule, preview, confirmed = true)
                _state.update { it.copy(isSaving = false, resumePreview = null, errorMessage = result.toError()) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                _state.update { it.copy(isSaving = false, resumePreview = null, errorMessage = error.message ?: "No se pudo reanudar") }
            }
        }
    }

    fun cancel(rule: RecurrenceRule) = runCommand("No se pudo cancelar la recurrencia") { lifecycle.cancel(rule, confirmed = true) }

    fun dismissConfirmation() { _state.update { it.copy(resumePreview = null) } }

    fun clearSavedRule() { _state.update { it.copy(savedRule = null, errorMessage = null) } }

    private fun runCommand(fallback: String, command: suspend () -> RecurrenceCommandResult?) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = command()
                _state.update { it.copy(isSaving = false, errorMessage = result.toError(fallback)) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { _state.update { it.copy(isSaving = false, errorMessage = error.message ?: fallback) } }
        }
    }

    private fun RecurrenceCommandResult?.toError(fallback: String = "La solicitud no se aplicó") = when (this) {
        is RecurrenceCommandResult.Conflict -> "Conflicto de revisión: se esperaba ${expectedRevision}, versión actual ${currentRevision ?: "desconocida"}."
        is RecurrenceCommandResult.Rejected -> message
        null -> fallback
        is RecurrenceCommandResult.Pending, is RecurrenceCommandResult.Synced -> null
    }
}

@HiltViewModel
class RecurrenceCategoryResolverViewModel @Inject constructor(
    private val sessionCoordinator: SessionCoordinator,
    private val resolvePreferredCategory: ResolvePreferredCategory,
) : ViewModel() {
    suspend fun resolveExpenseCategoryId(
        merchant: MerchantCatalogEntry,
        availableCategoryIds: Set<String>,
    ): String? {
        val generalSuggestion = merchant.defaultCategoryId?.takeIf { it.value in availableCategoryIds }
        val userId = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
            ?: return generalSuggestion?.value
        val resolution = try {
            resolvePreferredCategory(
                ownerId = UserId(userId),
                merchantId = merchant.id,
                movementType = MovementType.EXPENSE,
                generalSuggestion = generalSuggestion,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return generalSuggestion?.value
        }
        val resolvedId = when (resolution) {
            is MerchantPreferenceResolution.Preferred -> resolution.categoryId.value
            is MerchantPreferenceResolution.Suggested -> resolution.categoryId.value
            MerchantPreferenceResolution.NeedsNewChoice,
            MerchantPreferenceResolution.Unclassified -> null
        }
        return resolvedId?.takeIf { it in availableCategoryIds }
    }
}

