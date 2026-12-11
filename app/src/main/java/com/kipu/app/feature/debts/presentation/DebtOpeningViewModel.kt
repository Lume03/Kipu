package com.kipu.app.feature.debts.presentation

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.DebtCommandHasher
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtCommandIdentity
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.debts.domain.model.OpenDebtCommand
import com.kipu.app.feature.movements.data.local.MovementDao
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.plans.data.entitlement.EffectiveEntitlementEvaluator
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DebtOpeningUiEvent {
    data class Saved(val debtId: String) : DebtOpeningUiEvent
    data class PlanLimitReached(val activeCount: Int) : DebtOpeningUiEvent
}

@HiltViewModel
class DebtOpeningViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: DebtRepository,
    private val accountDao: AccountDao,
    private val movementDao: MovementDao,
    private val sessionCoordinator: SessionCoordinator,
    private val featureAccessCacheDao: FeatureAccessCacheDao,
    private val entitlementEvaluator: EffectiveEntitlementEvaluator,
    private val actionDraftHandoff: ActionDraftHandoff,
) : ViewModel() {
    private val initialObligationType: DebtObligationType = runCatching {
        DebtObligationType.valueOf(savedStateHandle.get<String>("obligationType") ?: "PAYABLE")
    }.getOrDefault(DebtObligationType.PAYABLE)
    private val handoffId = savedStateHandle.get<String>("draft")
    internal val draftAccess = sessionCoordinator.localAccess.takeIf { handoffId != null }
    internal val draftOwner = savedStateHandle.getStateFlow<String?>(DRAFT_OWNER, null)
    private var draftApplied = savedStateHandle.get<Boolean>(DRAFT_APPLIED) == true

    val obligationType: DebtObligationType
        get() = _state.value.obligationType

    private var draftOperationId = savedStateHandle.get<String>(DRAFT_OPERATION_ID) ?: UUID.randomUUID().toString()
    private var draftDebtId = savedStateHandle.get<String>(DRAFT_DEBT_ID) ?: UUID.randomUUID().toString()
    private val _state = MutableStateFlow(DebtFormUiState(obligationType = initialObligationType))
    val state = _state.asStateFlow()
    private val _events = Channel<DebtOpeningUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        if (handoffId == null) {
            viewModelScope.launch {
                sessionCoordinator.localAccess.map { (it as? LocalAccess.Available)?.userId }
                    .distinctUntilChanged().collectLatest { owner ->
                        if (owner != null) observeAccounts(owner)
                        else _state.update { it.copy(availableAccounts = emptyList(), selectedAccountId = null) }
                    }
            }
        } else {
            viewModelScope.launch {
                val owners = sessionCoordinator.localAccess.map { (it as? LocalAccess.Available)?.userId }.distinctUntilChanged()
                val owner = requireNotNull(owners.first { it != null })
                if (draftOwner.value != null && draftOwner.value != owner) return@launch
                val form = restoreActionDraft(handoffId, owner)
                persistDraftForm(form)
                _state.value = form
                savedStateHandle[DRAFT_OWNER] = owner
                owners.collectLatest { if (it == owner) observeAccounts(owner) }
            }
        }
    }

    fun onObligationTypeChange(value: DebtObligationType) {
        updateForm { current ->
            if (current.obligationType == value) current
            else {
                draftOperationId = UUID.randomUUID().toString()
                current.copy(obligationType = value, fixedLoan = null, reminderLeadDays = null, errorMessage = null)
            }
        }
    }

    fun onCounterpartyNameChange(value: String) = updateForm { it.copy(counterpartyName = value, errorMessage = null) }
    fun onPrincipalAmountChange(value: String) = updateForm { it.copy(principalAmount = value, errorMessage = null) }
    fun onOpeningModeChange(value: DebtOpeningMode) = updateForm { it.copy(openingMode = value, errorMessage = null) }
    fun onDueDateChange(value: String) = updateForm { current ->
        current.copy(
            dueDateInput = value,
            dueDate = parseDate(value),
            errorMessage = null,
        )
    }
    fun onNotesChange(value: String) = updateForm { it.copy(notes = value, errorMessage = null) }
    fun onFixedLoanChange(value: FixedLoanDraft?) = updateForm {
        it.copy(
            fixedLoan = value,
            openingMode = if ((value?.previouslyPaid?.toIntOrNull() ?: 0) > 0) DebtOpeningMode.HISTORICAL else it.openingMode,
            reminderLeadDays = it.reminderLeadDays.takeIf { value != null },
            errorMessage = null,
        )
    }

    fun onLoanReminderChange(enabled: Boolean) = updateForm { it.copy(reminderLeadDays = if (enabled) 1 else null) }

    fun onCurrencyChange(currencyCode: String) {
        if (currencyCode !in SUPPORTED_CURRENCIES) return
        updateForm { current ->
            current.copy(
                currencyCode = currencyCode,
                selectedAccountId = if (!draftApplied) {
                    current.availableAccounts.firstOrNull { it.currencyCode == currencyCode }?.id
                } else current.selectedAccountId.takeIf { current.currencyCode == currencyCode },
                errorMessage = null,
            )
        }
    }

    fun onAccountSelected(accountId: String) {
        updateForm { current ->
            val option = current.availableAccounts.firstOrNull { it.id == accountId }
            if (option == null || option.currencyCode != current.currencyCode) current
            else current.copy(selectedAccountId = accountId, errorMessage = null)
        }
    }

    fun save() {
        val current = _state.value
        if (!current.isValidForSave()) return
        val ownerId = activeUserId()?.takeIf { handoffId == null || it == draftOwner.value } ?: run {
            _state.update { it.copy(errorMessage = "Inicia sesión para guardar esta deuda.") }
            return
        }
        val fixedLoan = current.fixedLoanPlan()
        val principalMinor = fixedLoan?.remainingPrincipalMinor ?: DebtAmountParser.toMinorUnits(current.principalAmount) ?: run {
            _state.update { it.copy(errorMessage = "Ingresa un monto mayor que cero con hasta dos decimales.") }
            return
        }
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            val operationId = draftOperationId
            val debtId = draftDebtId
            val effectiveAccountId = current.availableAccounts.firstOrNull { it.id == current.selectedAccountId }
                ?.effectiveAccountId.takeIf { fixedLoan == null || current.openingMode == DebtOpeningMode.NEW_CASH_FLOW }
            val openedOn = if (fixedLoan != null && current.openingMode == DebtOpeningMode.HISTORICAL) {
                minOf(current.openedOn, fixedLoan.pending.first().dueDate)
            } else current.openedOn
            val canonical = listOf(
                current.obligationType.name,
                current.counterpartyName.trim().replace(WHITESPACE, " "),
                principalMinor.toString(),
                current.currencyCode,
                openedOn.toString(),
                current.openingMode.name,
                effectiveAccountId.orEmpty(),
                current.dueDate?.toString().orEmpty(),
                current.reminderLeadDays?.toString().orEmpty(),
                current.notes.trim(),
            ).joinToString("|") + (fixedLoan?.let { "|$it" } ?: "")
            val command = OpenDebtCommand(
                identity = DebtCommandIdentity(operationId, DebtCommandHasher.sha256(canonical)),
                debtId = debtId,
                obligationType = current.obligationType,
                counterpartyName = current.counterpartyName,
                principalMinor = principalMinor,
                currencyCode = current.currencyCode,
                openedOn = openedOn,
                openingMode = current.openingMode,
                accountId = effectiveAccountId,
                dueDate = current.dueDate,
                reminderLeadDays = current.reminderLeadDays,
                notes = current.notes,
                fixedLoan = fixedLoan,
            )
            val result = runCatching {
                repository.openDebt(ownerId, command, hasVerifiedPremium(ownerId))
            }.getOrElse {
                _state.update { it.copy(isSaving = false, errorMessage = "No se pudo guardar. Conservamos los datos para que reintentes.") }
                return@launch
            }
            when (result) {
                is DebtCommandResult.Applied -> {
                    _events.send(DebtOpeningUiEvent.Saved(result.debtId))
                    resetAfterSave()
                }
                is DebtCommandResult.Duplicate -> {
                    _events.send(DebtOpeningUiEvent.Saved(result.debtId))
                    resetAfterSave()
                }
                is DebtCommandResult.Rejected -> {
                    if (result.code == "FREE_DEBT_QUOTA_EXCEEDED") {
                        val activeCount = repository.observeDebts(ownerId)
                            .map { debts -> debts.count { it.status == DebtLifecycleStatus.ACTIVE } }
                            .catch { emit(DebtListUiState.FREE_ACTIVE_DEBT_LIMIT) }
                            .first()
                        _state.update { it.copy(isSaving = false) }
                        _events.send(DebtOpeningUiEvent.PlanLimitReached(activeCount))
                    } else _state.update { it.copy(isSaving = false, errorMessage = result.message()) }
                }
                is DebtCommandResult.Conflict -> _state.update { it.copy(isSaving = false, errorMessage = "La deuda cambió en otro dispositivo. Actualiza la lista antes de continuar.") }
                is DebtCommandResult.Retryable -> _state.update { it.copy(isSaving = false, errorMessage = "Guardamos el movimiento en este dispositivo y volveremos a sincronizarlo.") }
            }
        }
    }

    private suspend fun observeAccounts(userId: String) {
        combine(accountDao.observeActive(userId), movementDao.observeBalanceProjections(userId)) { entities, balances ->
            entities to balances.associate { it.accountId to it.balanceMinor }
        }
            .catch { _state.update { it.copy(errorMessage = "No se pudieron cargar las cuentas.") } }
            .collect { (entities, balanceByAccount) ->
                val accounts = debtAccountOptions(entities, balanceByAccount)
                updateForm { current ->
                    val existing = accounts.firstOrNull { it.id == current.selectedAccountId && it.currencyCode == current.currencyCode }
                    val default = if (!draftApplied) accounts.firstOrNull { it.currencyCode == current.currencyCode } else null
                    current.copy(availableAccounts = accounts, selectedAccountId = (existing ?: default)?.id)
                }
            }
    }

    private fun restoreActionDraft(id: String, owner: String): DebtFormUiState {
        val initial = _state.value
        if (draftOwner.value == owner) {
            return savedStateHandle.get<Bundle>(DRAFT_FORM)?.let { restoreDraftForm(it, initial) } ?: initial
        }
        val draft = actionDraftHandoff.take(id, owner) as? ActionProposal.Debt ?: return initial
        draftApplied = true
        savedStateHandle[DRAFT_APPLIED] = true
        val type = draft.direction ?: initial.obligationType
        val loan = draft.installments?.takeIf { type == DebtObligationType.PAYABLE }?.let {
            FixedLoanDraft(
                installmentCount = it.count?.toString().orEmpty(),
                fixedPayment = amountText(it.paymentMinor),
                previouslyPaid = it.previouslyPaid?.toString() ?: "0",
                frequency = it.frequency ?: LoanFrequency.MONTHLY,
                annualInterestPercent = it.annualInterestPercent,
            )
        }
        return initial.copy(
            obligationType = type,
            counterpartyName = draft.counterparty.orEmpty(),
            principalAmount = amountText(draft.amountMinor),
            currencyCode = draft.currency.name,
            openingMode = if (draft.accountId == null || (loan?.previouslyPaid?.toIntOrNull() ?: 0) > 0) {
                DebtOpeningMode.HISTORICAL
            } else DebtOpeningMode.NEW_CASH_FLOW,
            selectedAccountId = draft.accountId,
            dueDate = draft.dueDate,
            dueDateInput = draft.dueDate?.toString().orEmpty(),
            notes = draft.note.orEmpty(),
            fixedLoan = loan,
        )
    }

    private fun updateForm(transform: (DebtFormUiState) -> DebtFormUiState) {
        val current = _state.value
        val form = transform(current)
        if (handoffId != null && form.copy(availableAccounts = current.availableAccounts) != current) persistDraftForm(form)
        _state.value = form
    }

    private fun persistDraftForm(form: DebtFormUiState) {
        savedStateHandle[DRAFT_OPERATION_ID] = draftOperationId
        savedStateHandle[DRAFT_DEBT_ID] = draftDebtId
        savedStateHandle[DRAFT_FORM] = Bundle().apply {
            putString("obligationType", form.obligationType.name)
            putString("counterpartyName", form.counterpartyName)
            putString("principalAmount", form.principalAmount)
            putString("currencyCode", form.currencyCode)
            putString("openingMode", form.openingMode.name)
            putString("accountId", form.selectedAccountId)
            putString("openedOn", form.openedOn.toString())
            putString("dueDateInput", form.dueDateInput)
            putInt("reminderLeadDays", form.reminderLeadDays ?: -1)
            putString("notes", form.notes)
            form.fixedLoan?.let { loan ->
                putString("installmentCount", loan.installmentCount)
                putString("fixedPayment", loan.fixedPayment)
                putString("previouslyPaid", loan.previouslyPaid)
                putString("frequency", loan.frequency.name)
                loan.annualInterestPercent?.let { putDouble("annualInterestPercent", it) }
            }
        }
    }

    private fun restoreDraftForm(form: Bundle, initial: DebtFormUiState): DebtFormUiState {
        val dueDateInput = form.getString("dueDateInput").orEmpty()
        return initial.copy(
            obligationType = DebtObligationType.entries.firstOrNull { it.name == form.getString("obligationType") }
                ?: initial.obligationType,
            counterpartyName = form.getString("counterpartyName").orEmpty(),
            principalAmount = form.getString("principalAmount").orEmpty(),
            currencyCode = form.getString("currencyCode") ?: initial.currencyCode,
            openingMode = DebtOpeningMode.entries.firstOrNull { it.name == form.getString("openingMode") }
                ?: initial.openingMode,
            selectedAccountId = form.getString("accountId"),
            openedOn = parseDate(form.getString("openedOn")) ?: initial.openedOn,
            dueDate = parseDate(dueDateInput),
            dueDateInput = dueDateInput,
            reminderLeadDays = form.getInt("reminderLeadDays", -1).takeIf { it >= 0 },
            notes = form.getString("notes").orEmpty(),
            fixedLoan = form.getString("installmentCount")?.let { count ->
                FixedLoanDraft(
                    installmentCount = count,
                    fixedPayment = form.getString("fixedPayment").orEmpty(),
                    previouslyPaid = form.getString("previouslyPaid") ?: "0",
                    frequency = LoanFrequency.entries.firstOrNull { it.name == form.getString("frequency") }
                        ?: LoanFrequency.MONTHLY,
                    annualInterestPercent = form.getDouble("annualInterestPercent").takeIf { form.containsKey("annualInterestPercent") },
                )
            },
        )
    }

    private fun amountText(minor: Long?): String = minor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()

    private fun parseDate(text: String?): LocalDate? = text?.takeIf(String::isNotBlank)?.let {
        runCatching { LocalDate.parse(it) }.getOrNull()
    }

    private fun resetAfterSave() {
        draftOperationId = UUID.randomUUID().toString()
        draftDebtId = UUID.randomUUID().toString()
        updateForm { current ->
            DebtFormUiState(
                obligationType = current.obligationType,
                currencyCode = current.currencyCode,
                availableAccounts = current.availableAccounts,
                selectedAccountId = current.selectedAccountId,
                openedOn = LocalDate.now(),
            )
        }
    }

    private suspend fun hasVerifiedPremium(userId: String): Boolean {
        val uuid = runCatching { UUID.fromString(userId) }.getOrNull() ?: return false
        val cache = featureAccessCacheDao.get(uuid) ?: return false
        if (!cache.effectiveTier.equals("PREMIUM", ignoreCase = true)) return false
        return entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
    }

    private fun activeUserId(): String? =
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId

    private fun DebtCommandResult.Rejected.message(): String = when (code) {
        "FREE_DEBT_QUOTA_EXCEEDED" -> "El plan Free permite hasta dos obligaciones activas."
        "ACCOUNT_REQUIRED", "ACCOUNT_NOT_ELIGIBLE", "ACCOUNT_NOT_FOUND" -> "Elige una cuenta activa de la misma moneda."
        "INVALID_AMOUNT_OR_CURRENCY" -> "Revisa el monto y la moneda seleccionada."
        "COUNTERPARTY_REQUIRED" -> "Indica el nombre de la otra persona."
        "INVALID_FIXED_LOAN" -> "Revisa el monto, las cuotas y la fecha del próximo cobro."
        else -> "No se pudo registrar la deuda ($code)."
    }

    private companion object {
        const val DRAFT_OWNER = "debt.actionDraftOwner"
        const val DRAFT_FORM = "debt.actionDraftForm"
        const val DRAFT_APPLIED = "debt.actionDraftApplied"
        const val DRAFT_OPERATION_ID = "debt.actionDraftOperationId"
        const val DRAFT_DEBT_ID = "debt.actionDraftDebtId"
        val SUPPORTED_CURRENCIES = setOf("PEN", "USD")
        val WHITESPACE = Regex("\\s+")
    }
}
