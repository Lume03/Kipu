package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.data.MovementLineItemStore
import com.kipu.app.feature.movements.domain.model.MovementLineItem

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.plans.data.entitlement.offlineEntitlementRefreshTicker
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.QueryMovementHistory
import com.kipu.app.feature.movements.domain.RegisterRefundTransaction
import com.kipu.app.feature.movements.domain.VoidTransaction
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementHistoryAccessDecision
import com.kipu.app.feature.movements.domain.model.MovementHistoryCursor
import com.kipu.app.feature.movements.domain.model.MovementHistoryQuery
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.RefundTransactionCommand
import com.kipu.app.feature.movements.domain.model.RefundTransactionError
import com.kipu.app.feature.movements.domain.model.RefundTransactionResult
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.domain.model.WalletPaymentChannel
import com.kipu.app.feature.movements.domain.isRefundEligible
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.math.BigInteger
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class MovementHistoryUiState(
    val selectedTransactionForDelete: TransactionItem? = null,
    val debtVoidTotalMinor: Long? = null,
    val isDeleting: Boolean = false,
    val deleteError: String? = null,
    val ownerId: String? = null,
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val selectedFilterType: MovementType? = null, // null means "Todos"
    val allTransactions: List<TransactionItem> = emptyList(),
    val filteredTransactions: Map<String, List<TransactionItem>> = emptyMap(),
    val showRegisterSheet: Boolean = false,
    val selectedTransactionForVoid: TransactionItem? = null,
    val isVoiding: Boolean = false,
    val voidErrorMessage: String? = null,

    // Advanced Filters (HU-22 / US6)
    val showAdvancedFilterPanel: Boolean = false,
    val selectedAccountIds: Set<String> = emptySet(),
    val selectedCategoryIds: Set<String> = emptySet(),
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null,
    val fromDate: Long? = null,
    val toDate: Long? = null,
    val selectedFinancialStates: Set<MovementFinancialState> = emptySet(),

    // Keyset pagination & access
    val hasMorePages: Boolean = false,
    val isLoadingNextPage: Boolean = false,
    val currentCursor: MovementHistoryCursor? = null,
    val accessStatus: MovementHistoryAccessDecision = MovementHistoryAccessDecision.Allowed,
    val fallbackUsed: Boolean = false,
    val accessMessage: String? = null,
    val appliedFilters: AdvancedFiltersState = AdvancedFiltersState(),
    val queryError: Boolean = false,
    val loadMoreError: String? = null,
    val recovery: HistoryAccessRecovery = HistoryAccessRecovery.IDLE,
    val selectedDetail: TransactionItem? = null,
    val detailRevisions: List<com.kipu.app.feature.movements.domain.model.MovementRevisionAudit> = emptyList(),
    val detailLoading: Boolean = false,
    val detailError: Boolean = false,
    val detailRefundRejection: String? = null,
    val detailRefundRemainingMinor: Long? = null,
    val refundFlow: MovementRefundFlowState = MovementRefundFlowState(),
    val totalFilteredCount: Long = 0,
    val netByCurrency: Map<String, BigInteger> = emptyMap(),
    val mostUsedAccountId: String? = null,
) {
    val hasActiveAdvancedFilters: Boolean
        get() = selectedAccountIds.isNotEmpty() ||
            selectedCategoryIds.isNotEmpty() ||
            minAmountMinor != null ||
            maxAmountMinor != null ||
            fromDate != null ||
            toDate != null ||
            selectedFinancialStates.isNotEmpty() || appliedFilters.cardIds.isNotEmpty() ||
            appliedFilters.merchantIds.isNotEmpty() || appliedFilters.syncStatuses.isNotEmpty() ||
            appliedFilters.paymentChannels.isNotEmpty() || appliedFilters.sources.isNotEmpty()
}

private data class VoidDialogState(
    val selectedItem: TransactionItem? = null,
    val debtTotalMinor: Long? = null,
    val isVoiding: Boolean = false,
    val errorMessage: String? = null,
)

data class MovementVoidBalanceState(
    val sourceMinorUnits: Long? = null,
    val destinationMinorUnits: Long? = null,
)

data class MovementRefundFlowState(
    val purchaseItem: TransactionItem? = null,
    val remainingMinor: Long = 0L,
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

data class AdvancedFiltersState(
    val showPanel: Boolean = false,
    val accountIds: Set<String> = emptySet(),
    val categoryIds: Set<String> = emptySet(),
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null,
    val fromDate: Long? = null,
    val toDate: Long? = null,
    val financialStates: Set<MovementFinancialState> = emptySet(),
    val cardIds: Set<String> = emptySet(),
    val merchantIds: Set<String> = emptySet(),
    val paymentChannels: Set<WalletPaymentChannel> = emptySet(),
    val syncStatuses: Set<com.kipu.app.feature.movements.domain.model.MovementSyncStatus> = emptySet(),
    val currency: String? = null,
    val sources: Set<com.kipu.app.feature.movements.domain.model.MovementSource> = emptySet(),
) {
    fun hasCriteria(): Boolean =
        accountIds.isNotEmpty() || categoryIds.isNotEmpty() || minAmountMinor != null ||
            maxAmountMinor != null || fromDate != null || toDate != null || financialStates.isNotEmpty() ||
            cardIds.isNotEmpty() || merchantIds.isNotEmpty() || syncStatuses.isNotEmpty() ||
            paymentChannels.isNotEmpty() || sources.isNotEmpty() || currency != null
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MovementHistoryViewModel @Inject constructor(
    private val movementRepository: MovementRepository,
    private val sessionCoordinator: SessionCoordinator,
    private val voidTransactionUseCase: VoidTransaction? = null,
    private val maintenanceRepository: MovementMaintenanceRepository? = null,
    private val queryMovementHistoryUseCase: QueryMovementHistory? = null,
    savedStateHandle: SavedStateHandle? = null,
    private val billingRepository: com.kipu.app.feature.plans.purchase.BillingPurchaseRepository? = null,
    private val refundTransactionUseCase: RegisterRefundTransaction? = null,
    private val refundRepository: MovementRefundRepository? = null,
    private val syncScheduler: com.kipu.app.feature.movements.data.sync.MovementSyncScheduler? = null,
    private val displayPreferences: com.kipu.app.feature.movements.data.MovementDisplayPreferences? = null,
    private val movementLineItems: MovementLineItemStore? = null,
    private val debtRepository: com.kipu.app.feature.debts.domain.DebtRepository? = null,
    private val debtDao: DebtDao? = null,
) : ViewModel() {

    private val deleteState = MutableStateFlow(MovementDeleteState())
    private data class MovementDeleteState(
        val item: TransactionItem? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val command: MovementRevisionCommand.Void? = null,
    )

    val remoteSession = sessionCoordinator.remoteSession

    private val _searchQuery = MutableStateFlow("")
    private val _selectedFilterType = MutableStateFlow<MovementType?>(null)
    private val _showRegisterSheet = MutableStateFlow(false)
    private val _voidState = MutableStateFlow(VoidDialogState())
    val voidBalanceState: StateFlow<MovementVoidBalanceState> = _voidState
        .flatMapLatest { dialog ->
            val tx = dialog.selectedItem?.transaction
            if (tx == null) {
                flowOf(MovementVoidBalanceState())
            } else {
                val sourceBalance = tx.sourceAccountId?.let { accountId ->
                    movementRepository.observeBalance(tx.userId, accountId)
                } ?: flowOf(null)
                val destinationBalance = tx.destinationAccountId?.let { accountId ->
                    movementRepository.observeBalance(tx.userId, accountId)
                } ?: flowOf(null)
                combine(sourceBalance, destinationBalance) { source, destination ->
                    MovementVoidBalanceState(source, destination)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MovementVoidBalanceState())
    private val _advancedFilters = MutableStateFlow(AdvancedFiltersState())
    private val navigationAccountId = savedStateHandle?.get<String>("accountId")
    private val navigationChannel = savedStateHandle?.get<String>("paymentChannel")
        ?.uppercase(Locale.ROOT)?.let { value -> WalletPaymentChannel.entries.firstOrNull { it.name == value } }
    private val _detail = MutableStateFlow(HistoryDetailState())
    private val _refundFlow = MutableStateFlow(MovementRefundFlowState())
    private val _recovery = MutableStateFlow(HistoryAccessRecovery.IDLE)
    private val _readRetry = MutableStateFlow(0)
    private val _accessRefresh = MutableStateFlow(0)
    private val _datasetInvalidation = MutableStateFlow(0)
    private val _entitlementTick = MutableStateFlow(0)
    private val _history = MutableStateFlow(HistoryLoadState())
    private val _panelAccess = MutableStateFlow(PanelAccess())
    private var detailJob: kotlinx.coroutines.Job? = null
    private var recoveryJob: kotlinx.coroutines.Job? = null
    private var refundLookupJob: kotlinx.coroutines.Job? = null

    init {
        var previousOwner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
        viewModelScope.launch {
            sessionCoordinator.localAccess.collect { access ->
                val owner = (access as? LocalAccess.Available)?.userId
                if (owner != previousOwner) {
                    detailJob?.cancel(); recoveryJob?.cancel(); refundLookupJob?.cancel()
                    _detail.value = HistoryDetailState()
                    _refundFlow.value = MovementRefundFlowState()
                    _recovery.value = HistoryAccessRecovery.IDLE
                    _voidState.value = VoidDialogState()
                    deleteState.value = MovementDeleteState()
                    _advancedFilters.value = AdvancedFiltersState()
                    _searchQuery.value = ""
                    _selectedFilterType.value = null
                    _showRegisterSheet.value = false
                    previousOwner = owner
                }
            }
        }
    }

    init {
        // Deep link query parameters; owner is always derived from local session, never from deep link
        val initialQuery = savedStateHandle?.get<String>("query")
        val initialAccountId = savedStateHandle?.get<String>("accountId")
        val initialCategoryId = savedStateHandle?.get<String>("categoryId")
        val initialFromInclusive = savedStateHandle?.get<String>("fromInclusive")?.toLongOrNull()
        val initialToExclusive = savedStateHandle?.get<String>("toExclusive")?.toLongOrNull()
        val initialCurrency = savedStateHandle?.get<String>("currency")
        val initialPaymentChannel = savedStateHandle?.get<String>("paymentChannel")
            ?.uppercase(Locale.ROOT)
            ?.let { value -> WalletPaymentChannel.entries.firstOrNull { it.name == value } }

        if (!initialQuery.isNullOrBlank()) {
            _searchQuery.value = initialQuery
        }
        if (!initialAccountId.isNullOrBlank() || !initialCategoryId.isNullOrBlank() || initialPaymentChannel != null ||
            initialFromInclusive != null || initialToExclusive != null || !initialCurrency.isNullOrBlank()
        ) {
            _advancedFilters.update { current ->
                current.copy(
                    // A wallet deep link is channel-scoped. Never reinterpret its wallet ID as a ledger account filter.
                    accountIds = when {
                        initialPaymentChannel != null -> emptySet()
                        !initialAccountId.isNullOrBlank() -> setOf(initialAccountId)
                        else -> current.accountIds
                    },
                    categoryIds = if (!initialCategoryId.isNullOrBlank()) setOf(initialCategoryId) else current.categoryIds,
                    paymentChannels = initialPaymentChannel?.let(::setOf) ?: current.paymentChannels,
                    fromDate = initialFromInclusive ?: current.fromDate,
                    toDate = initialToExclusive ?: current.toDate,
                    currency = initialCurrency ?: current.currency,
                )
            }
        }
    }

    private val activeUserId = sessionCoordinator.localAccess
        .map { access -> (access as? LocalAccess.Available)?.userId }
        .distinctUntilChanged()

    private val basicFilterState = combine(
        _searchQuery,
        _selectedFilterType,
        _showRegisterSheet,
    ) { query, filterType, showSheet ->
        Triple(query, filterType, showSheet)
    }

    private val historyRequests = combine(
        activeUserId,
        basicFilterState,
        _advancedFilters,
        _accessRefresh,
        _readRetry,
    ) { userId, basic, advanced, accessRefresh, retry ->
        val (queryText, filterType, _) = basic
        HistoryRequest(
            ownerId = userId,
            query = historyQuery(queryText, filterType, advanced),
            accessRefresh = accessRefresh,
            retry = retry,
            invalidation = 0,
        )
    }.combine(_datasetInvalidation) { request, invalidation ->
        request.copy(invalidation = invalidation)
    }.distinctUntilChanged { previous, next -> previous.key == next.key }

    init {
        viewModelScope.launch {
            historyRequests.collect { request -> loadFirstPage(request) }
        }
        viewModelScope.launch {
            historyRequests.combine(_advancedFilters) { request, filters -> request to filters.showPanel }
                .combine(_entitlementTick) { (request, showPanel), _ -> request to showPanel }
                .collect { (request, showPanel) ->
                    val decision = try {
                        queryMovementHistoryUseCase?.evaluateAccess(
                            request.ownerId,
                            request.query,
                            request.query.requiresAdvancedAccess || showPanel,
                        ) ?: MovementHistoryAccessDecision.Allowed
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        MovementHistoryAccessDecision.RevalidationRequired(request.query.toBasicFallback())
                    }
                    if (isCurrent(request)) _panelAccess.value = PanelAccess(request.key, decision)
                }
        }
        queryMovementHistoryUseCase?.let { useCase ->
            viewModelScope.launch {
                useCase.observeHistoryInvalidations().collect {
                    _datasetInvalidation.update { it + 1 }
                    refreshSelectedDetail()
                }
            }
        }
        viewModelScope.launch {
            offlineEntitlementRefreshTicker().collect {
                _entitlementTick.update { it + 1 }
            }
        }
    }

    val uiState: StateFlow<MovementHistoryUiState> = combine(
        activeUserId,
        basicFilterState,
        _voidState,
        _advancedFilters,
        combine(_history, _panelAccess) { history, panel -> history to panel },
    ) { owner, (query, filterType, showSheet), voidState, adv, (history, panel) ->
        val matchesOwner = history.ownerId == owner
        val items = history.items.takeIf { matchesOwner }.orEmpty()
        val accessDecision = if (adv.showPanel && panel.key == history.key) {
            panel.decision
        } else history.accessDecision.takeIf { matchesOwner } ?: MovementHistoryAccessDecision.NotAuthorized

        MovementHistoryUiState(
            ownerId = owner,
            isLoading = owner != null && (!matchesOwner || history.loadingFirst),
            queryError = matchesOwner && history.firstPageError,
            loadMoreError = history.loadMoreError.takeIf { matchesOwner },
            appliedFilters = adv,
            searchQuery = query,
            selectedFilterType = filterType,
            allTransactions = items,
            filteredTransactions = groupTransactionsByDate(items),
            totalFilteredCount = history.summary.totalCount.takeIf { matchesOwner } ?: 0L,
            netByCurrency = history.summary.netByCurrency.takeIf { matchesOwner }.orEmpty(),
            mostUsedAccountId = history.summary.mostUsedAccountId.takeIf { matchesOwner },
            showRegisterSheet = showSheet && (sessionCoordinator.localAccess.value is LocalAccess.Available),
            selectedTransactionForVoid = voidState.selectedItem?.takeIf { it.transaction.userId == owner },
            debtVoidTotalMinor = voidState.debtTotalMinor.takeIf { voidState.selectedItem?.transaction?.userId == owner },
            isVoiding = voidState.isVoiding,
            voidErrorMessage = voidState.errorMessage,
            showAdvancedFilterPanel = adv.showPanel,
            selectedAccountIds = adv.accountIds,
            selectedCategoryIds = adv.categoryIds,
            minAmountMinor = adv.minAmountMinor,
            maxAmountMinor = adv.maxAmountMinor,
            fromDate = adv.fromDate,
            toDate = adv.toDate,
            selectedFinancialStates = adv.financialStates,
            hasMorePages = matchesOwner && history.hasMore,
            isLoadingNextPage = matchesOwner && history.loadingMore,
            currentCursor = history.cursor.takeIf { matchesOwner },
            accessStatus = accessDecision,
            fallbackUsed = matchesOwner && history.fallbackUsed,
            accessMessage = when (accessDecision) {
                is MovementHistoryAccessDecision.PremiumRequired -> "PREMIUM_REQUIRED"
                is MovementHistoryAccessDecision.RevalidationRequired -> "REVALIDATION_REQUIRED"
                else -> null
            },
        )
    }.combine(combine(_detail, _recovery, _refundFlow) { detail, recovery, refund -> Triple(detail, recovery, refund) }) { state, (detail, recovery, refund) ->
        val currentOwner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
        val ownsDetail = detail.ownerId == currentOwner
        state.copy(
            recovery = recovery,
            selectedDetail = detail.item?.takeIf { ownsDetail },
            detailRevisions = detail.revisions.takeIf { ownsDetail } ?: emptyList(),
            detailLoading = ownsDetail && detail.loading,
            detailError = ownsDetail && detail.error,
            detailRefundRejection = detail.refundRejectionMessage.takeIf { ownsDetail },
            detailRefundRemainingMinor = detail.refundRemainingMinor.takeIf { ownsDetail },
            refundFlow = refund.takeIf { it.purchaseItem?.transaction?.userId == currentOwner } ?: MovementRefundFlowState(),
        )
    }.combine(activeUserId.flatMapLatest { owner ->
        if (owner == null) flowOf(emptySet<String>()) else displayPreferences?.observe(owner) ?: flowOf(emptySet())
    }) { state, hidden ->
        // A remote rejection/restoration must make the financial row visible for review again.
        val visible = state.allTransactions.filterNot {
            it.transaction.id in hidden && it.transaction.status == com.kipu.app.feature.movements.domain.model.TransactionStatus.VOIDED
        }
        state.copy(allTransactions = visible, filteredTransactions = groupTransactionsByDate(visible))
    }.combine(deleteState) { state, deletion ->
        state.copy(
            selectedTransactionForDelete = deletion.item?.takeIf { it.transaction.userId == state.ownerId },
            isDeleting = deletion.busy,
            deleteError = deletion.error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MovementHistoryUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterTypeSelected(type: MovementType?) {
        _selectedFilterType.value = if (_selectedFilterType.value == type) null else type
    }

    fun onDateRangeSelected(from: Long?, to: Long?) {
        _advancedFilters.update { it.copy(fromDate = from, toDate = to) }
    }

    fun onAccountFilterToggled(accountId: String) {
        _advancedFilters.update { current ->
            val updated = if (accountId in current.accountIds) current.accountIds - accountId else current.accountIds + accountId
            current.copy(accountIds = updated)
        }
    }

    fun onCategoryFilterToggled(categoryId: String) {
        _advancedFilters.update { current ->
            val updated = if (categoryId in current.categoryIds) current.categoryIds - categoryId else current.categoryIds + categoryId
            current.copy(categoryIds = updated)
        }
    }

    fun onAmountRangeChanged(min: Long?, max: Long?) {
        _advancedFilters.update { it.copy(minAmountMinor = min, maxAmountMinor = max, currency = "PEN".takeIf { min != null || max != null }) }
    }

    fun onFinancialStateToggled(state: MovementFinancialState) {
        _advancedFilters.update { current ->
            val updated = if (state in current.financialStates) current.financialStates - state else current.financialStates + state
            current.copy(financialStates = updated)
        }
    }

    fun onToggleAdvancedFilterPanel(show: Boolean) {
        _advancedFilters.update { it.copy(showPanel = show) }
    }

    fun onClearFilters() {
        _searchQuery.value = ""
        _selectedFilterType.value = null
        _advancedFilters.value = AdvancedFiltersState()
    }

    fun onResetAdvancedFilters() {
        _advancedFilters.value = AdvancedFiltersState(showPanel = _advancedFilters.value.showPanel)
    }

    fun onApplyFilterDraft(draft: MovementFilterDraft): FilterDraftValidation {
        val result = draft.validate()
        result.filters?.let {
            _advancedFilters.value = it.copy(showPanel = false)
            _selectedFilterType.value = draft.movementType
        }
        return result
    }

    fun onRemoveFilter(key: String) {
        val id = key.substringAfter(':', "")
        if (key == "type") _selectedFilterType.value = null
        _advancedFilters.update { current -> when (key.substringBefore(':')) {
            "account" -> current.copy(accountIds = current.accountIds - id)
            "category" -> current.copy(categoryIds = current.categoryIds - id)
            "card" -> current.copy(cardIds = current.cardIds - id)
            "merchant" -> current.copy(merchantIds = current.merchantIds - id)
            "source" -> current.copy(sources = current.sources.filterNot { it.name == id }.toSet())
            "channel" -> current.copy(paymentChannels = current.paymentChannels.filterNot { it.name == id }.toSet())
            "amount" -> current.copy(minAmountMinor = null, maxAmountMinor = null, currency = null)
            "dates" -> current.copy(fromDate = null, toDate = null)
            "state" -> current.copy(financialStates = current.financialStates.filterNot { it.name == id }.toSet())
            "sync" -> current.copy(syncStatuses = current.syncStatuses.filterNot { it.name == id }.toSet())
            else -> current
        } }
    }

    fun onRetryHistory() { _readRetry.update { it + 1 } }

    /** Network is back: push pending rows now instead of waiting for a retry backoff. */
    fun onSyncPending() {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        syncScheduler?.scheduleSync(owner)
    }

    fun onLoadMore() {
        val history = _history.value
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        val request = currentHistoryRequest(owner) ?: return
        if (history.ownerId != owner || history.key != request.key || !history.hasMore ||
            history.loadingFirst || history.loadingMore || history.cursor == null
        ) return

        _history.update { it.copy(loadingMore = true, loadMoreError = null) }
        viewModelScope.launch {
            try {
                val page = queryMovementHistoryUseCase?.invoke(owner, request.query.copy(cursor = history.cursor))
                    ?: return@launch
                if (!isCurrent(request) || _history.value.key != request.key) return@launch
                if (page.fallbackUsed != history.fallbackUsed) {
                    loadFirstPage(request)
                    return@launch
                }
                _history.update { current ->
                    if (current.key != request.key) current else current.copy(
                        items = (current.items + page.items)
                            .distinctBy { it.transaction.id }
                            .sortedWith(compareByDescending<TransactionItem> { it.transaction.occurredAt }
                                .thenByDescending { it.transaction.id }),
                        cursor = page.nextCursor,
                        hasMore = page.hasMore,
                        loadingMore = false,
                        accessDecision = page.accessDecision,
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent(request)) _history.update {
                    if (it.key == request.key) it.copy(loadingMore = false, loadMoreError = error.message ?: "No se pudo cargar más movimientos") else it
                }
            }
        }
    }

    internal fun observeLineItems(owner: String, id: String) =
        movementLineItems?.observe(owner, id) ?: flowOf(emptyList<MovementLineItem>())

    internal suspend fun refreshLineItems(owner: String, id: String) {
        try {
            movementLineItems?.refresh(owner, id)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The details sheet still shows the last local snapshot.
        }
    }

    fun onOpenDetail(item: TransactionItem) {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        if (item.transaction.userId != owner) return
        detailJob?.cancel()
        _detail.value = HistoryDetailState(owner, item.transaction.id, item = item, loading = true)
        detailJob = viewModelScope.launch {
            try {
                val refreshedItem = queryMovementHistoryUseCase?.getHistoryItemById(owner, item.transaction.id) ?: item
                val revisions = maintenanceRepository?.getRevisionAudit(owner, item.transaction.id).orEmpty()
                val rejection = if (refreshedItem.transaction.operationKind.equals("REFUND", ignoreCase = true)) {
                    refundRepository?.getRefundRejection(owner, refreshedItem.transaction.id)
                        ?.let(::refundRejectionMessage)
                } else null
                val remaining = if (refreshedItem.transaction.isRefundEligible()) {
                    refundRepository?.let { repository ->
                        val purchase = repository.getPurchaseTransaction(owner, refreshedItem.transaction.id)
                        if (purchase?.userId == owner && purchase.isRefundEligible()) {
                            (purchase.amountMinor - repository.getRefundedAmount(owner, purchase.id)).coerceAtLeast(0L)
                        } else null
                    }
                } else null
                if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner) {
                    _detail.value = HistoryDetailState(
                        owner,
                        item.transaction.id,
                        item = refreshedItem,
                        revisions = revisions,
                        refundRejectionMessage = rejection,
                        refundRemainingMinor = remaining,
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { _detail.update { it.copy(loading = false, error = true) } }
        }
    }

    /** Debt history opens the real ledger movement, using the same editing and void flow. */
    fun onOpenDetailById(transactionId: String) {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        viewModelScope.launch {
            try {
                val item = queryMovementHistoryUseCase?.getHistoryItemById(owner, transactionId) ?: return@launch
                if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner) onOpenDetail(item)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _history.update { if (it.ownerId == owner) it.copy(firstPageError = true) else it }
            }
        }
    }

    fun onDiscardRejectedMovement() {
        val item = _detail.value.item ?: return
        viewModelScope.launch {
            try {
                if (maintenanceRepository?.discardRejectedMovement(item.transaction.userId, item.transaction.id) == true) onCloseDetail()
                else _detail.update { it.copy(error = true) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { _detail.update { it.copy(error = true) } }
        }
    }

    fun onCloseDetail() { detailJob?.cancel(); _detail.value = HistoryDetailState() }

    /** Resolves the debt id of a disbursement link; other links are returned unchanged. */
    suspend fun resolveGeneratedLink(item: TransactionItem, link: GeneratedMovementLink): GeneratedMovementLink {
        val repository = debtRepository
        if (link !is GeneratedMovementLink.Debt || link.debtId != null || repository == null) return link
        val debts = try {
            repository.observeDebts(item.transaction.userId).first()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return link.copy(debtId = matchDisbursementDebt(item, debts))
    }

    fun onOpenRefund(item: TransactionItem) {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        val purchase = item.transaction
        if (purchase.userId != owner || !purchase.isRefundEligible()) return
        refundLookupJob?.cancel()
        _refundFlow.value = MovementRefundFlowState(purchaseItem = item, isLoading = true)
        refundLookupJob = viewModelScope.launch {
            fun isCurrentTarget(): Boolean =
                (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner &&
                    _refundFlow.value.purchaseItem?.transaction?.id == purchase.id
            try {
                val current = refundRepository?.getPurchaseTransaction(owner, purchase.id)
                if (!isCurrentTarget()) return@launch
                if (current == null) {
                    _refundFlow.value = MovementRefundFlowState(
                        purchaseItem = item,
                        errorMessage = "No se encontró la compra original.",
                    )
                    return@launch
                }
                if (current.userId != owner || !current.isRefundEligible()) {
                    _refundFlow.value = MovementRefundFlowState(
                        purchaseItem = item,
                        errorMessage = "Esta compra ya no es elegible para reembolso.",
                    )
                    return@launch
                }
                val refunded = refundRepository.getRefundedAmount(owner, purchase.id)
                val remaining = (current.amountMinor - refunded).coerceAtLeast(0L)
                if (isCurrentTarget()) {
                    _refundFlow.value = MovementRefundFlowState(
                        purchaseItem = item,
                        remainingMinor = remaining,
                        errorMessage = if (remaining == 0L) "Esta compra ya no tiene saldo reembolsable." else null,
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isCurrentTarget()) {
                    _refundFlow.value = MovementRefundFlowState(
                        purchaseItem = item,
                        errorMessage = "No se pudo consultar el remanente de esta compra.",
                    )
                }
            }
        }
    }

    fun onCloseRefund() {
        if (!_refundFlow.value.isSubmitting) {
            refundLookupJob?.cancel()
            _refundFlow.value = MovementRefundFlowState()
        }
    }

    fun onSubmitRefund(amountMinor: Long, occurredAt: Long) {
        val flow = _refundFlow.value
        val item = flow.purchaseItem ?: return
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        if (flow.isSubmitting || flow.isLoading || amountMinor <= 0L || amountMinor > flow.remainingMinor) return
        val purchase = item.transaction
        _refundFlow.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            val result = try {
                refundTransactionUseCase?.invoke(
                    RefundTransactionCommand(
                        idempotencyKey = UUID.randomUUID().toString(),
                        userId = owner,
                        purchaseTransactionId = purchase.id,
                        refundTransactionId = UUID.randomUUID().toString(),
                        amountMinor = amountMinor,
                        currency = purchase.currency,
                        occurredAt = occurredAt,
                    ),
                ) ?: RefundTransactionResult.Rejected(RefundTransactionError.INVALID_COMMAND)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RefundTransactionResult.Rejected(RefundTransactionError.INVALID_COMMAND)
            }
            if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId != owner) return@launch
            when (result) {
                is RefundTransactionResult.Success -> {
                    _refundFlow.value = MovementRefundFlowState()
                    _datasetInvalidation.update { it + 1 }
                    refreshSelectedDetail()
                }
                is RefundTransactionResult.Conflict -> _refundFlow.update {
                    it.copy(isSubmitting = false, errorMessage = "La solicitud cambió durante el reintento. Inténtalo de nuevo.")
                }
                is RefundTransactionResult.Rejected -> _refundFlow.update {
                    it.copy(isSubmitting = false, errorMessage = refundErrorMessage(result.error))
                }
            }
        }
    }

    fun onVoidRejectedRefund(item: TransactionItem, onCompleted: (Boolean, String?) -> Unit = { _, _ -> }) {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        if (item.transaction.userId != owner || !item.transaction.operationKind.equals("REFUND", ignoreCase = true)) return
        viewModelScope.launch {
            val result = try {
                refundRepository?.voidRejectedRefund(owner, item.transaction.id)
                    ?: RefundTransactionResult.Rejected(RefundTransactionError.REFUND_NOT_REJECTED)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RefundTransactionResult.Rejected(RefundTransactionError.REFUND_NOT_REJECTED)
            }
            when (result) {
                is RefundTransactionResult.Success -> {
                    _detail.update { current ->
                        if (current.transactionId == item.transaction.id) current.copy(
                            item = current.item?.copy(transaction = result.transaction),
                            refundRejectionMessage = null,
                        ) else current
                    }
                    _datasetInvalidation.update { it + 1 }
                    onCompleted(true, "Reembolso rechazado anulado; la compra original permanece intacta.")
                }
                is RefundTransactionResult.Conflict -> onCompleted(false, "El reembolso cambió en otro dispositivo.")
                is RefundTransactionResult.Rejected -> onCompleted(false, "No se pudo anular este reembolso rechazado.")
            }
        }
    }

    fun onDismissRecovery() { if (recoveryJob?.isActive != true) _recovery.value = HistoryAccessRecovery.IDLE }

    fun onRevalidateAccess() {
        if (recoveryJob?.isActive == true) return
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        _recovery.value = HistoryAccessRecovery.VERIFYING
        recoveryJob = viewModelScope.launch {
            val result = try {
                kotlinx.coroutines.withTimeout(35_000L) { billingRepository?.restoreAndVerifyAccess() }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) { null }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId != owner) return@launch
            _recovery.value = when (result) {
                is com.kipu.app.feature.plans.domain.model.BillingVerificationResult.Verified ->
                    if (result.effectivePremium) HistoryAccessRecovery.VERIFIED else HistoryAccessRecovery.NO_ACCESS
                is com.kipu.app.feature.plans.domain.model.BillingVerificationResult.PaymentPending -> HistoryAccessRecovery.PENDING
                is com.kipu.app.feature.plans.domain.model.BillingVerificationResult.Retryable ->
                    if (result.code == "NO_RECOVERABLE_PURCHASE") HistoryAccessRecovery.NO_PURCHASE else HistoryAccessRecovery.RETRYABLE
                else -> HistoryAccessRecovery.RETRYABLE
            }
            _accessRefresh.update { it + 1 }
        }
    }

    fun showAllTransactionsAfterTransfer() {
        _selectedFilterType.value = null
        _searchQuery.value = ""
    }

    fun onOpenRegisterSheet() {
        _showRegisterSheet.value = true
    }

    fun onCloseRegisterSheet() {
        _showRegisterSheet.value = false
    }

    fun onSelectTransactionForDelete(item: TransactionItem) {
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
        if (deleteState.value.busy || item.transaction.userId != owner || !canDeleteFromHistory(item)) return
        if (item.transaction.status != TransactionStatus.VOIDED && isDebtSettlementMovement(item)) {
            onSelectTransactionForVoid(item)
            return
        }
        deleteState.value = MovementDeleteState(item = item)
    }

    fun onDismissDelete() {
        if (!deleteState.value.busy) deleteState.value = MovementDeleteState()
    }

    fun onConfirmDelete(onCompleted: () -> Unit = {}) {
        val deletion = deleteState.value
        val item = deletion.item ?: return
        if (deletion.busy) return
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        if (owner != item.transaction.userId || !canDeleteFromHistory(item)) return
        deleteState.value = deletion.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val preferences = checkNotNull(displayPreferences) { "No se pudo abrir la configuración del historial" }
                val head = checkNotNull(maintenanceRepository?.getRevisionHead(owner, item.transaction.id)) {
                    "No se pudo verificar el movimiento. Reintenta."
                }
                check(head.userId == owner && head.transactionId == item.transaction.id) { "Movimiento no disponible" }
                if (head.financialState != MovementFinancialState.VOIDED) {
                    check(canVoidMovement(item) && !isDebtSettlementMovement(item)) { "Anula este movimiento desde su sección de origen" }
                    val command = deletion.command ?: MovementRevisionCommand.Void(
                        idempotencyKey = UUID.randomUUID().toString(), transactionId = item.transaction.id,
                        expectedRevision = head.commandBaseRevision, reason = "Eliminar del historial",
                    )
                    deleteState.update { it.copy(command = command) }
                    when (val result = voidTransactionUseCase?.invoke(owner, command)) {
                        is MovementMutationResult.Success -> Unit
                        is MovementMutationResult.Conflict -> {
                            deleteState.update { it.copy(command = null) }
                            error("El movimiento cambió. Revisa y reintenta.")
                        }
                        is MovementMutationResult.Rejected -> error(movementVoidError(result.code))
                        null -> error("No se pudo anular el movimiento")
                    }
                }
                // If hiding fails after VOID committed, retry reads VOIDED and never compensates twice.
                preferences.hide(owner, item.transaction.id)
                _datasetInvalidation.update { it + 1 }
                if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner) {
                    deleteState.value = MovementDeleteState()
                    onCompleted()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner) {
                    deleteState.update { it.copy(busy = false, error = error.message ?: "No se pudo eliminar. Reintenta.") }
                }
            }
        }
    }

    fun onSelectTransactionForVoid(item: TransactionItem) {
        if (_voidState.value.isVoiding) return
        _voidState.value = VoidDialogState(selectedItem = item)
        if (!isDebtSettlementMovement(item)) return
        val tx = item.transaction
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId ?: return
        if (tx.userId != owner) return
        viewModelScope.launch {
            val total = try {
                val event = debtDao?.getSettlementEventForTransaction(owner, tx.id) ?: return@launch
                val interest = if (event.interestTransactionId == null) 0L else
                    movementRepository.getTransactionById(owner, event.interestTransactionId)?.amountMinor ?: return@launch
                Math.addExact(event.amountMinor, interest)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch // The dialog still explains the grouped reversal if the total is not available locally.
            }
            _voidState.update {
                if (it.selectedItem == item && (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner)
                    it.copy(debtTotalMinor = total) else it
            }
        }
    }

    fun onDismissVoidDialog() {
        if (!_voidState.value.isVoiding) _voidState.update { it.copy(selectedItem = null, errorMessage = null) }
    }

    fun onConfirmVoid(reason: String?, onCompleted: (Boolean, String?) -> Unit = { _, _ -> }) {
        if (_voidState.value.isVoiding) return
        val targetItem = _voidState.value.selectedItem ?: return
        val userId = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
        if (userId == null || targetItem.transaction.userId != userId) {
            _voidState.update { it.copy(errorMessage = "Sesión no disponible") }
            onCompleted(false, "Sesión no disponible")
            return
        }

        _voidState.update { it.copy(isVoiding = true, errorMessage = null) }
        viewModelScope.launch {
            fun isCurrentOwner(): Boolean {
                if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == userId) return true
                _voidState.update { if (it.selectedItem === targetItem) VoidDialogState() else it }
                return false
            }
            try {
                val head = maintenanceRepository?.getRevisionHead(userId, targetItem.transaction.id)
                if (!isCurrentOwner()) return@launch
                if (head == null) {
                    _voidState.update { it.copy(isVoiding = false, errorMessage = "No se pudo obtener la revisión del movimiento") }
                    onCompleted(false, "No se pudo obtener la revisión del movimiento")
                    return@launch
                }

                if (head.financialState == MovementFinancialState.VOIDED) {
                    _voidState.update { it.copy(isVoiding = false, selectedItem = null) }
                    onCompleted(true, "El movimiento ya se encuentra anulado")
                    return@launch
                }

                val command = MovementRevisionCommand.Void(
                    idempotencyKey = UUID.randomUUID().toString(),
                    transactionId = targetItem.transaction.id,
                    expectedRevision = head.commandBaseRevision,
                    reason = reason,
                )

                val result = voidTransactionUseCase?.invoke(userId, command)
                if (!isCurrentOwner()) return@launch
                when (result) {
                    is MovementMutationResult.Success -> {
                        if (isDebtSettlementMovement(targetItem)) _datasetInvalidation.update { it + 1 }
                        _voidState.update { it.copy(isVoiding = false, selectedItem = null) }
                        onCompleted(true, null)
                    }
                    is MovementMutationResult.Conflict -> {
                        val msg = "Conflicto de revisión: el movimiento cambió en otro dispositivo"
                        _voidState.update { it.copy(isVoiding = false, errorMessage = msg) }
                        onCompleted(false, msg)
                    }
                    is MovementMutationResult.Rejected -> {
                        val message = when (result.code) {
                            "CARD_PURCHASE_HAS_PAYMENTS", "PURCHASE_HAS_ACTIVE_REFUNDS",
                            "SETTLEMENT_EVENT_NOT_FOUND" -> movementVoidError(result.code)
                            "OPERATION_SPECIALIZED" -> "No se puede anular un movimiento especializado desde el historial genérico"
                            "ALREADY_VOIDED_FOR_EDIT" -> "El movimiento ya se encuentra anulado"
                            else -> "No se pudo anular el movimiento (${result.code})"
                        }
                        _voidState.update { it.copy(isVoiding = false, errorMessage = message) }
                        onCompleted(false, message)
                    }
                    null -> {
                        val msg = "Caso de uso no configurado"
                        _voidState.update { it.copy(isVoiding = false, errorMessage = msg) }
                        onCompleted(false, msg)
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (e: Exception) {
                if (!isCurrentOwner()) return@launch
                val errorMsg = e.message ?: "Error al anular movimiento"
                _voidState.update { it.copy(isVoiding = false, errorMessage = errorMsg) }
                onCompleted(false, errorMsg)
            }
        }
    }

    private fun groupTransactionsByDate(items: List<TransactionItem>): Map<String, List<TransactionItem>> {
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val locale = Locale.forLanguageTag("es-PE")
        val dayMonth = com.kipu.app.ui.component.kipuDateFormatter("d MMM")
        val dayMonthYear = com.kipu.app.ui.component.kipuDateFormatter("d MMM yyyy")
        return items.sortedWith(compareByDescending<TransactionItem> { it.transaction.occurredAt }
            .thenByDescending { it.transaction.id }).groupBy { item ->
            val date = java.time.Instant.ofEpochMilli(item.transaction.occurredAt).atZone(zone).toLocalDate()
            val short = (if (date.year == today.year) dayMonth else dayMonthYear)
                .format(date).replace(".", "").lowercase(locale)
            when (date) {
                today -> "Hoy · $short"
                today.minusDays(1) -> "Ayer · $short"
                else -> short
            }
        }
    }

    private fun currentHistoryRequest(owner: String): HistoryRequest? {
        val advanced = _advancedFilters.value
        return HistoryRequest(
            ownerId = owner,
            query = historyQuery(_searchQuery.value, _selectedFilterType.value, advanced),
            accessRefresh = _accessRefresh.value,
            retry = _readRetry.value,
            invalidation = _datasetInvalidation.value,
        )
    }

    private fun historyQuery(
        text: String,
        type: MovementType?,
        advanced: AdvancedFiltersState,
    ): MovementHistoryQuery {
        val contextAccount = navigationAccountId?.takeIf { it in advanced.accountIds }
        val contextChannel = navigationChannel?.takeIf { it in advanced.paymentChannels }
        val isOnlyNavigationScope = advanced.cardIds.isEmpty() &&
            advanced.accountIds == setOfNotNull(contextAccount) &&
            advanced.paymentChannels == setOfNotNull(contextChannel)
        val criteria = if (isOnlyNavigationScope) {
            advanced.copy(accountIds = emptySet(), paymentChannels = emptySet())
        } else advanced
        return MovementHistoryQuery(
            queryText = text.takeIf(String::isNotBlank),
            fromInclusive = advanced.fromDate,
            toExclusive = advanced.toDate,
            types = type?.let(::setOf) ?: emptySet(),
            contextAccountId = contextAccount,
            contextPaymentChannel = contextChannel,
            advancedCriteria = criteria.toHistoryCriteria(),
        )
    }

    suspend fun countFilterDraft(draft: MovementFilterDraft): Long? {
        val owner = sessionCoordinator.currentOwner?.verifiedUserId ?: return null
        val filters = draft.validate().filters ?: return null
        val query = historyQuery(_searchQuery.value, draft.movementType, filters)
        val result = queryMovementHistoryUseCase?.getHistorySummary(owner, query) ?: return null
        return result.totalCount.takeIf { sessionCoordinator.currentOwner?.verifiedUserId == owner }
    }

    private fun loadFirstPage(request: HistoryRequest) {
        val owner = request.ownerId
        if (owner.isNullOrBlank()) {
            _history.value = HistoryLoadState(ownerId = null, key = request.key)
            return
        }
        val previous = _history.value
        val previousKey = previous.key
        // A local write (register, void, sync status, balance projection) only bumps `invalidation`.
        // Keep the rendered page while re-reading so each write does not blank the list into the
        // loading state; a different owner, query, access refresh or retry still shows loading.
        val silentRefresh = previousKey != null && previous.ownerId == owner &&
            !previous.loadingFirst && !previous.firstPageError &&
            previousKey.copy(invalidation = request.key.invalidation) == request.key
        _history.value = if (silentRefresh) {
            previous.copy(key = request.key, loadingMore = false, loadMoreError = null)
        } else {
            HistoryLoadState(ownerId = owner, key = request.key, loadingFirst = true)
        }
        viewModelScope.launch {
            try {
                val useCase = queryMovementHistoryUseCase ?: run {
                    // The use case is always injected in production. This keeps legacy lightweight fixtures inert.
                    _history.update { if (it.key == request.key) it.copy(loadingFirst = false) else it }
                    return@launch
                }
                val page = useCase(owner, request.query)
                val summary = useCase.getHistorySummary(owner, request.query)
                if (!isCurrent(request)) return@launch
                _history.value = HistoryLoadState(
                    ownerId = owner,
                    key = request.key,
                    items = page.items.distinctBy { it.transaction.id }.sortedWith(
                        compareByDescending<TransactionItem> { it.transaction.occurredAt }.thenByDescending { it.transaction.id },
                    ),
                    cursor = page.nextCursor,
                    hasMore = page.hasMore,
                    accessDecision = page.accessDecision,
                    fallbackUsed = page.fallbackUsed,
                    summary = summary ?: com.kipu.app.feature.movements.domain.model.MovementHistorySummary(0L, emptyMap(), null),
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                com.kipu.app.core.logging.SecureLog.e("MovementHistoryViewModel", "History read failed: ${error.javaClass.simpleName}")
                if (isCurrent(request)) _history.value = HistoryLoadState(
                    ownerId = owner,
                    key = request.key,
                    firstPageError = true,
                )
            }
        }
    }

    private fun isCurrent(request: HistoryRequest): Boolean =
        request.ownerId == (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId &&
            currentHistoryRequest(request.ownerId ?: return false)?.key == request.key

    private fun refreshSelectedDetail() {
        val detail = _detail.value
        val owner = (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
        val transactionId = detail.transactionId ?: return
        if (detail.ownerId != owner || owner == null) return
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val refreshed = try { queryMovementHistoryUseCase?.getHistoryItemById(owner, transactionId) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { return@launch }
            if ((sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId != owner ||
                _detail.value.transactionId != transactionId
            ) return@launch
            if (refreshed == null) {
                _detail.value = HistoryDetailState()
            } else {
                val revisions = try {
                    maintenanceRepository?.getRevisionAudit(owner, transactionId).orEmpty()
                } catch (_: Exception) {
                    _detail.value.revisions
                }
                val rejection = if (refreshed.transaction.operationKind.equals("REFUND", ignoreCase = true)) {
                    refundRepository?.getRefundRejection(owner, transactionId)?.let(::refundRejectionMessage)
                } else null
                val remaining = if (refreshed.transaction.isRefundEligible()) {
                    refundRepository?.let { repository ->
                        val purchase = repository.getPurchaseTransaction(owner, transactionId)
                        if (purchase?.userId == owner && purchase.isRefundEligible()) {
                            (purchase.amountMinor - repository.getRefundedAmount(owner, transactionId)).coerceAtLeast(0L)
                        } else null
                    }
                } else null
                _detail.value = _detail.value.copy(
                    item = refreshed,
                    revisions = revisions,
                    refundRejectionMessage = rejection,
                    refundRemainingMinor = remaining,
                )
            }
        }
    }
}

private fun AdvancedFiltersState.toHistoryCriteria() =
    com.kipu.app.feature.movements.domain.model.AdvancedHistoryCriteria(
        accountIds = accountIds,
        cardIds = cardIds,
        categoryIds = categoryIds,
        merchantIds = merchantIds,
        sources = sources,
        paymentChannels = paymentChannels,
        minAmountMinor = minAmountMinor,
        maxAmountMinor = maxAmountMinor,
        currency = currency,
        financialStates = financialStates,
        syncStatuses = syncStatuses,
    ).takeIf { it.hasCriteria() }


enum class HistoryAccessRecovery { IDLE, VERIFYING, VERIFIED, NO_PURCHASE, PENDING, RETRYABLE, NO_ACCESS }
private data class HistoryRequest(
    val ownerId: String?,
    val query: MovementHistoryQuery,
    val accessRefresh: Int,
    val retry: Int,
    val invalidation: Int,
) {
    // Access refreshes and dataset invalidations intentionally produce a new generation, not a new page cursor.
    val key = HistoryKey(ownerId, query, accessRefresh, retry, invalidation)
}

private data class HistoryKey(
    val ownerId: String?,
    val query: MovementHistoryQuery,
    val accessRefresh: Int,
    val retry: Int,
    val invalidation: Int,
)

private data class HistoryLoadState(
    val ownerId: String? = null,
    val key: HistoryKey? = null,
    val items: List<TransactionItem> = emptyList(),
    val cursor: MovementHistoryCursor? = null,
    val hasMore: Boolean = false,
    val loadingFirst: Boolean = false,
    val loadingMore: Boolean = false,
    val firstPageError: Boolean = false,
    val loadMoreError: String? = null,
    val accessDecision: MovementHistoryAccessDecision = MovementHistoryAccessDecision.NotAuthorized,
    val fallbackUsed: Boolean = false,
    val summary: com.kipu.app.feature.movements.domain.model.MovementHistorySummary =
        com.kipu.app.feature.movements.domain.model.MovementHistorySummary(0L, emptyMap(), null),
)
private data class PanelAccess(
    val key: HistoryKey? = null,
    val decision: MovementHistoryAccessDecision = MovementHistoryAccessDecision.NotAuthorized,
)
private data class HistoryDetailState(
    val ownerId: String? = null, val transactionId: String? = null,
    val item: TransactionItem? = null,
    val revisions: List<com.kipu.app.feature.movements.domain.model.MovementRevisionAudit> = emptyList(),
    val loading: Boolean = false, val error: Boolean = false,
    val refundRejectionMessage: String? = null,
    val refundRemainingMinor: Long? = null,
)

private fun refundErrorMessage(error: RefundTransactionError): String = when (error) {
    RefundTransactionError.REFUND_EXCEEDS_REMAINDER -> "El remanente cambió. Ajusta el importe o vuelve a abrir la compra."
    RefundTransactionError.PURCHASE_NOT_FOUND -> "No se encontró la compra original. No se guardó ningún cambio."
    RefundTransactionError.PURCHASE_NOT_ELIGIBLE -> "La compra ya no es elegible para reembolso."
    RefundTransactionError.CURRENCY_MISMATCH -> "La moneda no coincide con la compra original."
    RefundTransactionError.IDEMPOTENCY_CONFLICT -> "La solicitud cambió durante el reintento. Inténtalo de nuevo."
    RefundTransactionError.OWNER_MISMATCH -> "No se pudo verificar la propiedad de la compra."
    RefundTransactionError.INVALID_AMOUNT -> "Ingresa un importe mayor que cero y no mayor al remanente."
    RefundTransactionError.REFUND_NOT_REJECTED -> "Este reembolso no está rechazado y no se puede anular desde aquí."
    RefundTransactionError.RECEIPT_INCONSISTENT -> "No se pudo verificar el registro del reembolso."
    RefundTransactionError.INVALID_REFUND_DATE -> "La fecha debe estar entre la compra y hoy."
    RefundTransactionError.INVALID_COMMAND -> "No se pudo registrar el reembolso. Inténtalo de nuevo."
}

internal fun refundRejectionMessage(code: String): String = when (code.uppercase(Locale.ROOT)) {
    "REFUND_EXCEEDS_REMAINDER" -> "Otro dispositivo ya utilizó parte del remanente. Este reembolso fue rechazado; puedes anularlo. La compra original no cambió."
    "PURCHASE_NOT_FOUND" -> "No se encontró la compra original. Puedes anular el reembolso rechazado."
    "PURCHASE_NOT_ELIGIBLE" -> "La compra no cumple las condiciones para reembolso. Puedes anular el reembolso rechazado."
    "REFUND_REQUIRES_CARD_PURCHASE" -> "Solo las compras con tarjeta admiten reembolso. Puedes anular el reembolso rechazado."
    "CURRENCY_MISMATCH" -> "La moneda del reembolso no coincide con la compra. Puedes anularlo y corregirla."
    "INVALID_AMOUNT_OR_CURRENCY" -> "El importe o la moneda del reembolso no son válidos. Puedes anularlo y registrar uno nuevo."
    "INVALID_REFUND_DATE" -> "La fecha del reembolso debe estar entre la compra y hoy. Puedes anularlo y corregir la fecha."
    "INVALID_TIMESTAMP_PRECISION" -> "La fecha del reembolso tiene una precisión no admitida. Puedes anularlo y registrar uno nuevo."
    "INVALID_REQUEST_HASH" -> "No se pudo verificar el contenido de la solicitud de reembolso. Puedes anularlo y registrar uno nuevo."
    "IDEMPOTENCY_CONFLICT" -> "La solicitud de reembolso cambió durante un reintento. Puedes anularla y registrar una nueva."
    "TRANSACTION_ID_ALREADY_EXISTS" -> "El identificador del reembolso ya está en uso. Puedes anularlo y registrar uno nuevo."
    "UNAUTHORIZED" -> "No se pudo autorizar el reembolso. Vuelve a iniciar sesión."
    "HTTP_401" -> "La sesión no permite sincronizar el reembolso. Vuelve a iniciar sesión."
    "INVALID_COMMAND" -> "La solicitud de reembolso tiene un formato inválido. Puedes anularla y registrar una nueva."
    else -> "El servidor rechazó este reembolso ($code). Puedes anularlo sin cambiar la compra original."
}

internal fun movementVoidError(code: String): String = when (code) {
    "CARD_PURCHASE_HAS_PAYMENTS" -> "Esta compra ya tiene pagos aplicados. Si el banco te la devolvió, registra un reembolso"
    "PURCHASE_HAS_ACTIVE_REFUNDS" -> "Elimina primero los reembolsos de esta compra."
    "SETTLEMENT_EVENT_NOT_FOUND" -> "Anula este pago desde el detalle de la deuda."
    else -> "No se pudo anular el movimiento ($code)"
}
