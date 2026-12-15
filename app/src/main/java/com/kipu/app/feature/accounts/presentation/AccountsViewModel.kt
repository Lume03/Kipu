package com.kipu.app.feature.accounts.presentation

import com.kipu.app.feature.accounts.presentation.detail.instrumentDeletionError
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.feature.accounts.domain.DeleteOutcome
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.CardMovementDisplay
import com.kipu.app.feature.accounts.domain.model.FinancialDashboardData
import com.kipu.app.feature.accounts.domain.model.CreditProductReference
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.domain.usecase.ArchiveInstrument
import com.kipu.app.feature.accounts.domain.usecase.CreateLiquidAccount
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.ReactivateInstrument
import com.kipu.app.feature.accounts.domain.usecase.RecordOpeningAdjustment
import com.kipu.app.feature.accounts.domain.usecase.UpdateInstrumentAppearance
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@androidx.compose.runtime.Immutable
data class DashboardUiState(
    val isLoading: Boolean = true,
    val dashboardData: FinancialDashboardData? = null,
    val isMasked: Boolean = false,
    val errorMessage: String? = null,
)

@androidx.compose.runtime.Immutable
data class InstrumentsUiState(
    val isLoading: Boolean = true,
    val activeAccounts: List<Account> = emptyList(),
    val archivedAccounts: List<Account> = emptyList(),
    val activeCards: List<Card> = emptyList(),
    val archivedCards: List<Card> = emptyList(),
    val activeComputableCount: Int = 0,
    val maxFreeQuota: Int = FinancialInstrumentsRepository.FREE_TIER_MAX_COMPUTABLE_INSTRUMENTS,
    val selectedFreeInstrumentIds: Set<String> = emptySet(),
    val isMasked: Boolean = false,
)

sealed interface AccountUiEvent {
    data class ShowMessage(val message: String) : AccountUiEvent
    data class Error(val message: String) : AccountUiEvent
}

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val observeFinancialDashboard: ObserveFinancialDashboard,
    private val observeInstruments: ObserveInstruments,
    private val createLiquidAccountUseCase: CreateLiquidAccount,
    private val recordOpeningAdjustmentUseCase: RecordOpeningAdjustment,
    private val updateInstrumentAppearanceUseCase: UpdateInstrumentAppearance,
    private val archiveInstrumentUseCase: ArchiveInstrument,
    private val reactivateInstrumentUseCase: ReactivateInstrument,
    private val registerDebitCardUseCase: com.kipu.app.feature.accounts.domain.usecase.RegisterDebitCard,
    private val registerCreditCardUseCase: com.kipu.app.feature.accounts.domain.usecase.RegisterCreditCard,
    private val checkCardDuplicateUseCase: com.kipu.app.feature.accounts.domain.usecase.CheckCardDuplicate,
    private val payCreditCardUseCase: com.kipu.app.feature.accounts.domain.usecase.PayCreditCard,
    private val confirmCreditPurchaseUseCase: com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase,
    private val getReferentialRatesUseCase: com.kipu.app.feature.accounts.domain.usecase.GetReferentialRates,
    private val updatePersonalTeaUseCase: com.kipu.app.feature.accounts.domain.usecase.UpdatePersonalTea,
    private val financialInstrumentsRepository: FinancialInstrumentsRepository,
    private val observeCategories: ObserveCategories,
    private val sessionCoordinator: SessionCoordinator,
    private val entryPreloader: com.kipu.app.feature.accounts.data.DashboardEntryPreloader? = null,
    private val observeCardInstallmentsUseCase: com.kipu.app.feature.accounts.domain.usecase.ObserveCardInstallments =
        com.kipu.app.feature.accounts.domain.usecase.ObserveCardInstallments(financialInstrumentsRepository, java.time.Clock.systemUTC()),
) : ViewModel() {

    fun observeEffectiveOpeningMinor(account: Account): Flow<Long?> =
        financialInstrumentsRepository.observeEffectiveOpeningMinor(account.userId.value, account.id.value)

    private val _isMasked = MutableStateFlow(false)
    val isMasked: StateFlow<Boolean> = _isMasked.asStateFlow()

    private val _eventChannel = Channel<AccountUiEvent>(Channel.BUFFERED)
    val events = _eventChannel.receiveAsFlow()

    private val _creditProductCatalog = MutableStateFlow<List<CreditProductReference>>(emptyList())
    val creditProductCatalog: StateFlow<List<CreditProductReference>> = _creditProductCatalog.asStateFlow()

    private val _creditCatalogError = MutableStateFlow<String?>(null)
    val creditCatalogError: StateFlow<String?> = _creditCatalogError.asStateFlow()

    private val _creditCatalogLoading = MutableStateFlow(false)
    val creditCatalogLoading: StateFlow<Boolean> = _creditCatalogLoading.asStateFlow()

    private val _creditNotifications = MutableStateFlow<List<CreditUtilizationNotification>>(emptyList())
    val creditNotifications: StateFlow<List<CreditUtilizationNotification>> = _creditNotifications.asStateFlow()
    private val _creditNotificationsError = MutableStateFlow<String?>(null)
    val creditNotificationsError: StateFlow<String?> = _creditNotificationsError.asStateFlow()
    private val _creditNotificationsSettled = MutableStateFlow(false)
    val creditNotificationsSettled: StateFlow<Boolean> = _creditNotificationsSettled.asStateFlow()

    init {
        // Each time an owner becomes usable (sign-in, unlock, restored session) ask again, so an attempt
        // made before the session token existed never leaves a stale banner on the home screen.
        viewModelScope.launch {
            sessionCoordinator.localAccess
                .map { access ->
                    (access as? LocalAccess.Available)
                        ?.takeIf { it.remoteState is com.kipu.app.core.session.RemoteSession.Valid }
                        ?.userId
                }
                .distinctUntilChanged()
                .collect { owner -> if (owner != null) refreshCreditUtilizationNotifications() }
        }
    }

    fun refreshCreditUtilizationNotifications(cardId: String? = null) {
        viewModelScope.launch {
            _creditNotificationsSettled.value = false
            try {
                // The dashboard composes under the lock screen and before the remote session is restored;
                // asking then always fails, so wait for an unlocked owner with a valid session first.
                withTimeoutOrNull(15_000L) {
                    sessionCoordinator.localAccess.first {
                        it is LocalAccess.Available && it.remoteState is com.kipu.app.core.session.RemoteSession.Valid
                    }
                }
                // One quiet retry: a transient failure is not worth a banner on the home screen.
                var result = withTimeoutOrNull(10_000L) {
                    financialInstrumentsRepository.getCreditUtilizationNotifications(cardId)
                }
                if (result?.isSuccess != true) {
                    delay(2_000L)
                    result = withTimeoutOrNull(10_000L) {
                        financialInstrumentsRepository.getCreditUtilizationNotifications(cardId)
                    }
                }
                if (result?.isSuccess == true) {
                    _creditNotifications.value = result.getOrThrow()
                    _creditNotificationsError.value = null
                } else {
                    _creditNotificationsError.value = "No se pudieron cargar los avisos de crédito."
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _creditNotificationsError.value = "No se pudieron cargar los avisos de crédito."
            } finally {
                _creditNotificationsSettled.value = true
            }
        }
    }

    fun loadCreditProductCatalog() {
        viewModelScope.launch {
            _creditCatalogLoading.value = true
            _creditCatalogError.value = null
            getReferentialRatesUseCase().fold(
                onSuccess = {
                    _creditProductCatalog.value = it
                    _creditCatalogError.value = null
                },
                onFailure = { _creditCatalogError.value = it.message ?: "No se pudo cargar el catálogo de tasas" },
            )
            _creditCatalogLoading.value = false
        }
    }

    fun updatePersonalTea(cardId: CardId, teaBps: Int?) {
        viewModelScope.launch {
            updatePersonalTeaUseCase(cardId, teaBps).fold(
                onSuccess = { _eventChannel.send(AccountUiEvent.ShowMessage("TEA personal guardada y en cola de sincronización")) },
                onFailure = { _eventChannel.send(AccountUiEvent.Error(it.message ?: "No se pudo guardar la TEA")) },
            )
        }
    }

    fun updateCreditCardTerms(
        cardId: CardId,
        creditLimitMinorUnits: Long,
        billingDay: Int,
        dueDay: Int,
        lastFourDigits: String? = null,
        alias: String? = null,
    ) {
        viewModelScope.launch {
            financialInstrumentsRepository.updateCreditCardTerms(
                cardId = cardId,
                creditLimitMinorUnits = creditLimitMinorUnits,
                billingDay = billingDay,
                dueDay = dueDay,
                lastFourDigits = lastFourDigits,
                alias = alias,
                operationId = OperationId.generate(),
            ).fold(
                onSuccess = {
                    _eventChannel.send(AccountUiEvent.ShowMessage("Condiciones guardadas en este dispositivo · Pendientes de sincronización"))
                },
                onFailure = { _eventChannel.send(AccountUiEvent.Error(it.message ?: "No se pudieron guardar las condiciones de la tarjeta")) },
            )
        }
    }

    fun confirmCreditPurchase(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant,
        installments: Int,
        categoryId: String,
        terms: com.kipu.app.feature.accounts.domain.model.PurchaseTerms? = null,
        processedAt: Instant? = null,
        merchantId: String? = null,
    ) {
        viewModelScope.launch {
            confirmCreditPurchaseUseCase(
                cardId = cardId,
                amount = amount,
                merchant = merchant,
                effectiveAt = effectiveAt,
                installments = installments,
                categoryId = categoryId,
                terms = terms ?: com.kipu.app.feature.accounts.domain.model.PurchaseTerms.interestFree(installments),
                processedAt = processedAt,
                merchantId = merchantId,
            ).fold(
                onSuccess = { _eventChannel.send(AccountUiEvent.ShowMessage("Compra registrada; pendiente de sincronización")) },
                onFailure = { _eventChannel.send(AccountUiEvent.Error(it.message ?: "No se pudo confirmar la compra")) },
            )
        }
    }

    // Each retry re-subscribes to the same dashboard source; a failed attempt ends only its own flow.
    private val dashboardRetry = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val dashboardUiState: StateFlow<DashboardUiState> = dashboardRetry.flatMapLatest { attempt ->
        dashboardEntryStates(unlockedDashboard(), _isMasked) { entryPreloader?.awaitInitialData() }
            .catch { error -> emit(DashboardUiState(isLoading = false, errorMessage = error.message ?: "Error al cargar el dashboard")) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = DashboardUiState(isLoading = true),
    )

    /**
     * While locked the repositories report an empty owner; subscribing only once access is available
     * keeps that placeholder from flashing as "Aún no tienes cuentas" right after unlocking.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun unlockedDashboard(): Flow<com.kipu.app.feature.accounts.domain.model.FinancialDashboardData> =
        sessionCoordinator.localAccess
            .map { (it as? LocalAccess.Available)?.userId }
            .distinctUntilChanged()
            .flatMapLatest { owner -> if (owner == null) emptyFlow() else observeFinancialDashboard() }

    fun retryDashboard() {
        refreshCreditUtilizationNotifications()
        dashboardRetry.value += 1
    }

    val instrumentsUiState: StateFlow<InstrumentsUiState> = combine(
        observeInstruments.observeAccounts(activeOnly = false),
        observeInstruments.observeCards(activeOnly = false),
        observeInstruments.observeActiveComputableCount(),
        financialInstrumentsRepository.observeSelectedFreeInstrumentIds(),
        combine(_isMasked, observeInstruments.observeMaxQuota()) { masked, quota -> masked to quota },
    ) { accounts, cards, computableCount, selectedIds, maskAndQuota ->
        val (masked, maxQuota) = maskAndQuota
        val activeAccounts = accounts.filter { !it.isArchived }
        val archivedAccounts = accounts.filter { it.isArchived }
        val activeCards = cards.filter { !it.isArchived }
        val archivedCards = cards.filter { it.isArchived }

        InstrumentsUiState(
            isLoading = false,
            activeAccounts = activeAccounts,
            archivedAccounts = archivedAccounts,
            activeCards = activeCards,
            archivedCards = archivedCards,
            activeComputableCount = computableCount,
            maxFreeQuota = maxQuota,
            selectedFreeInstrumentIds = selectedIds,
            isMasked = masked,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = InstrumentsUiState(isLoading = true),
    )

    fun toggleMasked() {
        _isMasked.value = !_isMasked.value
    }

    fun observeCardInstallments(cardId: CardId): Flow<com.kipu.app.feature.accounts.domain.model.CardInstallmentsSummary> =
        observeCardInstallmentsUseCase(cardId)

    fun observeCardDebt(cardId: CardId): Flow<Money> =
        financialInstrumentsRepository.observeCardDebt(cardId)

    fun observeCardMovements(cardId: CardId): Flow<List<CardMovementDisplay>> =
        combine(
            financialInstrumentsRepository.observeMovementsByCard(cardId),
            financialInstrumentsRepository.observeCardInstallments(cardId),
        ) { movements, installments ->
            enrichCardMovementInstallments(movements, installments)
        }

    fun observeAccountBalance(accountId: AccountId): Flow<Money> =
        financialInstrumentsRepository.observeAccountBalance(accountId)

    fun saveFreeInstrumentSelection(ids: Set<String>) {
        viewModelScope.launch {
            financialInstrumentsRepository.saveSelectedFreeInstrumentIds(ids).fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage(
                            "Selección guardada en este dispositivo · Pendiente de sincronización",
                        ),
                    )
                },
                onFailure = { error -> _eventChannel.send(AccountUiEvent.Error(error.message ?: "No se pudo guardar la selección")) },
            )
        }
    }

    fun createAccount(
        alias: String,
        type: AccountType,
        currency: Currency,
        preset: AccountPreset?,
        initialBalanceMinorUnits: Long,
        colorToken: String?,
        iconToken: String?,
        linkedAccountId: String? = null,
        cardLastFour: String? = null,
        onSuccess: (Account) -> Unit = {},
    ) {
        viewModelScope.launch {
            val accountResult = runCatching {
                val accountId = AccountId.generate()
                val dummyUserId = UserId.generate() // Replaced by repo from sessionCoordinator
                Account(
                    id = accountId,
                    userId = dummyUserId,
                    alias = alias,
                    type = type,
                    currency = currency,
                    preset = preset,
                    colorToken = colorToken ?: preset?.defaultColorToken,
                    iconToken = iconToken ?: preset?.defaultIconToken,
                    initialBalance = Money(initialBalanceMinorUnits, currency),
                    openedAt = Instant.now(),
                    linkedAccountId = linkedAccountId?.let(::AccountId),
                    cardLastFour = cardLastFour,
                )
            }
            val account = accountResult.getOrElse { error ->
                _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al crear la cuenta"))
                return@launch
            }

            createLiquidAccountUseCase(account).fold(
                onSuccess = { created ->
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Cuenta creada en este dispositivo · Pendiente de sincronización"),
                    )
                    onSuccess(created)
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al crear la cuenta"))
                }
            )
        }
    }

    fun recordOpeningAdjustment(
        accountId: AccountId,
        correctedAmount: Money,
        correctedDate: Instant = Instant.now(),
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            recordOpeningAdjustmentUseCase(accountId, correctedAmount, correctedDate).fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Saldo actualizado"),
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al ajustar saldo inicial"))
                }
            )
        }
    }

    fun updateAccountAndDebitIdentity(
        account: Account,
        alias: String,
        preset: AccountPreset?,
        colorToken: String?,
        iconToken: String?,
        card: com.kipu.app.feature.accounts.domain.model.DebitCard?,
        digits: String,
        bankCode: String? = null,
        network: com.kipu.app.feature.accounts.domain.model.CardNetwork? = null,
    ) {
        viewModelScope.launch {
            val debitChanged = (card != null && digits != card.lastFourDigits) || (card == null && digits.isNotEmpty())
            val cardResult = when {
                isUnsupportedNetworkChange(card, network, digits) ->
                    Result.failure(IllegalArgumentException("No se puede cambiar la red de una tarjeta ya registrada."))
                card != null && digits != card.lastFourDigits -> financialInstrumentsRepository.updateDebitCardIdentity(card.id, digits, OperationId.generate())
                card == null -> registerDebitForEditedAccount(account, alias, preset, colorToken, iconToken, digits, bankCode, network) { registerDebitCardUseCase(it).map { } }
                else -> Result.success(Unit)
            }
            if (cardResult.isFailure) {
                _eventChannel.send(AccountUiEvent.Error(cardResult.exceptionOrNull()?.message ?: "Error al actualizar la tarjeta"))
                return@launch
            }
            updateInstrumentAppearanceUseCase(account.id, alias, preset, colorToken, iconToken).fold(
                onSuccess = { _eventChannel.send(AccountUiEvent.ShowMessage("Cambios guardados · Pendientes de sincronización")) },
                onFailure = { error ->
                    val detail = error.message ?: "Error al actualizar la cuenta"
                    val message = if (debitChanged) {
                        "La tarjeta de débito se guardó, pero no se pudo actualizar la cuenta: $detail"
                    } else {
                        detail
                    }
                    _eventChannel.send(AccountUiEvent.Error(message))
                },
            )
        }
    }

    fun updateAppearance(
        accountId: AccountId,
        alias: String,
        preset: AccountPreset?,
        colorToken: String?,
        iconToken: String?,
        cardLastFour: String? = null,
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            updateInstrumentAppearanceUseCase(accountId, alias, preset, colorToken, iconToken, cardLastFour = cardLastFour).fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Presentación actualizada · Pendiente de sincronización"),
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al actualizar apariencia"))
                }
            )
        }
    }

    suspend fun instrumentDeletionPreview(instrumentId: String, isCard: Boolean): Result<DeleteOutcome> =
        financialInstrumentsRepository.instrumentDeletionPreview(instrumentId, isCard)

    fun deleteInstrument(
        instrumentId: String,
        isCard: Boolean,
        onSuccess: (DeleteOutcome) -> Unit = {},
    ) {
        viewModelScope.launch {
            financialInstrumentsRepository.deleteInstrument(instrumentId, isCard, OperationId.generate()).fold(
                onSuccess = { outcome ->
                    _eventChannel.send(AccountUiEvent.ShowMessage("Instrumento eliminado · Pendiente de sincronización"))
                    onSuccess(outcome)
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(instrumentDeletionError(error)))
                },
            )
        }
    }

    fun archiveInstrument(
        instrumentId: String,
        isCard: Boolean,
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            archiveInstrumentUseCase(instrumentId, isCard).fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Instrumento archivado · Pendiente de sincronización"),
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al archivar instrumento"))
                }
            )
        }
    }

    fun reactivateInstrument(
        instrumentId: String,
        isCard: Boolean,
        isComputable: Boolean,
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            reactivateInstrumentUseCase(instrumentId, isCard, isComputable).fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Instrumento reactivado · Pendiente de sincronización"),
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al reactivar instrumento"))
                }
            )
        }
    }

    suspend fun checkDuplicateCard(
        issuer: String,
        network: com.kipu.app.feature.accounts.domain.model.CardNetwork,
        lastFourDigits: String,
    ): Boolean {
        return checkCardDuplicateUseCase(issuer, network, lastFourDigits)
    }

    fun registerDebitCard(
        alias: String?,
        issuer: String,
        network: com.kipu.app.feature.accounts.domain.model.CardNetwork,
        lastFourDigits: String,
        linkedAccount: Account,
        preset: com.kipu.app.feature.accounts.domain.model.CardPreset?,
        colorToken: String?,
        iconToken: String?,
        stylePresetId: String? = null,
        onSuccess: (com.kipu.app.feature.accounts.domain.model.DebitCard) -> Unit = {},
    ) {
        viewModelScope.launch {
            val cardResult = runCatching {
                com.kipu.app.feature.accounts.domain.model.DebitCard(
                    id = com.kipu.app.core.finance.domain.model.CardId.generate(),
                    userId = com.kipu.app.core.finance.domain.model.UserId.generate(),
                    alias = alias?.takeIf { it.isNotBlank() },
                    issuer = issuer.trim(),
                    network = network,
                    lastFourDigits = lastFourDigits.trim(),
                    currency = linkedAccount.currency,
                    linkedAccountId = linkedAccount.id,
                    preset = preset,
                    stylePresetId = stylePresetId,
                    colorToken = colorToken ?: preset?.defaultColorToken,
                    iconToken = iconToken ?: preset?.defaultIconToken,
                )
            }
            val card = cardResult.getOrElse { error ->
                _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al registrar la tarjeta"))
                return@launch
            }

            registerDebitCardUseCase(card).fold(
                onSuccess = { created ->
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Tarjeta de débito vinculada · Pendiente de sincronización"),
                    )
                    onSuccess(created)
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al registrar la tarjeta"))
                }
            )
        }
    }

    fun registerCreditCard(
        alias: String?,
        issuer: String,
        network: com.kipu.app.feature.accounts.domain.model.CardNetwork,
        lastFourDigits: String,
        currency: Currency,
        creditLimitMinorUnits: Long,
        billingDay: Int,
        dueDay: Int,
        personalTeaBps: Int? = null,
        preset: com.kipu.app.feature.accounts.domain.model.CardPreset?,
        colorToken: String?,
        iconToken: String?,
        stylePresetId: String? = null,
        openingDebtMinor: Long = 0L,
        usdOpeningDebtMinor: Long? = null,
        onSuccess: (com.kipu.app.feature.accounts.domain.model.CreditCard) -> Unit = {},
    ) {
        viewModelScope.launch {
            val ownerId = activeCreditCardOwnerId(sessionCoordinator.localAccess.value)
            if (ownerId == null) {
                _eventChannel.send(AccountUiEvent.Error("Inicia sesión para registrar la tarjeta"))
                return@launch
            }
            val cardResult = runCatching {
                com.kipu.app.feature.accounts.domain.model.CreditCard(
                    id = com.kipu.app.core.finance.domain.model.CardId.generate(),
                    userId = ownerId,
                    alias = alias?.takeIf { it.isNotBlank() },
                    issuer = issuer.trim(),
                    network = network,
                    lastFourDigits = lastFourDigits.trim(),
                    currency = currency,
                    creditLimitMinorUnits = creditLimitMinorUnits,
                    billingDay = billingDay,
                    dueDay = dueDay,
                    personalTeaBps = personalTeaBps,
                    preset = preset,
                    stylePresetId = stylePresetId,
                    colorToken = colorToken ?: preset?.defaultColorToken,
                    iconToken = iconToken ?: preset?.defaultIconToken,
                    openingDebtMinor = openingDebtMinor,
                )
            }
            val card = cardResult.getOrElse { error ->
                _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al registrar la tarjeta"))
                return@launch
            }

            registerCreditCardUseCase(card, usdOpeningDebtMinor = usdOpeningDebtMinor).fold(
                onSuccess = { created ->
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Tarjeta de crédito registrada · Pendiente de sincronización"),
                    )
                    onSuccess(created)
                },
                onFailure = { error ->
                    _eventChannel.send(AccountUiEvent.Error(error.message ?: "Error al registrar la tarjeta"))
                }
            )
        }
    }

    fun payCreditCard(
        cardId: CardId,
        sourceAccountId: AccountId,
        paymentAmount: Money,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = try {
                payCreditCardUseCase(cardId, sourceAccountId, paymentAmount)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = {
                    _eventChannel.send(
                        AccountUiEvent.ShowMessage("Pago guardado en este dispositivo · Pendiente de sincronización"),
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    val message = error.message ?: "Error al registrar el pago"
                    _eventChannel.send(AccountUiEvent.Error(message))
                    onFailure(message)
                }
            )
        }
    }
}

internal fun activeCreditCardOwnerId(localAccess: LocalAccess): UserId? =
    (localAccess as? LocalAccess.Available)?.userId?.let(::UserId)

internal suspend fun registerDebitForEditedAccount(
    account: Account,
    alias: String,
    preset: AccountPreset?,
    colorToken: String?,
    iconToken: String?,
    digits: String,
    bankCode: String? = null,
    network: com.kipu.app.feature.accounts.domain.model.CardNetwork? = null,
    register: suspend (com.kipu.app.feature.accounts.domain.model.DebitCard) -> Result<Unit>,
): Result<Unit> {
    if (digits.isEmpty()) return Result.success(Unit)
    if (!com.kipu.app.feature.accounts.domain.model.Card.isValidLastFourDigits(digits)) {
        return Result.failure(IllegalArgumentException("Ingresa exactamente 4 dígitos"))
    }

    val codeToMatch = bankCode
        ?: if (colorToken?.contains("banbif", ignoreCase = true) == true ||
            account.colorToken?.contains("banbif", ignoreCase = true) == true ||
            account.alias.contains("BanBif", ignoreCase = true)
        ) {
            "BANBIF"
        } else {
            account.preset?.name
        }

    val bank = (if (!codeToMatch.isNullOrBlank()) {
        com.kipu.app.feature.accounts.presentation.instruments.bankChoices.firstOrNull {
            it.code.equals(codeToMatch, ignoreCase = true) || it.name.equals(codeToMatch, ignoreCase = true)
        }
    } else null)
        ?: com.kipu.app.feature.accounts.presentation.instruments.bankChoices.firstOrNull {
            it.code.equals(preset?.name, ignoreCase = true)
        }
        ?: com.kipu.app.feature.accounts.presentation.instruments.bankChoices.firstOrNull {
            it.accountPreset == preset
        }
        ?: com.kipu.app.feature.accounts.presentation.instruments.bankChoices.first { it.code == "OTHER" }

    val defaultNetwork = if (bank.cardPreset.name.contains("MASTERCARD", ignoreCase = true)) {
        com.kipu.app.feature.accounts.domain.model.CardNetwork.MASTERCARD
    } else {
        com.kipu.app.feature.accounts.domain.model.CardNetwork.VISA
    }
    val resolvedNetwork = network ?: defaultNetwork

    val stylePresetId = com.kipu.app.feature.accounts.presentation.components.CardStylePresets.forInstitution(
        bank.code,
        com.kipu.app.feature.accounts.presentation.components.CardStyleType.DEBIT
    ).firstOrNull { it.network.equals(resolvedNetwork.name, ignoreCase = true) }?.id
        ?: com.kipu.app.feature.accounts.presentation.components.CardStylePresets.forInstitution(
            bank.code,
            com.kipu.app.feature.accounts.presentation.components.CardStyleType.DEBIT
        ).firstOrNull()?.id

    val card = runCatching { com.kipu.app.feature.accounts.domain.model.DebitCard(
        id = com.kipu.app.core.finance.domain.model.CardId.generate(),
        userId = account.userId,
        alias = alias,
        issuer = bank.name,
        network = resolvedNetwork,
        lastFourDigits = digits,
        currency = account.currency,
        linkedAccountId = account.id,
        preset = bank.cardPreset,
        stylePresetId = stylePresetId,
        colorToken = colorToken ?: bank.cardPreset.defaultColorToken,
        iconToken = iconToken ?: bank.cardPreset.defaultIconToken,
    ) }.getOrElse { return Result.failure(it) }
    return register(card)
}

/** Existing cards keep their network: a network-only edit has no write path, so it must not report success. */
internal fun isUnsupportedNetworkChange(
    card: com.kipu.app.feature.accounts.domain.model.DebitCard?,
    network: com.kipu.app.feature.accounts.domain.model.CardNetwork?,
    digits: String,
): Boolean = card != null && network != null && network != card.network && digits == card.lastFourDigits

internal fun enrichCardMovementInstallments(
    movements: List<CardMovementDisplay>,
    installments: List<com.kipu.app.feature.accounts.domain.model.CardInstallment>,
): List<CardMovementDisplay> {
    if (movements.isEmpty() || installments.isEmpty()) return movements
    val countsByPurchase = installments.associate { it.purchaseId to it.installmentsCount }
    return movements.map { display ->
        val resolved = display.installmentCount ?: countsByPurchase[display.movement.id.value]
        if (resolved == display.installmentCount) display else display.copy(installmentCount = resolved)
    }
}
