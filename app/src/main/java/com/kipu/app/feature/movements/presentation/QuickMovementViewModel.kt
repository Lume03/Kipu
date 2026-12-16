package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.data.MovementLineItemStore
import com.kipu.app.feature.movements.domain.AssistantFinancialDraft
import com.kipu.app.feature.movements.domain.PrefilledMovementDraft
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import kotlinx.serialization.json.Json

import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.budgets.domain.BudgetCategoryLookup
import com.kipu.app.feature.budgets.domain.BudgetConsumption
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.time.ZoneId
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.accounts.presentation.components.CreditPurchaseDraft
import com.kipu.app.feature.accounts.presentation.components.CreditPurchaseValidation
import com.kipu.app.feature.accounts.presentation.components.validateCreditPurchaseDraft
import com.kipu.app.feature.accounts.domain.model.PurchaseTerms
import com.kipu.app.feature.accounts.domain.model.PurchaseType
import com.kipu.app.feature.accounts.domain.model.Financing
import com.kipu.app.feature.accounts.domain.model.PurchaseRateSource
import com.kipu.app.feature.accounts.domain.model.InstallmentSimulation
import com.kipu.app.feature.accounts.domain.model.PurchaseCandidate
import com.kipu.app.feature.accounts.domain.model.CreditProductReference
import com.kipu.app.feature.accounts.domain.usecase.GetReferentialRates
import com.kipu.app.feature.accounts.domain.usecase.SimulateInstallments
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.categories.domain.MerchantAliasEvaluation
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.MerchantPreferenceResolution
import com.kipu.app.feature.categories.domain.MerchantTextMatcher
import com.kipu.app.feature.categories.data.sync.CategorySyncScheduler
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.usecase.CategoryItem
import com.kipu.app.feature.categories.domain.usecase.CreateCategory
import com.kipu.app.feature.categories.domain.usecase.EnsureInitialCategoryCatalog
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.categories.domain.usecase.ResolvePreferredCategory
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.model.MovementSyncStatus
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.presentation.DebtSettlementInstallmentShortcut
import com.kipu.app.feature.debts.presentation.PRINCIPAL_EXCEEDS_INSTALLMENT
import com.kipu.app.feature.debts.presentation.PRINCIPAL_EXCEEDS_REMAINING
import com.kipu.app.feature.debts.presentation.debtSettlementCommand
import com.kipu.app.feature.debts.presentation.preferredSettlementInterestCategoryId
import com.kipu.app.feature.debts.presentation.settlementInstallmentOptions
import com.kipu.app.feature.debts.presentation.toPaymentInput
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.Goal
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.goals.domain.model.GoalCommandResult
import com.kipu.app.feature.goals.domain.usecase.GoalTransferIntent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.time.Instant
import javax.inject.Inject

data class CategoryOption(
    val id: String,
    val name: String,
    val icon: String,
    val categoryType: CategoryType = CategoryType.GENERAL,
    val parentCategoryId: String? = null,
    val parentName: String? = null,
    val color: String? = null,
) {
    val displayName: String get() = parentName?.let { "$it > $name" } ?: name
}

internal fun CategoryItem.toCategoryOption(parent: CategoryItem? = null): CategoryOption = CategoryOption(
    id = category.id.value,
    name = displayName,
    icon = icon,
    categoryType = category.categoryType,
    parentCategoryId = parent?.category?.id?.value,
    parentName = parent?.displayName,
    color = color,
)

internal const val MISSING_DEBT_INTEREST_CATEGORY =
    "No hay categoría de intereses activa; regístralo desde Registrar pago en la deuda"

internal const val INSUFFICIENT_SOURCE_FUNDS = "Saldo insuficiente en la cuenta de origen."

/**
 * Returns the error message that still needs a top banner because it is not already rendered
 * inline next to its field. Prevents duplicating inline Capital/Interest/Account/Category errors.
 */
internal fun quickMovementBannerMessage(
    state: QuickMovementUiState,
    fieldErrors: List<String>,
): String? {
    val inlineDisplayed = buildSet {
        state.amountError?.let(::add)
        state.debtInterestError?.let(::add)
        if (state.type != MovementType.TRANSFER) {
            state.accountError?.let(::add)
            if (state.selectedApplicationId == null) state.categoryError?.let(::add)
        }
    }
    return fieldErrors.firstOrNull { it !in inlineDisplayed }
        ?: state.generalError?.takeIf { it.isNotBlank() && it !in inlineDisplayed }
}

data class QuickMovementUiState(
    val availableDebts: List<DebtSummary> = emptyList(),
    val debtInstallments: Map<String, List<DebtSettlementInstallmentShortcut>> = emptyMap(),
    val selectedDebtInstallmentId: String? = null,
    val debtInterestAmount: String = "0",
    val debtInterestError: String? = null,
    val availableGoals: List<Goal> = emptyList(),
    val selectedApplicationId: String? = null,
    val type: MovementType = MovementType.EXPENSE,
    val amountText: String = "",
    val currency: String = "PEN",
    val selectedSourceAccountId: String? = null,
    val selectedSourceCardId: String? = null,
    val selectedDestinationAccountId: String? = null,
    val selectedDestinationCardId: String? = null,
    val budgetImpacts: List<QuickMovementBudgetImpact> = emptyList(),
    val rememberCategory: RememberOption? = null,
    val selectedCategoryId: String? = null,
    val selectedCategoryName: String? = null,
    val selectedCategoryIcon: String? = null,
    val merchantName: String = "",
    val selectedMerchantId: String? = null,
    val merchantProvisionalText: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val isDateManuallySelected: Boolean = false,
    val note: String = "",
    val isFromActionDraft: Boolean = false,
    val requiresCreditCard: Boolean = false,
    val isRecurringExpenseDraft: Boolean = false,
    val isMoreDetailsExpanded: Boolean = false,
    val registerRecurrenceAfterSave: Boolean = false,
    val recurrenceConfig: QuickRecurrenceConfig = QuickRecurrenceConfig(),
    val isSaving: Boolean = false,
    val availableAccounts: List<Account> = emptyList(),
    val availableCreditCards: List<CreditCard> = emptyList(),
    val balancesLoaded: Boolean = false,
    val accountBalances: Map<String, Money> = emptyMap(),
    val creditCardDebts: Map<String, Money> = emptyMap(),
    val creditCardAvailableCredits: Map<String, Money> = emptyMap(),
    val availableCategories: List<CategoryOption> = emptyList(),
    val isLoadingCategories: Boolean = true,
    val isCreatingSubcategory: Boolean = false,
    val categoryCreationError: String? = null,
    val amountError: String? = null,
    val accountError: String? = null,
    val categoryError: String? = null,
    val destinationAccountError: String? = null,
    val generalError: String? = null,
    val showDuplicateWarning: Boolean = false,
    val duplicateExistingTransaction: com.kipu.app.feature.movements.domain.model.Transaction? = null,
    val pendingCommandForDuplicate: RegisterTransactionCommand? = null,
    val creditPurchaseDraft: CreditPurchaseDraft = CreditPurchaseDraft(),
    val creditPurchaseValidation: CreditPurchaseValidation = validateCreditPurchaseDraft(CreditPurchaseDraft()),
    val creditPurchaseSimulation: InstallmentSimulation? = null,
    val creditPreviewError: String? = null,
    val creditReferenceLoading: Boolean = false,
    val hasAssistantReceipt: Boolean = false,
    val duplicateAssistantReceipt: Boolean = false,
    val assistantProposalId: String? = null,
    val assistantReceiptKey: String? = null,
    val lineItems: List<MovementLineItemInput> = emptyList(),
    val lineItemsError: Boolean = false,
) {
    val debtInterestCategory: CategoryOption?
        get() {
            val id = preferredSettlementInterestCategoryId(availableCategories.map { it.id })
            return availableCategories.firstOrNull { it.id == id }
        }
}

private data class CreditPreviewInput(
    val type: MovementType,
    val card: CreditCard?,
    val amountText: String,
    val occurredAt: Long,
    val draft: CreditPurchaseDraft,
)

data class QuickMovementBudgetImpact(
    val name: String,
    val currency: String,
    val consumption: BudgetConsumption,
    val projected: BudgetConsumption,
)

sealed interface QuickMovementUiEvent {
    data class TransactionSaved(
        val message: String,
        val movementType: MovementType = MovementType.EXPENSE,
        val recurrenceSource: com.kipu.app.feature.movements.domain.model.TransactionItem? = null,
        val recurrenceDraft: com.kipu.app.feature.recurrences.domain.RecurrenceDraft? = null,
    ) : QuickMovementUiEvent
    data class ShowMessage(val message: String) : QuickMovementUiEvent
}

@HiltViewModel
class QuickMovementViewModel @Inject constructor(
    private val registerTransactionUseCase: RegisterTransaction,
    private val confirmCreditPurchaseUseCase: ConfirmCreditPurchase,
    private val observeInstruments: ObserveInstruments,
    private val observeFinancialDashboard: ObserveFinancialDashboard,
    private val observeCategories: ObserveCategories,
    private val resolvePreferredCategory: ResolvePreferredCategory,
    private val createCategoryUseCase: CreateCategory,
    private val ensureInitialCategoryCatalog: EnsureInitialCategoryCatalog,
    private val categorySyncScheduler: CategorySyncScheduler,
    private val sessionCoordinator: SessionCoordinator,
    private val payCreditCard: PayCreditCard,
    private val budgetRepository: BudgetRepository,
    private val getBudgetConsumption: GetBudgetConsumption,
    private val budgetCategories: BudgetCategoryLookup,
    private val actionDraftHandoff: ActionDraftHandoff,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val getReferentialRates: GetReferentialRates? = null,
    private val simulateInstallments: SimulateInstallments = SimulateInstallments(),
    private val categoriesRepository: com.kipu.app.feature.categories.domain.CategoriesRepository? = null,
    private val setMerchantCategoryPreference: com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference? = null,
    private val debtRepository: DebtRepository? = null,
    private val goalRepository: GoalRepository? = null,
    private val movementLineItems: MovementLineItemStore? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(restoreActionDraft(restoreForm()))
    val uiState: StateFlow<QuickMovementUiState> = _uiState.asStateFlow()

    private var creditProducts: List<CreditProductReference> = emptyList()
    private var creditCatalogLoaded = false
    private var creditCatalogJob: Job? = null

    private var allCategoryOptions: List<CategoryOption> = emptyList()
    private var merchantPreferenceJob: Job? = null
    private var categorySelectionRevision = 0L
    private var categoryWasExplicitlySelected = false
    private var receiptDraftId: String? = null
    private var receiptConfirmation: (suspend (RegisterTransactionCommand) -> RegisterTransactionResult)? = null

    /** Reuses the financial editor; importing a draft never writes a movement or a balance. */
    fun prepareReceiptDraft(
        candidateId: String,
        amountMinor: Long?,
        occurredAt: Long?,
        recipient: String?,
        movementType: MovementType = MovementType.EXPENSE,
        onConfirm: suspend (RegisterTransactionCommand) -> RegisterTransactionResult,
    ) {
        receiptConfirmation = onConfirm
        if (receiptDraftId == candidateId) return
        resetForm()
        receiptDraftId = candidateId
        receiptConfirmation = onConfirm
        onTypeSelected(movementType)
        _uiState.update { current ->
            val penAccounts = current.availableAccounts.filter { it.currency == Currency.PEN }
            current.copy(
                amountText = amountMinor?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
                occurredAt = occurredAt ?: current.occurredAt,
                isDateManuallySelected = occurredAt != null,
                // The Yape counterpart is usually a person: it goes to the note, never to the merchant field.
                note = current.note.ifBlank { receiptCounterpartNote(recipient, movementType).orEmpty() },
                selectedSourceAccountId = (penAccounts.firstOrNull { it.preset?.name == "YAPE" }
                    ?: penAccounts.firstOrNull())?.id?.value,
                selectedSourceCardId = null,
                currency = "PEN",
                isMoreDetailsExpanded = true,
            )
        }
        val counterpart = recipient?.trim()?.takeIf(String::isNotBlank) ?: return
        if (movementType != MovementType.EXPENSE) return
        val repository = categoriesRepository ?: return
        val ownerId = getUserId()?.let(::UserId) ?: return
        val autoNote = receiptCounterpartNote(counterpart, movementType)
        val requestedDraft = candidateId
        viewModelScope.launch {
            val merchant = try {
                resolveReceiptMerchant(ownerId, counterpart, repository)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: return@launch
            val current = _uiState.value
            if (receiptDraftId != requestedDraft || current.type != MovementType.EXPENSE ||
                current.selectedMerchantId != null || current.merchantName.isNotBlank()) return@launch
            // A known merchant (user alias or catalog) replaces the automatic note, never one the user typed.
            if (current.note == autoNote) _uiState.update { it.copy(note = "") }
            onMerchantSelected(merchant)
        }
    }

    /** Only an exact user alias or a confident catalog match turns a Yape counterpart into a merchant. */
    private suspend fun resolveReceiptMerchant(
        ownerId: UserId,
        counterpart: String,
        repository: com.kipu.app.feature.categories.domain.CategoriesRepository,
    ): MerchantCatalogEntry? {
        val catalog = repository.observeMerchantCatalog().first().filter { it.isActive }
        val byId = catalog.associateBy { it.id }
        val aliases = repository.observeMerchantAliasRules(ownerId).first()
        return when (val alias = MerchantAliasRules.evaluate(ownerId, counterpart, aliases, byId.keys)) {
            is MerchantAliasEvaluation.Match -> byId[alias.merchantId]
            is MerchantAliasEvaluation.NeedsReview -> null
            MerchantAliasEvaluation.NoMatch -> MerchantTextMatcher.suggestForMovement(counterpart, counterpart, catalog)
        }
    }

    private val _events = Channel<QuickMovementUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            _uiState.onEach(::persistForm).map { state ->
                CreditPreviewInput(state.type,
                    state.availableCreditCards.firstOrNull { it.id.value == state.selectedSourceCardId },
                    state.amountText, state.occurredAt, state.creditPurchaseDraft)
            }.distinctUntilChanged().collect { input ->
                val draft = input.card?.let { input.draft.forCard(it, creditProducts) } ?: input.draft
                persistCreditPurchaseDraft(draft)
                val validation = validateCreditPurchaseDraft(draft)
                var error: String? = null
                val amount = parseAmountMinor(input.amountText)
                val simulation = if (input.type == MovementType.EXPENSE && input.card != null &&
                    amount != null && amount > 0 && validation.terms != null) {
                    try {
                        simulateInstallments(
                            candidate = PurchaseCandidate("quick-credit-preview", input.card.id,
                                Money(amount, input.card.currency), "Compra con tarjeta", Instant.ofEpochMilli(input.occurredAt)),
                            card = input.card, terms = validation.terms,
                        )
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { error = "No se pudo calcular el cronograma. Revisa el monto y las condiciones."; null }
                } else null
                _uiState.update { current ->
                    if (current.creditPurchaseDraft != input.draft) current else current.copy(
                        creditPurchaseDraft = draft, creditPurchaseValidation = validation,
                        creditPurchaseSimulation = simulation, creditPreviewError = error,
                    )
                }
            }
        }
        val ownerId = getUserId()
        if (ownerId != null) {
            debtRepository?.let { repository ->
                viewModelScope.launch {
                    val dueBalances = repository.observeDueBalances(ownerId).catch { emit(emptyList()) }
                    combine(repository.observeDebts(ownerId), dueBalances) { debts, balances ->
                        val activeDebts = debts.filter { debt ->
                            debt.userId == ownerId && debt.status == DebtLifecycleStatus.ACTIVE && debt.remainingPrincipalMinor > 0L
                        }
                        activeDebts to activeDebts.filter { it.obligationType == DebtObligationType.PAYABLE }
                            .associate { debt ->
                                debt.debtId to settlementInstallmentOptions(debt, balances)
                                    .filter { it.suggestedInterestMinor != null }
                            }
                    }.catch {
                        _uiState.update { it.copy(availableDebts = emptyList(), debtInstallments = emptyMap(),
                            generalError = "No se pudieron cargar las deudas y préstamos.") }
                    }.collect { (debts, installments) ->
                        _uiState.update { it.copy(availableDebts = debts, debtInstallments = installments) }
                    }
                }
            }
            goalRepository?.let { repository ->
                viewModelScope.launch {
                    repository.observeGoals(ownerId).catch {
                        _uiState.update { it.copy(generalError = "No se pudieron cargar las metas.") }
                    }.collect { goals ->
                        _uiState.update { it.copy(availableGoals = goals.filter { goal ->
                            goal.userId == ownerId && goal.status in setOf(GoalStatus.ACTIVE, GoalStatus.LOCKED_BY_PLAN)
                        }) }
                    }
                }
            }
            categoriesRepository?.let { repository ->
                viewModelScope.launch {
                    val inputs = _uiState.map { RememberCategoryInput(it.selectedMerchantId, it.merchantName,
                        it.selectedCategoryId, it.selectedCategoryName, it.type) }.distinctUntilChanged()
                    observeRememberCategory(UserId(ownerId), repository, inputs).collect { (input, option) ->
                        _uiState.update { state ->
                            val now = RememberCategoryInput(state.selectedMerchantId, state.merchantName,
                                state.selectedCategoryId, state.selectedCategoryName, state.type)
                            if (input != now) state else state.copy(rememberCategory = option?.copy(
                                checked = state.rememberCategory?.takeIf { it.merchantId == option.merchantId && it.categoryId == option.categoryId }?.checked ?: true))
                        }
                    }
                }
            }
            viewModelScope.launch {
                combine(
                    budgetRepository.observeBudgets(ownerId).catch { emit(emptyList()) },
                    _uiState.map { listOf(it.type, it.currency, it.selectedCategoryId, it.amountText, it.occurredAt, it.selectedApplicationId) }
                        .distinctUntilChanged(),
                ) { budgets, _ -> budgets }.collectLatest { budgets ->
                    val state = _uiState.value
                    val amount = parseAmountMinor(state.amountText)
                    _uiState.update { it.copy(budgetImpacts = emptyList()) }
                    if (state.selectedApplicationId != null || state.type != MovementType.EXPENSE || amount == null || amount <= 0L) return@collectLatest
                    val zone = ZoneId.systemDefault()
                    val date = Instant.ofEpochMilli(state.occurredAt).atZone(zone).toLocalDate()
                    val impacts = try {
                        budgets.filter { it.isActive && it.currency == state.currency }.mapNotNull { budget ->
                            val result = getBudgetConsumption.current(ownerId, budget.id, date, zone)
                            val value = (result as? BudgetOutcome.Success)?.value ?: return@mapNotNull null
                            if (date !in value.period.interval) return@mapNotNull null
                            val scope = value.period.scope
                            if (scope is BudgetScope.Category && state.selectedCategoryId !in
                                budgetCategories.idsIncludingDescendants(ownerId, scope.categoryId)) return@mapNotNull null
                            QuickMovementBudgetImpact(budget.name, budget.currency, value.consumption,
                                BudgetConsumption(value.period.limitMinor, Math.addExact(value.consumption.consumedMinor, amount)))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                    _uiState.update { it.copy(budgetImpacts = impacts) }
                }
            }

            viewModelScope.launch {
                ensureInitialCategoryCatalog(UserId(ownerId))
                categorySyncScheduler.scheduleSync(ownerId)
                observeCategories(UserId(ownerId))
                    .catch {
                        _uiState.update { current ->
                            current.copy(
                                isLoadingCategories = false,
                                generalError = "No se pudieron cargar las categorías"
                            )
                        }
                    }
                    .collect { items ->
                    allCategoryOptions = items.filter { it.category.isActive }
                        .flatMap { root -> listOf(root to null) + root.subcategories.map { it to root } }
                        .filter { (item, _) -> item.category.isActive && !item.category.isPlanLocked }
                        .map { (item, parent) ->
                            item.toCategoryOption(parent)
                        }
                    _uiState.update { current ->
                        val options = categoriesFor(current.type)
                        val selection = options.find { it.id == current.selectedCategoryId }
                        current.copy(
                            isLoadingCategories = false,
                            availableCategories = options,
                            selectedCategoryId = selection?.id,
                            selectedCategoryName = selection?.name,
                            selectedCategoryIcon = selection?.icon,
                        )
                    }
                }
            }
        } else {
            _uiState.update { it.copy(isLoadingCategories = false) }
        }
        viewModelScope.launch {
            combine(
                observeInstruments.observeAccounts(activeOnly = true),
                observeInstruments.observeCards(activeOnly = true),
            ) { accounts, cards ->
                accounts to cards.filterIsInstance<CreditCard>().filterNot { it.isArchived || it.isPlanLocked }
            }.collect { (accounts, creditCards) ->
                _uiState.update { current ->
                    if (current.isFromActionDraft && sessionCoordinator.localAccess.value !is LocalAccess.Available) {
                        return@update current
                    }
                    val selectedCard = creditCards.find { it.id.value == current.selectedSourceCardId }
                    val selectedAccount = if (selectedCard == null) {
                        val eligible = accounts.filter { current.type != MovementType.INCOME || it.type != AccountType.TRANSPORT_CARD }
                        eligible.find { it.id.value == current.selectedSourceAccountId }
                            ?: eligible.firstOrNull().takeUnless { current.isFromActionDraft }
                    } else null
                    current.copy(
                        availableAccounts = accounts,
                        availableCreditCards = creditCards,
                        selectedSourceAccountId = selectedAccount?.id?.value,
                        selectedSourceCardId = selectedCard?.id?.value,
                        currency = if (current.isFromActionDraft) current.currency
                            else (selectedCard?.currency ?: selectedAccount?.currency)?.name ?: current.currency,
                        selectedDestinationAccountId = current.selectedDestinationAccountId
                            ?.takeIf { destination -> accounts.any { it.id.value == destination } },
                    )
                }
                loadCreditReferenceIfNeeded()
            }
        }
        viewModelScope.launch {
            observeFinancialDashboard().collect { dashboard ->
                _uiState.update { current ->
                    current.copy(
                        balancesLoaded = true,
                        accountBalances = dashboard.liquidAccounts.associate { item ->
                            item.account.id.value to item.balance
                        },
                        creditCardDebts = dashboard.creditCards.associate { item ->
                            item.card.id.value to item.debt
                        },
                        creditCardAvailableCredits = dashboard.creditCards.associate { item ->
                            item.card.id.value to item.availableCredit
                        },
                    )
                }
            }
        }
    }

    fun onTypeSelected(type: MovementType) {
        if (_uiState.value.requiresCreditCard && type != MovementType.EXPENSE) return
        val typeChanged = _uiState.value.type != type
        if (!typeChanged && _uiState.value.isFromActionDraft) return
        if (typeChanged) {
            categorySelectionRevision++
            categoryWasExplicitlySelected = false
            merchantPreferenceJob?.cancel()
            merchantPreferenceJob = null
        }
        _uiState.update { current ->
            val options = categoriesFor(type)
            val selection = if (current.type == type) {
                options.find { it.id == current.selectedCategoryId }
            } else {
                null
            }
            val eligibleAccounts = current.availableAccounts.filter { type != MovementType.INCOME || it.type != AccountType.TRANSPORT_CARD }
            val source = eligibleAccounts.firstOrNull { it.id.value == current.selectedSourceAccountId }
                ?: eligibleAccounts.firstOrNull()
            current.copy(
                selectedApplicationId = if (typeChanged) null else current.selectedApplicationId,
                selectedDebtInstallmentId = if (typeChanged) null else current.selectedDebtInstallmentId,
                debtInterestAmount = if (typeChanged) "0" else current.debtInterestAmount,
                debtInterestError = if (typeChanged) null else current.debtInterestError,
                registerRecurrenceAfterSave = current.registerRecurrenceAfterSave && type == MovementType.EXPENSE,
                type = type,
                availableCategories = options,
                selectedCategoryId = selection?.id,
                selectedCategoryName = selection?.name,
                selectedCategoryIcon = selection?.icon,
                merchantName = if (type == MovementType.EXPENSE) current.merchantName else "",
                selectedMerchantId = if (type == MovementType.EXPENSE) current.selectedMerchantId else null,
                merchantProvisionalText = if (type == MovementType.EXPENSE) current.merchantProvisionalText else null,
                amountError = null,
                accountError = null,
                categoryError = null,
                destinationAccountError = null,
                selectedDestinationCardId = if (type == MovementType.TRANSFER) current.selectedDestinationCardId else null,
                selectedSourceCardId = if (type == MovementType.EXPENSE) current.selectedSourceCardId else null,
                selectedSourceAccountId = if (type == MovementType.EXPENSE && current.selectedSourceCardId != null) {
                    null
                } else {
                    source?.id?.value
                },
                currency = if (type == MovementType.EXPENSE && current.selectedSourceCardId != null) {
                    current.availableCreditCards.find { it.id.value == current.selectedSourceCardId }?.currency?.name ?: current.currency
                } else if (type != MovementType.EXPENSE) {
                    source?.currency?.name ?: current.currency
                } else current.currency,
            )
        }
    }

    fun onApplicationSelected(id: String?) {
        if (_uiState.value.isSaving || _uiState.value.requiresCreditCard || _uiState.value.assistantProposalId != null ||
            _uiState.value.selectedApplicationId == id) return
        _uiState.update { current ->
            val installment = if (current.type == MovementType.EXPENSE) current.debtInstallments[id]?.firstOrNull() else null
            val nextAmount = installment?.remainingMinor?.toPaymentInput() ?: current.amountText
            val updated = current.copy(
                selectedApplicationId = id,
                selectedDebtInstallmentId = installment?.installmentId,
                amountText = nextAmount,
                debtInterestAmount = installment?.suggestedInterestMinor?.toPaymentInput() ?: "0",
                debtInterestError = null,
                amountError = null, accountError = null,
                selectedSourceCardId = if (id != null) null else current.selectedSourceCardId,
                selectedDestinationCardId = if (id != null) null else current.selectedDestinationCardId,
                selectedSourceAccountId = current.selectedSourceAccountId ?: current.availableAccounts.firstOrNull()?.id?.value,
                currency = current.availableAccounts.firstOrNull { it.id.value == current.selectedSourceAccountId }?.currency?.name
                    ?: current.availableAccounts.firstOrNull()?.currency?.name ?: current.currency,
                selectedCategoryId = null, selectedCategoryName = null, selectedCategoryIcon = null,
                categoryError = null, generalError = null, registerRecurrenceAfterSave = false,
                budgetImpacts = emptyList(),
            )
            updated.copy(amountError = debtAmountValidationError(updated, nextAmount))
        }
    }

    fun onDebtInstallmentSelected(id: String?) = _uiState.update { current ->
        if (current.isSaving || current.type != MovementType.EXPENSE) return@update current
        val options = current.debtInstallments[current.selectedApplicationId] ?: return@update current
        val installment = options.firstOrNull { it.installmentId == id }
        if (id != null && installment == null) return@update current
        val nextAmount = installment?.remainingMinor?.toPaymentInput() ?: current.amountText
        val updated = current.copy(
            selectedDebtInstallmentId = installment?.installmentId,
            amountText = nextAmount,
            debtInterestAmount = installment?.suggestedInterestMinor?.toPaymentInput() ?: "0",
            debtInterestError = null,
            amountError = null, accountError = null, generalError = null,
        )
        updated.copy(amountError = debtAmountValidationError(updated, nextAmount))
    }

    fun onDebtInterestChanged(value: String) = _uiState.update { current ->
        if (current.isSaving) current else {
            val sanitized = value.filter { it.isDigit() || it == '.' || it == ',' }.replace(',', '.')
            val interestError = if (sanitized.isNotBlank() && DebtAmountParser.toNonNegativeMinorUnits(sanitized) == null) {
                "Revisa el interés; usa hasta dos decimales y no un monto negativo."
            } else null
            current.copy(
                debtInterestAmount = sanitized,
                debtInterestError = interestError,
                accountError = null, generalError = null,
            )
        }
    }

    fun onAmountChanged(amount: String) {
        val sanitized = amount.filter { it.isDigit() || it == '.' || it == ',' }
            .replace(',', '.')
        _uiState.update { current ->
            current.copy(
                amountText = sanitized,
                amountError = debtAmountValidationError(current, sanitized),
                accountError = current.accountError.takeUnless { error -> error == INSUFFICIENT_SOURCE_FUNDS },
            )
        }
    }

    private fun debtAmountValidationError(state: QuickMovementUiState, amountText: String): String? {
        if (state.selectedApplicationId == null || state.type == MovementType.TRANSFER) return null
        val debt = state.availableDebts.firstOrNull { it.debtId == state.selectedApplicationId } ?: return null
        val installment = state.debtInstallments[state.selectedApplicationId]
            ?.firstOrNull { it.installmentId == state.selectedDebtInstallmentId }
        val amountMinor = parseAmountMinor(amountText) ?: return null
        val limit = installment?.remainingMinor ?: debt.remainingPrincipalMinor
        return if (amountMinor > limit) {
            if (installment != null) PRINCIPAL_EXCEEDS_INSTALLMENT else PRINCIPAL_EXCEEDS_REMAINING
        } else null
    }

    fun onSourceAccountSelected(accountId: String) {
        _uiState.update { current ->
            if (current.requiresCreditCard) return@update current
            val account = current.availableAccounts.find { it.id.value == accountId } ?: return@update current
            if (current.type == MovementType.INCOME && account.type == AccountType.TRANSPORT_CARD) return@update current
            current.copy(
                selectedSourceAccountId = accountId,
                selectedSourceCardId = null,
                currency = account.currency.name,
                selectedDestinationAccountId = current.selectedDestinationAccountId
                    ?.takeIf { destination ->
                        (!current.isFromActionDraft || destination != accountId) &&
                            current.availableAccounts.any { it.id.value == destination && it.currency == account.currency }
                    },
                accountError = null,
                destinationAccountError = null,
                selectedDestinationCardId = current.selectedDestinationCardId?.takeIf { destination ->
                    current.isFromActionDraft && current.availableCreditCards.any {
                        it.id.value == destination && it.currency == account.currency
                    }
                },
            )
        }
    }

    fun onSourceCardSelected(cardId: String) {
        _uiState.update { current ->
            if (current.type != MovementType.EXPENSE) return@update current
            val card = current.availableCreditCards.find { it.id.value == cardId } ?: return@update current
            current.copy(
                selectedSourceAccountId = null,
                selectedSourceCardId = card.id.value,
                registerRecurrenceAfterSave = false,
                currency = card.currency.name,
                selectedDestinationAccountId = null,
                accountError = null,
                destinationAccountError = null,
                selectedDestinationCardId = null,
                creditPurchaseDraft = current.creditPurchaseDraft.let { draft ->
                    if (current.requiresCreditCard && draft.initializedCardId == null && draft.rateSource == PurchaseRateSource.USER_ENTERED) {
                        draft.copy(initializedCardId = card.id.value)
                    } else draft.forCard(card, creditProducts)
                },
            )
        }
        loadCreditReferenceIfNeeded()
    }

    fun onCreditPurchaseDraftChanged(draft: CreditPurchaseDraft) {
        _uiState.update { current -> if (current.isSaving) current else current.copy(
            creditPurchaseDraft = draft, creditPurchaseValidation = validateCreditPurchaseDraft(draft), generalError = null,
        ) }
    }

    private fun loadCreditReferenceIfNeeded() {
        val card = _uiState.value.availableCreditCards.firstOrNull { it.id.value == _uiState.value.selectedSourceCardId } ?: return
        if (card.personalTeaBps?.let { it > 0 } == true || creditCatalogLoaded || creditCatalogJob?.isActive == true || getReferentialRates == null) return
        creditCatalogJob = viewModelScope.launch {
            _uiState.update { it.copy(creditReferenceLoading = true) }
            try {
                getReferentialRates.invoke().onSuccess { products ->
                    creditProducts = products
                    creditCatalogLoaded = true
                    _uiState.update { current ->
                        val selected = current.availableCreditCards.firstOrNull { it.id.value == current.selectedSourceCardId }
                        current.copy(creditPurchaseDraft = selected?.let { current.creditPurchaseDraft.forCard(it, products) }
                            ?: current.creditPurchaseDraft)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* An unavailable reference never prevents entering a contractual rate. */ }
            finally { _uiState.update { it.copy(creditReferenceLoading = false) } }
        }
    }

    private fun restoreActionDraft(state: QuickMovementUiState): QuickMovementUiState {
        val id = savedStateHandle.get<String>("draft") ?: return state
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return QuickMovementUiState()
        val appliedTo = savedStateHandle.get<String>("movement.actionDraftOwner")
        if (appliedTo != null) {
            return if (appliedTo == owner) state.copy(isFromActionDraft = true) else QuickMovementUiState()
        }
        val handoff = actionDraftHandoff.take(id.removePrefix("expense-"), owner)
        val assistantDraft = handoff as? AssistantFinancialDraft
        val draft = assistantDraft?.draft ?: handoff as? ActionProposal.Draft
        val movement = handoff as? PrefilledMovementDraft
        val date = when (draft) {
            is ActionProposal.Transfer -> draft.date
            is ActionProposal.CreditInstallmentPurchase -> draft.date
            is ActionProposal.Subscription -> draft.paidOn
            else -> movement?.draft?.date
        }
        val zone = if (draft is ActionProposal.Subscription) com.kipu.app.core.di.LIMA_BUSINESS_ZONE else ZoneId.systemDefault()
        val occurredAt = date?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        val base = state.copy(
            amountText = (draft?.amountMinor ?: movement?.draft?.amountMinor)
                ?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
            currency = (draft?.currency ?: movement?.draft?.currency)?.name ?: state.currency,
            occurredAt = occurredAt ?: state.occurredAt,
            isDateManuallySelected = occurredAt != null,
            isFromActionDraft = true,
            assistantProposalId = assistantDraft?.proposalId ?: movement?.assistantProposalId,
            assistantReceiptKey = movement?.draft?.receiptKey,
            hasAssistantReceipt = movement?.hasReceipt == true,
            duplicateAssistantReceipt = movement?.duplicateReceipt == true,
            lineItems = movement?.draft?.lineItems.orEmpty().map(MovementLineItemInput::from),
        )
        val prefill = when (draft) {
            is ActionProposal.Transfer -> base.copy(
                type = MovementType.TRANSFER,
                selectedSourceAccountId = draft.originId,
                selectedDestinationAccountId = draft.destinationId.takeUnless { draft.destinationIsCard },
                selectedDestinationCardId = draft.destinationId.takeIf { draft.destinationIsCard },
                note = draft.note.orEmpty(),
            )
            is ActionProposal.CreditInstallmentPurchase -> {
                val terms = CreditPurchaseDraft(
                    purchaseType = PurchaseType.INSTALLMENTS,
                    financing = if (draft.interestFree) Financing.INTEREST_FREE else Financing.WITH_INTEREST,
                    installmentsText = draft.installments?.toString().orEmpty(),
                    teaPercentText = draft.teaPercentText.orEmpty(),
                    rateSource = PurchaseRateSource.USER_ENTERED.takeIf { draft.teaPercentText != null },
                    initializedCardId = draft.cardId,
                )
                base.copy(
                    type = MovementType.EXPENSE,
                    requiresCreditCard = true,
                    selectedSourceCardId = draft.cardId,
                    selectedCategoryId = draft.categoryId,
                    selectedMerchantId = draft.merchant?.id,
                    merchantName = draft.merchant?.name.orEmpty(),
                    merchantProvisionalText = draft.merchant?.takeIf { it.id == null }?.name,
                    note = draft.note.orEmpty(),
                    isMoreDetailsExpanded = !draft.note.isNullOrBlank() || draft.merchant != null,
                    creditPurchaseDraft = terms,
                    creditPurchaseValidation = validateCreditPurchaseDraft(terms),
                )
            }
            is ActionProposal.Subscription -> base.copy(
                type = MovementType.EXPENSE,
                isRecurringExpenseDraft = true,
                selectedSourceAccountId = draft.accountId.takeUnless { draft.accountIsCredit },
                selectedSourceCardId = draft.accountId.takeIf { draft.accountIsCredit },
                selectedCategoryId = draft.categoryId,
                selectedMerchantId = draft.merchant?.id,
                merchantName = draft.merchant?.name.orEmpty(),
                merchantProvisionalText = draft.merchant?.takeIf { it.id == null }?.name,
                isMoreDetailsExpanded = true,
                registerRecurrenceAfterSave = !draft.accountIsCredit,
                recurrenceConfig = QuickRecurrenceConfig(
                    frequency = draft.cadence?.frequency?.formValue ?: "MONTHLY",
                    dayOfMonth = draft.cadence?.dayOfMonth,
                    customInterval = draft.cadence?.interval ?: 1,
                    customUnit = draft.cadence?.customUnit ?: "WEEK",
                    amountMode = if (draft.approximate) "APPROXIMATE" else "FIXED",
                ),
            )
            else -> if (movement == null) {
                base.copy(type = if (id.startsWith("expense-")) MovementType.EXPENSE else MovementType.TRANSFER)
            } else movement.draft.let {
                base.copy(
                    type = it.type,
                    selectedSourceAccountId = it.accountId.takeUnless { movement.isCard },
                    selectedSourceCardId = it.accountId.takeIf { movement.isCard },
                    selectedCategoryId = it.categoryId,
                    selectedMerchantId = it.merchantId,
                    merchantProvisionalText = it.merchantProvisionalText,
                    merchantName = (movement.merchantName ?: it.merchantProvisionalText).orEmpty(),
                    note = it.note,
                    isMoreDetailsExpanded = it.note.isNotBlank() || it.merchantId != null || it.merchantProvisionalText != null,
                )
            }
        }
        return prefill.also {
            persistForm(it)
            persistCreditPurchaseDraft(it.creditPurchaseDraft)
            savedStateHandle["movement.actionDraftOwner"] = owner
        }
    }

    // Save only editable values, never loading flags, transient errors or an in-flight command.
    private fun restoreForm(): QuickMovementUiState {
        val draft = restoreCreditPurchaseDraft()
        val type = MovementType.entries.firstOrNull { it.name == savedStateHandle.get<String>("movement.type") } ?: MovementType.EXPENSE
        val selectedSourceCardId = savedStateHandle.get<String>("movement.sourceCard")
        val selectedApplicationId = savedStateHandle.get<String>("movement.application")
        return QuickMovementUiState(
            type = type,
            amountText = savedStateHandle["movement.amount"] ?: "",
            currency = savedStateHandle["movement.currency"] ?: "PEN",
            selectedSourceAccountId = savedStateHandle["movement.sourceAccount"],
            selectedSourceCardId = selectedSourceCardId,
            selectedDestinationAccountId = savedStateHandle["movement.destinationAccount"],
            selectedDestinationCardId = savedStateHandle["movement.destinationCard"],
            selectedApplicationId = selectedApplicationId,
            selectedCategoryId = savedStateHandle["movement.category"],
            merchantName = savedStateHandle["movement.merchant"] ?: "",
            selectedMerchantId = savedStateHandle["movement.merchantId"],
            merchantProvisionalText = savedStateHandle["movement.merchantProvisional"],
            occurredAt = savedStateHandle["movement.occurredAt"] ?: System.currentTimeMillis(),
            isDateManuallySelected = savedStateHandle["movement.manualDate"] ?: false,
            note = savedStateHandle["movement.note"] ?: "",
            hasAssistantReceipt = savedStateHandle["movement.hasAssistantReceipt"] ?: false,
            duplicateAssistantReceipt = savedStateHandle["movement.duplicateAssistantReceipt"] ?: false,
            assistantProposalId = savedStateHandle["movement.assistantProposalId"],
            assistantReceiptKey = savedStateHandle["movement.assistantReceiptKey"],
            lineItems = savedStateHandle.get<String>("movement.lineItems")?.let {
                runCatching { Json.decodeFromString<List<MovementLineItemInput>>(it) }.getOrNull()
            }.orEmpty(),
            isMoreDetailsExpanded = savedStateHandle["movement.moreDetails"] ?: false,
            requiresCreditCard = savedStateHandle["movement.requiresCreditCard"] ?: false,
            isRecurringExpenseDraft = savedStateHandle["movement.isRecurringExpenseDraft"] ?: false,
            registerRecurrenceAfterSave = savedStateHandle.get<Boolean>("movement.recurrence") == true &&
                type == MovementType.EXPENSE && selectedApplicationId == null && selectedSourceCardId == null,
            recurrenceConfig = QuickRecurrenceConfig(
                frequency = savedStateHandle["movement.recurrence.frequency"] ?: "MONTHLY",
                weekday = savedStateHandle["movement.recurrence.weekday"],
                dayOfMonth = savedStateHandle["movement.recurrence.dayOfMonth"],
                customInterval = savedStateHandle["movement.recurrence.interval"] ?: 1,
                customUnit = savedStateHandle["movement.recurrence.unit"] ?: "WEEK",
                amountMode = savedStateHandle["movement.recurrence.amountMode"] ?: "FIXED",
                reminderLeadDays = savedStateHandle["movement.recurrence.lead"] ?: 2,
            ),
            creditPurchaseDraft = draft,
            creditPurchaseValidation = validateCreditPurchaseDraft(draft),
        )
    }

    private fun persistForm(state: QuickMovementUiState) {
        savedStateHandle["movement.application"] = state.selectedApplicationId
        savedStateHandle["movement.type"] = state.type.name
        savedStateHandle["movement.amount"] = state.amountText
        savedStateHandle["movement.currency"] = state.currency
        savedStateHandle["movement.sourceAccount"] = state.selectedSourceAccountId
        savedStateHandle["movement.sourceCard"] = state.selectedSourceCardId
        savedStateHandle["movement.destinationAccount"] = state.selectedDestinationAccountId
        savedStateHandle["movement.destinationCard"] = state.selectedDestinationCardId
        savedStateHandle["movement.category"] = state.selectedCategoryId
        savedStateHandle["movement.merchant"] = state.merchantName
        savedStateHandle["movement.merchantId"] = state.selectedMerchantId
        savedStateHandle["movement.merchantProvisional"] = state.merchantProvisionalText
        savedStateHandle["movement.occurredAt"] = state.occurredAt
        savedStateHandle["movement.manualDate"] = state.isDateManuallySelected
        savedStateHandle["movement.note"] = state.note
        savedStateHandle["movement.hasAssistantReceipt"] = state.hasAssistantReceipt
        savedStateHandle["movement.duplicateAssistantReceipt"] = state.duplicateAssistantReceipt
        savedStateHandle["movement.assistantProposalId"] = state.assistantProposalId
        savedStateHandle["movement.assistantReceiptKey"] = state.assistantReceiptKey
        savedStateHandle["movement.lineItems"] = state.lineItems.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
        savedStateHandle["movement.moreDetails"] = state.isMoreDetailsExpanded
        savedStateHandle["movement.requiresCreditCard"] = state.requiresCreditCard
        savedStateHandle["movement.isRecurringExpenseDraft"] = state.isRecurringExpenseDraft
        savedStateHandle["movement.recurrence"] = state.registerRecurrenceAfterSave
        state.recurrenceConfig.let {
            savedStateHandle["movement.recurrence.frequency"] = it.frequency
            savedStateHandle["movement.recurrence.weekday"] = it.weekday
            savedStateHandle["movement.recurrence.dayOfMonth"] = it.dayOfMonth
            savedStateHandle["movement.recurrence.interval"] = it.customInterval
            savedStateHandle["movement.recurrence.unit"] = it.customUnit
            savedStateHandle["movement.recurrence.amountMode"] = it.amountMode
            savedStateHandle["movement.recurrence.lead"] = it.reminderLeadDays
        }
    }

    private fun restoreCreditPurchaseDraft() = CreditPurchaseDraft(
        purchaseType = PurchaseType.entries.firstOrNull { it.name == savedStateHandle.get<String>("credit.purchaseType") } ?: PurchaseType.DIRECT,
        financing = Financing.entries.firstOrNull { it.name == savedStateHandle.get<String>("credit.financing") } ?: Financing.INTEREST_FREE,
        installmentsText = savedStateHandle["credit.installments"] ?: "3",
        teaPercentText = savedStateHandle["credit.tea"] ?: "",
        rateSource = PurchaseRateSource.entries.firstOrNull { it.name == savedStateHandle.get<String>("credit.rateSource") },
        initializedCardId = savedStateHandle["credit.cardId"],
    )

    private fun persistCreditPurchaseDraft(draft: CreditPurchaseDraft) {
        savedStateHandle["credit.purchaseType"] = draft.purchaseType.name
        savedStateHandle["credit.financing"] = draft.financing.name
        savedStateHandle["credit.installments"] = draft.installmentsText
        savedStateHandle["credit.tea"] = draft.teaPercentText
        savedStateHandle["credit.rateSource"] = draft.rateSource?.name
        savedStateHandle["credit.cardId"] = draft.initializedCardId
    }

    fun onDestinationAccountSelected(accountId: String) {
        _uiState.update { it.copy(selectedDestinationAccountId = accountId, selectedDestinationCardId = null, destinationAccountError = null) }
    }

    fun onRememberCategoryChanged(checked: Boolean) {
        _uiState.update { state -> state.copy(rememberCategory = state.rememberCategory?.copy(checked = checked)) }
    }

    fun onCategorySelected(category: CategoryOption) {
        if (category !in _uiState.value.availableCategories || _uiState.value.type == MovementType.TRANSFER) return
        categorySelectionRevision++
        categoryWasExplicitlySelected = true
        merchantPreferenceJob?.cancel()
        merchantPreferenceJob = null
        _uiState.update {
            it.copy(
                selectedCategoryId = category.id,
                selectedCategoryName = category.name,
                selectedCategoryIcon = category.icon,
                categoryError = null,
            )
        }
    }

    suspend fun createCategoryOrSubcategory(
        parentCategoryId: String?,
        name: String,
        icon: String,
        color: String,
        rememberFrequentMerchant: Boolean,
    ): Result<CategoryOption> {
        val current = _uiState.value
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            return Result.failure(IllegalArgumentException("Escribe un nombre para la categoría."))
        }
        val ownerId = getUserId()?.let { UserId(it) }
            ?: return Result.failure(IllegalStateException("No se pudo identificar el perfil local."))

        val parent = if (!parentCategoryId.isNullOrBlank()) {
            current.availableCategories.firstOrNull {
                it.id == parentCategoryId && it.parentCategoryId == null
            } ?: return Result.failure(IllegalArgumentException("Selecciona una categoría principal válida."))
        } else null

        val categoryType = parent?.categoryType ?: when (current.type) {
            MovementType.INCOME -> CategoryType.INCOME
            else -> CategoryType.EXPENSE
        }

        _uiState.update { it.copy(isCreatingSubcategory = true, categoryCreationError = null) }
        val result = createCategoryUseCase(
            ownerId = ownerId,
            name = trimmedName,
            icon = icon,
            color = color,
            parentId = parent?.let { CategoryId(it.id) },
            categoryType = categoryType,
        )
        return result.fold(
            onSuccess = { created ->
                val option = CategoryOption(
                    id = created.id.value,
                    name = trimmedName,
                    icon = icon,
                    categoryType = created.categoryType,
                    parentCategoryId = parent?.id,
                    parentName = parent?.name,
                    color = color,
                )
                allCategoryOptions = (allCategoryOptions + option).distinctBy { it.id }
                categorySelectionRevision++
                categoryWasExplicitlySelected = true
                merchantPreferenceJob?.cancel()
                merchantPreferenceJob = null
                categorySyncScheduler.scheduleSync(ownerId.value)
                _uiState.update { state ->
                    val options = categoriesFor(state.type)
                    state.copy(
                        availableCategories = options,
                        selectedCategoryId = option.id,
                        selectedCategoryName = option.name,
                        selectedCategoryIcon = option.icon,
                        isCreatingSubcategory = false,
                        categoryCreationError = null,
                    )
                }
                Result.success(option)
            },
            onFailure = { failure ->
                _uiState.update {
                    it.copy(
                        isCreatingSubcategory = false,
                        categoryCreationError = failure.message ?: "No se pudo crear la categoría.",
                    )
                }
                Result.failure(failure)
            },
        )
    }

    fun onMerchantSelected(merchant: MerchantCatalogEntry) {
        merchantPreferenceJob?.cancel()
        merchantPreferenceJob = null
        val before = _uiState.value
        val shouldResolveSuggestion = !categoryWasExplicitlySelected && before.type != MovementType.TRANSFER
        val generalSuggestion = if (shouldResolveSuggestion) {
            merchant.defaultCategoryId?.value?.let { id -> before.availableCategories.firstOrNull { it.id == id } }

        } else null
        val requestRevision = categorySelectionRevision
        _uiState.update { current ->
            val selected = if (categoryWasExplicitlySelected) {
                current.availableCategories.find { it.id == current.selectedCategoryId }
            } else generalSuggestion
            current.copy(
                merchantName = merchant.name,
                selectedMerchantId = merchant.id.value,
                merchantProvisionalText = null,
                selectedCategoryId = selected?.id,
                selectedCategoryName = selected?.name,
                selectedCategoryIcon = selected?.icon,
                categoryError = null,
            )
        }
        val ownerId = getUserId()?.let(::UserId) ?: return
        if (!shouldResolveSuggestion) return

        merchantPreferenceJob = viewModelScope.launch {
            val resolution = try {
                resolvePreferredCategory(
                    ownerId = ownerId,
                    merchantId = merchant.id,
                    movementType = before.type,
                    generalSuggestion = generalSuggestion?.let { CategoryId(it.id) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (!categoryWasExplicitlySelected && categorySelectionRevision == requestRevision) {
                    _uiState.update { current ->
                        if (current.selectedMerchantId == merchant.id.value) {
                            current.copy(
                                selectedCategoryId = null,
                                selectedCategoryName = null,
                                selectedCategoryIcon = null,
                                categoryError = "No se pudo validar la preferencia del comercio.",
                            )
                        } else current
                    }
                }
                return@launch
            }
            val resolvedCategoryId = when (resolution) {
                is MerchantPreferenceResolution.Preferred -> resolution.categoryId.value
                is MerchantPreferenceResolution.Suggested -> resolution.categoryId.value
                MerchantPreferenceResolution.NeedsNewChoice,
                MerchantPreferenceResolution.Unclassified -> null
            }
            val latest = _uiState.value
            if (categoryWasExplicitlySelected || categorySelectionRevision != requestRevision ||
                latest.selectedMerchantId != merchant.id.value
            ) return@launch

            val resolved = resolvedCategoryId?.let { id -> latest.availableCategories.firstOrNull { it.id == id } }
            _uiState.update { current ->
                if (current.selectedMerchantId != merchant.id.value || categorySelectionRevision != requestRevision) {
                    current
                } else {
                    current.copy(
                        selectedCategoryId = resolved?.id,
                        selectedCategoryName = resolved?.name,
                        selectedCategoryIcon = resolved?.icon,
                    )
                }
            }
        }
    }

    fun onMerchantProvisionalText(text: String) {
        val name = text.trim()
        merchantPreferenceJob?.cancel()
        merchantPreferenceJob = null
        _uiState.update {
            val selected = if (categoryWasExplicitlySelected) {
                it.availableCategories.find { option -> option.id == it.selectedCategoryId }
            } else null
            it.copy(
                merchantName = name,
                selectedMerchantId = null,
                merchantProvisionalText = name.takeIf(String::isNotBlank),
                selectedCategoryId = selected?.id,
                selectedCategoryName = selected?.name,
                selectedCategoryIcon = selected?.icon,
                categoryError = null,
            )
        }
    }

    fun onMerchantCleared() {
        _uiState.update { it.copy(merchantName = "", selectedMerchantId = null, merchantProvisionalText = null) }
    }

    fun refreshAutomaticTime(now: Long = System.currentTimeMillis()) {
        _uiState.update { current ->
            if (current.isDateManuallySelected || current.isSaving) current
            else current.copy(occurredAt = now)
        }
    }

    fun onOccurredAtChanged(occurredAt: Long) {
        _uiState.update { it.copy(occurredAt = occurredAt, isDateManuallySelected = true) }
    }

    fun onNoteChanged(note: String) {
        _uiState.update { it.copy(note = note) }
    }

    fun onAddLineItem() = _uiState.update { state ->
        if (state.lineItems.size >= MovementLineItem.MAX_ITEMS || state.isSaving) state
        else state.copy(lineItems = state.lineItems + MovementLineItemInput(), lineItemsError = false)
    }

    fun onChangeLineItem(index: Int, item: MovementLineItemInput) = _uiState.update { state ->
        if (state.isSaving) state
        else state.copy(lineItems = state.lineItems.mapIndexed { position, current -> if (position == index) item else current },
            lineItemsError = false)
    }

    fun onRemoveLineItem(index: Int) = _uiState.update { state ->
        if (state.isSaving) state
        else state.copy(lineItems = state.lineItems.filterIndexed { position, _ -> position != index }, lineItemsError = false)
    }

    fun onToggleMoreDetails() {
        _uiState.update { it.copy(isMoreDetailsExpanded = !it.isMoreDetailsExpanded) }
    }

    fun onDestinationCardSelected(cardId: String) {
        _uiState.update { current ->
            val card = current.availableCreditCards.find { it.id.value == cardId && it.currency.name == current.currency }
                ?: return@update current
            current.copy(selectedDestinationCardId = card.id.value, selectedDestinationAccountId = null,
                destinationAccountError = null, generalError = null)
        }
    }

    fun onRegisterRecurrenceChanged(enabled: Boolean) {
        _uiState.update {
            // Only an expense with no link and paid from an account can repeat (card purchases cannot).
            val allowed = it.type == MovementType.EXPENSE && it.selectedApplicationId == null && it.selectedSourceCardId == null
            it.copy(registerRecurrenceAfterSave = enabled && allowed)
        }
    }

    fun onRecurrenceConfigChanged(config: QuickRecurrenceConfig) {
        _uiState.update { it.copy(recurrenceConfig = config, generalError = null) }
    }

    private fun recurrenceSchedule(state: QuickMovementUiState) = quickRecurrenceSchedule(
        state.recurrenceConfig, java.time.Instant.ofEpochMilli(state.occurredAt).atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate())

    private fun recurrenceDraft(state: QuickMovementUiState, transaction: com.kipu.app.feature.movements.domain.model.Transaction) =
        recurrenceSchedule(state)?.takeIf { state.registerRecurrenceAfterSave && transaction.type == MovementType.EXPENSE && transaction.userId == getUserId() }?.let { schedule ->
            buildQuickRecurrenceDraft(
                state.recurrenceConfig, schedule,
                concept = state.merchantName.takeIf(String::isNotBlank) ?: state.selectedCategoryName?.takeIf(String::isNotBlank) ?: "Obligación",
                type = transaction.type.name, amountMinor = transaction.amountMinor, currency = transaction.currency,
                sourceAccountId = transaction.sourceAccountId, destinationAccountId = transaction.destinationAccountId,
                categoryId = transaction.categoryId, merchantId = transaction.merchantId,
                merchantProvisionalText = transaction.merchantProvisionalText,
                recurrenceId = UUID.randomUUID().toString(),
            )
        }

    /** The screen finished (or handed off) the rule creation: unlock and clear the form. */
    fun onRecurrenceFinished() = resetForm()

    private fun recurrenceSource(state: QuickMovementUiState, transaction: com.kipu.app.feature.movements.domain.model.Transaction): com.kipu.app.feature.movements.domain.model.TransactionItem? =
        if (state.registerRecurrenceAfterSave && transaction.type == MovementType.EXPENSE && transaction.userId == getUserId()) {
            com.kipu.app.feature.movements.domain.model.TransactionItem(
                transaction = transaction,
                merchantName = state.merchantName.takeIf(String::isNotBlank),
                categoryName = state.selectedCategoryName,
                categoryIcon = state.selectedCategoryIcon,
            )
        } else null

    fun onSave() {
        if (_uiState.value.isSaving) return
        if (merchantPreferenceJob?.isActive == true) {
            _uiState.update { it.copy(isSaving = true, generalError = null) }
            viewModelScope.launch {
                awaitMerchantPreferenceResolution()
                _uiState.update { it.copy(isSaving = false) }
                saveCurrentMovement()
            }
            return
        }
        saveCurrentMovement()
    }

    private suspend fun awaitMerchantPreferenceResolution() {
        while (true) {
            val pending = merchantPreferenceJob ?: return
            pending.join()
            if (merchantPreferenceJob === pending) return
        }
    }

    private fun saveCurrentMovement() {
        val draftOwner = savedStateHandle.get<String>("movement.actionDraftOwner")
        if (draftOwner != null && (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId != draftOwner) return
        refreshAutomaticTime()
        val state = _uiState.value
        if (state.isSaving) return
        if (state.lineItems.any { it.toItem() == null }) {
            _uiState.update { it.copy(lineItemsError = true) }
            return
        }
        if (receiptDraftId != null && (state.selectedSourceCardId != null ||
                state.type == MovementType.TRANSFER || state.currency != "PEN")) {
            _uiState.update { it.copy(generalError = "El comprobante Yape registra un ingreso o gasto en soles en una cuenta, no una compra a crédito.") }
            return
        }
        val amountMinor = parseAmountMinor(state.amountText)
        if (amountMinor == null || amountMinor <= 0) {
            _uiState.update { it.copy(amountError = "Ingresa un monto válido mayor a 0") }
            return
        }

        if (state.requiresCreditCard && state.selectedSourceCardId == null) {
            _uiState.update { it.copy(accountError = "Selecciona una tarjeta de crédito") }
            return
        }
        if (state.selectedSourceAccountId == null && state.selectedSourceCardId == null) {
            _uiState.update { it.copy(accountError = "Selecciona una cuenta o tarjeta de crédito") }
            return
        }
        if (state.selectedSourceCardId != null && state.type != MovementType.EXPENSE) {
            _uiState.update { it.copy(accountError = "Las tarjetas de crédito solo pueden registrar gastos") }
            return
        }

        if (state.selectedApplicationId != null) {
            saveApplication(state, amountMinor)
            return
        }

        if (state.type == MovementType.EXPENSE && state.registerRecurrenceAfterSave && recurrenceSchedule(state) == null) {
            _uiState.update { it.copy(generalError = "Completa la frecuencia") }
            return
        }

        if (state.type == MovementType.EXPENSE && state.selectedCategoryId == null) {
            _uiState.update { it.copy(categoryError = "Selecciona una categoría") }
            return
        }

        if (state.type == MovementType.TRANSFER && state.selectedDestinationCardId == null) {
            if (state.selectedDestinationAccountId == null) {
                _uiState.update { it.copy(destinationAccountError = "Selecciona la cuenta de destino") }
                return
            }
            if (state.selectedSourceAccountId == state.selectedDestinationAccountId) {
                _uiState.update { it.copy(destinationAccountError = "La cuenta de origen y destino deben ser distintas") }
                return
            }
            if (state.availableAccounts.find { it.id.value == state.selectedDestinationAccountId }?.currency?.name != state.currency) {
                _uiState.update { it.copy(destinationAccountError = "Las cuentas deben usar la misma moneda") }
                return
            }
        }

        val userId = getUserId() ?: run {
            _uiState.update { it.copy(generalError = "Inicia sesión para registrar un movimiento") }
            return
        }
        _uiState.update { it.copy(isSaving = true, generalError = null) }
        if (state.selectedSourceCardId != null) {
            val validation = validateCreditPurchaseDraft(state.creditPurchaseDraft)
            val terms = validation.terms
            if (terms == null) {
                _uiState.update { it.copy(isSaving = false, creditPurchaseValidation = validation,
                    generalError = validation.installmentsError ?: validation.teaError) }
                return
            }
            executeCreditPurchase(state, amountMinor, terms)
            return
        }

        if (state.type == MovementType.TRANSFER && state.selectedDestinationCardId != null) {
            val source = state.availableAccounts.firstOrNull { it.id.value == state.selectedSourceAccountId }
            if (source == null || source.type !in setOf(
                    com.kipu.app.feature.accounts.domain.model.AccountType.BANK,
                    com.kipu.app.feature.accounts.domain.model.AccountType.SAVINGS)) {
                _uiState.update { it.copy(isSaving = false, accountError = "El pago de tarjeta requiere una cuenta bancaria o de ahorros") }
                return
            }
            viewModelScope.launch {
                val result = try {
                    val operation = com.kipu.app.core.finance.domain.model.OperationId.generate()
                    saveAssistantCredit(userId, state, operation.value) {
                        payCreditCard(CardId(state.selectedDestinationCardId), source.id,
                            Money(amountMinor, Currency.valueOf(state.currency)), Instant.ofEpochMilli(state.occurredAt), operation)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
                result.fold(onSuccess = {
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(QuickMovementUiEvent.TransactionSaved(
                        "Pago de tarjeta guardado · Pendiente de sincronización", MovementType.TRANSFER))
                    resetForm()
                }, onFailure = { error ->
                    _uiState.update {
                        if (error.message == "Insufficient funds in source account") {
                            it.copy(isSaving = false, accountError = INSUFFICIENT_SOURCE_FUNDS)
                        } else it.copy(isSaving = false, generalError = when (error.message) {
                            "Payment amount exceeds current card debt" -> "El pago supera la deuda actual de la tarjeta"
                            else -> "No se pudo guardar el pago de tarjeta. Revisa la cuenta y el monto e intenta de nuevo."
                        })
                    }
                })
            }
            return
        }

        val selectedWallet = state.availableAccounts.firstOrNull { it.id.value == state.selectedSourceAccountId }
            ?.takeIf { it.linkedAccountId != null }
        val movementSource = com.kipu.app.feature.accounts.domain.model.MovementAccountSource.of(
            state.selectedSourceAccountId.orEmpty(), selectedWallet?.linkedAccountId?.value, selectedWallet?.preset?.name,
        )
        val command = RegisterTransactionCommand(
            idempotencyKey = receiptDraftId?.let { "yape-candidate:$it" } ?: draftIdempotencyKey,
            userId = userId,
            type = state.type,
            amountMinor = amountMinor,
            currency = state.currency,
            sourceAccountId = movementSource.accountId,
            destinationAccountId = if (state.type == MovementType.TRANSFER) state.selectedDestinationAccountId else null,
            categoryId = state.selectedCategoryId.takeUnless { state.type == MovementType.TRANSFER },
            merchantId = state.selectedMerchantId,
            merchantProvisionalText = state.merchantProvisionalText,
            occurredAt = state.occurredAt,
            note = state.note.takeIf { it.isNotBlank() },
            ignoreSimilarityWarning = false,
            captureSource = if (state.hasAssistantReceipt) com.kipu.app.feature.movements.domain.model.MovementSource.OCR else com.kipu.app.feature.movements.domain.model.MovementSource.MANUAL,
            paymentChannel = if (receiptDraftId != null) "YAPE" else movementSource.paymentChannel,
        )

        executeRegister(command)
    }

    /** Only delegates financial effects to the same offline-first commands as object details. */
    private fun saveApplication(state: QuickMovementUiState, amountMinor: Long) {
        fun error(message: String) { _uiState.update { it.copy(isSaving = false, generalError = message) } }
        val userId = getUserId() ?: run {
            error("Inicia sesión para aplicar el movimiento.")
            return
        }
        if (receiptDraftId != null) {
            error("Confirma el comprobante como movimiento antes de aplicar un pago o aporte.")
            return
        }
        val source = state.availableAccounts.firstOrNull { it.id.value == state.selectedSourceAccountId }
        if (source == null || state.selectedSourceCardId != null) {
            error("Elige una cuenta activa para aplicar el movimiento.")
            return
        }
        val currency = source.currency
        val debt = state.availableDebts.firstOrNull { it.debtId == state.selectedApplicationId }
        val goal = state.availableGoals.firstOrNull { it.id == state.selectedApplicationId }
        val installment = state.debtInstallments[state.selectedApplicationId]
            ?.firstOrNull { it.installmentId == state.selectedDebtInstallmentId }
        var interestMinor = 0L
        var interestCategoryId: String? = null
        if (state.type == MovementType.TRANSFER) {
            if (goal?.status == GoalStatus.LOCKED_BY_PLAN) {
                error("Esta meta no tiene cupo activo en Free. En Metas, selecciona su cupo o sustituye una meta activa antes de aportar. No se guardó ningún movimiento.")
                return
            }
            if (goal == null || goal.status != GoalStatus.ACTIVE || goal.currency != currency) {
                error("Elige una meta activa de la misma moneda que la cuenta.")
                return
            }
            val destination = state.availableAccounts.firstOrNull { it.id.value == state.selectedDestinationAccountId }
            if (destination == null || destination.currency != currency || state.selectedDestinationCardId != null || destination.id == source.id) {
                error("Elige una cuenta destino distinta y de la misma moneda para el traslado y la reserva.")
                return
            }
        } else {
            val expectedType = if (state.type == MovementType.EXPENSE) DebtObligationType.PAYABLE else DebtObligationType.RECEIVABLE
            if (debt == null || debt.obligationType != expectedType || debt.currencyCode != currency.name) {
                error("Elige una obligación activa de la misma moneda que la cuenta.")
                return
            }
            if (state.selectedDebtInstallmentId != null && installment == null) {
                error("Elige una cuota pendiente.")
                return
            }
            if (amountMinor > (installment?.remainingMinor ?: debt.remainingPrincipalMinor)) {
                val message = if (installment != null) PRINCIPAL_EXCEEDS_INSTALLMENT else PRINCIPAL_EXCEEDS_REMAINING
                _uiState.update { it.copy(isSaving = false, amountError = message, generalError = null) }
                return
            }
            if (installment != null) {
                interestMinor = DebtAmountParser.toNonNegativeMinorUnits(state.debtInterestAmount) ?: run {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            debtInterestError = "Revisa el interés; usa hasta dos decimales y no un monto negativo.",
                            generalError = null,
                        )
                    }
                    return
                }
                if (interestMinor > 0L) {
                    interestCategoryId = state.debtInterestCategory?.id ?: run {
                        error(MISSING_DEBT_INTEREST_CATEGORY)
                        return
                    }
                }
            }
        }
        _uiState.update { it.copy(isSaving = true, generalError = null, accountError = null, amountError = null, debtInterestError = null) }
        viewModelScope.launch {
            try {
                val message = if (state.type == MovementType.TRANSFER) {
                    val repository = goalRepository ?: run { error("Metas no disponibles."); return@launch }
                    when (val result = repository.reserveGoalFunds(userId, requireNotNull(goal).id,
                        Money(amountMinor, currency), state.selectedDestinationAccountId,
                        GoalTransferIntent(source.id.value, requireNotNull(state.selectedDestinationAccountId), currency))) {
                        is GoalCommandResult.Applied, is GoalCommandResult.Duplicate -> null
                        is GoalCommandResult.Conflict -> "La meta cambió. Revisa sus datos antes de reintentar."
                        is GoalCommandResult.Retryable -> "La reserva está pendiente de sincronización. Revisa la meta antes de reintentar."
                        is GoalCommandResult.Rejected -> when (result.code) {
                            "GOAL_NOT_ACTIVE", "PLAN_QUOTA_EXCEEDED", "GOAL_PLAN_LOCKED" -> "Selecciona un cupo activo para esta meta en Metas o sustituye otra meta antes de aportar."
                            "INSUFFICIENT_BACKING", "INSUFFICIENT_TRANSFER_SOURCE" -> "Saldo libre insuficiente para el traslado y la reserva."
                            else -> "No se pudo aplicar el aporte (${result.code})."
                        }
                    }
                } else {
                    val repository = debtRepository ?: run { error("Deudas no disponibles."); return@launch }
                    val command = debtSettlementCommand(
                        UUID.randomUUID().toString(), userId, requireNotNull(debt),
                        (source.linkedAccountId ?: source.id).value, amountMinor, interestMinor,
                        interestCategoryId, installment?.installmentId, state.occurredAt,
                    )
                    when (val result = repository.settleDebt(userId, command)) {
                        is DebtCommandResult.Applied, is DebtCommandResult.Duplicate -> null
                        is DebtCommandResult.Conflict -> "La deuda cambió. Revisa el saldo pendiente antes de reintentar."
                        is DebtCommandResult.Retryable -> "El pago o cobro está pendiente de sincronización. Revisa la deuda antes de reintentar."
                        is DebtCommandResult.Rejected -> when (result.code) {
                            "PRINCIPAL_EXCEEDS_REMAINING" -> {
                                _uiState.update { it.copy(isSaving = false, amountError = PRINCIPAL_EXCEEDS_REMAINING, generalError = null) }
                                return@launch
                            }
                            "INSTALLMENT_PRINCIPAL_EXCEEDED" -> {
                                _uiState.update { it.copy(isSaving = false, amountError = PRINCIPAL_EXCEEDS_INSTALLMENT, generalError = null) }
                                return@launch
                            }
                            "INSTALLMENT_NOT_FOUND" -> "La cuota seleccionada ya no está disponible."
                            "INSUFFICIENT_FUNDS" -> {
                                _uiState.update { it.copy(isSaving = false, accountError = INSUFFICIENT_SOURCE_FUNDS) }
                                return@launch
                            }
                            else -> "No se pudo aplicar el principal (${result.code})."
                        }
                    }
                }
                if (message != null) error(message) else {
                    _events.send(QuickMovementUiEvent.TransactionSaved("Movimiento aplicado · Pendiente de sincronización", state.type))
                    resetForm()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error("No se pudo aplicar el movimiento. Revisa los datos e inténtalo de nuevo.") }
        }
    }

    private fun executeCreditPurchase(state: QuickMovementUiState, amountMinor: Long, terms: PurchaseTerms) {
        val purchaseOwner = getUserId()
        val card = state.availableCreditCards.firstOrNull { it.id.value == state.selectedSourceCardId }
        if (card == null) {
            _uiState.update { it.copy(isSaving = false, accountError = "Selecciona una tarjeta de crédito válida") }
            return
        }
        if (state.currency != card.currency.name) {
            _uiState.update { it.copy(isSaving = false, generalError = "La moneda de la compra debe coincidir con la moneda de la tarjeta (${card.currency.name}).") }
            return
        }
        val confirmedOperationId = com.kipu.app.core.finance.domain.model.OperationId.generate()
        val merchant = state.merchantProvisionalText
            ?: state.merchantName.takeIf(String::isNotBlank)
            ?: "Compra con tarjeta"
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, generalError = null) }
            val result = try {
                saveAssistantCredit(requireNotNull(purchaseOwner), state, confirmedOperationId.value) {
                    confirmCreditPurchaseUseCase(
                        cardId = card.id,
                        operationId = confirmedOperationId,
                        amount = Money(amountMinor, card.currency),
                        merchant = merchant,
                        effectiveAt = Instant.ofEpochMilli(state.occurredAt),
                        installments = terms.installmentsCount,
                        terms = terms,
                        categoryId = requireNotNull(state.selectedCategoryId),
                        merchantId = state.selectedMerchantId,
                        note = state.note.takeIf(String::isNotBlank),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            result.fold(
                onSuccess = {
                    purchaseOwner?.takeIf { it == getUserId() }?.let { owner ->
                        val option = resolveRememberCategory(UserId(owner), categoriesRepository,
                            RememberCategoryInput(state.selectedMerchantId, state.merchantName, state.selectedCategoryId, state.selectedCategoryName, state.type), state.rememberCategory)
                        learnRememberedCategory(UserId(owner), option, categoriesRepository, setMerchantCategoryPreference)
                    }
                    _uiState.update { it.copy(isSaving = false) }
                    _events.send(QuickMovementUiEvent.TransactionSaved("Compra con tarjeta registrada y pendiente de sincronización"))
                    resetForm()
                },
                onFailure = {
                    _uiState.update { it.copy(isSaving = false, generalError = "No se pudo registrar la compra. Revisa la tarjeta, el monto y las condiciones e intenta de nuevo.") }
                },
            )
        }
    }

    private suspend fun saveAssistantCredit(
        owner: String, state: QuickMovementUiState, operationId: String, save: suspend () -> Result<Unit>,
    ): Result<Unit> {
        if (state.assistantProposalId == null && state.lineItems.isEmpty()) return save()
        return checkNotNull(movementLineItems).registerCredit(
            owner, state.assistantProposalId, operationId, state.lineItems.map { requireNotNull(it.toItem()) },
            state.assistantReceiptKey, state.hasAssistantReceipt, save,
        )
    }

    fun onConfirmDuplicate() {
        val pending = _uiState.value.pendingCommandForDuplicate ?: return
        if (_uiState.value.isSaving) return
        // Confirming similarity keeps the identity of this draft.
        val newCommand = pending.copy(
            ignoreSimilarityWarning = true,
        )
        _uiState.update { it.copy(showDuplicateWarning = false, pendingCommandForDuplicate = null, duplicateExistingTransaction = null, isSaving = true) }
        executeRegister(newCommand)
    }

    fun onDismissDuplicate() {
        _uiState.update { it.copy(showDuplicateWarning = false, pendingCommandForDuplicate = null, duplicateExistingTransaction = null) }
    }

    private fun executeRegister(command: RegisterTransactionCommand) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, generalError = null) }
            val result = try {
                val state = _uiState.value
                if (state.assistantProposalId == null && state.lineItems.isEmpty()) {
                    receiptConfirmation?.invoke(command) ?: registerTransactionUseCase(command)
                } else {
                    checkNotNull(movementLineItems).register(
                        owner = command.userId,
                        proposalId = state.assistantProposalId,
                        unavailable = RegisterTransactionResult.Conflict("Esta propuesta ya no está disponible."),
                        save = { registerTransactionUseCase(command) },
                        receiptKeys = listOf(state.assistantReceiptKey),
                    ) { registration ->
                        if (registration is RegisterTransactionResult.Success) {
                            listOf(registration.transaction.id to state.lineItems.map { requireNotNull(it.toItem()) })
                        } else emptyList()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RegisterTransactionResult.Failure("No se pudo guardar. Puedes reintentar sin duplicar la operación.")
            }
            when (result) {
                is RegisterTransactionResult.Success -> {
                    val state = _uiState.value
                    if (getUserId() == command.userId) {
                        val input = RememberCategoryInput(command.merchantId, state.merchantName, command.categoryId, state.selectedCategoryName, command.type)
                        val option = resolveRememberCategory(UserId(command.userId), categoriesRepository, input, state.rememberCategory)
                        learnRememberedCategory(UserId(command.userId), option, categoriesRepository, setMerchantCategoryPreference)
                    }
                    val draft = recurrenceDraft(state, result.transaction)
                    // The form stays locked while the screen creates the rule; it calls onRecurrenceFinished().
                    if (draft == null) _uiState.update { it.copy(isSaving = false) }
                    val message = when (result.transaction.syncStatus) {
                        MovementSyncStatus.SYNCED, MovementSyncStatus.MIGRATED_LOCAL ->
                            "Movimiento guardado y sincronizado"
                        MovementSyncStatus.CONFLICT, MovementSyncStatus.FAILED_PERMANENT ->
                            "Guardado en este dispositivo · Revisión de sincronización pendiente"
                        MovementSyncStatus.PENDING, MovementSyncStatus.IN_FLIGHT ->
                            "Guardado en este dispositivo · Pendiente de sincronización"
                    }
                    _events.send(QuickMovementUiEvent.TransactionSaved(message, command.type, recurrenceSource(state, result.transaction), draft))
                    // shortcut: process death between this save and the rule creation loses the rule (same as the old follow-up screen); upgrade with a persisted pending-rule record.
                    if (draft == null) resetForm()
                }
                is RegisterTransactionResult.SimilarTransactionWarning -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            showDuplicateWarning = true,
                            pendingCommandForDuplicate = command,
                            duplicateExistingTransaction = result.existingTransaction,
                        )
                    }
                }
                is RegisterTransactionResult.Conflict -> {
                    _uiState.update { it.copy(isSaving = false, generalError = result.message) }
                }
                is RegisterTransactionResult.ValidationError -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            generalError = result.message,
                            amountError = if (result.field == "amount") result.message else it.amountError,
                            categoryError = if (result.field == "category") result.message else it.categoryError,
                        )
                    }
                }
                is RegisterTransactionResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false, generalError = result.message) }
                }
            }
        }
    }

    private var draftIdempotencyKey = UUID.randomUUID().toString()

    internal suspend fun prepareTransportMovement(accountId: String, recharge: Boolean) {
        val loaded = uiState.first { state ->
            state.availableAccounts.any { it.id.value == accountId } &&
                (recharge || !state.isLoadingCategories)
        }
        resetForm()
        if (recharge) {
            onTypeSelected(MovementType.TRANSFER)
            val source = loaded.availableAccounts.firstOrNull {
                it.type != AccountType.TRANSPORT_CARD && it.type != AccountType.CREDIT_LIABILITY &&
                    !it.isPlanLocked && it.currency == Currency.PEN
            }
            if (source != null) {
                onSourceAccountSelected(source.id.value)
            } else {
                _uiState.update { it.copy(selectedSourceAccountId = null, currency = Currency.PEN.name) }
            }
            onDestinationAccountSelected(accountId)
        } else {
            onSourceAccountSelected(accountId)
            val categories = uiState.value.availableCategories
            val transportCategory = categories.firstOrNull { it.name.equals("Transporte público urbano", ignoreCase = true) }
                ?: categories.firstOrNull { it.name.equals("Transporte", ignoreCase = true) }
            transportCategory?.let(::onCategorySelected)
        }
    }

    fun resetForm() {
        draftIdempotencyKey = UUID.randomUUID().toString()
        receiptDraftId = null
        receiptConfirmation = null
        categorySelectionRevision++
        categoryWasExplicitlySelected = false
        merchantPreferenceJob?.cancel()
        merchantPreferenceJob = null
        _uiState.update { current ->
            QuickMovementUiState(
                type = MovementType.EXPENSE,
                availableDebts = current.availableDebts,
                debtInstallments = current.debtInstallments,
                availableGoals = current.availableGoals,
                availableAccounts = current.availableAccounts,
                availableCreditCards = current.availableCreditCards,
                balancesLoaded = current.balancesLoaded,
                accountBalances = current.accountBalances,
                creditCardDebts = current.creditCardDebts,
                creditCardAvailableCredits = current.creditCardAvailableCredits,
                selectedSourceAccountId = current.availableAccounts.firstOrNull()?.id?.value,
                currency = current.availableAccounts.firstOrNull()?.currency?.name ?: current.currency,
                availableCategories = categoriesFor(MovementType.EXPENSE),
                isLoadingCategories = current.isLoadingCategories,
            )
        }
    }

    private fun parseAmountMinor(amountText: String): Long? {
        return MoneyInputParser.parseMinorUnits(amountText)
    }

    private fun categoriesFor(type: MovementType): List<CategoryOption> = allCategoryOptions.forMovementType(type)

    private fun getUserId(): String? {
        return sessionCoordinator.currentOwner?.verifiedUserId
            ?: (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
    }
}

/** "Yape a Ana" for a payment, "Yape de Ana" for money received; null when the receipt has no counterpart. */
internal fun receiptCounterpartNote(recipient: String?, type: MovementType): String? =
    recipient?.trim()?.takeIf(String::isNotBlank)?.let { if (type == MovementType.INCOME) "Yape de $it" else "Yape a $it" }
