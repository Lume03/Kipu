package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.feature.accounts.presentation.dashboard.latestCreditAlert
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.accounts.presentation.components.AccountIdentityIcon
import com.kipu.app.feature.accounts.presentation.components.CardInstallmentsSection
import com.kipu.app.feature.accounts.presentation.components.CardInstallmentsUiState
import kotlinx.coroutines.flow.catch
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.KipuMotionTokens
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.core.finance.domain.CreditCalculations
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.MovementKind
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.MovementCategoryIconAvatar
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.accounts.domain.creditOperationLimitError
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card as FinancialCard
import com.kipu.app.feature.accounts.domain.model.CardMovementDisplay
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.accounts.domain.model.CreditCardWithSummary
import com.kipu.app.feature.accounts.domain.model.toSummary
import com.kipu.app.feature.accounts.presentation.FinancialTerminology
import com.kipu.app.feature.accounts.presentation.isCompactAccountsLayout
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.domain.model.PurchaseCandidate
import com.kipu.app.feature.accounts.presentation.AccountUiEvent
import com.kipu.app.feature.accounts.presentation.AccountsViewModel
import com.kipu.app.feature.accounts.presentation.components.CardArtCatalog
import com.kipu.app.feature.accounts.presentation.instruments.CalmEmeraldLastFourDigitsCard
import com.kipu.app.feature.movements.presentation.QuickMovementBottomSheet
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.accounts.presentation.components.CardArtFace
import com.kipu.app.feature.accounts.presentation.components.CardStylePresets
import com.kipu.app.feature.accounts.presentation.components.CardStyleType
import com.kipu.app.feature.accounts.presentation.instruments.InstallmentSimulatorRoute
import com.kipu.app.feature.accounts.presentation.instruments.PurchaseCandidateStateSaver
import com.kipu.app.feature.accounts.presentation.instruments.AddFormLabel
import com.kipu.app.feature.accounts.presentation.instruments.AddFormTextField
import com.kipu.app.feature.accounts.presentation.instruments.CreditCardTermsSheet
import com.kipu.app.feature.accounts.presentation.instruments.PayCardDialog
import com.kipu.app.ui.component.KipuErrorState
import com.kipu.app.ui.component.MASKED_AMOUNT
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.MovementAvatarPresentation
import com.kipu.app.ui.component.UsageLevel
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.movementAvatarPresentation
import com.kipu.app.ui.component.symbol
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    instrumentId: String,
    isCard: Boolean,
    viewModel: AccountsViewModel,
    onNavigateBack: () -> Unit,
    onReturnToDashboard: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToRateCatalog: (String) -> Unit = {},
    onNavigateToMovements: (Account) -> Unit = {},
    cardMovements: List<CardMovementDisplay>? = null,
    startPurchaseOnOpen: Boolean = false,
    focusInstallments: Boolean = false,
    onNavigateToLinkedAccount: (String) -> Unit = {},
    onNavigateToNewAccount: () -> Unit = {},
) {
    val instruments by viewModel.instrumentsUiState.collectAsStateWithLifecycle()
    val dashboard by viewModel.dashboardUiState.collectAsStateWithLifecycle()
    val creditNotifications by viewModel.creditNotifications.collectAsStateWithLifecycle()
    val account = if (isCard) {
        null
    } else {
        (instruments.activeAccounts + instruments.archivedAccounts).firstOrNull { it.id.value == instrumentId }
    }
    val card = if (isCard) {
        (instruments.activeCards + instruments.archivedCards).firstOrNull { it.id.value == instrumentId }
    } else {
        null
    }
    val linkedAccount = account?.linkedAccountId?.let { parentId ->
        (instruments.activeAccounts + instruments.archivedAccounts).firstOrNull { it.id == parentId }
    }
    val debitAccount = (card as? DebitCard)?.linkedAccountId?.let { parentId ->
        (instruments.activeAccounts + instruments.archivedAccounts).firstOrNull { it.id == parentId }
    }
    val adjustmentAccount = balanceAdjustmentAccount(account, linkedAccount, debitAccount)
    val effectiveOpeningMinor by remember(viewModel, adjustmentAccount?.id, adjustmentAccount?.userId) {
        adjustmentAccount?.let(viewModel::observeEffectiveOpeningMinor) ?: flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val affiliatedWallets = account?.let { parent ->
        instruments.activeAccounts.filter { it.linkedAccountId == parent.id && it.type == AccountType.DIGITAL_WALLET }
    }.orEmpty()
    var summaryRetry by rememberSaveable(instrumentId) { mutableStateOf(0) }
    val accountBalanceState by remember(account?.id, debitAccount?.id, summaryRetry) {
        (account ?: debitAccount)?.let { target ->
            viewModel.observeAccountBalance(target.id)
                .map { DetailLoadState(value = it, isLoading = false) }
                .catch { emit(DetailLoadState<Money>(isLoading = false, failed = true)) }
        } ?: flowOf(DetailLoadState<Money>(isLoading = false))
    }.collectAsStateWithLifecycle(initialValue = DetailLoadState())
    val currentBalance = accountBalanceState.value
    val archivedCardDebtState by remember(card?.id, (card as? CreditCard)?.isArchived, summaryRetry) {
        (card as? CreditCard)?.takeIf { it.isArchived }?.let { target ->
            viewModel.observeCardDebt(target.id)
                .map { DetailLoadState(value = it, isLoading = false) }
                .catch { emit(DetailLoadState<Money>(isLoading = false, failed = true)) }
        } ?: flowOf(DetailLoadState<Money>(isLoading = false))
    }.collectAsStateWithLifecycle(initialValue = DetailLoadState())
    val creditCardSummary = resolveCreditCardSummary(
        card = card as? CreditCard,
        dashboardSummaries = dashboard.dashboardData?.creditCards.orEmpty(),
        dashboardHasError = dashboard.errorMessage != null,
        observedDebt = archivedCardDebtState.value,
    )
    var movementsRetry by rememberSaveable(instrumentId) { mutableStateOf(0) }
    val movementsState by remember(card?.id, movementsRetry) {
        (card as? CreditCard)?.let { target ->
            viewModel.observeCardMovements(target.id)
                .map { DetailLoadState(value = it, isLoading = false) }
                .catch { emit(DetailLoadState<List<CardMovementDisplay>>(isLoading = false, failed = true)) }
        } ?: flowOf(DetailLoadState<List<CardMovementDisplay>>(value = emptyList(), isLoading = false))
    }.collectAsStateWithLifecycle(initialValue = DetailLoadState())
    val effectiveCardMovements = cardMovements ?: movementsState.value.orEmpty()
    var cardInstallmentsRetry by rememberSaveable(instrumentId) { mutableStateOf(0) }
    val cardInstallmentsState by remember(card?.id, cardInstallmentsRetry, viewModel) {
        (card as? CreditCard)?.let { target ->
            viewModel.observeCardInstallments(target.id)
                .map { CardInstallmentsUiState(summary = it, isLoading = false) }
                .catch { emit(CardInstallmentsUiState(isLoading = false, error = "No se pudieron cargar las cuotas. Intenta de nuevo.")) }
        } ?: flowOf(CardInstallmentsUiState(isLoading = false))
    }.collectAsStateWithLifecycle(initialValue = CardInstallmentsUiState())


    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var isSubmitting by remember(instrumentId) { mutableStateOf(false) }
    var showCardPayment by remember(instrumentId) { mutableStateOf(false) }
    var showPurchaseDraft by rememberSaveable(instrumentId, startPurchaseOnOpen) { mutableStateOf(startPurchaseOnOpen) }
    var purchaseAmount by rememberSaveable(instrumentId) { mutableStateOf("") }
    var purchaseCandidate by rememberSaveable(instrumentId, stateSaver = PurchaseCandidateStateSaver) { mutableStateOf<PurchaseCandidate?>(null) }
    var purchasePending by remember(instrumentId) { mutableStateOf(false) }
    var cardTermsPending by remember(instrumentId) { mutableStateOf(false) }
    var showCardTermsEditor by remember(instrumentId) { mutableStateOf(false) }
    var lastConfirmedPurchase by remember(instrumentId) { mutableStateOf<PurchaseCandidate?>(null) }
    var purchaseAvailableBefore by remember(instrumentId) { mutableStateOf<Long?>(null) }
    var showPurchaseSuccess by remember(instrumentId) { mutableStateOf(false) }
    LaunchedEffect(viewModel, instrumentId, isCard) {
        viewModel.refreshCreditUtilizationNotifications(instrumentId.takeIf { isCard })
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AccountUiEvent.ShowMessage -> {
                    if (purchasePending) {
                        purchasePending = false
                        isSubmitting = false
                        showPurchaseSuccess = true
                        snackbarHostState.showSnackbar(event.message)
                    } else if (cardTermsPending) {
                        cardTermsPending = false
                        isSubmitting = false
                        snackbarHostState.showSnackbar(event.message)
                    } else if (isSubmitting) {
                        isSubmitting = false
                        onReturnToDashboard(event.message)
                    } else {
                        snackbarHostState.showSnackbar(event.message)
                    }
                }
                is AccountUiEvent.Error -> {
                    if (purchasePending) {
                        purchasePending = false
                        isSubmitting = false
                        lastConfirmedPurchase?.let { purchaseCandidate = it }
                    }
                    if (cardTermsPending) cardTermsPending = false
                    isSubmitting = false
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    val transportAccount = account?.takeIf { it.type == AccountType.TRANSPORT_CARD && !it.isArchived && !it.isPlanLocked }
    val transferSource = (account ?: debitAccount)?.takeUnless { it.isArchived }
    val movementViewModel = if (transferSource != null) hiltViewModel<QuickMovementViewModel>() else null
    var showQuickMovement by rememberSaveable(instrumentId) { mutableStateOf(false) }
    var showDeleteConfirmation by remember(instrumentId, isCard) { mutableStateOf(false) }
    val movementScope = rememberCoroutineScope()
    fun startTransportMovement(recharge: Boolean) {
        val target = transportAccount ?: return
        val movement = movementViewModel ?: return
        movementScope.launch {
            movement.prepareTransportMovement(target.id.value, recharge)
            showQuickMovement = true
        }
    }

    fun startBalanceTransfer() {
        val target = transferSource ?: return
        val movement = movementViewModel ?: return
        movementScope.launch {
            movement.resetForm()
            movement.onTypeSelected(MovementType.TRANSFER)
            withTimeoutOrNull(1_000) {
                movement.uiState.first { state -> state.availableAccounts.any { it.id == target.id } }
                movement.onSourceAccountSelected(target.id.value)
            }
            showQuickMovement = true
        }
    }

    AccountDetailContent(
        account = account,
        card = card,
        linkedDebitCard = account?.let { target -> instruments.activeCards.filterIsInstance<DebitCard>().firstOrNull { it.linkedAccountId == target.id } },
        onSaveDebitIdentity = { alias, preset, debit, digits, network ->
            account?.let { target ->
                isSubmitting = true
                viewModel.updateAccountAndDebitIdentity(target, alias, preset,
                    if (preset == target.preset) target.colorToken else preset?.defaultColorToken,
                    if (preset == target.preset) target.iconToken else preset?.defaultIconToken,
                    debit, digits, network = network)
            }
        },
        currentBalance = currentBalance,
        effectiveOpeningMinor = effectiveOpeningMinor,
        creditCardSummary = creditCardSummary,
        // One notice per card; the full history lives in Notificaciones.
        creditNotifications = listOfNotNull(latestCreditAlert(creditNotifications.filter { it.cardId == instrumentId })),
        cardMovements = effectiveCardMovements,
        cardMovementsLoading = cardMovements == null && movementsState.isLoading,
        cardMovementsError = cardMovements == null && movementsState.failed,
        onRetryCardMovements = { movementsRetry++ },
        summaryError = accountBalanceState.failed || archivedCardDebtState.failed || dashboard.errorMessage != null,
        onRetrySummary = { summaryRetry++; viewModel.retryDashboard() },
        cardInstallmentsState = cardInstallmentsState,
        focusInstallments = focusInstallments,
        onRetryCardInstallments = { cardInstallmentsRetry++ },
        isLoading = instruments.isLoading,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onNavigateToMovements = onNavigateToMovements,
        onSaveAppearance = { alias, preset ->
            account?.let { target ->
                isSubmitting = true
                val colorToken = if (preset == target.preset) target.colorToken else preset?.defaultColorToken
                val iconToken = if (preset == target.preset) target.iconToken else preset?.defaultIconToken
                viewModel.updateAppearance(
                    accountId = target.id,
                    alias = alias,
                    preset = preset,
                    colorToken = colorToken,
                    iconToken = iconToken,
                    cardLastFour = target.cardLastFour,
                )
            }
        },
        onSaveWalletAppearance = { alias, preset, digits ->
            account?.let { target ->
                isSubmitting = true
                viewModel.updateAppearance(
                    accountId = target.id,
                    alias = alias,
                    preset = preset,
                    colorToken = if (preset == target.preset) target.colorToken else preset?.defaultColorToken,
                    iconToken = if (preset == target.preset) target.iconToken else preset?.defaultIconToken,
                    cardLastFour = digits,
                )
            }
        },
        onRecharge = { startTransportMovement(recharge = true) },
        onRegisterFare = { startTransportMovement(recharge = false) },
        onCorrectOpeningBalance = { correctedAmount ->
            adjustmentAccount?.let { target ->
                isSubmitting = true
                viewModel.recordOpeningAdjustment(
                    accountId = target.id,
                    correctedAmount = Money(correctedAmount, target.currency),
                )
            }
        },
        onRequestDelete = { showDeleteConfirmation = true },
        onTransferBalance = if (transferSource != null) ::startBalanceTransfer else null,
        unavailableWalletProviders = instruments.activeAccounts
            .filter { it.type == AccountType.DIGITAL_WALLET && it.id != account?.id }
            .mapNotNull { it.preset }
            .toSet(),
        onArchive = {
            isSubmitting = true
            viewModel.archiveInstrument(instrumentId, isCard)
        },
        onReactivate = {
            isSubmitting = true
            val debitSharesActiveGroup = card is DebitCard && instruments.activeAccounts.any { it.id == card.linkedAccountId }
            val isComputable = if (debitSharesActiveGroup) false else account?.isComputableForQuota ?: card?.isComputableForQuota ?: true
            viewModel.reactivateInstrument(instrumentId, isCard, isComputable)
        },
        onPayCreditCard = { showCardPayment = true },
        onNavigateToRateCatalog = onNavigateToRateCatalog,
        onStartCreditPurchase = { showPurchaseDraft = true },
        onEditCreditCardTerms = { showCardTermsEditor = true },
        isSubmitting = isSubmitting,
        linkedAccount = linkedAccount,
        affiliatedWallets = affiliatedWallets,
        onRetry = viewModel::retryDashboard,
        debitAccount = debitAccount,
        onNavigateToLinkedAccount = onNavigateToLinkedAccount,
    )

    if (showDeleteConfirmation && (account != null || card != null)) {
        DeleteInstrumentSheet(
            instrumentId = instrumentId,
            isCard = isCard,
            name = account?.alias ?: card?.alias ?: card?.let { "${it.issuer} ${it.network}" }.orEmpty(),
            preview = viewModel::instrumentDeletionPreview,
            onConfirm = {
                showDeleteConfirmation = false
                isSubmitting = true
                viewModel.deleteInstrument(instrumentId, isCard)
            },
            onDismiss = { showDeleteConfirmation = false },
        )
    }

    if (showQuickMovement && movementViewModel != null) {
        QuickMovementBottomSheet(
            viewModel = movementViewModel,
            onDismissRequest = { showQuickMovement = false },
            onMessage = { message -> movementScope.launch { snackbarHostState.showSnackbar(message) } },
            onNavigateToNewAccount = {
                showQuickMovement = false
                onNavigateToNewAccount()
            },
        )
    }

    if (showCardTermsEditor && card is CreditCard) {
        CreditCardTermsSheet(
            card = card,
            isSaving = isSubmitting,
            onDismiss = { if (!isSubmitting) showCardTermsEditor = false },
            onSave = { limit, billingDay, dueDay, lastFourDigits, alias ->
                cardTermsPending = true
                isSubmitting = true
                showCardTermsEditor = false
                viewModel.updateCreditCardTerms(card.id, limit, billingDay, dueDay, lastFourDigits, alias)
            },
        )
    }

    if (showCardPayment && creditCardSummary != null) {
        PayCardDialog(
            creditCardWithSummary = creditCardSummary,
            eligibleAccounts = dashboard.dashboardData?.liquidAccounts.orEmpty(),
            onPayCreditCard = viewModel::payCreditCard,
            onDismiss = { showCardPayment = false },
        )
    }

    if (showPurchaseDraft && card is CreditCard) {
        val parsedMinor = remember(purchaseAmount) { MoneyInputParser.parseMinorUnits(purchaseAmount) }
        val limitError = creditOperationLimitError(parsedMinor, card.currency)
        val amountValid = parsedMinor != null && parsedMinor > 0L && limitError == null
        KipuBottomSheet(onDismissRequest = { showPurchaseDraft = false }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Nueva compra", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Ingresa el importe. En el simulador podrás elegir el comercio, la categoría y las condiciones.",
                    style = MaterialTheme.typography.bodySmall)
                val isMasked = LocalBalanceMasked.current
                OutlinedTextField(
                    value = purchaseAmount, onValueChange = { purchaseAmount = it },
                    label = { Text("Importe (${card.currency.symbol()})") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    visualTransformation = if (isMasked) androidx.compose.ui.text.input.PasswordVisualTransformation('•') else androidx.compose.ui.text.input.VisualTransformation.None,
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = purchaseAmount.isNotBlank() && !amountValid,
                    supportingText = { Text(limitError ?: "Ingresa un monto mayor a cero.") },
                )
                Button(onClick = {
                    if (parsedMinor != null && amountValid) {
                        purchaseCandidate = PurchaseCandidate(
                            id = UUID.randomUUID().toString(), cardId = card.id,
                            amount = Money(parsedMinor, card.currency), merchant = "Compra con tarjeta",
                            occurredAt = Instant.now(), suggestedInstallments = 3,
                        )
                        showPurchaseDraft = false
                    }
                }, enabled = amountValid,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Ver simulación") }
            }
        }
    }

    purchaseCandidate?.let { candidate ->
        val creditCard = card as? CreditCard
        if (creditCard != null) {
            Dialog(onDismissRequest = { purchaseCandidate = null }) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    InstallmentSimulatorRoute(
                        candidate = candidate,
                        card = creditCard,
                        availableCredit = creditCardSummary?.availableCredit,
                        onConfirmPurchase = { confirmedCandidate, terms, merchantId ->
                            if (!isSubmitting) {
                                isSubmitting = true
                                purchasePending = true
                                lastConfirmedPurchase = confirmedCandidate.copy(suggestedInstallments = terms.installmentsCount)
                                purchaseAvailableBefore = creditCardSummary?.availableCredit?.minorUnits
                                viewModel.confirmCreditPurchase(
                                    cardId = creditCard.id,
                                    amount = confirmedCandidate.amount,
                                    merchant = confirmedCandidate.merchant,
                                    effectiveAt = confirmedCandidate.occurredAt,
                                    installments = terms.installmentsCount,
                                    terms = terms,
                                    processedAt = confirmedCandidate.processedAt,
                                    categoryId = requireNotNull(confirmedCandidate.categoryId),
                                    merchantId = merchantId,
                                )
                                purchaseCandidate = null
                            }
                        },
                        onRejectPurchase = { purchaseCandidate = null },
                    )
                }
            }
        }
    }
    if (showPurchaseSuccess && lastConfirmedPurchase != null && card is CreditCard) {
        val savedPurchase = requireNotNull(lastConfirmedPurchase)
        val availableBefore = purchaseAvailableBefore
        val purchaseExcess = availableBefore?.let { available ->
            (savedPurchase.amount.minorUnits - available).takeIf { it > 0L }
        }
        AlertDialog(
            onDismissRequest = {
                showPurchaseSuccess = false
                lastConfirmedPurchase = null
                purchaseAvailableBefore = null
            },
            title = { Text("Compra registrada") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(savedPurchase.merchant, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Principal registrado")
                        MoneyText(money = savedPurchase.amount, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        if (savedPurchase.suggestedInstallments == 1) "Pago directo"
                        else "Plan seleccionado: ${savedPurchase.suggestedInstallments} cuotas",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (availableBefore != null) {
                        val availableAfter = (availableBefore - savedPurchase.amount.minorUnits).coerceAtLeast(0L)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Crédito disponible")
                            MoneyText(money = Money(availableAfter, card.currency))
                        }
                    } else {
                        Text("El crédito disponible se actualizará cuando cargue la proyección de la tarjeta.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (purchaseExcess != null) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Sobreutilización registrada", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Exceso sobre el disponible")
                                    MoneyText(money = Money(purchaseExcess, card.currency))
                                }
                                Text("El principal completo se conserva; el disponible no se muestra en negativo.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPurchaseSuccess = false
                        lastConfirmedPurchase = null
                        purchaseAvailableBefore = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Listo") }
            },
        )
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AccountDetailContent(
    account: Account?,
    card: FinancialCard?,
    currentBalance: Money?,
    creditCardSummary: CreditCardWithSummary?,
    isLoading: Boolean,
    onNavigateBack: () -> Unit,
    onSaveAppearance: (alias: String, preset: AccountPreset?) -> Unit,
    onCorrectOpeningBalance: (Long) -> Unit,
    onArchive: () -> Unit,
    onReactivate: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToMovements: (Account) -> Unit = {},
    creditNotifications: List<CreditUtilizationNotification> = emptyList(),
    onPayCreditCard: () -> Unit = {},
    onNavigateToRateCatalog: (String) -> Unit = {},
    onStartCreditPurchase: () -> Unit = {},
    onEditCreditCardTerms: () -> Unit = {},
    cardMovements: List<CardMovementDisplay> = emptyList(),
    isSubmitting: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    linkedAccount: Account? = null,
    affiliatedWallets: List<Account> = emptyList(),
    onRetry: () -> Unit = {},
    debitAccount: Account? = null,
    onNavigateToLinkedAccount: (String) -> Unit = {},
    cardInstallmentsState: CardInstallmentsUiState = CardInstallmentsUiState(isLoading = false),
    onRetryCardInstallments: () -> Unit = {},
    focusInstallments: Boolean = false,
    linkedDebitCard: DebitCard? = null,
    onSaveDebitIdentity: (String, AccountPreset?, DebitCard?, String, CardNetwork?) -> Unit = { _, _, _, _, _ -> },
    cardMovementsLoading: Boolean = false,
    cardMovementsError: Boolean = false,
    onRetryCardMovements: () -> Unit = {},
    summaryError: Boolean = false,
    onRetrySummary: () -> Unit = {},
    onSaveWalletAppearance: (String, AccountPreset?, String) -> Unit = { _, _, _ -> },
    onRecharge: () -> Unit = {},
    onRegisterFare: () -> Unit = {},
    effectiveOpeningMinor: Long? = balanceAdjustmentAccount(account, linkedAccount, debitAccount)?.initialBalance?.minorUnits,
    onRequestDelete: () -> Unit = {},
    onTransferBalance: (() -> Unit)? = null,
    unavailableWalletProviders: Set<AccountPreset> = emptySet(),
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val defaultBringIntoViewSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val instantBringIntoViewSpec = remember(defaultBringIntoViewSpec) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec by defaultBringIntoViewSpec {
            override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = snap()
        }
    }

    val instrumentKey = account?.id?.value ?: card?.id?.value
    val title = account?.alias ?: card?.alias ?: card?.let { "${it.issuer} ${it.network}" } ?: "Detalle"
    var alias by remember(instrumentKey, account?.alias) { mutableStateOf(account?.alias.orEmpty()) }
    var selectedPreset by remember(instrumentKey, account?.type, account?.preset) {
        mutableStateOf(account?.let { AccountPreset.normalizedFor(it.type, it.preset) })
    }
    var isInstitutionMenuExpanded by remember(instrumentKey, account?.type) { mutableStateOf(false) }
    var showArchiveConfirmation by remember(instrumentKey) { mutableStateOf(false) }
    var showReactivateConfirmation by remember(instrumentKey) { mutableStateOf(false) }
    var showAppearanceEditor by remember(instrumentKey) { mutableStateOf(false) }
    val adjustmentAccount = balanceAdjustmentAccount(account, linkedAccount, debitAccount)
    var showBalanceAdjustment by remember(instrumentKey, adjustmentAccount?.id) { mutableStateOf(false) }
    val defaultDebitNetwork = remember(account) {
        if (account?.preset == AccountPreset.SCOTIABANK) CardNetwork.MASTERCARD else CardNetwork.VISA
    }
    var selectedDebitNetwork by remember(instrumentKey, linkedDebitCard?.network) {
        mutableStateOf(linkedDebitCard?.network)
    }
    var debitDigits by remember(instrumentKey, linkedDebitCard?.id, linkedDebitCard?.lastFourDigits) { mutableStateOf(linkedDebitCard?.lastFourDigits.orEmpty()) }
    var walletDigits by remember(instrumentKey, account?.cardLastFour) { mutableStateOf(account?.cardLastFour.orEmpty()) }
    var walletDigitsError by remember(instrumentKey) { mutableStateOf<String?>(null) }
    var debitDigitsError by remember(instrumentKey) { mutableStateOf<String?>(null) }
    var aliasError by remember(instrumentKey) { mutableStateOf<String?>(null) }
    val archived = account?.isArchived ?: card?.isArchived ?: false
    val emeraldColors = rememberCalmEmeraldColors()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Only the exceptional archived state is labelled; active is the default.
                        if (card is CreditCard && card.isArchived) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (card.isArchived) MaterialTheme.colorScheme.outline else emeraldColors.incomeText),
                                )
                                Text(
                                    text = if (card.isArchived) "Tarjeta archivada · Solo lectura" else "Tarjeta de crédito activa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else if (card != null && card !is CreditCard && card.isArchived) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (card.isArchived) MaterialTheme.colorScheme.outline else emeraldColors.incomeText),
                                )
                                Text(
                                    text = if (card.isArchived) "Tarjeta de Débito archivada" else "Tarjeta de Débito activa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else if (card == null && account != null && account.isArchived) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (account.isArchived) MaterialTheme.colorScheme.outline else emeraldColors.incomeText),
                                )
                                Text(
                                    text = if (account.isArchived) "Cuenta archivada" else "Cuenta activa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Atrás")
                    }
                },
                actions = {
                    if (account != null) {
                        TextButton(
                            onClick = {
                                alias = account.alias
                                aliasError = null
                                selectedPreset = AccountPreset.normalizedFor(account.type, account.preset)
                                isInstitutionMenuExpanded = false
                                showAppearanceEditor = true
                            },
                            enabled = !isSubmitting,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("edit_account"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Editar")
                        }
                    }
                    if (card is CreditCard && !archived) {
                        IconButton(onClick = onEditCreditCardTerms) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Editar tarjeta")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { innerPadding ->
        when {
            isLoading -> AccountDetailSkeleton(
                isCard = card != null,
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
            )
            account == null && card == null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KipuErrorState(
                    title = "No pudimos cargar el detalle",
                    message = "Tu información está a salvo. No mostramos cifras para no confundirte con ceros.",
                    onRetry = onRetry,
                    modifier = Modifier.testTag("account_detail_error"),
                )
                TextButton(onClick = onNavigateBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Volver") }
            }
            else -> CompositionLocalProvider(
                androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides
                    if (reducedMotion) instantBringIntoViewSpec else defaultBringIntoViewSpec,
            ) { Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (summaryError) {
                    KipuErrorState(
                        title = "No pudimos cargar el saldo",
                        message = "Intenta de nuevo para consultar cifras actualizadas.",
                        onRetry = onRetrySummary,
                        modifier = Modifier.testTag("account_detail_summary_error"),
                    )
                }
                if (card != null) com.kipu.app.ui.component.EntitySyncNotice(com.kipu.app.core.sync.SyncModule.CARD, card.id.value)
                if (account != null) com.kipu.app.ui.component.EntitySyncNotice(com.kipu.app.core.sync.SyncModule.ACCOUNT, account.id.value)
                if (card is CreditCard) {
                    // R10 3D Kibo Credit Card
                    Kibo3DCreditCard(card = card)

                    creditNotifications.forEach { notification ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(notification.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(notification.body, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (archived) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Este instrumento está archivado. Su historial y los saldos pendientes se conservan; reactívalo para volver a usarlo o liquidar deuda.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }

                    // R10 Estado del Periodo Actual Panel
                    CreditCardPeriodPanel(
                        card = card,
                        summary = creditCardSummary,
                    )

                    // R10 CTAs and Actions
                    CreditCardActionsSection(
                        card = card,
                        summary = creditCardSummary,
                        isArchived = archived,
                        isSubmitting = isSubmitting,
                        onStartCreditPurchase = onStartCreditPurchase,
                        onPayCreditCard = onPayCreditCard,
                        onNavigateToRateCatalog = onNavigateToRateCatalog,
                        onEditCreditTerms = onEditCreditCardTerms,
                        onArchiveClick = { showArchiveConfirmation = true },
                        onDeleteClick = onRequestDelete,
                        onReactivateClick = { showReactivateConfirmation = true },
                    )

                    val installmentsRequester = remember(card.id) { BringIntoViewRequester() }
                    LaunchedEffect(focusInstallments, card.id, cardInstallmentsState.isLoading) {
                        if (focusInstallments && !cardInstallmentsState.isLoading) {
                            androidx.compose.runtime.withFrameNanos { }
                            installmentsRequester.bringIntoView(Rect(0f, 0f, 1f, 1f))
                        }
                    }
                    CardInstallmentsSection(
                        modifier = Modifier.bringIntoViewRequester(installmentsRequester),
                        cardId = card.id.value,
                        state = cardInstallmentsState,
                        onRetry = onRetryCardInstallments,
                    )

                    // R10 Movements Section
                    if (cardMovementsLoading) {
                        Text("Cargando movimientos...", modifier = Modifier.testTag("card_movements_loading"))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else if (cardMovementsError) {
                        KipuErrorState(
                            title = "No pudimos cargar los movimientos",
                            message = "Intenta de nuevo para consultar tus movimientos.",
                            onRetry = onRetryCardMovements,
                            modifier = Modifier.testTag("card_movements_error"),
                        )
                    } else CreditCardMovementsSection(
                        movements = cardMovements,
                        cycleConfiguration = card.billingCycleConfiguration,
                    )
                } else {
                    // Liquid account (C1-C9) or debit card view
                    if (card is DebitCard) {
                        DebitAccountSummary(card, debitAccount, currentBalance,
                            onOpenAccount = { debitAccount?.let { onNavigateToLinkedAccount(it.id.value) } },
                            onMovements = { debitAccount?.let(onNavigateToMovements) })
                    } else if (account == null) {
                        InstrumentSummary(
                            account = null,
                            card = card,
                            currentBalance = currentBalance,
                            creditCardSummary = creditCardSummary,
                        )
                    }

                    if (archived) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Este instrumento está archivado. Su historial y los saldos pendientes se conservan; reactívalo para volver a usarlo o liquidar deuda.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }

                    if (account != null) {
                        AccountSummaryCard(
                            account = account,
                            currentBalance = currentBalance,
                            linkedAccount = linkedAccount,
                            affiliatedWallets = affiliatedWallets,
                        )
                    }

                    if (account?.type == AccountType.TRANSPORT_CARD && !archived) {
                        TransportQuickActions(onRecharge, onRegisterFare)
                    }

                    if (adjustmentAccount != null) {
                        AdjustCurrentBalanceRow(
                            enabled = !isSubmitting && currentBalance != null && effectiveOpeningMinor != null,
                            onAdjust = { showBalanceAdjustment = true },
                        )
                    }

                    account?.let { target ->
                        creditNotifications.forEach { notification ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(notification.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(notification.body, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }

                        val canOpenMovementHistory = when (target.type) {
                            AccountType.DIGITAL_WALLET -> target.preset?.let {
                                it == AccountPreset.YAPE || it == AccountPreset.PLIN || it.requiresCardLastFour
                            } == true
                            AccountType.CREDIT_LIABILITY -> false
                            else -> true
                        }
                        AccountQuickActions(
                            onMovements = if (canOpenMovementHistory) ({ onNavigateToMovements(target) }) else null,
                        )

                        if (!archived) {
                            OutlinedButton(
                                onClick = { showArchiveConfirmation = true },
                                enabled = !isSubmitting,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                Text("Archivar cuenta", color = emeraldColors.expenseText, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(
                                onClick = { showReactivateConfirmation = true },
                                enabled = !isSubmitting,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep, contentColor = emeraldColors.onPrimaryDeep),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                Text("Reactivar cuenta", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (card != null && card !is CreditCard) {
                        if (!archived) {
                            OutlinedButton(
                                onClick = { showArchiveConfirmation = true },
                                enabled = !isSubmitting,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Archivar tarjeta", color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Button(
                                onClick = { showReactivateConfirmation = true },
                                enabled = !isSubmitting,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Reactivar tarjeta")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            } }
        }
    }

    if (showAppearanceEditor && account != null) {
        KipuBottomSheet(
            onDismissRequest = { if (!isSubmitting) showAppearanceEditor = false },
            header = {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Editar cuenta", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showAppearanceEditor = false }, enabled = !isSubmitting) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar edición")
                    }
                }
            },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AccountSummaryCard(
                    account = account.copy(
                        alias = alias.ifBlank { account.alias },
                        preset = selectedPreset,
                        cardLastFour = walletDigits.takeIf {
                            selectedPreset?.requiresCardLastFour == true && FinancialCard.isValidLastFourDigits(it)
                        } ?: account.cardLastFour,
                    ),
                    currentBalance = null,
                    linkedAccount = null,
                    affiliatedWallets = emptyList(),
                )
                AccountPresentationCard(
                    account = account,
                    alias = alias,
                    aliasError = aliasError,
                    onAliasChange = { value ->
                        alias = value.take(80)
                        aliasError = if (value.isBlank() && account.type != AccountType.TRANSPORT_CARD) {
                            "Escribe un alias para identificar la cuenta."
                        } else null
                    },
                    selectedPreset = selectedPreset,
                    onPresetSelected = { preset ->
                        if (account.type == AccountType.TRANSPORT_CARD && alias == selectedPreset?.defaultName) {
                            alias = preset.defaultName
                        }
                        selectedPreset = preset
                        isInstitutionMenuExpanded = false
                    },
                    isInstitutionMenuExpanded = isInstitutionMenuExpanded,
                    onInstitutionMenuExpandedChange = { isInstitutionMenuExpanded = it },
                    isSubmitting = isSubmitting,
                    debitDigitsValid = debitDigitsError == null,
                    unavailableWalletProviders = unavailableWalletProviders,
                    debitDigitsField = {
                        when (account.type) {
                            AccountType.DIGITAL_WALLET -> if (selectedPreset?.requiresCardLastFour == true) {
                                    CalmEmeraldLastFourDigitsCard(
                                        lastFourDigits = walletDigits,
                                        onLastFourDigitsChange = { walletDigits = it; walletDigitsError = null },
                                        isError = walletDigitsError != null,
                                        errorMessage = walletDigitsError,
                                    )
                            }
                            AccountType.SAVINGS, AccountType.BANK -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AddFormLabel("Últimos 4 dígitos", isError = debitDigitsError != null)
                                    AddFormTextField(value = debitDigits, modifier = Modifier.testTag("edit_debit_digits"), onValueChange = { value ->
                                        debitDigits = value.filter { c -> FinancialCard.isAsciiDigit(c) }.take(4)
                                        debitDigitsError = if (debitDigits.isNotEmpty() && !FinancialCard.isValidLastFourDigits(debitDigits)) "Deben ser exactamente 4 números" else null
                                    }, placeholder = "Últimos 4 dígitos", keyboardType = KeyboardType.Number,
                                        errorMessage = debitDigitsError, hint = "Solo se guardan los últimos 4 dígitos.")
                                    // The network of an existing card cannot be changed here; only new cards pick one.
                                    if (linkedDebitCard == null) AddFormLabel("Red de la tarjeta")
                                    if (linkedDebitCard == null) Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val currentNet = selectedDebitNetwork ?: defaultDebitNetwork
                                        FilterChip(
                                            selected = currentNet == CardNetwork.VISA,
                                            onClick = { selectedDebitNetwork = CardNetwork.VISA },
                                            label = { Text("Visa") },
                                        )
                                        FilterChip(
                                            selected = currentNet == CardNetwork.MASTERCARD,
                                            onClick = { selectedDebitNetwork = CardNetwork.MASTERCARD },
                                            label = { Text("Mastercard") },
                                        )
                                    }
                                }
                            }
                            else -> Unit
                        }
                    },
                    onSave = {
                        if (alias.isBlank() && account.type != AccountType.TRANSPORT_CARD) {
                            aliasError = "Escribe un alias para identificar la cuenta."
                        } else if (aliasNeedsCardSafetyCheck(account.type, selectedPreset?.requiresCardLastFour == true, linkedDebitCard != null, debitDigits) &&
                            com.kipu.app.feature.accounts.domain.model.Card.isForbiddenSensitiveCardInput(alias)) {
                            aliasError = "No ingreses el número completo de la tarjeta ni el CVV."
                        } else if (selectedPreset?.requiresCardLastFour == true) {
                            if (FinancialCard.isValidLastFourDigits(walletDigits)) {
                                onSaveWalletAppearance(alias.trim(), selectedPreset, walletDigits)
                            } else {
                                walletDigitsError = "Deben ser exactamente 4 números"
                            }
                        } else if ((linkedDebitCard != null || debitDigits.isNotEmpty()) && !FinancialCard.isValidLastFourDigits(debitDigits)) {
                            debitDigitsError = "Deben ser exactamente 4 números"
                        } else if ((account.type == AccountType.SAVINGS || account.type == AccountType.BANK) &&
                            debitDigits.isNotEmpty() && (debitDigits != linkedDebitCard?.lastFourDigits)) {
                            // Only a new or changed card identity needs the combined command; plain edits keep the appearance path.
                            onSaveDebitIdentity(alias.trim(), selectedPreset, linkedDebitCard, debitDigits, selectedDebitNetwork ?: defaultDebitNetwork)
                        } else {
                            onSaveAppearance(alias.trim().ifBlank { selectedPreset?.defaultName ?: account.alias }, selectedPreset)
                        }
                    },
                )

            }
        }
    }

    if (showArchiveConfirmation) {
        ArchiveInstrumentSheet(
            name = title,
            identity = {
                if (account != null) {
                    AccountIdentityIcon(account, size = 36.dp)
                } else {
                    BrandLogo(brand = KipuBrand.from(card?.issuer), fallbackName = card?.issuer ?: title, contentDescription = null, size = 36.dp)
                }
            },
            balance = currentBalance,
            affiliatedWallets = affiliatedWallets,
            onTransfer = onTransferBalance?.let { transfer ->
                { showArchiveConfirmation = false; transfer() }
            },
            onArchive = {
                showArchiveConfirmation = false
                onArchive()
            },
            onDelete = {
                showArchiveConfirmation = false
                onRequestDelete()
            },
            onDismiss = { showArchiveConfirmation = false },
        )
    }

    if (showReactivateConfirmation) {
        AlertDialog(
            onDismissRequest = { showReactivateConfirmation = false },
            title = { Text("¿Reactivar ${if (card == null) "la cuenta" else "la tarjeta"}?") },
            text = {
                Text("Se reactivará y conservará su historial. Puede requerir un cupo disponible.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showReactivateConfirmation = false
                    onReactivate()
                }) { Text("Reactivar") }
            },
            dismissButton = {
                TextButton(onClick = { showReactivateConfirmation = false }) { Text("Cancelar") }
            },
        )
    }

    if (showBalanceAdjustment && adjustmentAccount != null && currentBalance != null && effectiveOpeningMinor != null) {
        CurrentBalanceAdjustmentSheet(
            accountAlias = adjustmentAccount.alias.takeIf { account?.linkedAccountId != null || card is DebitCard },
            currentBalance = currentBalance,
            effectiveOpeningMinor = effectiveOpeningMinor,
            onDismiss = { showBalanceAdjustment = false },
            onConfirm = { correctedOpening ->
                showBalanceAdjustment = false
                onCorrectOpeningBalance(correctedOpening)
            },
        )
    }
}

@Composable
private fun displayCreditLimit(card: CreditCard): String =
    if (LocalBalanceMasked.current) MASKED_AMOUNT else formatMinorUnits(card.creditLimitMinorUnits)

@Composable
private fun CreditCardLimitArtLine(card: CreditCard, cardForeground: Color, label: String) {
    val isMasked = LocalBalanceMasked.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label: ${card.currency.name} ",
            style = MaterialTheme.typography.labelSmall,
            color = cardForeground.copy(alpha = 0.75f),
        )
        MoneyText(
            amount = formatMinorUnits(card.creditLimitMinorUnits),
            isMasked = isMasked,
            style = MaterialTheme.typography.labelSmall,
            color = cardForeground.copy(alpha = 0.75f),
        )
    }
}

@Composable
internal fun Kibo3DCreditCard(
    card: CreditCard,
    modifier: Modifier = Modifier,
) {
    var isFlipped by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotionEnabled()
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = KipuMotionTokens.SlowMillis, easing = FastOutSlowInEasing)
        },
        label = "kibo3DCardRotationY",
    )

    val stylePreset = remember(card.stylePresetId, card.issuer, card.alias) {
        CardStylePresets.byId(card.stylePresetId)
            ?: CardStylePresets.forProduct(card.issuer, card.alias.orEmpty())
            ?: CardStylePresets.forInstitution(card.issuer, CardStyleType.CREDIT)
                .firstOrNull { it.network.equals(card.network.name, ignoreCase = true) }
            ?: CardStylePresets.forInstitution(card.issuer, CardStyleType.CREDIT).firstOrNull()
            ?: CardStylePresets.genericCreditStyle
    }

    val isBcpVisa = card.issuer.contains("BCP", ignoreCase = true) && card.network.name == "VISA"
    val cardBrush = if (isBcpVisa) {
        Brush.linearGradient(listOf(Color(0xFF0B1F33), Color(0xFF081826)))
    } else {
        stylePreset.gradientBrush
    }
    val cardForeground = if (isBcpVisa) Color.White else stylePreset.textColor
    val cardAccent = if (isBcpVisa) Color(0xFFD4AF37) else stylePreset.accentColor
    val networkDisplay = if (card.network.name == "VISA") {
        "VISA ${stylePreset.tierLabel.uppercase(Locale.forLanguageTag("es-PE"))}"
    } else {
        card.network.name
    }
    val art = remember(stylePreset.id) { CardArtCatalog.forPreset(stylePreset.id) }
    val shape = RoundedCornerShape(if (art != null) 14.dp else 16.dp)

    val accessibleDescription = if (!isFlipped) {
        "Tarjeta de crédito ${card.alias ?: card.issuer} ${card.network}, últimos dígitos ${card.lastFourDigits}, ${FinancialTerminology.TOTAL_CREDIT_LINE.lowercase()} ${card.currency.name} ${displayCreditLimit(card)}. Toca para ver el reverso financiero."
    } else {
        "Reverso de tarjeta de crédito, día de corte ${card.billingDay}, día de pago ${card.dueDay}. Toca para volver al frente."
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (art != null) Modifier else Modifier.height(204.dp))
                .graphicsLayer {
                    this.rotationY = rotation
                    this.cameraDistance = 12f * density
                }
                .clickable { isFlipped = !isFlipped }
                .semantics {
                    role = Role.Button
                    contentDescription = accessibleDescription
                },
        ) {
            if (art != null) {
                if (rotation <= 90f) {
                    CardArtFace(art = art, back = false, lastFourDigits = card.lastFourDigits)
                } else {
                    Box(Modifier.graphicsLayer { rotationY = 180f }) {
                        CardArtFace(
                            art = art,
                            back = true,
                            lastFourDigits = card.lastFourDigits,
                            backInfo = { CardArtBillingCycleInfo(card = card) },
                        )
                    }
                }
            } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(cardBrush),
            ) {
                // Background subtle metallic decorative canvas
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = stylePreset.accentColor.copy(alpha = 0.15f),
                        radius = size.minDimension * 0.45f,
                        center = Offset(size.width * 0.85f, size.height * 0.15f),
                    )
                    drawCircle(
                        color = stylePreset.accentColor.copy(alpha = 0.08f),
                        radius = size.minDimension * 0.70f,
                        center = Offset(size.width * 0.90f, size.height * 0.10f),
                    )
                }

                if (rotation <= 90f) {
                    CreditCardFrontContent(
                        card = card,
                        cardForeground = cardForeground,
                        accentColor = cardAccent,
                        networkDisplay = networkDisplay,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f },
                    ) {
                        CreditCardBackContent(
                            card = card,
                            cardForeground = cardForeground,
                            accentColor = cardAccent,
                        )
                    }
                }
            }
            }
        }

        // Toca la tarjeta para voltear
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { isFlipped = !isFlipped }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (isFlipped) "Toca la tarjeta para ver el frente" else "Toca la tarjeta para voltear",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Billing-cycle info drawn over the illustrated reverse; the plastic itself stays free of financial data. */
@Composable
private fun CardArtBillingCycleInfo(card: CreditCard) {
    Surface(
        color = Color.Black.copy(alpha = 0.38f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "CICLO DE FACTURACIÓN",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFBBF24),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Día de corte: Día ${card.billingDay} de cada mes",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.92f),
                )
                Text(
                    text = "Pago: Día ${card.dueDay}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
            Text(
                text = "Ajuste automático al último día en meses cortos.",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun CreditCardFrontContent(
    card: CreditCard,
    cardForeground: Color,
    accentColor: Color,
    networkDisplay: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top row: Chip EMV + Contactless on left, Issuer badge on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Gold EMV Chip
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 26.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFE5C07B), Color(0xFFD19A66), Color(0xFFE5C07B)),
                            ),
                        )
                        .padding(3.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawLine(
                            color = Color(0xFF7A5813),
                            start = Offset(size.width * 0.5f, 0f),
                            end = Offset(size.width * 0.5f, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                        drawLine(
                            color = Color(0xFF7A5813),
                            start = Offset(0f, size.height * 0.5f),
                            end = Offset(size.width, size.height * 0.5f),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }
                // Contactless wave symbol
                Text(
                    text = ")))",
                    color = cardForeground.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Issuer Badge / Pill
            Surface(
                color = Color.Black.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, cardForeground.copy(alpha = 0.2f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = card.issuer.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cardForeground,
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(accentColor),
                    )
                }
            }
        }

        // Middle: Alias / Product Name + Total Limit
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = (card.alias ?: "${card.issuer} ${card.network}").uppercase(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = cardForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CreditCardLimitArtLine(card, cardForeground, FinancialTerminology.TOTAL_CREDIT_LINE.uppercase())
        }

        // Bottom row: Masked Digits + Network
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "•••• •••• •••• ${card.lastFourDigits}",
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = cardForeground,
                )
                Text(
                    text = "CORTE: Día %02d   PAGO: Día %02d".format(card.billingDay, card.dueDay),
                    style = MaterialTheme.typography.labelSmall,
                    color = cardForeground.copy(alpha = 0.70f),
                )
            }

            Text(
                text = networkDisplay,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = cardForeground,
            )
        }
    }
}

@Composable
private fun CreditCardBackContent(
    card: CreditCard,
    cardForeground: Color,
    accentColor: Color,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Magnetic band at top
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .height(38.dp)
                .background(Color(0xFF111111)),
        )

        // Middle: Signature panel + Cycle info
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // White signature band with masked digits (NO CVV!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.90f))
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "•••• ${card.lastFourDigits}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                )
            }

            // Billing Cycle details (Reverso con ciclo)
            Surface(
                color = Color.Black.copy(alpha = 0.35f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, cardForeground.copy(alpha = 0.15f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "CICLO DE FACTURACIÓN",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Día de corte: Día ${card.billingDay} de cada mes",
                            style = MaterialTheme.typography.bodySmall,
                            color = cardForeground.copy(alpha = 0.90f),
                        )
                        Text(
                            text = "Pago: Día ${card.dueDay}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cardForeground.copy(alpha = 0.90f),
                        )
                    }
                    Text(
                        text = "Ajuste automático al último día en meses cortos.",
                        style = MaterialTheme.typography.labelSmall,
                        color = cardForeground.copy(alpha = 0.65f),
                    )
                }
            }
        }

        // Bottom: Issuer & Network
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${card.issuer} • ${card.network}",
                style = MaterialTheme.typography.labelSmall,
                color = cardForeground.copy(alpha = 0.70f),
            )
            CreditCardLimitArtLine(card, cardForeground, FinancialTerminology.TOTAL_CREDIT_LINE)
        }
    }
}

@Composable
private fun CreditCardPeriodPanel(
    card: CreditCard,
    summary: CreditCardWithSummary?,
    modifier: Modifier = Modifier,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val resolvedSummary = summary // an unobserved archived debt is never shown as zero
    if (resolvedSummary == null) {
        Text("Sin datos del resumen de la tarjeta", modifier = modifier.fillMaxWidth())
        return
    }
    val debt = resolvedSummary.debt
    val available = resolvedSummary.availableCredit
    val utilization = resolvedSummary.utilizationPercentage

    if (card.isArchived) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header: ESTADO FINAL AL ARCHIVAR + Badge Solo lectura
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline),
                        )
                        Text(
                            text = "ESTADO FINAL AL ARCHIVAR",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "Solo lectura",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                // Two columns: Deuda pendiente + Crédito disponible
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Deuda pendiente",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MoneyText(
                            money = debt,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (debt.minorUnits > 0L) emeraldColors.expenseText else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (debt.minorUnits > 0L) "Pendiente de regularización" else "Sin deuda pendiente",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Crédito disponible",
                            modifier = Modifier.semantics { contentDescription = FinancialTerminology.AVAILABLE_CREDIT_NOT_OWN_MONEY },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MoneyText(
                            money = available,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Subcard: Ciclos congelados
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Ciclos congelados",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "No hay pagos pendientes ni cortes activos programados.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Info banner
                Text(
                    text = "Esta tarjeta fue archivada. Su historial de movimientos se conserva intacto, pero no se pueden registrar nuevos consumos ni simulaciones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val nextBilling = remember(card.billingDay) { CreditCalculations.calculateNextDate(card.billingDay) }
    val nextDue = remember(card.dueDay) { CreditCalculations.calculateNextDate(card.dueDay) }
    val now = remember { LocalDate.now() }
    val daysUntilBilling = remember(nextBilling, now) {
        ChronoUnit.DAYS.between(now, nextBilling).coerceAtLeast(0)
    }
    val daysUntilDue = remember(nextDue, now) {
        ChronoUnit.DAYS.between(now, nextDue).coerceAtLeast(0)
    }

    val isMasked = LocalBalanceMasked.current
    val compactLayout = isCompactAccountsLayout()
    val targetProgress = if (isMasked) 0f else (utilization / 100.0).toFloat().coerceIn(0f, 1f)
    val reducedMotion = rememberReducedMotionEnabled()
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(
                durationMillis = KipuMotionTokens.MediumMillis,
                easing = FastOutSlowInEasing,
            )
        },
        label = "creditUtilizationProgress",
    )

    val progressColorTarget = if (isMasked) {
        emeraldColors.secondaryMuted
    } else when (UsageLevel.forPercent(utilization)) {
        UsageLevel.EXCEEDED, UsageLevel.NEAR_LIMIT -> emeraldColors.expenseText
        UsageLevel.ATTENTION -> emeraldColors.warningText
        UsageLevel.NORMAL -> emeraldColors.incomeText
    }
    val progressColor = animateColorAsState(
        targetValue = progressColorTarget,
        animationSpec = if (reducedMotion) snap() else tween(
            durationMillis = KipuMotionTokens.MediumMillis,
            easing = FastOutSlowInEasing,
        ),
        label = "creditDetailUtilizationColor",
    ).value

    val dueFormatter = remember {
        DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-PE"))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Dual Column Metrics: Deuda actual vs Disponible de crédito
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = if (compactLayout) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Deuda actual",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MoneyText(
                        money = debt,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (debt.minorUnits > 0L) emeraldColors.expenseText else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Facturado",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Crédito disponible",
                        modifier = Modifier.semantics { contentDescription = FinancialTerminology.AVAILABLE_CREDIT_NOT_OWN_MONEY },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MoneyText(
                        money = available,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = emeraldColors.primaryDeep,
                    )
                }
            }

            // Subcard: Fecha de pago configurada
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    maxItemsInEachRow = if (compactLayout) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(emeraldColors.pillTrack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = emeraldColors.primaryDeep,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Próximo pago",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = nextDue.format(dueFormatter),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Cierre en $daysUntilBilling días",
                                style = MaterialTheme.typography.labelSmall,
                                color = emeraldColors.incomeText,
                            )
                        }
                    }
                    Box(Modifier.weight(0.55f), contentAlignment = Alignment.CenterEnd) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (daysUntilDue <= 2) emeraldColors.expenseBg else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (daysUntilDue <= 2) emeraldColors.expenseBorder else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = if (daysUntilDue <= 2) "¡Vence en $daysUntilDue días!" else "En $daysUntilDue días",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (daysUntilDue <= 2) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (daysUntilDue <= 2) emeraldColors.expenseText else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Utilization progress bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { if (isMasked) 0f else animatedProgress },
                    color = progressColor,
                    trackColor = emeraldColors.pillTrack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .semantics {
                            if (isMasked) {
                                contentDescription = "Uso de crédito oculto"
                            }
                        },
                )
            }

            // Utilization and credit limit
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        isMasked -> "Uso oculto"
                        card.creditLimitMinorUnits == 0L -> "Uso no disponible"
                        else -> "Uso %.0f %%".format(Locale.US, utilization)
                    },
                    modifier = Modifier.semantics {
                        if (isMasked) {
                            contentDescription = "Uso oculto"
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMasked) emeraldColors.secondaryMuted else progressColor,
                )

                Text(
                    text = "Línea ${card.currency.symbol()} ${displayCreditLimit(card)}",
                    modifier = Modifier.semantics { contentDescription = FinancialTerminology.TOTAL_CREDIT_LINE },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // High utilization financial risk banner (>= 80%)
            if (!isMasked && utilization >= 80.0) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = emeraldColors.expenseBg),
                    border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = emeraldColors.expenseText,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Alerta de riesgo financiero: Consumo crítico",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = emeraldColors.expenseText,
                            )
                            Text(
                        text = "Uso de línea elevado. Revisa las condiciones de tu tarjeta.",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.expenseText,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditCardActionsSection(
    card: CreditCard,
    summary: CreditCardWithSummary?,
    isArchived: Boolean,
    isSubmitting: Boolean,
    onStartCreditPurchase: () -> Unit,
    onPayCreditCard: () -> Unit,
    onNavigateToRateCatalog: (String) -> Unit,
    onEditCreditTerms: () -> Unit,
    onArchiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onReactivateClick: () -> Unit,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val compactLayout = isCompactAccountsLayout()
    val minActionHeight = if (compactLayout) 64.dp else 48.dp

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!isArchived) {
            val hasDebt = summary == null || summary.debt.minorUnits > 0L
            if (hasDebt) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (compactLayout) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onPayCreditCard,
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                        modifier = Modifier.weight(1f).heightIn(min = minActionHeight),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pagar tarjeta", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onStartCreditPurchase,
                        enabled = !isSubmitting,
                        border = BorderStroke(1.5.dp, emeraldColors.primaryDeep),
                        modifier = Modifier.weight(1f).heightIn(min = minActionHeight),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = emeraldColors.primaryDeep,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Registrar consumo", color = emeraldColors.primaryDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = onStartCreditPurchase,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minActionHeight),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Registrar consumo", fontWeight = FontWeight.Bold)
                }
            }

            // Tasas referenciales y TEA personal with badge
            OutlinedButton(
                onClick = { onNavigateToRateCatalog(card.id.value) },
                enabled = !isSubmitting,
                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minActionHeight),
                shape = RoundedCornerShape(12.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (isCompactAccountsLayout()) 1 else 2,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(emeraldColors.pillTrack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Percent,
                                contentDescription = null,
                                tint = emeraldColors.primaryDeep,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = "Tasas referenciales y TEA personal",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (card.personalTeaBps != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = emeraldColors.incomeBg,
                            border = BorderStroke(1.dp, emeraldColors.incomeBorder),
                        ) {
                            Text(
                                text = "${"%.1f".format(card.personalTeaBps / 100.0)}% TEA >",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = emeraldColors.incomeText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else {
                        Text(
                            text = ">",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onEditCreditTerms,
                enabled = !isSubmitting,
                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                modifier = Modifier.fillMaxWidth().heightIn(min = minActionHeight),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        "Editar línea total de crédito, ciclo y fechas",
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            OutlinedButton(
                onClick = onArchiveClick,
                enabled = !isSubmitting,
                border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minActionHeight),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Archive,
                        contentDescription = null,
                        tint = emeraldColors.expenseText,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Archivar tarjeta", color = emeraldColors.expenseText, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            Button(
                onClick = onReactivateClick,
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minActionHeight),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Reactivar tarjeta", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onDeleteClick,
                enabled = !isSubmitting,
                border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minActionHeight),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteForever,
                    contentDescription = null,
                    tint = emeraldColors.expenseText,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Eliminar tarjeta", color = emeraldColors.expenseText, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CreditCardMovementsSection(
    movements: List<CardMovementDisplay>,
    cycleConfiguration: com.kipu.app.core.finance.domain.BillingCycleConfiguration,
    modifier: Modifier = Modifier,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    var showAllMovements by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedTypeFilter by remember { mutableStateOf("ALL") } // "ALL", "PURCHASES", "PAYMENTS"
    var selectedPeriodFilter by remember { mutableStateOf("ALL") } // "ALL", "CYCLE"

    val activeFilterCount = (if (selectedTypeFilter != "ALL") 1 else 0) + (if (selectedPeriodFilter != "ALL") 1 else 0)
    val compactLayout = isCompactAccountsLayout()

    val dateFormatter = remember {
        com.kipu.app.ui.component.kipuDateFormatter("dd MMM yyyy, HH:mm")
            .withZone(ZoneId.systemDefault())
    }

    val today = java.time.LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)
    val filteredMovements = remember(movements, selectedTypeFilter, selectedPeriodFilter, cycleConfiguration, today) {
        val cycle = currentCardCycle(cycleConfiguration, today)
        movements.filter { item ->
            val m = item.movement
            val matchesType = when (selectedTypeFilter) {
                "PURCHASES" -> m.kind == MovementKind.CREDIT_PURCHASE
                "PAYMENTS" -> m.kind == MovementKind.CARD_PAYMENT_LIABILITY || m.kind == MovementKind.CARD_PAYMENT_CASH
                else -> true
            }
            val matchesPeriod = when (selectedPeriodFilter) {
                "CYCLE" -> m.effectiveAt.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate() in cycle.consumptionStartDate..cycle.consumptionEndDate
                else -> true
            }
            matchesType && matchesPeriod
        }.sortedByDescending { it.movement.effectiveAt }
    }
    val clearAllMovementFilters = {
        selectedTypeFilter = "ALL"
        selectedPeriodFilter = "ALL"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val filterButton: @Composable () -> Unit = {
            Surface(
                onClick = { showFilterSheet = true },
                shape = RoundedCornerShape(8.dp),
                color = if (activeFilterCount > 0) emeraldColors.pillTrack else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (activeFilterCount > 0) emeraldColors.primaryDeep else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Filtrar",
                        tint = if (activeFilterCount > 0) emeraldColors.primaryDeep else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (activeFilterCount > 0) "Filtros ($activeFilterCount)" else "Filtrar",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (activeFilterCount > 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeFilterCount > 0) emeraldColors.primaryDeep else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (compactLayout) 1 else 2,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Movimientos de la tarjeta",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    shape = CircleShape,
                    color = emeraldColors.pillTrack,
                ) {
                    Text(
                        text = "${filteredMovements.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = emeraldColors.primaryDeep,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Box(Modifier.weight(0.55f), contentAlignment = Alignment.CenterEnd) {
                filterButton()
            }
        }

        // Active filter chips row if filters are active
        if (activeFilterCount > 0) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedTypeFilter != "ALL") {
                    AssistChip(
                        onClick = { selectedTypeFilter = "ALL" },
                        label = {
                            Text(
                                if (selectedTypeFilter == "PURCHASES") "Compras" else "Pagos",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = "Remover", modifier = Modifier.size(14.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(containerColor = emeraldColors.pillTrack),
                    )
                }
                if (selectedPeriodFilter != "ALL") {
                    AssistChip(
                        onClick = { selectedPeriodFilter = "ALL" },
                        label = {
                            Text(
                                "Ciclo actual",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = "Remover", modifier = Modifier.size(14.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(containerColor = emeraldColors.pillTrack),
                    )
                }
                if (filteredMovements.isNotEmpty()) {
                    TextButton(
                        onClick = clearAllMovementFilters,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text("Limpiar", style = MaterialTheme.typography.labelSmall, color = emeraldColors.primaryDeep)
                    }
                }
            }
        }

        if (filteredMovements.isEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(emeraldColors.pillTrack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = emeraldColors.primaryDeep,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        text = if (activeFilterCount > 0) "Sin movimientos con estos filtros" else "Sin consumos en el ciclo",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (activeFilterCount > 0) "Sin movimientos con estos filtros." else "No has registrado compras ni pagos con esta tarjeta este mes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    if (activeFilterCount > 0) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = clearAllMovementFilters,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Restablecer filtros")
                        }
                    }
                }
            }
        } else {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    filteredMovements.take(4).forEachIndexed { index, movement ->
                        CreditCardMovementRow(movement, dateFormatter, emeraldColors)
                        if (index < minOf(filteredMovements.size, 4) - 1) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                    }
                    TextButton(
                        onClick = { showAllMovements = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("card_movements_view_all"),
                    ) {
                        Text("Ver todos los movimientos de la tarjeta")
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        KipuBottomSheet(
            onDismissRequest = { showFilterSheet = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Filtros de movimientos",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = { showFilterSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }

                // Section: Tipo de movimiento
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tipo de movimiento",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedTypeFilter == "ALL",
                            onClick = { selectedTypeFilter = "ALL" },
                            label = { Text("Todos") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = emeraldColors.pillTrack,
                                selectedLabelColor = emeraldColors.primaryDeep,
                            ),
                        )
                        FilterChip(
                            selected = selectedTypeFilter == "PURCHASES",
                            onClick = { selectedTypeFilter = "PURCHASES" },
                            label = { Text("Compras") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = emeraldColors.pillTrack,
                                selectedLabelColor = emeraldColors.primaryDeep,
                            ),
                        )
                        FilterChip(
                            selected = selectedTypeFilter == "PAYMENTS",
                            onClick = { selectedTypeFilter = "PAYMENTS" },
                            label = { Text("Pagos") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = emeraldColors.pillTrack,
                                selectedLabelColor = emeraldColors.primaryDeep,
                            ),
                        )
                    }
                }

                // Section: Período
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Período",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedPeriodFilter == "ALL",
                            onClick = { selectedPeriodFilter = "ALL" },
                            label = { Text("Histórico completo") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = emeraldColors.pillTrack,
                                selectedLabelColor = emeraldColors.primaryDeep,
                            ),
                        )
                        FilterChip(
                            selected = selectedPeriodFilter == "CYCLE",
                            onClick = { selectedPeriodFilter = "CYCLE" },
                            label = { Text("Ciclo actual (30 días)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = emeraldColors.pillTrack,
                                selectedLabelColor = emeraldColors.primaryDeep,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            clearAllMovementFilters()
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Restablecer")
                    }
                    Button(
                        onClick = { showFilterSheet = false },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                    ) {
                        Text("Aplicar filtros", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (showAllMovements) {
        KipuBottomSheet(
            onDismissRequest = { showAllMovements = false },
            header = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Movimientos de la tarjeta (${filteredMovements.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { showAllMovements = false },
                        modifier = Modifier.size(48.dp).testTag("card_movements_close"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar movimientos")
                    }
                }
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
            ) {
                items(items = filteredMovements, key = { it.movement.id.value }) { movement ->
                    CreditCardMovementRow(movement, dateFormatter, emeraldColors)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun CreditCardMovementRow(
    display: CardMovementDisplay,
    dateFormatter: DateTimeFormatter,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
) {
    val movement = display.movement
    val isPayment = movement.kind == MovementKind.CARD_PAYMENT_LIABILITY || movement.kind == MovementKind.CARD_PAYMENT_CASH
    val isNegative = movement.kind == MovementKind.CREDIT_PURCHASE

    val (icon, iconTint, boxBg) = when (movement.kind) {
        MovementKind.CARD_PAYMENT_LIABILITY, MovementKind.CARD_PAYMENT_CASH ->
            Triple(Icons.Rounded.Payments, emeraldColors.incomeText, emeraldColors.incomeBg)
        MovementKind.CREDIT_PURCHASE ->
            Triple(Icons.Rounded.CreditCard, emeraldColors.expenseText, emeraldColors.expenseBg)
        MovementKind.ADJUSTMENT ->
            Triple(Icons.Rounded.Refresh, emeraldColors.secondaryMuted, emeraldColors.pillTrack)
        MovementKind.REVERSAL ->
            Triple(Icons.Rounded.Refresh, emeraldColors.expenseText, emeraldColors.expenseBg)
        MovementKind.OPENING ->
            Triple(Icons.Rounded.AccountBalance, emeraldColors.primaryDeep, emeraldColors.pillTrack)
    }

    val merchantLogoKey = display.merchantLogoKey
    val merchantDrawableId = MerchantLogoDrawables.resolve(merchantLogoKey)
    val remoteMerchantLogoUrl = display.merchantLogoUrl
    val categoryIcon = if (movement.kind == MovementKind.CREDIT_PURCHASE) {
        display.categoryIcon?.takeIf(String::isNotBlank)
    } else {
        null
    }
    val avatarPresentation = movementAvatarPresentation(
        merchantAvatarAllowed = movement.kind == MovementKind.CREDIT_PURCHASE,
        merchantName = display.merchantName,
        hasUsableMerchantLogo = merchantDrawableId != 0 || remoteMerchantLogoUrl != null || display.merchantLogoDarkUrl != null,
        hasLinkedMerchant = display.merchantId != null,
        categoryIcon = categoryIcon,
    )
    val showMerchantAvatar = avatarPresentation == MovementAvatarPresentation.MERCHANT_AVATAR ||
        avatarPresentation == MovementAvatarPresentation.MERCHANT_INITIALS

    val title = when (movement.kind) {
        MovementKind.CARD_PAYMENT_LIABILITY, MovementKind.CARD_PAYMENT_CASH -> "Pago Tarjeta de Crédito"
        MovementKind.CREDIT_PURCHASE -> display.merchantName?.takeIf { it.isNotBlank() } ?: "Consumo con tarjeta"
        MovementKind.ADJUSTMENT -> "Ajuste de crédito"
        MovementKind.REVERSAL -> "Reverso de movimiento"
        MovementKind.OPENING -> "Apertura"
    }

    val badgeText = cardMovementBadgeText(display)

    val formattedDate = remember(movement.effectiveAt) { dateFormatter.format(movement.effectiveAt) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (showMerchantAvatar) Color.Transparent else boxBg,
            modifier = Modifier.size(42.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when (avatarPresentation) {
                    MovementAvatarPresentation.MERCHANT_AVATAR -> MerchantAvatar(
                        drawableId = merchantDrawableId,
                        remoteLogoUrl = remoteMerchantLogoUrl,
                        remoteDarkLogoUrl = display.merchantLogoDarkUrl,
                        profile = getMerchantVisualProfile(
                            display.merchantName?.takeIf(String::isNotBlank) ?: "Comercio",
                            display.merchantBrandColor,
                        ),
                        size = 42.dp,
                    )
                    MovementAvatarPresentation.MERCHANT_INITIALS -> MerchantAvatar(
                        drawableId = 0,
                        remoteLogoUrl = null,
                        profile = getMerchantVisualProfile(display.merchantName.orEmpty(), display.merchantBrandColor),
                        size = 42.dp,
                    )
                    MovementAvatarPresentation.CATEGORY_ICON -> MovementCategoryIconAvatar(
                        iconKey = categoryIcon.orEmpty(),
                        background = boxBg,
                        tint = iconTint,
                        shape = RoundedCornerShape(12.dp),
                        size = 42.dp,
                        iconSize = 22.dp,
                    )
                    // Card movements never carry a wallet channel here.
                    MovementAvatarPresentation.WALLET_LOGO,
                    MovementAvatarPresentation.TYPE_ICON -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (movement.status == com.kipu.app.core.finance.domain.model.MovementStatus.REJECTED) com.kipu.app.ui.component.UnsyncedNotice(compact = true)
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = emeraldColors.secondaryMuted,
                )
                if (display.statementHistorical && movement.kind == MovementKind.CREDIT_PURCHASE) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = "Histórico",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                if (badgeText != null) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }

        MoneyText(
            amount = "${if (isNegative) "-" else if (isPayment) "+" else ""}${formatMinorUnits(kotlin.math.abs(movement.amountMinorUnits))}",
            currencySymbol = movement.currency.symbol(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (isPayment) emeraldColors.incomeText else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun InstrumentSummary(
    account: Account?,
    card: FinancialCard?,
    currentBalance: Money?,
    creditCardSummary: CreditCardWithSummary?,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = account?.let { it.type.toDetailLabel() } ?: card?.let {
                    if (it is CreditCard) "Tarjeta de crédito" else "Tarjeta de débito"
                }.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = account?.currency?.name ?: card?.currency?.name.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
            if (account != null) {
                if (account.isArchived) {
                    Text("Saldo inicial registrado", style = MaterialTheme.typography.labelMedium)
                    MoneyText(money = account.initialBalance, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                } else if (currentBalance != null) {
                    Text("Saldo actual", style = MaterialTheme.typography.labelMedium)
                    MoneyText(money = currentBalance, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            creditCardSummary?.let { summary ->
                Text("Deuda actual", style = MaterialTheme.typography.labelMedium)
                MoneyText(
                    money = summary.debt,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (summary.debt.minorUnits > 0L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text("Crédito disponible", style = MaterialTheme.typography.labelMedium)
                MoneyText(money = summary.availableCredit, style = MaterialTheme.typography.titleMedium)
            }
            card?.let { target ->
                Text("${target.issuer} • ${target.network} •••• ${target.lastFourDigits}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun AccountType.toDetailLabel(): String = when (this) {
    AccountType.CASH -> "Efectivo"
    AccountType.SAVINGS -> "Cuenta de ahorros"
    AccountType.BANK -> "Cuenta corriente"
    AccountType.DIGITAL_WALLET -> "Billetera digital"
    AccountType.TRANSPORT_CARD -> "Tarjeta de transporte"
    AccountType.CREDIT_LIABILITY -> "Pasivo de tarjeta"
}

internal fun resolveCreditCardSummary(
    card: CreditCard?,
    dashboardSummaries: List<CreditCardWithSummary>,
    dashboardHasError: Boolean,
    observedDebt: Money?,
): CreditCardWithSummary? {
    if (card == null) return null
    val fromDashboard = if (dashboardHasError) null else dashboardSummaries.firstOrNull { it.card.id == card.id }
    if (fromDashboard != null) return fromDashboard
    return if (card.isArchived) {
        // An unavailable debt (still loading or failed) is not a zero debt: leave the summary unresolved.
        observedDebt?.let { card.toSummary(it) }
    } else {
        null
    }
}

internal fun cardMovementBadgeText(display: CardMovementDisplay): String? = when (display.movement.kind) {
    MovementKind.CARD_PAYMENT_LIABILITY, MovementKind.CARD_PAYMENT_CASH -> "Abono a la deuda"
    MovementKind.CREDIT_PURCHASE -> when (val count = display.installmentCount) {
        null -> null
        1 -> "1 cuota"
        else -> "$count cuotas"
    }
    else -> null
}

internal fun currentCardCycle(
    configuration: com.kipu.app.core.finance.domain.BillingCycleConfiguration,
    today: java.time.LocalDate,
): com.kipu.app.core.finance.domain.BillingCycle =
    com.kipu.app.core.finance.domain.BillingCycleCalculator.currentCycle(configuration, today)

/**
 * The PAN/CVV-like alias guard mirrors the Card constructor, so it only applies when a card is created or
 * registered (wallet card digits, debit card digits or an existing card); a plain account name such as "2026" is allowed.
 */
internal fun aliasNeedsCardSafetyCheck(
    type: AccountType,
    presetRequiresCardDigits: Boolean,
    hasLinkedDebitCard: Boolean,
    debitDigits: String,
): Boolean = presetRequiresCardDigits || type == AccountType.CREDIT_LIABILITY ||
    ((type == AccountType.SAVINGS || type == AccountType.BANK) && (hasLinkedDebitCard || debitDigits.isNotEmpty()))
