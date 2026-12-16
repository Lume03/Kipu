package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.movements.data.local.MovementDao
import com.kipu.app.feature.categories.data.local.CategoryDao
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.DebtCommandHasher
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtCommandIdentity
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.SettleDebtCommand
import com.kipu.app.feature.debts.domain.model.DebtDueBalance
import com.kipu.app.feature.debts.domain.model.applyGeneralPayments
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.movements.presentation.CategoryOption
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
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

data class DebtCategoryOption(
    val id: String,
    val name: String,
    val categoryType: String = "EXPENSE",
    val icon: String = "account_balance",
    val color: String? = null,
    val parentCategoryId: String? = null,
    val parentName: String? = null,
) {
    fun toCategoryOption(): CategoryOption = CategoryOption(
        id = id,
        name = name,
        icon = icon,
        categoryType = runCatching { CategoryType.valueOf(categoryType) }.getOrDefault(CategoryType.EXPENSE),
        parentCategoryId = parentCategoryId,
        parentName = parentName,
        color = color,
    )
}

data class DebtSettlementUiState(
    val debt: DebtSummary? = null,
    val principalAmount: String = "",
    val interestAmount: String = "0",
    val selectedAccountId: String? = null,
    val selectedInterestCategoryId: String? = null,
    val availableAccounts: List<DebtAccountOption> = emptyList(),
    val availableInterestCategories: List<DebtCategoryOption> = emptyList(),
    /** Payment instant; the screen only changes its Lima calendar date. */
    val occurredAt: Long = System.currentTimeMillis(),
    /** Oldest outstanding scheduled installment. */
    val nextInstallment: DebtSettlementInstallmentShortcut? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val conflictMessage: String? = null,
    val errorMessage: String? = null,
    val selectedInstallmentId: String? = null,
)

data class DebtSettlementInstallmentShortcut(
    val installmentNumber: Int,
    val dueDate: LocalDate,
    val remainingMinor: Long,
    val installmentId: String? = null,
    val suggestedInterestMinor: Long? = null,
) {
    val totalMinor: Long get() = remainingMinor + (suggestedInterestMinor ?: 0L)
}

internal fun DebtSettlementUiState.principalLimit(debt: DebtSummary): Long =
    nextInstallment?.takeIf { selectedInstallmentId != null && selectedInstallmentId == it.installmentId }
        ?.remainingMinor ?: debt.remainingPrincipalMinor

/** Lima calendar date of [DebtSettlementUiState.occurredAt]. */
internal fun DebtSettlementUiState.occurredOn(): LocalDate =
    Instant.ofEpochMilli(occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate()

/**
 * Same read projection as "Próximos vencimientos": general payments cover the oldest installments
 * FIFO, so the shortcut amount matches what that screen shows as outstanding.
 */
internal fun settlementInstallmentOptions(
    debt: DebtSummary,
    balances: List<DebtDueBalance>,
): List<DebtSettlementInstallmentShortcut> = balances.filter { it.debtId == debt.debtId }
    .applyGeneralPayments(debt)
    .filter { it.installmentId != null && it.installmentNumber != null && it.dueDate != null && (it.remainingMinor ?: 0L) > 0L }
    .sortedWith(compareBy({ it.dueDate }, { it.installmentNumber }, { it.installmentId }))
    .map {
        DebtSettlementInstallmentShortcut(
            installmentNumber = requireNotNull(it.installmentNumber),
            dueDate = requireNotNull(it.dueDate),
            remainingMinor = minOf(requireNotNull(it.remainingMinor), debt.remainingPrincipalMinor),
            installmentId = it.installmentId,
            suggestedInterestMinor = it.remainingPlannedInterestMinor,
        )
    }

internal fun nextInstallmentShortcut(debt: DebtSummary, balances: List<DebtDueBalance>): DebtSettlementInstallmentShortcut? =
    settlementInstallmentOptions(debt, balances).firstOrNull()?.let {
        // The detail shortcut historically applies non-fixed schedules as general payments.
        if (it.suggestedInterestMinor == null) it.copy(installmentId = null) else it
    }

sealed interface DebtSettlementUiEvent {
    data object Settled : DebtSettlementUiEvent
}

// Interest defaults to "Bancos", then "Finanzas y seguros", as statement imports do.
private val DEFAULT_INTEREST_CATEGORY_IDS = listOf(
    "00000000-0000-0000-0000-000000000901",
    "00000000-0000-0000-0000-000000000009",
)

internal fun preferredSettlementInterestCategoryId(eligibleIds: Collection<String>): String? =
    DEFAULT_INTEREST_CATEGORY_IDS.firstOrNull { it in eligibleIds }

internal const val PRINCIPAL_EXCEEDS_REMAINING = "El monto supera lo pendiente de la deuda"
internal const val PRINCIPAL_EXCEEDS_INSTALLMENT = "El monto supera lo pendiente de la cuota"

internal fun debtSettlementCommand(
    operationId: String,
    userId: String,
    debt: DebtSummary,
    accountId: String,
    principalMinor: Long,
    interestMinor: Long,
    interestCategoryId: String?,
    installmentId: String?,
    occurredAt: Long,
): SettleDebtCommand {
    val categoryId = interestCategoryId.takeIf { interestMinor > 0L }
    val canonical = listOf(
        "SETTLE_DEBT_V1", userId, debt.debtId, debt.revision.toString(), accountId,
        principalMinor.toString(), interestMinor.toString(), categoryId.orEmpty(), installmentId.orEmpty(), occurredAt.toString(),
    ).joinToString("|")
    return SettleDebtCommand(
        identity = DebtCommandIdentity(operationId, DebtCommandHasher.sha256(canonical)),
        debtId = debt.debtId,
        expectedRevision = debt.revision,
        accountId = accountId,
        principalMinor = principalMinor,
        interestMinor = interestMinor,
        interestCategoryId = categoryId,
        installmentId = installmentId,
        occurredAt = occurredAt,
    )
}

@HiltViewModel
class DebtSettlementViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DebtRepository,
    private val accountDao: AccountDao,
    private val movementDao: MovementDao,
    private val categoryDao: CategoryDao,
    private val sessionCoordinator: SessionCoordinator,
) : ViewModel() {
    val debtId: String = savedStateHandle.get<String>("debtId").orEmpty()
    private val _state = MutableStateFlow(DebtSettlementUiState())
    val state = _state.asStateFlow()
    private val _events = Channel<DebtSettlementUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        if (debtId.isBlank()) {
            _state.value = DebtSettlementUiState(isLoading = false, errorMessage = "No se encontró esta deuda.")
        } else {
            viewModelScope.launch {
                sessionCoordinator.localAccess.map { (it as? LocalAccess.Available)?.userId }
                    .distinctUntilChanged().collectLatest { userId ->
                        _state.value = DebtSettlementUiState()
                        if (userId == null) return@collectLatest
                        combine(
                            repository.observeDebt(userId, debtId),
                            combine(accountDao.observeActive(userId), movementDao.observeBalanceProjections(userId)) { entities, balances ->
                                entities to balances.associate { it.accountId to it.balanceMinor }
                            },
                            combine(
                                categoryDao.observeCategoriesForUser(userId),
                                categoryDao.observePresentationsForUser(userId),
                            ) { categories, presentations -> categories to presentations },
                            repository.observeDueBalances(userId).catch { emit(emptyList()) },
                        ) { debt, (accountEntities, balanceByAccount), (categories, presentations), dueBalances ->
                            val type = debt?.obligationType
                            val validTypes = if (type == DebtObligationType.PAYABLE) setOf("GENERAL", "EXPENSE")
                                else setOf("GENERAL", "INCOME")
                            val presentationById = presentations.associateBy { it.categoryId }
                            val accounts = debtAccountOptions(accountEntities, balanceByAccount)
                                .filter { debt == null || it.currencyCode == debt.currencyCode }
                            val interestCategories = categories
                                .filter { it.isActive && it.categoryType in validTypes }
                                .filter { it.userId == null || it.userId == userId }
                                .map { category ->
                                    val presentation = presentationById[category.id]
                                    val parentPresentation = category.parentId?.let { presentationById[it] }
                                    DebtCategoryOption(
                                        id = category.id,
                                        name = presentation?.name ?: defaultInterestCategoryName(category.id),
                                        categoryType = category.categoryType,
                                        icon = presentation?.icon ?: defaultInterestCategoryIcon(category.id),
                                        color = presentation?.color,
                                        parentCategoryId = category.parentId,
                                        parentName = parentPresentation?.name,
                                    )
                                }
                            val shortcut = debt?.let { nextInstallmentShortcut(it, dueBalances) }
                            SettlementSources(debt, accounts, interestCategories, shortcut)
                        }.catch {
                            _state.update { it.copy(isLoading = false, errorMessage = "No se pudo cargar la liquidación.") }
                        }.collect { (debt, accounts, categories, shortcut) ->
                            _state.update { current ->
                                val prefill = shortcut?.takeIf {
                                    it.installmentId != null && current.nextInstallment?.installmentId == null &&
                                        current.principalAmount.isBlank() && current.interestAmount == "0"
                                }
                                current.copy(
                                    debt = debt,
                                    nextInstallment = shortcut,
                                    principalAmount = prefill?.remainingMinor?.toPaymentInput() ?: current.principalAmount,
                                    interestAmount = prefill?.suggestedInterestMinor?.toPaymentInput() ?: current.interestAmount,
                                    selectedInstallmentId = prefill?.installmentId ?: current.selectedInstallmentId,
                                    availableAccounts = accounts,
                                    availableInterestCategories = categories,
                                    selectedAccountId = current.selectedAccountId?.takeIf { id -> accounts.any { it.id == id } }
                                        ?: accounts.firstOrNull()?.id,
                                    selectedInterestCategoryId = current.selectedInterestCategoryId
                                        ?.takeIf { id -> categories.any { it.id == id } }
                                        ?: preferredSettlementInterestCategoryId(categories.map { it.id })
                                        ?: categories.firstOrNull()?.id,
                                    isLoading = false,
                                )
                            }
                        }
                    }
            }
        }
    }

    fun onPrincipalAmountChange(value: String) = _state.update {
        it.copy(principalAmount = value, errorMessage = null, conflictMessage = null)
    }

    fun onInterestAmountChange(value: String) = _state.update {
        it.copy(interestAmount = value, errorMessage = null, conflictMessage = null)
    }

    fun useNextInstallment() = _state.update { current ->
        val installment = current.nextInstallment ?: return@update current
        current.copy(
            principalAmount = installment.remainingMinor.toPaymentInput(),
            interestAmount = installment.suggestedInterestMinor?.toPaymentInput() ?: current.interestAmount,
            selectedInstallmentId = installment.installmentId,
            conflictMessage = null,
            errorMessage = null,
        )
    }

    fun useFullPrincipal() = _state.update { current ->
        val debt = current.debt ?: return@update current
        current.copy(
            principalAmount = debt.remainingPrincipalMinor.toPaymentInput(),
            interestAmount = if (current.selectedInstallmentId != null) "0" else current.interestAmount,
            selectedInstallmentId = null,
            conflictMessage = null,
            errorMessage = null,
        )
    }

    fun onAccountSelected(accountId: String) = _state.update { current ->
        if (current.availableAccounts.any { it.id == accountId }) {
            current.copy(selectedAccountId = accountId, errorMessage = null)
        } else current
    }

    fun onInterestCategorySelected(categoryId: String) = _state.update { current ->
        if (current.availableInterestCategories.any { it.id == categoryId }) {
            current.copy(selectedInterestCategoryId = categoryId, errorMessage = null)
        } else current
    }

    /** Keeps the current Lima time of day so the payment keeps a realistic instant. */
    fun onOccurredDateChange(date: LocalDate) = _state.update { current ->
        val today = LocalDate.now(LIMA_BUSINESS_ZONE)
        val earliest = current.debt?.openedOn
        if (date.isAfter(today) || (earliest != null && date.isBefore(earliest))) return@update current
        val time = Instant.ofEpochMilli(current.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalTime()
        val instant = date.atTime(time).atZone(LIMA_BUSINESS_ZONE).toInstant().toEpochMilli()
        current.copy(occurredAt = minOf(instant, System.currentTimeMillis()), errorMessage = null)
    }

    private var draftOperationId = UUID.randomUUID().toString()

    fun save() {
        val current = _state.value
        val debt = current.debt ?: return
        val userId = activeUserId() ?: run {
            _state.update { it.copy(errorMessage = "Inicia sesión para registrar el pago o cobro.") }
            return
        }
        if (current.isSaving || current.conflictMessage != null) return
        val principal = DebtAmountParser.toMinorUnits(current.principalAmount) ?: run {
            _state.update { it.copy(errorMessage = "Ingresa un principal mayor que cero.") }
            return
        }
        val installmentId = current.selectedInstallmentId
        if (installmentId != null && installmentId != current.nextInstallment?.installmentId) {
            _state.update { it.copy(errorMessage = "La cuota seleccionada ya no está disponible.") }
            return
        }
        if (principal > current.principalLimit(debt)) {
            val message = if (installmentId != null) PRINCIPAL_EXCEEDS_INSTALLMENT else PRINCIPAL_EXCEEDS_REMAINING
            _state.update { it.copy(errorMessage = message) }
            return
        }
        val interest = DebtAmountParser.toNonNegativeMinorUnits(current.interestAmount) ?: run {
            _state.update { it.copy(errorMessage = "Revisa el interés; usa hasta dos decimales y no un monto negativo.") }
            return
        }
        val accountId = current.availableAccounts.firstOrNull {
            it.id == current.selectedAccountId && it.currencyCode == debt.currencyCode
        }?.effectiveAccountId ?: run {
            _state.update { it.copy(errorMessage = "Elige una cuenta activa en ${debt.currencyCode}.") }
            return
        }
        val categoryId = current.selectedInterestCategoryId.takeIf { interest > 0L }
        if (interest > 0L && debt.obligationType == DebtObligationType.PAYABLE && categoryId == null) {
            _state.update { it.copy(errorMessage = "Elige la categoría del interés para registrar el gasto.") }
            return
        }

        val occurredOn = current.occurredOn()
        if (occurredOn.isAfter(LocalDate.now(LIMA_BUSINESS_ZONE)) || occurredOn.isBefore(debt.openedOn)) {
            _state.update { it.copy(errorMessage = "Elige una fecha entre el inicio de la deuda y hoy.") }
            return
        }

        val command = debtSettlementCommand(
            draftOperationId, userId, debt, accountId, principal, interest, categoryId, installmentId, current.occurredAt,
        )
        _state.update { it.copy(isSaving = true, errorMessage = null, conflictMessage = null) }
        viewModelScope.launch {
            when (val result = runCatching { repository.settleDebt(userId, command) }.getOrElse {
                _state.update { it.copy(isSaving = false, errorMessage = "Guardamos tus datos. Revisa la conexión e inténtalo otra vez.") }
                return@launch
            }) {
                is DebtCommandResult.Applied, is DebtCommandResult.Duplicate -> {
                    draftOperationId = UUID.randomUUID().toString()
                    _state.update { it.copy(occurredAt = System.currentTimeMillis()) }
                    _events.send(DebtSettlementUiEvent.Settled)
                }
                is DebtCommandResult.Conflict -> _state.update {
                    it.copy(
                        isSaving = false,
                        conflictMessage = "La deuda cambió en otro dispositivo. Actualizamos el saldo pendiente.",
                    )
                }
                is DebtCommandResult.Rejected -> _state.update {
                    it.copy(isSaving = false, errorMessage = result.message())
                }
                is DebtCommandResult.Retryable -> _state.update {
                    it.copy(isSaving = false, errorMessage = "Guardamos el movimiento y volveremos a sincronizarlo.")
                }
            }
        }
    }

    private fun DebtCommandResult.Rejected.message(): String = when (code) {
        "PRINCIPAL_EXCEEDS_REMAINING" -> PRINCIPAL_EXCEEDS_REMAINING
        "DEBT_REVISION_CONFLICT" -> "La deuda cambió en otro dispositivo. Actualiza el saldo antes de continuar."
        "INTEREST_CATEGORY_REQUIRED", "INVALID_INTEREST_CATEGORY" -> "Elige una categoría válida para el interés."
        "ACCOUNT_NOT_FOUND", "ACCOUNT_NOT_ELIGIBLE", "ACCOUNT_CURRENCY_MISMATCH" -> "Elige una cuenta activa en la moneda de la deuda."
        "INSTALLMENT_NOT_FOUND" -> "La cuota seleccionada ya no está disponible."
        "INSTALLMENT_PRINCIPAL_EXCEEDED" -> PRINCIPAL_EXCEEDS_INSTALLMENT
        else -> "No se pudo registrar la liquidación ($code)."
    }

    private data class SettlementSources(
        val debt: DebtSummary?,
        val accounts: List<DebtAccountOption>,
        val categories: List<DebtCategoryOption>,
        val shortcut: DebtSettlementInstallmentShortcut?,
    )

    private fun activeUserId(): String? =
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId

}

internal fun Long.toPaymentInput(): String = java.math.BigDecimal.valueOf(this, 2).toPlainString()

private fun defaultInterestCategoryName(id: String): String = when (id) {
    "00000000-0000-0000-0000-000000000901" -> "Bancos"
    "00000000-0000-0000-0000-000000000009" -> "Finanzas y seguros"
    else -> "Interés"
}

private fun defaultInterestCategoryIcon(id: String): String = when (id) {
    "00000000-0000-0000-0000-000000000901",
    "00000000-0000-0000-0000-000000000009",
    -> "account_balance"
    else -> "category"
}

