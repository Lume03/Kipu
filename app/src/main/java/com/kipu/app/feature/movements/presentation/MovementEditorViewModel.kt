package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.movements.data.MovementLineItemStore
import com.kipu.app.feature.movements.data.local.MovementConflictProposalEntity
import com.kipu.app.feature.movements.data.local.MovementRevisionSnapshotCodec
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.ReviseTransaction
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementRevisionPayload
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.MovementSyncStatus
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.domain.model.isCardPurchase
import com.kipu.app.ui.component.formatMinorUnits
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class CardPurchaseEditorDetails(val ownerId: String, val cardLabel: String, val installmentCount: Int?)

data class MovementEditorUiState(
    val isLoading: Boolean = true,
    val transactionId: String = "",
    val expectedRevision: Long = 1L,
    val movementType: MovementType = MovementType.EXPENSE,
    val currency: String = "PEN",
    val isSpecialized: Boolean = false,
    val specializedMessage: String? = null,
    val cardPurchaseDetails: CardPurchaseEditorDetails? = null,

    // Initial / Baseline values for diff & summary
    val initialAmountMinor: Long = 0L,
    val initialSourceAccountId: String? = null,
    val initialPaymentChannel: String? = null,
    val initialDestinationAccountId: String? = null,
    val initialCategoryId: String? = null,
    val initialCategoryName: String? = null,
    val initialMerchantName: String? = null,
    val initialMerchantId: String? = null,
    val initialOccurredAt: Long = 0L,
    val initialNote: String? = null,
    val initialOperationKind: String? = null,
    val initialLineItems: List<MovementLineItem> = emptyList(),

    // Form inputs
    val amountText: String = "",
    val selectedSourceAccountId: String? = null,
    val selectedDestinationAccountId: String? = null,
    val rememberCategory: RememberOption? = null,
    val selectedCategoryId: String? = null,
    val selectedCategoryName: String? = null,
    val merchantName: String = "",
    val selectedMerchantId: String? = null,
    val occurredAt: Long = 0L,
    val note: String = "",

    // Selectable options
    val availableAccounts: List<Account> = emptyList(),
    val availableCategories: List<CategoryOption> = emptyList(),

    // Field errors
    val amountError: String? = null,
    val sourceAccountError: String? = null,
    val destinationAccountError: String? = null,
    val categoryError: String? = null,
    val generalError: String? = null,

    // Operation flags
    val isSaving: Boolean = false,
    val isSuccess: Boolean = false,
    val showConfirmDiscardDialog: Boolean = false,

    // Conflict proposal state (T072)
    val hasConflict: Boolean = false,
    val conflictProposal: MovementConflictProposalEntity? = null,
    val conflictProposedAmountMinor: Long? = null,
    val conflictProposedOccurredAt: Long? = null,
    val conflictProposedSourceAccountId: String? = null,
    val isOfficialVoided: Boolean = false,
    val lineItems: List<MovementLineItemInput> = emptyList(),
    val hasLineItemsSnapshot: Boolean = false,
) {
    val selectableCategories: List<CategoryOption> get() = availableCategories.forMovementType(movementType)
    val supportsLineItems: Boolean get() = movementType == MovementType.EXPENSE && !isSpecialized && !isOfficialVoided
    val lineItemsChanged: Boolean get() = lineItems != initialLineItems.map(MovementLineItemInput::from) &&
        lineItems.map(MovementLineItemInput::toItem) != initialLineItems
    val lineItemsValid: Boolean get() = lineItems.all { it.toItem() != null }

    val hasUnsavedChanges: Boolean
        get() {
            if (isSpecialized) return false
            val parsedAmount = MoneyInputParser.parseMinorUnits(amountText)
            val amountChanged = parsedAmount != null && parsedAmount != initialAmountMinor
            val sourceChanged = selectedSourceAccountId != initialSourceAccountId
            val destChanged = selectedDestinationAccountId != initialDestinationAccountId
            val catChanged = selectedCategoryId != initialCategoryId
            val merchantChanged = merchantName.trim() != (initialMerchantName ?: "").trim() || selectedMerchantId != initialMerchantId
            val dateChanged = occurredAt != initialOccurredAt
            val noteChanged = note.trim() != (initialNote ?: "").trim()
            return amountChanged || sourceChanged || destChanged || catChanged || merchantChanged || dateChanged || noteChanged || lineItemsChanged
        }

    val isOnlyNoteChanged: Boolean
        get() {
            if (!hasUnsavedChanges) return false
            val parsedAmount = MoneyInputParser.parseMinorUnits(amountText)
            val noteChanged = note.trim() != (initialNote ?: "").trim()
            val amountSame = parsedAmount == initialAmountMinor
            val sourceSame = selectedSourceAccountId == initialSourceAccountId
            val destSame = selectedDestinationAccountId == initialDestinationAccountId
            val catSame = selectedCategoryId == initialCategoryId
            val merchantSame = merchantName.trim() == (initialMerchantName ?: "").trim() && selectedMerchantId == initialMerchantId
            val dateSame = occurredAt == initialOccurredAt
            return noteChanged && amountSame && sourceSame && destSame && catSame && merchantSame && dateSame && !lineItemsChanged
        }
}

sealed interface MovementEditorUiEvent {
    data class TransactionRevised(val message: String) : MovementEditorUiEvent
    data class ShowMessage(val message: String) : MovementEditorUiEvent
    data object CloseEditor : MovementEditorUiEvent
}

@HiltViewModel
class MovementEditorViewModel @Inject constructor(
    private val sessionCoordinator: SessionCoordinator,
    private val reviseTransactionUseCase: ReviseTransaction,
    private val maintenanceRepository: MovementMaintenanceRepository,
    private val movementRepository: MovementRepository,
    private val observeInstruments: ObserveInstruments,
    private val observeCategories: ObserveCategories,
    private val categoriesRepository: CategoriesRepository,
    private val lineItemStore: MovementLineItemStore,
    private val setMerchantCategoryPreference: com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MovementEditorUiState())
    val uiState: StateFlow<MovementEditorUiState> = _uiState.asStateFlow()

    private val _events = Channel<MovementEditorUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()
    private var transactionLoad: Job? = null

    init {
        val ownerId = getUserId()
        if (ownerId != null) {
            viewModelScope.launch {
                val inputs = _uiState.map { state -> RememberCategoryInput(state.selectedMerchantId, state.merchantName,
                    state.selectedCategoryId, state.selectedCategoryName, state.movementType,
                    !state.isLoading && (state.selectedCategoryId != state.initialCategoryId || state.selectedMerchantId != state.initialMerchantId))
                }.distinctUntilChanged()
                observeRememberCategory(UserId(ownerId), categoriesRepository, inputs).collect { (input, option) ->
                    _uiState.update { state ->
                        val now = RememberCategoryInput(state.selectedMerchantId, state.merchantName, state.selectedCategoryId,
                            state.selectedCategoryName, state.movementType,
                            !state.isLoading && (state.selectedCategoryId != state.initialCategoryId || state.selectedMerchantId != state.initialMerchantId))
                        if (now != input) state else state.copy(rememberCategory = option?.copy(
                            checked = state.rememberCategory?.takeIf { it.merchantId == option.merchantId && it.categoryId == option.categoryId }?.checked ?: true))
                    }
                }
            }
            viewModelScope.launch {
                observeInstruments.observeAccounts(activeOnly = true).collect { accounts ->
                    _uiState.update { it.copy(availableAccounts = accounts) }
                }
            }
            viewModelScope.launch {
                observeCategories(UserId(ownerId)).collect { items ->
                    val options = items.filter { it.category.isActive }
                        .flatMap { root -> listOf(root to null) + root.subcategories.map { it to root } }
                        .filter { (item, _) -> item.category.isActive }
                        .map { (item, parent) ->
                            CategoryOption(
                                id = item.category.id.value,
                                name = item.displayName,
                                icon = item.icon,
                                categoryType = item.category.categoryType,
                                parentCategoryId = parent?.category?.id?.value,
                                parentName = parent?.displayName,
                                color = item.color,
                            )
                        }
                    _uiState.update { current ->
                        val matchingCat = options.firstOrNull { it.id == current.selectedCategoryId }
                        current.copy(
                            availableCategories = options,
                            selectedCategoryName = matchingCat?.name ?: current.selectedCategoryName,
                        )
                    }
                }
            }
        }
    }

    internal fun loadTransaction(txId: String) {
        val userId = getUserId() ?: return
        transactionLoad?.cancel()
        _uiState.update { it.copy(isLoading = true, transactionId = txId, generalError = null) }
        transactionLoad = viewModelScope.launch {
            try {
                val head = maintenanceRepository.getRevisionHead(userId, txId)
                val tx = movementRepository.getTransactionById(userId, txId)

                if (head == null || tx == null) {
                    _uiState.update { it.copy(isLoading = false, generalError = "No se encontró el movimiento") }
                    return@launch
                }

                val cardPurchase = tx.isCardPurchase
                val cardPurchaseAwaitingSync = cardPurchase && head.commandBaseRevision == 1L &&
                    tx.syncStatus != MovementSyncStatus.SYNCED
                val cardPurchaseDetails = if (cardPurchase) {
                    val card = observeInstruments.observeCards().first().firstOrNull { it.id.value == tx.cardId }
                    val label = card?.alias ?: card?.let { "${it.issuer} · •••• ${it.lastFourDigits}" } ?: "Tarjeta de crédito"
                    CardPurchaseEditorDetails(userId, label, tx.installmentCount)
                } else null
                val isSpecialized = cardPurchaseAwaitingSync || (!cardPurchase && isSpecializedMovement(TransactionItem(tx)))
                val supportsLineItems = tx.type == MovementType.EXPENSE && !isSpecialized &&
                    head.financialState != MovementFinancialState.VOIDED
                val cachedProducts = if (supportsLineItems) lineItemStore.cachedSnapshot(userId, txId) else null
                val products = cachedProducts.orEmpty()

                val specializedMsg = if (cardPurchaseAwaitingSync) {
                    "Podrás editar la compra cuando termine de sincronizarse."
                } else if (isSpecialized) {
                    "Este movimiento tiene cuotas o una deuda asociada. Revísalo desde su gestión específica"
                } else null

                val merchantName = head.payload.merchantId?.let {
                    categoriesRepository.getMerchantById(MerchantId(it))?.name
                } ?: head.payload.merchantProvisionalText.orEmpty()
                val rejectedDraft = maintenanceRepository.getRevisionAudit(userId, txId)
                    .maxByOrNull { it.createdAt }?.rejectedSnapshot
                    ?.let(MovementRevisionSnapshotCodec::decodeSnapshot)
                val draftMerchantName = rejectedDraft?.merchantId?.let {
                    categoriesRepository.getMerchantById(MerchantId(it))?.name
                } ?: rejectedDraft?.merchantProvisionalText.orEmpty()
                val formattedAmount = formatMinorUnits(head.payload.amountMinor)

                val proposals = maintenanceRepository.getConflictProposals(userId, txId)
                val activeProposal = proposals.firstOrNull { it.resolution == "UNRESOLVED" }
                val decodedSnapshot = activeProposal?.proposedSnapshot?.let {
                    MovementRevisionSnapshotCodec.decodeSnapshot(it)
                }

                _uiState.update { current ->
                    val matchingCat = current.availableCategories.firstOrNull { it.id == head.payload.categoryId }
                    current.copy(
                        isLoading = false,
                        transactionId = txId,
                        expectedRevision = head.commandBaseRevision,
                        movementType = head.payload.type,
                        currency = head.payload.currency,
                        isSpecialized = isSpecialized,
                        specializedMessage = specializedMsg,
                        cardPurchaseDetails = cardPurchaseDetails,
                        initialAmountMinor = head.payload.amountMinor,
                        initialSourceAccountId = head.payload.sourceAccountId,
                        initialPaymentChannel = tx.paymentChannel,
                        initialDestinationAccountId = head.payload.destinationAccountId,
                        initialCategoryId = head.payload.categoryId,
                        initialCategoryName = matchingCat?.name,
                        initialMerchantName = merchantName,
                        initialMerchantId = head.payload.merchantId,
                        initialOccurredAt = head.payload.occurredAt,
                        initialNote = head.payload.note,
                        initialOperationKind = head.payload.operationKind,
                        initialLineItems = products,
                        lineItems = products.map(MovementLineItemInput::from),
                        hasLineItemsSnapshot = cachedProducts != null,
                        amountText = rejectedDraft?.takeUnless { cardPurchase }?.let { formatMinorUnits(it.amountMinor) } ?: formattedAmount,
                        selectedSourceAccountId = rejectedDraft?.takeUnless { cardPurchase }?.sourceAccountId ?: head.payload.sourceAccountId,
                        selectedDestinationAccountId = if (rejectedDraft != null && !cardPurchase) rejectedDraft.destinationAccountId else head.payload.destinationAccountId,
                        selectedCategoryId = if (rejectedDraft != null) rejectedDraft.categoryId else head.payload.categoryId,
                        selectedCategoryName = if (rejectedDraft != null) current.availableCategories.firstOrNull { it.id == rejectedDraft.categoryId }?.name else matchingCat?.name,
                        merchantName = if (rejectedDraft != null) draftMerchantName else merchantName,
                        selectedMerchantId = if (rejectedDraft != null) rejectedDraft.merchantId else head.payload.merchantId,
                        occurredAt = rejectedDraft?.takeUnless { cardPurchase }?.occurredAt ?: head.payload.occurredAt,
                        note = if (rejectedDraft != null) rejectedDraft.note.orEmpty() else head.payload.note.orEmpty(),
                        hasConflict = activeProposal != null,
                        conflictProposal = activeProposal,
                        conflictProposedAmountMinor = decodedSnapshot?.amountMinor,
                        conflictProposedOccurredAt = decodedSnapshot?.occurredAt,
                        conflictProposedSourceAccountId = decodedSnapshot?.sourceAccountId,
                        isOfficialVoided = head.financialState == MovementFinancialState.VOIDED,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        generalError = "No se pudo cargar el movimiento. Intenta de nuevo.",
                    )
                }
            }
        }
    }

    internal suspend fun refreshLineItems(txId: String) {
        val owner = getUserId() ?: return
        val state = _uiState.value
        if (state.transactionId != txId || state.isLoading || !state.supportsLineItems) return
        val refreshed = try {
            lineItemStore.refresh(owner, txId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!refreshed || getUserId() != owner) return
        val latest = lineItemStore.observe(owner, txId).first()
        _uiState.update {
            if (it.transactionId != txId || it.isLoading || it.isSaving || it.lineItemsChanged) it
            else it.copy(
                initialLineItems = latest,
                lineItems = latest.map(MovementLineItemInput::from),
                hasLineItemsSnapshot = true,
            )
        }
    }

    internal fun onLineItemsChanged(items: List<MovementLineItemInput>) {
        _uiState.update { state ->
            if (state.supportsLineItems && state.hasLineItemsSnapshot && !state.isSaving && !state.hasConflict &&
                items.size <= MovementLineItem.MAX_ITEMS
            ) state.copy(lineItems = items)
            else state
        }
    }

    fun onAmountChanged(newText: String) {
        if (_uiState.value.cardPurchaseDetails != null) return
        _uiState.update { it.copy(amountText = newText, amountError = null) }
    }

    fun onSourceAccountSelected(accountId: String) {
        if (_uiState.value.cardPurchaseDetails != null) return
        _uiState.update { it.copy(selectedSourceAccountId = accountId, sourceAccountError = null) }
    }

    fun onDestinationAccountSelected(accountId: String) {
        if (_uiState.value.cardPurchaseDetails != null) return
        _uiState.update { it.copy(selectedDestinationAccountId = accountId, destinationAccountError = null) }
    }

    fun onRememberCategoryChanged(checked: Boolean) {
        _uiState.update { state -> state.copy(rememberCategory = state.rememberCategory?.copy(checked = checked)) }
    }

    fun onCategorySelected(category: CategoryOption) {
        if (category !in _uiState.value.selectableCategories) return
        _uiState.update {
            it.copy(
                selectedCategoryId = category.id,
                selectedCategoryName = category.name,
                categoryError = null,
            )
        }
    }

    fun onMerchantSelected(merchant: MerchantCatalogEntry) {
        _uiState.update { it.copy(merchantName = merchant.name, selectedMerchantId = merchant.id.value) }
    }

    fun onMerchantChanged(merchant: String) {
        _uiState.update { it.copy(merchantName = merchant, selectedMerchantId = null) }
    }

    fun onDateChanged(epochMilli: Long) {
        if (_uiState.value.cardPurchaseDetails != null) return
        _uiState.update { it.copy(occurredAt = epochMilli) }
    }

    fun onNoteChanged(newNote: String) {
        _uiState.update { it.copy(note = newNote) }
    }

    fun onAttemptClose() {
        if (_uiState.value.hasUnsavedChanges) {
            _uiState.update { it.copy(showConfirmDiscardDialog = true) }
        } else {
            _events.trySend(MovementEditorUiEvent.CloseEditor)
        }
    }

    fun onConfirmDiscard() {
        _uiState.update { it.copy(showConfirmDiscardDialog = false) }
        _events.trySend(MovementEditorUiEvent.CloseEditor)
    }

    fun onDismissDiscardDialog() {
        _uiState.update { it.copy(showConfirmDiscardDialog = false) }
    }

    fun onSave() {
        val currentState = _uiState.value
        if (currentState.isLoading || currentState.isSpecialized || currentState.isSaving || currentState.hasConflict ||
            currentState.isOfficialVoided || !currentState.hasUnsavedChanges || !currentState.lineItemsValid
        ) return

        val userId = getUserId() ?: return
        val cardPurchase = currentState.cardPurchaseDetails != null
        val parsedAmount = if (cardPurchase) currentState.initialAmountMinor else MoneyInputParser.parseMinorUnits(currentState.amountText)

        var hasError = false
        if (parsedAmount == null || parsedAmount <= 0L) {
            _uiState.update { it.copy(amountError = "El monto debe ser mayor a 0") }
            hasError = true
        }

        if (!cardPurchase && currentState.selectedSourceAccountId.isNullOrBlank()) {
            _uiState.update { it.copy(sourceAccountError = "Selecciona una cuenta de origen") }
            hasError = true
        }

        if (currentState.movementType == MovementType.TRANSFER) {
            if (currentState.selectedDestinationAccountId.isNullOrBlank() ||
                currentState.selectedDestinationAccountId == currentState.selectedSourceAccountId
            ) {
                _uiState.update { it.copy(destinationAccountError = "La cuenta destino debe ser diferente al origen") }
                hasError = true
            }
        }

        if (currentState.movementType == MovementType.EXPENSE && currentState.selectedCategoryId.isNullOrBlank() &&
            !(currentState.lineItemsChanged && currentState.initialCategoryId == null)
        ) {
            _uiState.update { it.copy(categoryError = "Selecciona una categoría para el gasto") }
            hasError = true
        }

        if (hasError) return

        _uiState.update { it.copy(isSaving = true, generalError = null) }

        viewModelScope.launch {
            val revisedPayload = MovementRevisionPayload(
                type = currentState.movementType,
                operationKind = currentState.initialOperationKind,
                amountMinor = parsedAmount!!,
                currency = currentState.currency,
                sourceAccountId = if (cardPurchase) currentState.initialSourceAccountId else currentState.selectedSourceAccountId,
                destinationAccountId = if (currentState.movementType == MovementType.TRANSFER) currentState.selectedDestinationAccountId else null,
                categoryId = if (currentState.movementType != MovementType.TRANSFER) currentState.selectedCategoryId else null,
                merchantId = currentState.selectedMerchantId,
                merchantProvisionalText = currentState.merchantName.trim().takeIf { it.isNotBlank() && currentState.selectedMerchantId == null },
                occurredAt = if (cardPurchase) currentState.initialOccurredAt else currentState.occurredAt,
                note = currentState.note.trim().takeIf { it.isNotBlank() },
            )

            val command = MovementRevisionCommand.Revise(
                idempotencyKey = UUID.randomUUID().toString(),
                transactionId = currentState.transactionId,
                expectedRevision = currentState.expectedRevision,
                payload = revisedPayload,
            )

            val result = try {
                if (currentState.lineItemsChanged) {
                    lineItemStore.revise(
                        userId, command, currentState.initialLineItems,
                        currentState.lineItems.map { checkNotNull(it.toItem()) },
                    ) { reviseTransactionUseCase(userId, command) }
                } else {
                    reviseTransactionUseCase(userId, command)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, generalError = "No se pudo guardar la corrección. Intenta de nuevo.") }
                return@launch
            }
            when (result) {
                is MovementMutationResult.Success -> {
                    if (getUserId() == userId) {
                        val input = RememberCategoryInput(currentState.selectedMerchantId, currentState.merchantName,
                            currentState.selectedCategoryId, currentState.selectedCategoryName, currentState.movementType,
                            currentState.selectedCategoryId != currentState.initialCategoryId || currentState.selectedMerchantId != currentState.initialMerchantId)
                        val option = resolveRememberCategory(UserId(userId), categoriesRepository, input, currentState.rememberCategory)
                        learnRememberedCategory(UserId(userId), option, categoriesRepository, setMerchantCategoryPreference)
                    }
                    _uiState.update { it.copy(isSaving = false, isSuccess = true) }
                    _events.send(MovementEditorUiEvent.TransactionRevised("Corrección pendiente de sincronizar"))
                    _events.send(MovementEditorUiEvent.CloseEditor)
                }
                is MovementMutationResult.Conflict -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            hasConflict = true,
                            generalError = "Conflicto de sincronización: el movimiento cambió en otro dispositivo",
                        )
                    }
                    loadTransaction(currentState.transactionId)
                }
                is MovementMutationResult.Rejected -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            generalError = if (result.code == "LINE_ITEMS_CHANGED") {
                                "Los productos cambiaron. Vuelve a abrir el movimiento para revisar la lista actual."
                            } else {
                                "No se pudo guardar la corrección (${result.code})"
                            },
                        )
                    }
                }
            }
        }
    }

    fun onDiscardConflict(proposalId: String) {
        val userId = getUserId() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, generalError = null) }
            try {
                check(maintenanceRepository.discardProposal(userId, proposalId))
                _uiState.update { it.copy(isLoading = false) }
                _events.send(MovementEditorUiEvent.CloseEditor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        generalError = "No se pudo descartar la propuesta. Intenta de nuevo.",
                    )
                }
            }
        }
    }

    fun onRedoConflict(proposalId: String) {
        val userId = getUserId() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, generalError = null) }
            try {
                when (val res = maintenanceRepository.redoProposal(userId, proposalId)) {
                    is MovementMutationResult.Success -> {
                        _uiState.update { it.copy(isLoading = false) }
                        _events.send(MovementEditorUiEvent.TransactionRevised("Propuesta reaplicada con éxito"))
                        _events.send(MovementEditorUiEvent.CloseEditor)
                    }
                    is MovementMutationResult.Rejected -> {
                        if (res.code == "AUTHORITATIVE_HEAD_REQUIRED") {
                            _uiState.update {
                                it.copy(isLoading = false, generalError = "Sincroniza el movimiento antes de reaplicar la propuesta.")
                            }
                        } else {
                            loadTransaction(_uiState.value.transactionId)
                        }
                    }
                    else -> loadTransaction(_uiState.value.transactionId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        generalError = "No se pudo reaplicar la propuesta. Intenta de nuevo.",
                    )
                }
            }
        }
    }

    private fun getUserId(): String? {
        return sessionCoordinator.currentOwner?.verifiedUserId
            ?: (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
    }
}
