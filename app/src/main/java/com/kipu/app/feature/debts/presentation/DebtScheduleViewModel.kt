package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.DebtCommandHasher
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.FixedInstallmentLoan
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.calculateFixedInstallmentLoan
import com.kipu.app.feature.debts.domain.model.CloseDebtAction
import com.kipu.app.feature.debts.domain.model.DebtClosureCommand
import com.kipu.app.feature.debts.domain.model.DebtCommandIdentity
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.debts.domain.model.DebtPlanResult
import com.kipu.app.feature.debts.domain.model.DebtScheduleItem
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.SetDebtScheduleCommand
import com.kipu.app.feature.debts.domain.model.applyDueBalances
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FixedLoanInstallmentRowStatus {
    PAID_BEFORE_KIPU,
    PAID,
    COVERED_BY_GENERAL_PAYMENT,
    PARTIAL,
    NEXT,
    OVERDUE,
    PENDING,
    CANCELLED,
}

data class FixedLoanInstallmentUiRow(
    val number: Int,
    val dueDate: LocalDate,
    val principalMinor: Long,
    val interestMinor: Long,
    val status: FixedLoanInstallmentRowStatus,
    val savedInstallmentId: String? = null,
    val isNextActionable: Boolean = false,
) {
    val totalMinor: Long get() = principalMinor + interestMinor
}

data class FixedLoanScheduleProjection(
    val loan: FixedInstallmentLoan,
    val allRows: List<FixedLoanInstallmentUiRow>,
    val preKipuRows: List<FixedLoanInstallmentUiRow>,
    val kipuRows: List<FixedLoanInstallmentUiRow>,
    val nextRow: FixedLoanInstallmentUiRow?,
    val paidCount: Int,
    val totalCount: Int,
    val pendingPrincipalMinor: Long,
    val pendingInterestMinor: Long,
    val pendingTotalMinor: Long,
    val hasInconsistentSchedule: Boolean,
) {
    /** All paid installments (pre-Kipu + paid in Kipu + covered by general payment) in ascending order. */
    val paidRows: List<FixedLoanInstallmentUiRow>
        get() = preKipuRows + kipuRows.filter {
            it.status == FixedLoanInstallmentRowStatus.PAID ||
                it.status == FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT
        }

    /** Remaining non-paid installments (next, overdue, partial, pending, cancelled) in ascending order. */
    val upcomingRows: List<FixedLoanInstallmentUiRow>
        get() = kipuRows.filter {
            it.status != FixedLoanInstallmentRowStatus.PAID &&
                it.status != FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT
        }
}

data class DebtScheduleUiState(
    val debt: DebtSummary? = null,
    val installments: List<DebtScheduleItem> = emptyList(),
    val installmentCount: String = "3",
    val firstDueDate: String = LocalDate.now(LIMA_BUSINESS_ZONE).plusMonths(1).toString(),
    val reminderLeadDays: Int? = null,
    val adjustmentAmount: String = "",
    val forgivenessAmount: String = "",
    val closureReason: String = "",
    val isRecalculatingLoan: Boolean = false,
    val recalcOriginalPrincipal: String = "",
    val recalcFixedPayment: String = "",
    val recalcInstallmentCount: String = "",
    val recalcPreviouslyPaid: String = "",
    val recalcNextDueDate: String = "",
    val recalcFrequency: LoanFrequency = LoanFrequency.MONTHLY,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
) {
    val isFixedLoan: Boolean
        get() = debt?.loanInstallmentCount != null
}

sealed interface DebtScheduleUiEvent {
    data object Closed : DebtScheduleUiEvent
}

@HiltViewModel
class DebtScheduleViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DebtRepository,
    private val sessionCoordinator: SessionCoordinator,
) : ViewModel() {
    val debtId: String = savedStateHandle.get<String>("debtId").orEmpty()
    private val _state = MutableStateFlow(DebtScheduleUiState())
    val state = _state.asStateFlow()
    private val _events = Channel<DebtScheduleUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private val scheduleSaveInFlight = AtomicBoolean(false)

    init {
        if (debtId.isBlank()) {
            _state.value = DebtScheduleUiState(isLoading = false, errorMessage = "No se encontr\u00f3 esta deuda.")
        } else {
            viewModelScope.launch {
                sessionCoordinator.localAccess.map { (it as? LocalAccess.Available)?.userId }
                    .distinctUntilChanged().collectLatest { userId ->
                        _state.value = DebtScheduleUiState()
                        if (userId == null) return@collectLatest
                        combine(
                            repository.observeDebt(userId, debtId),
                            repository.observeInstallments(userId, debtId),
                            repository.observeDueBalances(userId),
                        ) { debt, installments, balances ->
                            debt to installments.applyDueBalances(balances, debt)
                        }.catch {
                            _state.update { it.copy(isLoading = false, errorMessage = "No se pudo cargar el cronograma.") }
                        }.collect { (debt, installments) ->
                            _state.update { current ->
                                val nextState = current.copy(
                                    debt = debt,
                                    installments = installments,
                                    reminderLeadDays = current.reminderLeadDays ?: debt?.reminderLeadDays,
                                    isLoading = false,
                                    errorMessage = if (debt == null) "No se encontr\u00f3 esta deuda." else current.errorMessage,
                                )
                                if (debt != null && debt.loanInstallmentCount != null && current.recalcFixedPayment.isBlank()) {
                                    nextState.prefilledForFixedLoanRecalculation(debt, installments)
                                } else {
                                    nextState
                                }
                            }
                        }
                    }
            }
        }
    }

    fun onInstallmentCountChange(value: String) = _state.update { it.copy(installmentCount = value.filter(Char::isDigit).take(3), errorMessage = null) }
    fun onFirstDueDateChange(value: String) = _state.update { it.copy(firstDueDate = value.take(10), errorMessage = null) }
    fun onReminderLeadDaysChange(value: Int?) = _state.update { it.copy(reminderLeadDays = value, errorMessage = null) }
    fun onAdjustmentAmountChange(value: String) = _state.update { it.copy(adjustmentAmount = value.take(16), errorMessage = null) }
    fun onForgivenessAmountChange(value: String) = _state.update { it.copy(forgivenessAmount = value.take(16), errorMessage = null) }
    fun onClosureReasonChange(value: String) = _state.update { it.copy(closureReason = value.take(500), errorMessage = null) }

    fun openRecalculateLoan() = _state.update { current ->
        val debt = current.debt ?: return@update current
        current.prefilledForFixedLoanRecalculation(debt, current.installments)
            .copy(isRecalculatingLoan = true, errorMessage = null, successMessage = null)
    }

    fun dismissRecalculateLoan() = _state.update {
        it.copy(isRecalculatingLoan = false, errorMessage = null)
    }

    fun onRecalcOriginalPrincipalChange(value: String) = _state.update {
        it.copy(recalcOriginalPrincipal = value.take(16), errorMessage = null)
    }

    fun onRecalcFixedPaymentChange(value: String) = _state.update {
        it.copy(recalcFixedPayment = value.take(16), errorMessage = null)
    }

    fun onRecalcInstallmentCountChange(value: String) = _state.update {
        it.copy(recalcInstallmentCount = value.filter(Char::isDigit).take(3), errorMessage = null)
    }

    fun onRecalcPreviouslyPaidChange(value: String) = _state.update {
        it.copy(recalcPreviouslyPaid = value.filter(Char::isDigit).take(3), errorMessage = null)
    }

    fun onRecalcNextDueDateChange(value: String) = _state.update {
        it.copy(recalcNextDueDate = value.take(10), errorMessage = null)
    }

    fun onRecalcFrequencyChange(frequency: LoanFrequency) = _state.update {
        it.copy(recalcFrequency = frequency, errorMessage = null)
    }

    fun recalculateFixedLoan() {
        if (!scheduleSaveInFlight.compareAndSet(false, true)) return
        val userId = activeUserId() ?: return rejectScheduleSave("La sesión no está disponible.")
        val current = _state.value
        val debt = current.debt ?: return rejectScheduleSave("No se encontró esta deuda.")
        val originalPrincipal = DebtAmountParser.toMinorUnits(current.recalcOriginalPrincipal)
            ?: debt.originalLoanPrincipalMinor
            ?: debt.principalMinor
        val fixedPayment = DebtAmountParser.toMinorUnits(current.recalcFixedPayment)
            ?: return rejectScheduleSave("Ingresa el monto de la cuota fija.")
        val totalCount = current.recalcInstallmentCount.toIntOrNull()
            ?: return rejectScheduleSave("Ingresa el total de cuotas del préstamo.")
        val previouslyPaid = current.recalcPreviouslyPaid.toIntOrNull()
            ?: return rejectScheduleSave("Ingresa cuántas cuotas ya estaban pagadas antes de Kipu.")
        if (debt.openingMode != DebtOpeningMode.HISTORICAL && previouslyPaid > 0) {
            return rejectScheduleSave("Un préstamo con desembolso registrado en Kipu inicia con 0 cuotas previas.")
        }
        val nextDueDate = runCatching { LocalDate.parse(current.recalcNextDueDate) }.getOrNull()
            ?: return rejectScheduleSave("Usa una fecha válida para el próximo pago.")
        val loan = calculateFixedInstallmentLoan(
            principalMinor = originalPrincipal,
            totalInstallments = totalCount,
            fixedPaymentMinor = fixedPayment,
            previouslyPaid = previouslyPaid,
            nextDueDate = nextDueDate,
            frequency = current.recalcFrequency,
        ) ?: return rejectScheduleSave("Revisa los datos del préstamo. La cuota fija debe cubrir el capital y dejar al menos una cuota pendiente.")

        val paidNumbers = current.installments.filter { it.status == "PAID" }.map { it.installmentNumber }.toSet()
        if (paidNumbers.any { it <= previouslyPaid || it > totalCount } || loan.pending.none { it.number !in paidNumbers }) {
            return rejectScheduleSave("El total de cuotas debe ser mayor que las cuotas ya pagadas.")
        }

        val operationId = UUID.randomUUID().toString()
        val reminderLeadDays = current.reminderLeadDays
        val existingByNumber = current.installments.associateBy { it.installmentNumber }
        val scheduleItems = loan.pending
            .filter { it.number !in paidNumbers }
            .map { item ->
                val existing = existingByNumber[item.number]
                DebtScheduleItem(
                    id = existing?.id ?: UUID.nameUUIDFromBytes("fixed-loan:${debt.debtId}:${item.number}".toByteArray(Charsets.UTF_8)).toString(),
                    installmentNumber = item.number,
                    dueDate = item.dueDate,
                    principalMinor = item.principalMinor,
                    status = "PENDING",
                    revision = (existing?.revision ?: 0L) + 1L,
                    plannedInterestMinor = item.interestMinor,
                )
            }
        val hash = DebtCommandHasher.sha256(
            "RECALCULATE_FIXED_DEBT_SCHEDULE|1|$userId|${debt.debtId}|${debt.revision}|$originalPrincipal|$fixedPayment|$totalCount|$previouslyPaid|$nextDueDate|${current.recalcFrequency.name}|${reminderLeadDays ?: -1}|$operationId",
        )
        val command = SetDebtScheduleCommand(
            identity = DebtCommandIdentity(operationId, hash),
            debtId = debt.debtId,
            expectedRevision = debt.revision,
            installments = scheduleItems,
            reminderLeadDays = reminderLeadDays,
            cancelSchedule = false,
            fixedLoan = loan,
            nextDueDate = nextDueDate,
        )
        _state.update { it.copy(isSaving = true, errorMessage = null, successMessage = null) }
        viewModelScope.launch {
            try {
                when (val result = repository.setDebtSchedule(userId, command)) {
                    is DebtCommandResult.Applied, is DebtCommandResult.Duplicate -> _state.update {
                        it.copy(
                            isSaving = false,
                            isRecalculatingLoan = false,
                            successMessage = "Préstamo recalculado. Las cuotas pendientes fueron actualizadas.",
                        )
                    }
                    is DebtCommandResult.Retryable -> _state.update {
                        it.copy(
                            isSaving = false,
                            isRecalculatingLoan = false,
                            successMessage = "Préstamo recalculado en este dispositivo; se sincronizará al recuperar la conexión.",
                        )
                    }
                    is DebtCommandResult.Conflict -> showError("La deuda cambió en otro dispositivo. Actualiza el cronograma.")
                    is DebtCommandResult.Rejected -> showError(scheduleError(result.code))
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(errorMessage = "No se pudo recalcular el préstamo. Revisa los datos e inténtalo de nuevo.") }
            } finally {
                scheduleSaveInFlight.set(false)
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    fun saveSchedule() {
        if (_state.value.isFixedLoan) {
            recalculateFixedLoan()
            return
        }
        if (!scheduleSaveInFlight.compareAndSet(false, true)) return
        val userId = activeUserId() ?: return rejectScheduleSave("La sesión no está disponible.")
        val current = _state.value
        val debt = current.debt ?: return rejectScheduleSave("No se encontró esta deuda.")
        val count = current.installmentCount.toIntOrNull()
            ?: return rejectScheduleSave("Ingresa una cantidad de cuotas válida.")
        val firstDueDate = runCatching { LocalDate.parse(current.firstDueDate) }.getOrNull()
            ?: return rejectScheduleSave("Usa una fecha válida con formato AAAA-MM-DD.")
        val operationId = UUID.randomUUID().toString()
        val firstNumber = (current.installments.maxOfOrNull { it.installmentNumber } ?: 0) + 1
        val reminderLeadDays = current.reminderLeadDays ?: 2
        val plan = SetDebtSchedule().plan(debt, count, firstDueDate, reminderLeadDays, firstNumber, operationId)
        if (plan !is DebtPlanResult.Valid) return rejectScheduleSave(scheduleError((plan as DebtPlanResult.Invalid).code))
        val hash = DebtCommandHasher.sha256(
            "SET_DEBT_SCHEDULE|1|$userId|${debt.debtId}|${debt.revision}|$count|$firstDueDate|$reminderLeadDays|$operationId",
        )
        val command = SetDebtScheduleCommand(
            identity = DebtCommandIdentity(operationId, hash),
            debtId = debt.debtId,
            expectedRevision = debt.revision,
            installments = plan.value.installments,
            reminderLeadDays = reminderLeadDays,
        )
        _state.update { it.copy(isSaving = true, errorMessage = null, successMessage = null) }
        viewModelScope.launch {
            try {
                handleScheduleResult(repository.setDebtSchedule(userId, command))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(errorMessage = "No se pudo confirmar el guardado. Revisa el cronograma antes de volver a intentarlo.") }
            } finally {
                scheduleSaveInFlight.set(false)
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun rejectScheduleSave(message: String) {
        scheduleSaveInFlight.set(false)
        showError(message)
    }

    fun cancelSchedule() {
        if (scheduleSaveInFlight.get()) return
        val currentDebt = _state.value.debt ?: return showError("No se encontr\u00f3 esta deuda.")
        if (currentDebt.loanInstallmentCount != null) {
            return showError("Los préstamos en cuotas fijas no se cancelan desde el planificador genérico. Usa «Recalcular préstamo».")
        }
        val userId = activeUserId() ?: return showError("La sesi\u00f3n no est\u00e1 disponible.")
        val plan = SetDebtSchedule().cancel(currentDebt)
        if (plan !is DebtPlanResult.Valid) return showError(scheduleError((plan as DebtPlanResult.Invalid).code))
        val operationId = UUID.randomUUID().toString()
        val command = SetDebtScheduleCommand(
            identity = DebtCommandIdentity(
                operationId,
                DebtCommandHasher.sha256("CANCEL_DEBT_SCHEDULE|1|$userId|${currentDebt.debtId}|${currentDebt.revision}|$operationId"),
            ),
            debtId = currentDebt.debtId,
            expectedRevision = currentDebt.revision,
            installments = plan.value.installments,
            reminderLeadDays = null,
            cancelSchedule = true,
        )
        launchClosureMutation("No se pudo cancelar el cronograma.") {
            handleScheduleResult(repository.setDebtSchedule(userId, command))
        }
    }

    fun closeDebt(action: CloseDebtAction, reason: String) {
        if (scheduleSaveInFlight.get()) return
        val userId = activeUserId() ?: return showError("La sesi\u00f3n no est\u00e1 disponible.")
        val current = _state.value
        val debt = current.debt ?: return showError("No se encontr\u00f3 esta deuda.")
        val amount = when (action) {
            CloseDebtAction.ADJUST -> parseSignedMinor(current.adjustmentAmount)
            CloseDebtAction.FORGIVE -> DebtAmountParser.toMinorUnits(current.forgivenessAmount)
            else -> null
        }
        if (action == CloseDebtAction.ADJUST && amount == null) return showError("Ingresa un ajuste distinto de cero.")
        if (action == CloseDebtAction.FORGIVE && amount == null) return showError("Ingresa un monto v\u00e1lido para condonar.")
        val operationId = UUID.randomUUID().toString()
        val canonical = "CLOSE_DEBT|1|$userId|${debt.debtId}|${debt.revision}|${action.name}|${amount ?: 0}|${reason.trim()}|$operationId"
        val command = DebtClosureCommand(
            identity = DebtCommandIdentity(operationId, DebtCommandHasher.sha256(canonical)),
            debtId = debt.debtId,
            expectedRevision = debt.revision,
            action = action,
            amountMinor = amount.takeIf { action == CloseDebtAction.FORGIVE },
            principalDeltaMinor = amount.takeIf { action == CloseDebtAction.ADJUST },
            reason = reason.trim().takeIf(String::isNotEmpty),
        )
        launchClosureMutation("No se pudo completar la operación.") {
            when (val result = repository.closeDebt(userId, command)) {
                is DebtCommandResult.Applied, is DebtCommandResult.Duplicate -> _events.send(DebtScheduleUiEvent.Closed)
                is DebtCommandResult.Conflict -> showError("La deuda cambi\u00f3 en otro dispositivo. Actualiza antes de continuar.")
                is DebtCommandResult.Rejected -> showError(closureError(result.code))
                is DebtCommandResult.Retryable -> showError("Se guard\u00f3 localmente; se sincronizar\u00e1 al recuperar la conexi\u00f3n.")
            }
        }
    }

    private fun launchClosureMutation(error: String, action: suspend () -> Unit) {
        if (!scheduleSaveInFlight.compareAndSet(false, true)) return
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, errorMessage = null, successMessage = null) }
            try {
                action()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showError(error)
            } finally {
                scheduleSaveInFlight.set(false)
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    private suspend fun handleScheduleResult(result: DebtCommandResult) {
        when (result) {
            is DebtCommandResult.Applied, is DebtCommandResult.Duplicate ->
                _state.update { it.copy(isSaving = false, successMessage = "Guardado en este dispositivo. No se registraron pagos.") }
            is DebtCommandResult.Conflict -> showError("La deuda cambi\u00f3 en otro dispositivo. Actualiza el cronograma.")
            is DebtCommandResult.Rejected -> showError(scheduleError(result.code))
            is DebtCommandResult.Retryable -> _state.update { it.copy(isSaving = false, successMessage = "Guardado en este dispositivo; se sincronizar\u00e1 al recuperar la conexi\u00f3n.") }
        }
    }

    private fun activeUserId(): String? =
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId

    private fun showError(message: String) = _state.update { it.copy(isSaving = false, errorMessage = message) }

    private fun scheduleError(code: String): String = when (code) {
        "DEBT_NOT_ACTIVE" -> "Solo puedes planificar cuotas para una deuda activa."
        "FIXED_LOAN_PARTIAL_RECALC_UNSUPPORTED" -> "No se puede recalcular el préstamo mientras haya una cuota parcialmente pagada."
        "SCHEDULE_TOTAL_MISMATCH" -> "Las cuotas deben sumar exactamente el saldo pendiente."
        "INSUFFICIENT_PRINCIPAL_FOR_INSTALLMENTS" -> "El saldo no alcanza para asignar al menos un c\u00e9ntimo a cada cuota."
        "INVALID_REMINDER_LEAD_DAYS" -> "El anticipo del recordatorio debe estar entre 0 y 365 d\u00edas."
        "INVALID_FIXED_LOAN", "INVALID_FIXED_LOAN_SCHEDULE" -> "Revisa los datos del préstamo. La cuota fija debe cubrir el capital e interés de cada cuota."
        else -> "No se pudo guardar el cronograma ($code)."
    }

    private fun closureError(code: String): String = when (code) {
        "BALANCE_REMAINS" -> "El saldo pendiente debe ser cero antes de marcarla liquidada."
        "REASON_REQUIRED" -> "Escribe el motivo para conservar una auditor\u00eda del cierre."
        "ADJUSTMENT_EXCEEDS_BALANCE" -> "El ajuste no puede dejar un saldo negativo."
        "FORGIVENESS_EXCEEDS_BALANCE" -> "La condonaci\u00f3n no puede superar el saldo pendiente."
        else -> "No se pudo cerrar la deuda ($code)."
    }

}

private fun parseSignedMinor(input: String): Long? {
    val trimmed = input.trim()
    val negative = trimmed.startsWith('-')
    val magnitude = DebtAmountParser.toMinorUnits(trimmed.removePrefix("-").removePrefix("+")) ?: return null
    return if (negative) -magnitude else magnitude
}

internal fun isDebtAdjustmentValid(amount: String, reason: String, remaining: Long): Boolean =
    reason.isNotBlank() && parseSignedMinor(amount)?.let { it >= -remaining } == true

internal fun signedDebtAdjustment(value: String, reduce: Boolean): String =
    (if (reduce) "-" else "") + value.removePrefix("-").removePrefix("+")

internal fun DebtScheduleUiState.previewSchedule(): DebtPlanResult<com.kipu.app.feature.debts.domain.model.DebtSchedulePlan> {
    val currentDebt = debt ?: return DebtPlanResult.Invalid("DEBT_NOT_FOUND")
    val count = installmentCount.toIntOrNull() ?: return DebtPlanResult.Invalid("INVALID_INSTALLMENT_COUNT")
    val date = runCatching { LocalDate.parse(firstDueDate) }.getOrNull()
        ?: return DebtPlanResult.Invalid("INVALID_INSTALLMENT_DATE")
    return SetDebtSchedule().plan(currentDebt, count, date, reminderLeadDays ?: 2,
        (installments.maxOfOrNull { it.installmentNumber } ?: 0) + 1, "schedule-preview")
}

internal fun DebtScheduleUiState.previewRecalculatedFixedLoan(): FixedInstallmentLoan? {
    val currentDebt = debt ?: return null
    val originalPrincipal = DebtAmountParser.toMinorUnits(recalcOriginalPrincipal)
        ?: currentDebt.originalLoanPrincipalMinor
        ?: currentDebt.principalMinor
    val fixedPayment = DebtAmountParser.toMinorUnits(recalcFixedPayment) ?: return null
    val totalCount = recalcInstallmentCount.toIntOrNull() ?: return null
    val previouslyPaid = recalcPreviouslyPaid.toIntOrNull() ?: return null
    val nextDueDate = runCatching { LocalDate.parse(recalcNextDueDate) }.getOrNull() ?: return null
    return calculateFixedInstallmentLoan(
        principalMinor = originalPrincipal,
        totalInstallments = totalCount,
        fixedPaymentMinor = fixedPayment,
        previouslyPaid = previouslyPaid,
        nextDueDate = nextDueDate,
        frequency = recalcFrequency,
    )
}

internal fun DebtScheduleUiState.prefilledForFixedLoanRecalculation(
    debt: DebtSummary,
    installments: List<DebtScheduleItem>,
): DebtScheduleUiState {
    val originalPrincipal = debt.originalLoanPrincipalMinor ?: debt.principalMinor
    val fixedPayment = debt.fixedPaymentMinor ?: 0L
    val totalCount = debt.loanInstallmentCount ?: 0
    val previouslyPaid = debt.loanPreviouslyPaid ?: 0
    val firstKipuNumber = previouslyPaid + 1
    val anchorDate = installments
        .firstOrNull { it.installmentNumber == firstKipuNumber }
        ?.dueDate
        ?: installments.filter { it.status in setOf("PENDING", "PARTIAL", "PLANNED") }
            .minByOrNull { it.installmentNumber }
            ?.dueDate
        ?: debt.dueDate
        ?: LocalDate.now(LIMA_BUSINESS_ZONE).plusMonths(1)
    val frequency = debt.loanFrequency?.let { raw ->
        runCatching { LoanFrequency.valueOf(raw) }.getOrNull()
    } ?: LoanFrequency.MONTHLY
    return copy(
        recalcOriginalPrincipal = BigDecimal.valueOf(originalPrincipal, 2).toPlainString(),
        recalcFixedPayment = if (fixedPayment > 0L) BigDecimal.valueOf(fixedPayment, 2).toPlainString() else "",
        recalcInstallmentCount = if (totalCount > 0) totalCount.toString() else "",
        recalcPreviouslyPaid = previouslyPaid.toString(),
        recalcNextDueDate = anchorDate.toString(),
        recalcFrequency = frequency,
    )
}

internal fun buildFixedLoanScheduleProjection(
    debt: DebtSummary,
    installments: List<DebtScheduleItem>,
    today: LocalDate = LocalDate.now(LIMA_BUSINESS_ZONE),
): FixedLoanScheduleProjection? {
    val totalCount = debt.loanInstallmentCount ?: return null
    val originalPrincipal = debt.originalLoanPrincipalMinor ?: debt.principalMinor
    val fixedPayment = debt.fixedPaymentMinor ?: return null
    val previouslyPaid = (debt.loanPreviouslyPaid ?: 0).coerceIn(0, (totalCount - 1).coerceAtLeast(0))
    val frequency = debt.loanFrequency?.let { raw ->
        runCatching { LoanFrequency.valueOf(raw) }.getOrNull()
    } ?: LoanFrequency.MONTHLY
    val firstKipuNumber = previouslyPaid + 1
    val orderedSaved = installments.sortedBy { it.installmentNumber }
    val anchorDate = orderedSaved.firstOrNull { it.installmentNumber == firstKipuNumber }?.dueDate
        ?: debt.dueDate
        ?: orderedSaved.firstOrNull()?.dueDate
        ?: today.plusMonths(1)

    val loan = calculateFixedInstallmentLoan(
        principalMinor = originalPrincipal,
        totalInstallments = totalCount,
        fixedPaymentMinor = fixedPayment,
        previouslyPaid = previouslyPaid,
        nextDueDate = anchorDate,
        frequency = frequency,
    ) ?: return null

    // Saved installments for numbers > previouslyPaid..totalCount
    val savedByNumber = orderedSaved
        .filter { it.installmentNumber in (previouslyPaid + 1)..totalCount }
        .associateBy { it.installmentNumber }

    // Identify the next active installment number
    val activePendingSaved = orderedSaved.filter {
        it.installmentNumber in (previouslyPaid + 1)..totalCount &&
            it.plannedInterestMinor != null &&
            it.status in setOf("PENDING", "PARTIAL", "PLANNED")
    }
    val nextNumber = activePendingSaved.minByOrNull { it.installmentNumber }?.installmentNumber
    val paidInKipuCount = orderedSaved.count {
        it.installmentNumber in (previouslyPaid + 1)..totalCount && it.status == "PAID"
    }
    val paidCount = (previouslyPaid + paidInKipuCount).coerceAtMost(totalCount)
    val hasInconsistentSchedule = debt.remainingPrincipalMinor > 0L &&
        paidCount < totalCount &&
        activePendingSaved.isEmpty()

    val preKipuRows = loan.preKipu.map { item ->
        FixedLoanInstallmentUiRow(
            number = item.number,
            dueDate = item.dueDate,
            principalMinor = item.principalMinor,
            interestMinor = item.interestMinor,
            status = FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU,
            savedInstallmentId = null,
        )
    }

    val kipuRows = loan.pending.map { item ->
        val saved = savedByNumber[item.number]
        val dueDate = saved?.dueDate ?: item.dueDate
        val principal = saved?.takeIf { it.plannedInterestMinor != null }?.principalMinor ?: item.principalMinor
        val interest = saved?.plannedInterestMinor ?: item.interestMinor
        val rowStatus = when {
            saved?.status == "PAID" && saved.coveredByGeneralPayment ->
                FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT
            saved?.status == "PAID" -> FixedLoanInstallmentRowStatus.PAID
            saved?.status == "CANCELLED" || (saved != null && saved.plannedInterestMinor == null) ->
                FixedLoanInstallmentRowStatus.CANCELLED
            item.number == nextNumber -> if (dueDate.isBefore(today)) {
                FixedLoanInstallmentRowStatus.OVERDUE
            } else if (saved?.status == "PARTIAL") {
                FixedLoanInstallmentRowStatus.PARTIAL
            } else {
                FixedLoanInstallmentRowStatus.NEXT
            }
            saved?.status == "PARTIAL" -> FixedLoanInstallmentRowStatus.PARTIAL
            dueDate.isBefore(today) -> FixedLoanInstallmentRowStatus.OVERDUE
            else -> FixedLoanInstallmentRowStatus.PENDING
        }
        FixedLoanInstallmentUiRow(
            number = item.number,
            dueDate = dueDate,
            principalMinor = principal,
            interestMinor = interest,
            status = rowStatus,
            savedInstallmentId = saved?.id,
            isNextActionable = item.number == nextNumber,
        )
    }

    val allRows = preKipuRows + kipuRows
    val isActiveLoan = debt.status == DebtLifecycleStatus.ACTIVE
    val nextRow = if (!isActiveLoan) {
        null
    } else {
        kipuRows.firstOrNull {
            it.status in setOf(
                FixedLoanInstallmentRowStatus.NEXT,
                FixedLoanInstallmentRowStatus.OVERDUE,
                FixedLoanInstallmentRowStatus.PARTIAL,
            )
        }
    }
    val pendingRows = if (!isActiveLoan) {
        emptyList()
    } else {
        kipuRows.filter {
            it.status !in setOf(
                FixedLoanInstallmentRowStatus.PAID,
                FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT,
                FixedLoanInstallmentRowStatus.CANCELLED,
                FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU,
            )
        }
    }
    val pendingPrincipal = if (!isActiveLoan) {
        0L
    } else {
        debt.remainingPrincipalMinor.coerceAtLeast(0L)
    }
    val pendingInterest = pendingRows.sumOf { it.interestMinor }

    return FixedLoanScheduleProjection(
        loan = loan,
        allRows = allRows,
        preKipuRows = preKipuRows,
        kipuRows = kipuRows,
        nextRow = nextRow,
        paidCount = paidCount,
        totalCount = totalCount,
        pendingPrincipalMinor = pendingPrincipal,
        pendingInterestMinor = pendingInterest,
        pendingTotalMinor = pendingPrincipal + pendingInterest,
        hasInconsistentSchedule = hasInconsistentSchedule,
    )
}

