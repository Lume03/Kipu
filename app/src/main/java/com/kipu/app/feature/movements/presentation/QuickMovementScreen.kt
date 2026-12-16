package com.kipu.app.feature.movements.presentation

import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ArrowUpward
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.KipuOfflineBanner
import com.kipu.app.ui.component.rememberNetworkOffline
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.ContentCopy
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.MoneyText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.feature.movements.presentation.components.CalmEmeraldSelectionRow
import com.kipu.app.feature.movements.presentation.components.MerchantSelectionRow
import com.kipu.app.feature.movements.presentation.components.CategorySelectionRow
import com.kipu.app.R
import com.kipu.app.feature.categories.presentation.components.MerchantPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.categories.presentation.components.MerchantDiscoveryViewModel
import com.kipu.app.feature.categories.presentation.components.rememberMerchantDiscovery
import com.kipu.app.feature.movements.presentation.components.RememberToggleRow
import com.kipu.app.feature.accounts.presentation.components.CreditPurchaseDraft
import com.kipu.app.feature.accounts.presentation.components.CreditPurchaseTermsSection
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.ui.component.KipuDatePickerDialog
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatShortSpanishDate
import com.kipu.app.ui.component.formatMoney
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.component.toDisplay
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.KipuMotionTokens
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun QuickMovementTextScreen(
    viewModel: TextMovementViewModel, startWithVoice: Boolean, onClose: () -> Unit, onForm: () -> Unit,
    onActionForm: (ActionProposal.Draft, String) -> Unit,
) {
    TextMovementScreen(viewModel, startWithVoice, onClose, onForm, onActionForm)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMovementBottomSheet(
    onDismissRequest: () -> Unit,
    onMessage: (String) -> Unit = {},
    onSaved: (MovementType) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: QuickMovementViewModel = hiltViewModel(),
    merchantPickerViewModel: MerchantPickerViewModel = hiltViewModel(),
    merchantDiscoveryViewModel: MerchantDiscoveryViewModel = hiltViewModel(),
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    onNavigateToNewAccount: () -> Unit = {},
    mostUsedAccountId: String? = null,
    recurrenceViewModel: com.kipu.app.feature.recurrences.presentation.RecurrencePresentationViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val merchantPickerState by merchantPickerViewModel.uiState.collectAsStateWithLifecycle()
    val merchantDiscovery = rememberMerchantDiscovery(merchantDiscoveryViewModel)
    var showMerchantPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    val emeraldColors = rememberCalmEmeraldColors()
    var createRecurrence by rememberSaveable { mutableStateOf(false) }
    var recurrenceSource by remember { mutableStateOf<com.kipu.app.feature.movements.domain.model.TransactionItem?>(null) }
    val recurrenceState by recurrenceViewModel.state.collectAsStateWithLifecycle()
    var recurrenceFallbackDraft by remember { mutableStateOf<com.kipu.app.feature.recurrences.domain.RecurrenceDraft?>(null) }
    var completedMovementType by remember { mutableStateOf<MovementType?>(null) }
    val currentMerchant by androidx.compose.runtime.rememberUpdatedState(merchantPickerState.selectedMerchant)
    val closeSheet = {
        completedMovementType?.let { onSaved(it) }
        completedMovementType = null
        onDismissRequest()
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshAutomaticTime()
                kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is QuickMovementUiEvent.TransactionSaved -> {
                    onMessage(event.message)
                    if (event.recurrenceSource != null) {
                        recurrenceViewModel.clearSavedRule()
                        completedMovementType = event.movementType
                        if (event.recurrenceDraft != null) {
                            val error = recurrenceViewModel.createAndAwait(event.recurrenceDraft, event.recurrenceSource.transaction.userId)
                            viewModel.onRecurrenceFinished()
                            if (error == null) { onSaved(event.movementType); onDismissRequest(); return@collect }
                            recurrenceFallbackDraft = event.recurrenceDraft
                        }
                        val merchant = currentMerchant?.takeIf { it.id.value == event.recurrenceSource.transaction.merchantId }
                        recurrenceSource = event.recurrenceSource.copy(
                            merchantLogoKey = merchant?.logoKey, merchantLogoUrl = merchant?.logoUrl,
                            merchantLogoDarkUrl = merchant?.logoDarkUrl, merchantBrandColor = merchant?.brandColor,
                        )
                    } else { onSaved(event.movementType); onDismissRequest() }
                }
                is QuickMovementUiEvent.ShowMessage -> onMessage(event.message)
            }
        }
    }

    LaunchedEffect(recurrenceState.savedRule, createRecurrence) {
        if (createRecurrence && recurrenceState.savedRule != null) {
            onMessage("Recurrencia guardada")
            recurrenceViewModel.clearSavedRule()
            onDismissRequest()
        }
    }

    KipuBottomSheet(
        onDismissRequest = closeSheet,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = emeraldColors.surfaceCard,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        },
        modifier = modifier.testTag("quick_movement_sheet"),
    ) {
        val source = recurrenceSource
        if (source != null || createRecurrence) {
            com.kipu.app.feature.recurrences.presentation.RecurrenceRegistrationScreen(
                source = source, onDismiss = { if (createRecurrence) createRecurrence = false else closeSheet() },
                onCreate = { draft -> recurrenceViewModel.create(draft, source?.transaction?.userId) },
                initialDraft = recurrenceFallbackDraft ?: if (createRecurrence) uiState.toSubscriptionDraft() else null,
                formOptions = viewModel,
                isSaving = recurrenceState.isSaving, saveError = recurrenceState.errorMessage,
                savedRule = recurrenceState.savedRule,
            )
        } else QuickMovementContent(
            uiState = uiState,
            onTypeSelected = viewModel::onTypeSelected,
            onAmountChanged = viewModel::onAmountChanged,
            onSourceAccountSelected = viewModel::onSourceAccountSelected,
            onSourceCardSelected = viewModel::onSourceCardSelected,
            onDestinationAccountSelected = viewModel::onDestinationAccountSelected,
            onDestinationCardSelected = viewModel::onDestinationCardSelected,
            onApplicationSelected = viewModel::onApplicationSelected,
            onDebtInstallmentSelected = viewModel::onDebtInstallmentSelected,
            onDebtInterestChanged = viewModel::onDebtInterestChanged,
            onCategorySelected = viewModel::onCategorySelected,
            onRememberCategoryChanged = viewModel::onRememberCategoryChanged,
            onOpenMerchantPicker = { showMerchantPicker = true },
            onClearMerchant = {
                merchantPickerViewModel.clearSelection()
                viewModel.onMerchantCleared()
            },
            onNoteChanged = viewModel::onNoteChanged,
            onAddLineItem = viewModel::onAddLineItem,
            onChangeLineItem = viewModel::onChangeLineItem,
            onRemoveLineItem = viewModel::onRemoveLineItem,
            onOpenDatePicker = { showDatePicker = true },
            onToggleMoreDetails = viewModel::onToggleMoreDetails,
            onRegisterRecurrenceChanged = viewModel::onRegisterRecurrenceChanged,
            onRecurrenceConfigChanged = viewModel::onRecurrenceConfigChanged,
            onOpenRecurrenceForm = if (uiState.isRecurringExpenseDraft) null else {
                { recurrenceViewModel.clearSavedRule(); createRecurrence = true }
            },
            onSave = viewModel::onSave,
            onCreditPurchaseDraftChanged = viewModel::onCreditPurchaseDraftChanged,
            onClose = onDismissRequest,
            accountBalances = uiState.accountBalances,
            creditCardDebts = uiState.creditCardDebts,
            creditCardAvailableCredits = uiState.creditCardAvailableCredits,
            mostUsedAccountId = mostUsedAccountId,
            onNavigateToNewAccount = onNavigateToNewAccount,
            onCreateSubcategory = viewModel::createCategoryOrSubcategory,
            isCreatingSubcategory = uiState.isCreatingSubcategory,
            categoryCreationError = uiState.categoryCreationError,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
    }

    if (uiState.isSaving) {
        SavingMovementDialog()
    }

    if (showDatePicker) {
        val currentLocalDate = Instant.ofEpochMilli(uiState.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate()
        KipuDatePickerDialog(
            initialDate = currentLocalDate,
            onConfirm = { selectedDate ->
                val existingLocalTime = Instant.ofEpochMilli(uiState.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalTime()
                viewModel.onOccurredAtChanged(
                    selectedDate.atTime(existingLocalTime).atZone(LIMA_BUSINESS_ZONE).toInstant().toEpochMilli(),
                )
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            confirmLabel = "Listo",
            confirmColor = emeraldColors.primaryDeep,
            dismissColor = emeraldColors.secondaryMuted,
        )
    }

    if (showMerchantPicker) {
        MerchantPickerBottomSheet(
            state = merchantPickerState,
            onQueryChange = merchantPickerViewModel::onQueryChanged,
            onSelectMerchant = { merchant ->
                merchantPickerViewModel.selectMerchant(merchant)
                viewModel.onMerchantSelected(merchant)
            },
            onSetProvisionalText = { name ->
                merchantPickerViewModel.setProvisionalText(name)
                viewModel.onMerchantProvisionalText(name)
            },
            onClearSelection = {
                merchantPickerViewModel.clearSelection()
                viewModel.onMerchantCleared()
            },
            onDismiss = { showMerchantPicker = false },
            discovery = merchantDiscovery,
        )
    }

    if (uiState.showDuplicateWarning) {
        DuplicateWarningDialog(
            onConfirm = viewModel::onConfirmDuplicate,
            onDismiss = viewModel::onDismissDuplicate,
            existing = uiState.duplicateExistingTransaction,
            proposed = uiState.pendingCommandForDuplicate,
            accountAlias = { id -> uiState.availableAccounts.firstOrNull { it.id.value == id }?.alias },
            proposedMerchant = uiState.merchantName,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMovementContent(
    uiState: QuickMovementUiState,
    onTypeSelected: (MovementType) -> Unit,
    onAmountChanged: (String) -> Unit,
    onSourceAccountSelected: (String) -> Unit,
    onSourceCardSelected: (String) -> Unit,
    onDestinationAccountSelected: (String) -> Unit,
    onCategorySelected: (CategoryOption) -> Unit,
    onOpenMerchantPicker: () -> Unit,
    onClearMerchant: () -> Unit,
    onNoteChanged: (String) -> Unit,
    onOpenDatePicker: () -> Unit,
    onToggleMoreDetails: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    accountBalances: Map<String, Money>,
    creditCardDebts: Map<String, Money>,
    creditCardAvailableCredits: Map<String, Money>,
    mostUsedAccountId: String?,
    onNavigateToNewAccount: () -> Unit,
    onCreateSubcategory: suspend (String?, String, String, String, Boolean) -> Result<CategoryOption>,
    isCreatingSubcategory: Boolean,
    categoryCreationError: String?,
    modifier: Modifier = Modifier,
    onDestinationCardSelected: (String) -> Unit = {},
    onCreditPurchaseDraftChanged: (CreditPurchaseDraft) -> Unit = {},
    onRememberCategoryChanged: (Boolean) -> Unit = {},
    onRegisterRecurrenceChanged: (Boolean) -> Unit = {},
    onRecurrenceConfigChanged: (QuickRecurrenceConfig) -> Unit = {},
    onOpenRecurrenceForm: (() -> Unit)? = null,
    onApplicationSelected: (String?) -> Unit = {},
    onDebtInstallmentSelected: (String?) -> Unit = {},
    onDebtInterestChanged: (String) -> Unit = {},
    onAddLineItem: () -> Unit = {},
    onChangeLineItem: (Int, MovementLineItemInput) -> Unit = { _, _ -> },
    onRemoveLineItem: (Int) -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val emeraldColors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val animDuration = if (reducedMotion) 0 else KipuMotionTokens.SegmentMillis
    var showApplicationPicker by remember { mutableStateOf(false) }
    var showInstallmentPicker by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showSourceAccountPicker by remember { mutableStateOf(false) }
    var showDestinationAccountPicker by remember { mutableStateOf(false) }
    var sourceAccountPickerCurrency by remember { mutableStateOf<String?>(null) }
    var showOptionalFields by rememberSaveable {
        mutableStateOf(uiState.registerRecurrenceAfterSave || uiState.selectedApplicationId != null ||
            uiState.hasAssistantReceipt || uiState.merchantName.isNotBlank() || uiState.note.isNotBlank())
    }
    val offline = rememberNetworkOffline()
    val balanceMasked = LocalBalanceMasked.current
    val hasApplication = uiState.selectedApplicationId != null
    val selectedDebt = if (uiState.type != MovementType.TRANSFER) {
        uiState.availableDebts.firstOrNull { it.debtId == uiState.selectedApplicationId }
    } else null
    val isDebtExpenseLink = uiState.type == MovementType.EXPENSE && selectedDebt != null
    val installments = if (uiState.type == MovementType.EXPENSE)
        uiState.debtInstallments[uiState.selectedApplicationId].orEmpty() else emptyList()
    val selectedInstallment = installments.firstOrNull { it.installmentId == uiState.selectedDebtInstallmentId }
    val debtCurrency = selectedDebt?.currencyCode ?: uiState.currency
    val debtPrincipalMinor = com.kipu.app.feature.debts.domain.DebtAmountParser.toMinorUnits(uiState.amountText)
    val debtInterestMinor = if (selectedInstallment != null) {
        com.kipu.app.feature.debts.domain.DebtAmountParser.toNonNegativeMinorUnits(uiState.debtInterestAmount)
    } else 0L
    val debtTotalOutflowMinor = if (debtPrincipalMinor != null && debtInterestMinor != null) {
        debtPrincipalMinor + debtInterestMinor
    } else debtPrincipalMinor
    val debtPrincipalLimit = selectedInstallment?.remainingMinor ?: selectedDebt?.remainingPrincipalMinor
    val showExpenseOptions = uiState.type == MovementType.EXPENSE && !hasApplication
    val showRecurrence = showExpenseOptions && uiState.selectedSourceCardId == null
    val showNote = !hasApplication && (uiState.selectedDestinationCardId == null || uiState.isFromActionDraft)
    val applicationLabel = when (uiState.type) {
        MovementType.EXPENSE -> "Pago de deuda (opcional)"
        MovementType.INCOME -> "Cobro de préstamo (opcional)"
        MovementType.TRANSFER -> "Aporte a meta (opcional)"
    }
    val applicationName = uiState.selectedApplicationId?.let { id ->
        when (uiState.type) {
            MovementType.TRANSFER -> uiState.availableGoals.firstOrNull { it.id == id }?.name
            else -> uiState.availableDebts.firstOrNull { it.debtId == id }?.counterpartyName
        } ?: applicationLabel.substringBefore(" (")
    }

    // Separate field validation errors from general transient errors
    val fieldErrors = remember(
        uiState.amountError,
        uiState.debtInterestError,
        uiState.accountError,
        uiState.categoryError,
        uiState.destinationAccountError,
        uiState.creditPurchaseValidation,
        uiState.selectedSourceCardId,
        uiState.type,
    ) {
        listOfNotNull(
            uiState.amountError,
            uiState.debtInterestError,
            uiState.accountError,
            uiState.categoryError,
            uiState.destinationAccountError,
            uiState.creditPurchaseValidation.installmentsError.takeIf { uiState.type == MovementType.EXPENSE && uiState.selectedSourceCardId != null },
            uiState.creditPurchaseValidation.teaError.takeIf { uiState.type == MovementType.EXPENSE && uiState.selectedSourceCardId != null },
        ).distinct()
    }
    val hasFieldErrors = fieldErrors.isNotEmpty()
    val fieldErrorCount = fieldErrors.size
    val generalError = uiState.generalError
    val hasGeneralError = !generalError.isNullOrBlank()
    val bannerMessage = remember(uiState, fieldErrors) {
        quickMovementBannerMessage(uiState, fieldErrors)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 720.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.movement_register_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = emeraldColors.primaryText,
                    modifier = Modifier.weight(1f, fill = false),
                )

                if (hasFieldErrors) {
                    Surface(
                        shape = CircleShape,
                        color = emeraldColors.expenseBg,
                        border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                    ) {
                        Text(
                            text = if (fieldErrorCount == 1) "1 error" else "$fieldErrorCount errores",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = emeraldColors.expenseText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Cerrar formulario" }
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = emeraldColors.secondaryMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Active validation or error banner (only for errors not already shown inline next to their field)
        if (bannerMessage != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = emeraldColors.expenseBg,
                border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = emeraldColors.expenseText,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = bannerMessage,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = emeraldColors.expenseText,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (offline) {
                KipuOfflineBanner(message = "Puedes registrar movimientos. Se sincronizarán al recuperar la conexión.")
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val labels = listOf(
                    MovementType.EXPENSE to stringResource(R.string.movement_type_expense),
                    MovementType.INCOME to stringResource(R.string.movement_type_income),
                    MovementType.TRANSFER to stringResource(R.string.movement_type_transfer),
                ).filter { (type, _) -> !uiState.requiresCreditCard || type == MovementType.EXPENSE }
                val gap = 8.dp
                val cellWidth = (maxWidth - gap * (labels.size - 1)) / labels.size
                val textMeasurer = rememberTextMeasurer()
                val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                val density = LocalDensity.current
                val stackIcon = density.fontScale > 1.15f || labels.any { (_, label) ->
                    with(density) {
                        val labelWidth = textMeasurer.measure(label, style = labelStyle).size.width.toDp()
                        labelWidth + 36.dp > cellWidth // 16 dp icon, 4 dp gap, 16 dp horizontal padding.
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    labels.forEach { (type, label) ->
                        CalmEmeraldTypeTab(
                            type = type,
                            label = label,
                            selected = uiState.type == type,
                            onSelect = { onTypeSelected(type) },
                            stackIcon = stackIcon,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Hero Amount Card (neutral payment breakdown when an expense is linked to a debt)
            val (heroBg, heroBorder, heroText) = when {
                isDebtExpenseLink -> Triple(emeraldColors.surfaceCard, emeraldColors.borderSubtle, emeraldColors.primaryText)
                uiState.type == MovementType.EXPENSE -> Triple(emeraldColors.expenseBg, emeraldColors.expenseBorder, emeraldColors.expenseText)
                uiState.type == MovementType.INCOME -> Triple(emeraldColors.incomeBg, emeraldColors.incomeBorder, emeraldColors.incomeText)
                else -> Triple(emeraldColors.transferBg, emeraldColors.transferBorder, emeraldColors.primaryText)
            }
            val effectiveBorder = if (uiState.amountError != null || uiState.debtInterestError != null) {
                emeraldColors.expenseText
            } else heroBorder

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = heroBg),
                border = BorderStroke(1.dp, effectiveBorder),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when {
                                isDebtExpenseLink -> "TOTAL A PAGAR"
                                uiState.type == MovementType.EXPENSE -> "MONTO DEL GASTO"
                                uiState.type == MovementType.INCOME -> "MONTO DEL INGRESO"
                                else -> "MONTO A TRANSFERIR"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            ),
                            color = when {
                                isDebtExpenseLink -> emeraldColors.primaryDeep
                                uiState.type == MovementType.EXPENSE -> emeraldColors.expenseText
                                uiState.type == MovementType.INCOME -> emeraldColors.incomeText
                                else -> emeraldColors.transferBlue
                            },
                        )

                        // Segmented Currency Selector: PEN / USD
                        val hasPen = remember(uiState.availableAccounts, uiState.availableCreditCards, uiState.type) {
                            uiState.availableAccounts.any {
                                it.type != com.kipu.app.feature.accounts.domain.model.AccountType.CREDIT_LIABILITY &&
                                    it.currency.name == "PEN"
                            } ||
                                (uiState.type == MovementType.EXPENSE && uiState.availableCreditCards.any { it.currency.name == "PEN" })
                        }
                        val hasUsd = remember(uiState.availableAccounts, uiState.availableCreditCards, uiState.type) {
                            uiState.availableAccounts.any {
                                it.type != com.kipu.app.feature.accounts.domain.model.AccountType.CREDIT_LIABILITY &&
                                    it.currency.name == "USD"
                            } ||
                                (uiState.type == MovementType.EXPENSE && uiState.availableCreditCards.any { it.currency.name == "USD" })
                        }
                        val isPen = uiState.currency == "PEN"
                        val isUsd = uiState.currency == "USD"

                        if (hasPen && hasUsd && !isDebtExpenseLink) {
                            FlowRow(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(emeraldColors.pillTrack)
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                CurrencyCapsuleTab(
                                    label = "PEN (S/)",
                                    selected = isPen,
                                    onSelect = {
                                        sourceAccountPickerCurrency = "PEN"
                                        showSourceAccountPicker = true
                                    },
                                    modifier = Modifier.testTag("currency_pen"),
                                )

                                CurrencyCapsuleTab(
                                    label = "USD ($)",
                                    selected = isUsd,
                                    onSelect = {
                                        sourceAccountPickerCurrency = "USD"
                                        showSourceAccountPicker = true
                                    },
                                    modifier = Modifier.testTag("currency_usd"),
                                )
                            }
                        } else {
                            val activeCurrency = if (isDebtExpenseLink) debtCurrency else if (hasUsd) "USD" else "PEN"
                            Text(
                                text = "$activeCurrency (${currencySymbol(activeCurrency)})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = emeraldColors.secondaryMuted,
                                modifier = Modifier
                                    .testTag("currency_single_option")
                                    .semantics { contentDescription = "Moneda $activeCurrency" },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (isDebtExpenseLink) {
                        val totalText = formatMoney(debtTotalOutflowMinor ?: 0L, debtCurrency, balanceMasked)
                        val capitalText = formatMoney(debtPrincipalMinor ?: 0L, debtCurrency, balanceMasked)
                        val interestText = formatMoney(debtInterestMinor ?: 0L, debtCurrency, balanceMasked)
                        Text(
                            text = totalText,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = emeraldColors.primaryText,
                            modifier = Modifier.testTag("quick_debt_total_hero"),
                        )
                        Text(
                            text = "Capital $capitalText · Interés $interestText",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = emeraldColors.secondaryMuted,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .testTag("quick_debt_breakdown"),
                        )
                        HorizontalDivider(
                            color = emeraldColors.borderSubtle,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                        OutlinedTextField(
                            value = uiState.amountText,
                            onValueChange = onAmountChanged,
                            label = { Text("Capital") },
                            placeholder = { Text("0.00", color = emeraldColors.secondaryMuted) },
                            prefix = { Text("${currencySymbol(debtCurrency)} ", color = emeraldColors.secondaryMuted) },
                            supportingText = {
                                val error = uiState.amountError
                                if (error != null) {
                                    Text(
                                        text = error,
                                        color = emeraldColors.expenseText,
                                        modifier = Modifier.testTag("amount_inline_error"),
                                    )
                                } else if (debtPrincipalLimit != null) {
                                    Text(
                                        text = "Máximo ${formatMoney(debtPrincipalLimit, debtCurrency, balanceMasked)}",
                                        color = emeraldColors.secondaryMuted,
                                    )
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                                color = emeraldColors.primaryText,
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = uiState.amountError != null,
                            singleLine = true,
                            enabled = !uiState.isSaving,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = emeraldColors.primaryDeep,
                                unfocusedBorderColor = emeraldColors.borderSubtle,
                                errorBorderColor = emeraldColors.expenseText,
                                focusedContainerColor = emeraldColors.surfaceCard,
                                unfocusedContainerColor = emeraldColors.surfaceCard,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_amount")
                                .semantics { contentDescription = "Capital a amortizar" },
                        )
                        if (selectedInstallment != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val interestFieldLabel = if ((selectedInstallment.suggestedInterestMinor ?: 0L) > 0L) {
                                "Interés de la cuota"
                            } else {
                                "Interés"
                            }
                            OutlinedTextField(
                                value = uiState.debtInterestAmount,
                                onValueChange = onDebtInterestChanged,
                                label = { Text(interestFieldLabel) },
                                placeholder = { Text("0.00", color = emeraldColors.secondaryMuted) },
                                prefix = { Text("${currencySymbol(debtCurrency)} ", color = emeraldColors.secondaryMuted) },
                                supportingText = {
                                    val interestError = uiState.debtInterestError
                                    if (interestError != null) {
                                        Text(
                                            text = interestError,
                                            color = emeraldColors.expenseText,
                                            modifier = Modifier.testTag("debt_interest_inline_error"),
                                        )
                                    } else {
                                        Text(
                                            text = uiState.debtInterestCategory?.let { "Categoría: ${it.name}" }
                                                ?: MISSING_DEBT_INTEREST_CATEGORY,
                                            color = emeraldColors.secondaryMuted,
                                        )
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                    color = emeraldColors.primaryText,
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = uiState.debtInterestError != null,
                                singleLine = true,
                                enabled = !uiState.isSaving,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = emeraldColors.primaryDeep,
                                    unfocusedBorderColor = emeraldColors.borderSubtle,
                                    errorBorderColor = emeraldColors.expenseText,
                                    focusedContainerColor = emeraldColors.surfaceCard,
                                    unfocusedContainerColor = emeraldColors.surfaceCard,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quick_debt_interest"),
                            )
                        }
                    } else {
                        val signPrefix = when (uiState.type) {
                            MovementType.EXPENSE -> "− "
                            MovementType.INCOME -> "+ "
                            MovementType.TRANSFER -> ""
                        }
                        val currSymbol = "${currencySymbol(uiState.currency)} "

                        OutlinedTextField(
                            value = uiState.amountText,
                            onValueChange = onAmountChanged,
                            placeholder = {
                                Text(
                                    "0.00",
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.Bold,
                                        color = emeraldColors.secondaryMuted,
                                    )
                                )
                            },
                            prefix = {
                                Text(
                                    "$signPrefix$currSymbol",
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = heroText,
                                    )
                                )
                            },
                            textStyle = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                                color = heroText,
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = uiState.amountError != null,
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                errorBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .testTag("input_amount")
                                .semantics { contentDescription = "Monto de la transacción" },
                        )

                        if (uiState.amountError != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .testTag("amount_inline_error"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = emeraldColors.expenseText,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = uiState.amountError,
                                    color = emeraldColors.expenseText,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            // Linked debt summary card shown outside "Más opciones" once a debt is selected.
            if (selectedDebt != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = emeraldColors.surfaceCard,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_linked_debt_summary"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !uiState.isSaving) { showApplicationPicker = true }
                                .testTag("quick_apply_to")
                                .semantics {
                                    contentDescription = "Vincular: ${applicationLabel.substringBefore(" (")}, ${selectedDebt.counterpartyName}"
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(emeraldColors.incomeBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = emeraldColors.primaryDeep,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (uiState.type == MovementType.EXPENSE) "Deuda vinculada" else "Préstamo vinculado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = emeraldColors.secondaryMuted,
                                )
                                Text(
                                    text = selectedDebt.counterpartyName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = emeraldColors.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "Saldo pendiente",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = emeraldColors.secondaryMuted,
                                    )
                                    Text(
                                        text = formatMoney(selectedDebt.remainingPrincipalMinor, debtCurrency, balanceMasked),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = emeraldColors.primaryText,
                                        softWrap = false,
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = emeraldColors.secondaryMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (installments.isNotEmpty()) {
                            HorizontalDivider(color = emeraldColors.borderSubtle)
                            val installmentChipLabel = selectedInstallment?.let {
                                "Cuota ${it.installmentNumber} · vence ${formatShortSpanishDate(it.dueDate, includeYear = false)} · ${formatMoney(it.totalMinor, debtCurrency, balanceMasked)}"
                            } ?: if (uiState.selectedDebtInstallmentId == null) {
                                "Pago general (sin cuota)"
                            } else {
                                "Seleccionar cuota"
                            }
                            OutlinedButton(
                                onClick = { showInstallmentPicker = true },
                                enabled = !uiState.isSaving,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_debt_installment"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = installmentChipLabel,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = emeraldColors.primaryText,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = emeraldColors.secondaryMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Selection Rows: Accounts
            val selectedSourceAccount = uiState.availableAccounts.firstOrNull {
                it.id.value == uiState.selectedSourceAccountId
            }
            val selectedSourceCard = uiState.availableCreditCards.firstOrNull {
                it.id.value == uiState.selectedSourceCardId
            }

            val (sourceIcon, sourceIconBg, sourceIconTint) = remember(selectedSourceAccount, selectedSourceCard, emeraldColors.isDark) {
                val icon = when {
                    selectedSourceCard != null -> Icons.Default.CreditCard
                    selectedSourceAccount != null -> when (selectedSourceAccount.type) {
                        com.kipu.app.feature.accounts.domain.model.AccountType.CASH -> Icons.Default.Payments
                        com.kipu.app.feature.accounts.domain.model.AccountType.DIGITAL_WALLET -> Icons.Default.AccountBalanceWallet
                        com.kipu.app.feature.accounts.domain.model.AccountType.SAVINGS,
                        com.kipu.app.feature.accounts.domain.model.AccountType.BANK -> Icons.Default.AccountBalance
                        com.kipu.app.feature.accounts.domain.model.AccountType.TRANSPORT_CARD -> Icons.Default.DirectionsTransit
                        com.kipu.app.feature.accounts.domain.model.AccountType.CREDIT_LIABILITY -> Icons.Default.CreditCard
                    }
                    else -> Icons.Default.AccountBalanceWallet
                }
                val bg = emeraldColors.incomeBg
                val tint = emeraldColors.incomeText
                Triple(icon, bg, tint)
            }

            val sourceTitle = selectedSourceAccount?.alias
                ?: selectedSourceCard?.alias
                ?: selectedSourceCard?.let { "${it.issuer} ${it.network.name}" }
                ?: if (uiState.requiresCreditCard) "Seleccionar tarjeta de crédito" else "Seleccionar cuenta"
            val sourceSubtitle = selectedSourceAccount?.let { account ->
                val balance = accountBalances[account.linkedAccountId?.value ?: account.id.value]?.toDisplay(balanceMasked) ?: "no disponible"
                if (uiState.accountError == INSUFFICIENT_SOURCE_FUNDS) "Saldo: $balance · Insuficiente"
                else "${accountTypeLabel(account.type)} ${account.currency.name} · Saldo $balance"
            } ?: selectedSourceCard?.let { card ->
                val debt = creditCardDebts[card.id.value]?.let { " · Deuda ${it.toDisplay(balanceMasked)}" }.orEmpty()
                "Crédito · •••• ${card.lastFourDigits}$debt"
            } ?: "Elige dónde registrar este movimiento"

            val sourceBrandName = when (selectedSourceAccount?.type) {
                com.kipu.app.feature.accounts.domain.model.AccountType.CASH,
                com.kipu.app.feature.accounts.domain.model.AccountType.TRANSPORT_CARD -> null
                else -> selectedSourceAccount?.preset?.name ?: selectedSourceCard?.issuer
            }
            // Account selection row (or transfer grouped card)
            if (uiState.type == MovementType.TRANSFER) {
                // Grouped Transfer Source & Destination
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = emeraldColors.surfaceCard),
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        // Source
                        TransferAccountRow(
                            brandName = sourceBrandName,
                            label = "Cuenta origen / Desde",
                            value = sourceTitle,
                            supportingText = sourceSubtitle,
                            icon = sourceIcon,
                            iconBg = sourceIconBg,
                            iconTint = sourceIconTint,
                            onClick = { showSourceAccountPicker = true },
                            modifier = Modifier.testTag("selector_source_account"),
                        )

                        // Divider with Down Arrow Circle
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = emeraldColors.transferBg,
                                border = BorderStroke(1.dp, emeraldColors.transferBorder),
                                modifier = Modifier.size(26.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = null,
                                        tint = emeraldColors.transferBlue,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        // Destination
                        val eligibleDestinationAccounts = remember(uiState.availableAccounts, uiState.selectedSourceAccountId, uiState.currency) {
                            uiState.availableAccounts.filter { account ->
                                account.id.value != uiState.selectedSourceAccountId && account.currency.name == uiState.currency
                            }
                        }
                        val destinationCard = uiState.availableCreditCards.firstOrNull { it.id.value == uiState.selectedDestinationCardId }
                        val hasDestinations = eligibleDestinationAccounts.isNotEmpty() || uiState.availableCreditCards.any { it.currency.name == uiState.currency }
                        val displayedDestinationAccounts =
                            if (uiState.isFromActionDraft) uiState.availableAccounts else eligibleDestinationAccounts
                        val selectedDestination = displayedDestinationAccounts.firstOrNull {
                            it.id.value == uiState.selectedDestinationAccountId
                        }

                        val transportDestination = selectedDestination?.type == com.kipu.app.feature.accounts.domain.model.AccountType.TRANSPORT_CARD
                        TransferAccountRow(
                            label = "Cuenta destino / Hacia",
                            brandName = if (transportDestination) null else destinationCard?.issuer ?: selectedDestination?.preset?.name ?: selectedDestination?.alias,
                            value = destinationCard?.alias ?: destinationCard?.let { "${it.issuer} •••• ${it.lastFourDigits}" } ?: selectedDestination?.alias
                                ?: if (!hasDestinations) "Sin cuenta destino disponible" else "Seleccionar cuenta destino",
                            supportingText = destinationCard?.let { "Pago de tarjeta · Reduce la deuda" } ?: selectedDestination?.let { "${accountTypeLabel(it.type)} · ${it.currency.name}" }
                                ?: if (!hasDestinations) "Se requiere otra cuenta distinta en ${uiState.currency}" else "Elige la cuenta que recibirá el monto",
                            icon = if (transportDestination) Icons.Default.DirectionsTransit else Icons.Default.AccountBalanceWallet,
                            iconBg = emeraldColors.transferBg,
                            iconTint = emeraldColors.transferBlue,
                            onClick = { showDestinationAccountPicker = true },
                            modifier = Modifier.testTag("selector_destination_account"),
                        )

                        if (!hasDestinations) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onNavigateToNewAccount,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_create_destination_account"),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("+ Crear otra cuenta en ${uiState.currency}")
                            }
                        }
                    }
                }

                Text(
                    text = if (uiState.selectedDestinationCardId != null)
                        "Pago de tarjeta: reduce el saldo de origen y la deuda. No es un gasto nuevo."
                    else "Mueve dinero entre tus cuentas. No cambia tu patrimonio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
            } else {
                CalmEmeraldSelectionRow(
                    brandName = sourceBrandName,
                    icon = sourceIcon,
                    iconContainer = sourceIconBg,
                    iconTint = sourceIconTint,
                    label = if (uiState.type == MovementType.INCOME) "Cuenta de destino" else "Cuenta de cargo",
                    value = sourceTitle,
                    supportingText = sourceSubtitle,
                    onClick = { showSourceAccountPicker = true },
                    isError = uiState.accountError != null,
                    errorMessage = uiState.accountError,
                    trailingActionText = if (uiState.accountError != null) "Cambiar cuenta ⇄" else null,
                    onTrailingActionClick = { showSourceAccountPicker = true },
                    modifier = Modifier.testTag("selector_source_account"),
                )
            }

            if (selectedSourceCard != null && uiState.type == MovementType.EXPENSE) {
                Text("Este gasto suma a la deuda de tu tarjeta. No mueve dinero propio.",
                    color = emeraldColors.secondaryMuted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("credit_purchase_impact"))
                CreditPurchaseTermsSection(
                    draft = uiState.creditPurchaseDraft,
                    validation = uiState.creditPurchaseValidation,
                    simulation = uiState.creditPurchaseSimulation,
                    onDraftChanged = onCreditPurchaseDraftChanged,
                    referenceLoading = uiState.creditReferenceLoading,
                    previewError = uiState.creditPreviewError,
                    enabled = !uiState.isSaving,
                )
            }
            if (uiState.selectedApplicationId == null && uiState.budgetImpacts.isNotEmpty()) {
                BudgetImpactSummary(uiState.budgetImpacts, balanceMasked)
            }

            // Category Row (for Expense and Income)
            AnimatedVisibility(
                visible = uiState.type != MovementType.TRANSFER && uiState.selectedApplicationId == null,
                enter = fadeIn(tween(animDuration)) + expandVertically(tween(animDuration)),
                exit = fadeOut(tween(animDuration)) + shrinkVertically(tween(animDuration)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CategorySelectionRow(
                        categoryName = uiState.selectedCategoryName,
                        categoryIcon = uiState.selectedCategoryIcon,
                        required = uiState.type == MovementType.EXPENSE,
                        error = uiState.categoryError,
                        onClick = { showCategoryPicker = true },
                    )
                    uiState.rememberCategory?.let { option ->
                        RememberToggleRow(
                            label = option.label,
                            checked = option.checked,
                            onCheckedChange = onRememberCategoryChanged,
                            modifier = Modifier.testTag("quick_remember_category"),
                        )
                    }
                }
            }

            if (uiState.type == MovementType.TRANSFER && hasApplication) {
                Text(
                    text = "El aporte a la meta se registra con la fecha actual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
            } else {
                val formattedDate = remember(uiState.occurredAt) { formatTransactionDate(uiState.occurredAt) }
                CalmEmeraldSelectionRow(
                    icon = Icons.Default.CalendarToday,
                    iconContainer = emeraldColors.transferBg,
                    iconTint = emeraldColors.transferBlue,
                    label = "Fecha y hora",
                    value = if (uiState.isFromActionDraft && !uiState.isDateManuallySelected)
                        stringResource(R.string.text_action_choose_date) else formattedDate,
                    supportingText = if (uiState.isFromActionDraft && !uiState.isDateManuallySelected)
                        stringResource(R.string.text_action_default_date) else null,
                    onClick = onOpenDatePicker,
                    modifier = Modifier.testTag("selector_occurred_at"),
                )
            }

            if (uiState.hasAssistantReceipt) {
                MovementLineItemsEditor(
                    uiState.lineItems, com.kipu.app.core.finance.domain.MoneyInputParser.parseMinorUnits(uiState.amountText), uiState.currency,
                    uiState.lineItemsError, onAddLineItem, onChangeLineItem, onRemoveLineItem,
                )
            }

            val hasActivePayableDebts = remember(uiState.availableDebts) {
                uiState.availableDebts.any { it.obligationType == DebtObligationType.PAYABLE }
            }
            val showQuickPayDebtEntry = uiState.type == MovementType.EXPENSE &&
                selectedDebt == null &&
                !uiState.requiresCreditCard &&
                uiState.assistantProposalId == null &&
                hasActivePayableDebts
            if (showQuickPayDebtEntry) {
                Surface(
                    onClick = { if (!uiState.isSaving) showApplicationPicker = true },
                    enabled = !uiState.isSaving,
                    shape = RoundedCornerShape(14.dp),
                    color = emeraldColors.surfaceCard,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("quick_pay_debt_entry")
                        .semantics { contentDescription = "Pagar una deuda" },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = emeraldColors.primaryDeep,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Pagar una deuda",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = emeraldColors.primaryText,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = emeraldColors.secondaryMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            val showLinkInOptional = !uiState.requiresCreditCard && uiState.assistantProposalId == null && selectedDebt == null
            val hasOptionalSectionContent = showExpenseOptions || showNote || showLinkInOptional || (showRecurrence && onOpenRecurrenceForm == null)
            val addedOptions = listOfNotNull(
                uiState.merchantName.takeIf { showExpenseOptions && it.isNotBlank() },
                "Nota".takeIf { showNote && uiState.note.isNotBlank() },
                applicationName.takeIf { selectedDebt == null },
                "Repite".takeIf { showRecurrence && uiState.registerRecurrenceAfterSave },
            )
            if (hasOptionalSectionContent) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = showOptionalFields,
                            role = Role.Button,
                            onValueChange = { showOptionalFields = it },
                        )
                        .semantics {
                            stateDescription = if (showOptionalFields) "Expandido" else "Contraído"
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Más opciones",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = emeraldColors.secondaryMuted,
                        )
                        if (!showOptionalFields) {
                            Text(
                                text = if (addedOptions.isNotEmpty()) addedOptions.joinToString(" · ")
                                else if (uiState.type == MovementType.EXPENSE) "Comercio, nota, vincular, repetir"
                                else "Nota, vincular",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!showOptionalFields && addedOptions.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = emeraldColors.incomeBg,
                            contentColor = emeraldColors.incomeText,
                        ) {
                            Text(
                                text = if (addedOptions.size == 1) "1 agregado" else "${addedOptions.size} agregados",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showOptionalFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = emeraldColors.secondaryMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                AnimatedVisibility(
                    visible = showOptionalFields,
                    enter = fadeIn(tween(animDuration)) + expandVertically(tween(animDuration)),
                    exit = fadeOut(tween(animDuration)) + shrinkVertically(tween(animDuration)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (showExpenseOptions) {
                            MerchantSelectionRow(
                                merchantName = uiState.merchantName,
                                onOpenMerchantPicker = onOpenMerchantPicker,
                                onClearMerchant = onClearMerchant,
                            )
                        }
                        if (showNote) {
                            OutlinedTextField(
                                value = uiState.note,
                                onValueChange = onNoteChanged,
                                placeholder = { Text(stringResource(R.string.movement_note_placeholder), color = emeraldColors.secondaryMuted) },
                                supportingText = if (uiState.selectedDestinationCardId != null) ({
                                    Text(stringResource(R.string.text_action_card_payment_note))
                                }) else null,
                                maxLines = 3,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = emeraldColors.primaryDeep,
                                    unfocusedBorderColor = emeraldColors.borderSubtle,
                                    focusedContainerColor = emeraldColors.surfaceCard,
                                    unfocusedContainerColor = emeraldColors.surfaceCard,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("input_note"),
                            )
                        }
                        if (showLinkInOptional) CalmEmeraldSelectionRow(
                            icon = Icons.Default.Link,
                            iconContainer = emeraldColors.transferBg,
                            iconTint = emeraldColors.transferBlue,
                            label = applicationLabel,
                            value = applicationName ?: "Sin vincular",
                            supportingText = when {
                                !hasApplication -> null
                                uiState.type == MovementType.TRANSFER -> "Traslado y reserva de meta en una sola operación."
                                else -> "Solo principal: no se registra ingreso ni gasto operativo."
                            },
                            onClick = { if (!uiState.isSaving) showApplicationPicker = true },
                            modifier = Modifier.testTag("quick_apply_to").semantics {
                                contentDescription = "Vincular: ${applicationLabel.substringBefore(" (")}, ${applicationName ?: "sin vincular"}"
                            },
                        )
                        if (showExpenseOptions && onOpenRecurrenceForm != null && !uiState.requiresCreditCard) {
                            OutlinedButton(onClick = onOpenRecurrenceForm, modifier = Modifier.fillMaxWidth().testTag("quick_register_recurrence")) {
                                Text("Programar suscripción / pago recurrente")
                            }
                        }
                        if (onOpenRecurrenceForm == null && showExpenseOptions && !showRecurrence) {
                            Text("Repetir no está disponible con tarjeta de crédito", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
                        }
                        if (showRecurrence && onOpenRecurrenceForm == null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .toggleable(value = uiState.registerRecurrenceAfterSave, role = Role.Switch, onValueChange = onRegisterRecurrenceChanged)
                                    .testTag("quick_register_recurrence"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Repetir este gasto", style = MaterialTheme.typography.bodyLarge, color = emeraldColors.primaryText,
                                    modifier = Modifier.weight(1f))
                                androidx.compose.material3.Switch(checked = uiState.registerRecurrenceAfterSave, onCheckedChange = null,
                                    colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = emeraldColors.primaryDeep, checkedThumbColor = emeraldColors.onPrimaryDeep))
                            }
                            if (uiState.registerRecurrenceAfterSave) {
                                QuickRecurrencePanel(uiState.recurrenceConfig, uiState.occurredAt, onRecurrenceConfigChanged)
                            }
                        }
                    }
                }
            }

        }

        Spacer(modifier = Modifier.height(10.dp))

        if (uiState.duplicateAssistantReceipt) {
            Text(stringResource(R.string.assistant_receipt_duplicate), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }

        val linkedDebtBalanceWarning = if (isDebtExpenseLink) {
            val selectedAccount = uiState.availableAccounts.firstOrNull { it.id.value == uiState.selectedSourceAccountId }
            val effectiveBalanceMinor = selectedAccount?.let {
                accountBalances[it.linkedAccountId?.value ?: it.id.value]?.minorUnits
            }
            com.kipu.app.feature.debts.presentation.settlementInsufficientBalanceWarning(
                payable = true,
                currencyCode = debtCurrency,
                accountBalanceMinor = effectiveBalanceMinor,
                paymentTotalMinor = debtTotalOutflowMinor,
                isMasked = balanceMasked,
            )
        } else null
        AnimatedVisibility(
            visible = linkedDebtBalanceWarning != null,
            enter = fadeIn(tween(animDuration)) + expandVertically(tween(animDuration)),
            exit = fadeOut(tween(animDuration)) + shrinkVertically(tween(animDuration)),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = emeraldColors.warningBg,
                border = BorderStroke(1.dp, emeraldColors.warningBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("quick_debt_insufficient_balance_warning"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = emeraldColors.warningText,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = linkedDebtBalanceWarning.orEmpty(),
                        color = emeraldColors.warningText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Sticky Pinned Footer Save Button
        val saveButtonText = if (uiState.selectedApplicationId != null) when (uiState.type) {
            MovementType.EXPENSE -> debtTotalOutflowMinor?.let { total ->
                "Registrar pago de ${formatMoney(total, debtCurrency, balanceMasked)}"
            } ?: "Registrar pago"
            MovementType.INCOME -> "Aplicar cobro de principal"
            MovementType.TRANSFER -> "Confirmar aporte a meta"
        } else when (uiState.type) {
            MovementType.EXPENSE -> if (uiState.registerRecurrenceAfterSave)
                "Guardar gasto y configurar repetición" else "Guardar gasto"
            MovementType.INCOME -> "Guardar ingreso"
            MovementType.TRANSFER -> if (uiState.selectedDestinationCardId != null) "Confirmar pago de tarjeta" else "Confirmar transferencia"
        }

        if (hasFieldErrors) {
            Button(
                onClick = {},
                enabled = false,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = emeraldColors.borderSubtle,
                    disabledContentColor = emeraldColors.secondaryMuted,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("btn_save_transaction"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Corregir datos para guardar",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Button(
                onClick = onSave,
                enabled = !uiState.isSaving,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = emeraldColors.primaryDeep,
                    contentColor = emeraldColors.onPrimaryDeep,
                    disabledContainerColor = emeraldColors.primaryDeep.copy(alpha = 0.5f),
                    disabledContentColor = emeraldColors.onPrimaryDeep.copy(alpha = 0.7f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("btn_save_transaction")
                    .semantics {
                        contentDescription = if (uiState.isSaving) "Guardando transacción" else (if (hasGeneralError) "Reintentar guardar" else saveButtonText)
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(
                            color = emeraldColors.onPrimaryDeep,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.movement_saving),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    } else {
                        Text(
                            text = if (hasGeneralError) "Reintentar guardar" else saveButtonText,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    if (showCategoryPicker) {
        PastelCategoryPickerBottomSheet(
            categoryType = if (uiState.type == MovementType.INCOME) com.kipu.app.feature.categories.domain.model.CategoryType.INCOME else com.kipu.app.feature.categories.domain.model.CategoryType.EXPENSE,
            categories = uiState.availableCategories,
            selectedCategoryId = uiState.selectedCategoryId,
            onSelect = { category ->
                onCategorySelected(category)
                showCategoryPicker = false
            },
            onCreateCategory = onCreateSubcategory,
            onDismiss = { showCategoryPicker = false },
            isCreating = isCreatingSubcategory,
            errorMessage = categoryCreationError,
            directSelectionMode = true,
            title = "Elegir categoría",
            subtitle = if (uiState.type == MovementType.INCOME)
                "Selecciona una categoría o subcategoría para clasificar tu ingreso"
            else "Selecciona una categoría o subcategoría para clasificar tu gasto",
        )
    }

    if (showInstallmentPicker && installments.isNotEmpty()) {
        KipuBottomSheet(
            onDismissRequest = { showInstallmentPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Aplicar pago", style = MaterialTheme.typography.titleLarge)
                MovementApplicationOptionRow(
                    title = "Pago general (sin cuota)",
                    subtitle = "Solo principal, sin interés",
                    selected = uiState.selectedDebtInstallmentId == null,
                    enabled = !uiState.isSaving,
                    onClick = {
                        onDebtInstallmentSelected(null)
                        showInstallmentPicker = false
                    },
                )
                installments.forEach { installment ->
                    MovementApplicationOptionRow(
                        title = "Cuota ${installment.installmentNumber}",
                        subtitle = "vence ${formatShortSpanishDate(installment.dueDate, includeYear = false)} · ${formatMoney(installment.totalMinor, debtCurrency, balanceMasked)}",
                        selected = installment == selectedInstallment,
                        enabled = !uiState.isSaving,
                        onClick = {
                            onDebtInstallmentSelected(requireNotNull(installment.installmentId))
                            showInstallmentPicker = false
                        },
                    )
                }
            }
        }
    }

    if (showApplicationPicker) {
        MovementApplicationBottomSheet(
            uiState = uiState,
            onDismissRequest = { showApplicationPicker = false },
            onSelect = { id ->
                onApplicationSelected(id)
                showApplicationPicker = false
            },
        )
    }

    if (showSourceAccountPicker) {
        val sourceAccounts = uiState.availableAccounts.filter { account ->
            !uiState.requiresCreditCard &&
                (sourceAccountPickerCurrency == null || account.currency.name == sourceAccountPickerCurrency)
        }
        val sourceCards = uiState.availableCreditCards.filter { card ->
            uiState.selectedApplicationId == null &&
                (sourceAccountPickerCurrency == null || card.currency.name == sourceAccountPickerCurrency)
        }
        AccountSelectorBottomSheet(
            onDismissRequest = {
                showSourceAccountPicker = false
                sourceAccountPickerCurrency = null
            },
            accounts = sourceAccounts,
            creditCards = sourceCards,
            selectedAccountId = uiState.selectedSourceAccountId?.takeIf { selectedId ->
                sourceAccounts.any { it.id.value == selectedId }
            },
            selectedCardId = uiState.selectedSourceCardId?.takeIf { selectedId ->
                sourceCards.any { it.id.value == selectedId }
            },
            purpose = when (uiState.type) {
                MovementType.EXPENSE -> AccountSelectorPurpose.EXPENSE_SOURCE
                MovementType.INCOME -> AccountSelectorPurpose.INCOME_DESTINATION
                MovementType.TRANSFER -> AccountSelectorPurpose.TRANSFER_SOURCE
            },
            balancesLoaded = uiState.balancesLoaded,
            allowCreditCards = uiState.type == MovementType.EXPENSE && uiState.selectedApplicationId == null,
            accountBalances = accountBalances,
            cardDebts = creditCardDebts,
            cardAvailableCredits = creditCardAvailableCredits,
            mostUsedAccountId = mostUsedAccountId,
            title = when {
                uiState.requiresCreditCard -> "Seleccionar tarjeta de crédito"
                uiState.type == MovementType.INCOME -> "Seleccionar cuenta destino"
                else -> "Seleccionar cuenta"
            },
            onAccountIdSelected = onSourceAccountSelected,
            onCardIdSelected = onSourceCardSelected,
            subtitle = sourceAccountPickerCurrency?.let { "Elige un instrumento en $it" }
                ?: if (uiState.type == MovementType.INCOME) "Elige dónde recibir el ingreso" else "Elige de dónde sale el movimiento",
            onNewAccountClick = {
                showSourceAccountPicker = false
                sourceAccountPickerCurrency = null
                onNavigateToNewAccount()
            },
            showNewAccountAction = !uiState.requiresCreditCard,
        )
    }

    if (showDestinationAccountPicker) {
        val eligibleDestinationAccounts = uiState.availableAccounts.filter { account ->
            account.id.value != uiState.selectedSourceAccountId && account.currency.name == uiState.currency
        }
        AccountSelectorBottomSheet(
            onDismissRequest = { showDestinationAccountPicker = false },
            accounts = eligibleDestinationAccounts,
            selectedAccountId = uiState.selectedDestinationAccountId,
            creditCards = uiState.availableCreditCards.filter { uiState.selectedApplicationId == null && it.currency.name == uiState.currency },
            selectedCardId = uiState.selectedDestinationCardId,
            onCardIdSelected = onDestinationCardSelected,
            purpose = AccountSelectorPurpose.TRANSFER_DESTINATION,
            allowCreditCards = uiState.selectedApplicationId == null,
            balancesLoaded = uiState.balancesLoaded,
            cardDebts = creditCardDebts,
            cardAvailableCredits = creditCardAvailableCredits,
            accountBalances = accountBalances,
            title = stringResource(R.string.movement_destination_account),
            subtitle = "Elige una cuenta o una tarjeta para pagar su deuda",
            onAccountIdSelected = onDestinationAccountSelected,
            onNewAccountClick = {
                showDestinationAccountPicker = false
                onNavigateToNewAccount()
            },
        )
    }
}

@Composable
private fun MovementApplicationOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (selected) colors.incomeBg else colors.surfaceCard)
            .border(1.dp, if (selected) colors.primaryDeep else colors.borderSubtle, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.primaryText else colors.secondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
            )
        }
        RadioButton(selected = selected, enabled = enabled, onClick = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MovementApplicationBottomSheet(
    uiState: QuickMovementUiState,
    onDismissRequest: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val balanceMasked = LocalBalanceMasked.current
    val (title, subtitle) = when (uiState.type) {
        MovementType.EXPENSE -> "Vincular a una deuda" to "Registra un pago de la deuda o de una cuota"
        MovementType.INCOME -> "Vincular a un préstamo" to "Registra este ingreso como cobro de principal"
        MovementType.TRANSFER -> "Vincular a una meta" to "Cuenta esta transferencia como aporte"
    }
    val isTransfer = uiState.type == MovementType.TRANSFER
    val debts = if (isTransfer) emptyList() else {
        val obligationType = if (uiState.type == MovementType.EXPENSE)
            DebtObligationType.PAYABLE else DebtObligationType.RECEIVABLE
        uiState.availableDebts.filter { it.obligationType == obligationType }
    }
    val goals = if (isTransfer) uiState.availableGoals else emptyList()

    KipuBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = colors.surfaceCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = colors.primaryText)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
            }
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MovementApplicationOptionRow(
                    title = "No vincular",
                    subtitle = "No cambia ninguna deuda, préstamo ni meta",
                    selected = uiState.selectedApplicationId == null,
                    enabled = !uiState.isSaving,
                    onClick = { onSelect(null) },
                )
                debts.forEach { debt ->
                    val amount = formatMoney(debt.remainingPrincipalMinor, debt.currencyCode, balanceMasked)
                    val detail = if (debt.obligationType == DebtObligationType.PAYABLE)
                        "Deuda por pagar" else "Préstamo por cobrar"
                    MovementApplicationOptionRow(
                        title = debt.counterpartyName,
                        subtitle = "$detail · Principal pendiente $amount",
                        selected = uiState.selectedApplicationId == debt.debtId,
                        enabled = !uiState.isSaving,
                        onClick = { onSelect(debt.debtId) },
                    )
                }
                goals.forEach { goal ->
                    val locked = goal.status == GoalStatus.LOCKED_BY_PLAN
                    val amount = goal.target.toDisplay(balanceMasked)
                    MovementApplicationOptionRow(
                        title = goal.name,
                        subtitle = if (locked) "Sin cupo en el plan Free" else "Meta de ahorro · Objetivo $amount",
                        selected = uiState.selectedApplicationId == goal.id,
                        enabled = !locked && !uiState.isSaving,
                        onClick = { onSelect(goal.id) },
                    )
                }
            }
            if (debts.isEmpty() && goals.isEmpty()) {
                val (emptyTitle, explanation) = when (uiState.type) {
                    MovementType.EXPENSE -> "No tienes deudas activas" to "Aquí aparecerán las deudas con principal pendiente."
                    MovementType.INCOME -> "No tienes préstamos por cobrar" to "Aquí aparecerán los préstamos con principal pendiente."
                    MovementType.TRANSFER -> "No tienes metas activas" to "Aquí aparecerán las metas a las que puedes aportar."
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = colors.primaryDeep)
                    Text(emptyTitle, style = MaterialTheme.typography.titleSmall, color = colors.primaryText, textAlign = TextAlign.Center)
                    Text(explanation, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted, textAlign = TextAlign.Center)
                }
            }
            if (isTransfer) {
                Text(
                    text = "En el plan Free solo puedes aportar a metas con cupo activo. Para aportar a una sin cupo, libera o sustituye otra desde Metas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }
        }
    }
}

@Composable
private fun CalmEmeraldTypeTab(
    type: MovementType,
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    stackIcon: Boolean,
    modifier: Modifier = Modifier,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val animDuration = if (reducedMotion) 0 else KipuMotionTokens.SegmentMillis

    val (bg, text, border) = when (type) {
        MovementType.EXPENSE -> Triple(emeraldColors.expenseBg, emeraldColors.expenseText, emeraldColors.expenseBorder)
        MovementType.INCOME -> Triple(emeraldColors.incomeBg, emeraldColors.incomeText, emeraldColors.incomeBorder)
        MovementType.TRANSFER -> Triple(emeraldColors.transferBg, emeraldColors.transferBlue, emeraldColors.transferBorder)
    }
    val unselectedBg = emeraldColors.pillTrack
    val unselectedBorder = emeraldColors.borderSubtle
    val unselectedText = emeraldColors.secondaryMuted

    val animatedBg by animateColorAsState(
        targetValue = if (selected) bg else unselectedBg,
        animationSpec = tween(durationMillis = animDuration),
        label = "tabBg",
    )
    val animatedText by animateColorAsState(
        targetValue = if (selected) text else unselectedText,
        animationSpec = tween(durationMillis = animDuration),
        label = "tabText",
    )
    val icon = when (type) {
        MovementType.EXPENSE -> Icons.Default.ArrowUpward
        MovementType.INCOME -> Icons.Default.ArrowDownward
        MovementType.TRANSFER -> Icons.Default.SwapHoriz
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = animatedBg,
        border = if (selected) BorderStroke(1.5.dp, border) else BorderStroke(1.dp, unselectedBorder),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                role = Role.Tab,
                onClick = onSelect,
            )
            .semantics { this.selected = selected }
            .testTag("tab_${type.name.lowercase()}"),
    ) {
        if (stackIcon) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp).heightIn(min = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, tint = animatedText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = animatedText,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, tint = animatedText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = animatedText,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CurrencyCapsuleTab(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val bgColor = when {
        selected -> emeraldColors.surfaceCard
        else -> Color.Transparent
    }
    val textColor = when {
        selected -> emeraldColors.primaryText
        else -> emeraldColors.secondaryMuted
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .clickable(onClick = onSelect)
            .heightIn(min = 48.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = textColor,
            )
        }
    }
}

@Composable
private fun TransferAccountRow(
    label: String,
    value: String,
    supportingText: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    brandName: String? = null,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            if (brandName != null) BrandLogo(KipuBrand.from(brandName), brandName, null, size = 36.dp)
            else Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = emeraldColors.secondaryMuted,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = emeraldColors.primaryText,
            )
            Text(
                text = supportingText,
                style = MaterialTheme.typography.labelSmall,
                color = emeraldColors.secondaryMuted,
            )
        }
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = null,
            tint = emeraldColors.secondaryMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun formatTransactionDate(timestamp: Long): String {
    val dateTime = Instant.ofEpochMilli(timestamp).atZone(LIMA_BUSINESS_ZONE).toLocalDateTime()
    val timeText = "%02d:%02d".format(dateTime.hour, dateTime.minute)
    val isToday = dateTime.toLocalDate() == java.time.LocalDate.now(LIMA_BUSINESS_ZONE)
    val dateText = if (isToday) "Hoy" else formatShortSpanishDate(dateTime.toLocalDate())
    return "$dateText · $timeText"
}

private fun accountTypeLabel(type: com.kipu.app.feature.accounts.domain.model.AccountType): String = when (type) {
    com.kipu.app.feature.accounts.domain.model.AccountType.SAVINGS -> "Ahorros"
    com.kipu.app.feature.accounts.domain.model.AccountType.BANK -> "Cuenta bancaria"
    com.kipu.app.feature.accounts.domain.model.AccountType.DIGITAL_WALLET -> "Billetera"
    com.kipu.app.feature.accounts.domain.model.AccountType.CASH -> "Efectivo"
    com.kipu.app.feature.accounts.domain.model.AccountType.TRANSPORT_CARD -> "Tarjeta de transporte"
    com.kipu.app.feature.accounts.domain.model.AccountType.CREDIT_LIABILITY -> "Pasivo de tarjeta"
}

/** M28: a bottom sheet over the register sheet, so the form stays visible behind the scrim. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateWarningDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    existing: com.kipu.app.feature.movements.domain.model.Transaction? = null,
    proposed: com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand? = null,
    accountAlias: (String?) -> String? = { null },
    proposedMerchant: String? = null,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val type = duplicateWarningType(proposed?.type, existing?.type)
    val typeName = when (type) { MovementType.EXPENSE -> "Gasto"; MovementType.INCOME -> "Ingreso"; MovementType.TRANSFER -> "Transferencia" }
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = emeraldColors.background,
        modifier = modifier.testTag("dialog_duplicate_warning"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(emeraldColors.warningBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = emeraldColors.warningText, modifier = Modifier.size(22.dp))
                }
                Text(
                    text = when (type) { MovementType.EXPENSE -> "¿Es una compra distinta?"; MovementType.INCOME -> "¿Es otro ingreso?"; MovementType.TRANSFER -> "¿Es otra transferencia?" },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = emeraldColors.primaryText,
                )
            }
            Text(
                when (type) {
                    MovementType.EXPENSE -> "Ya registraste un gasto parecido hace poco. Dos compras reales iguales son posibles; solo queremos evitar descontarlo dos veces."
                    MovementType.INCOME -> "Ya registraste un ingreso parecido hace poco. Confirma si recibiste este dinero otra vez."
                    MovementType.TRANSFER -> "Ya registraste una transferencia parecida hace poco. Confirma si transferiste este dinero otra vez."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = emeraldColors.secondaryMuted,
            )
            existing?.let {
                DuplicateComparisonCard(
                    label = "YA REGISTRADO · ${formatTransactionDate(it.occurredAt).uppercase(Locale("es", "PE"))}",
                    title = listOfNotNull(it.merchantProvisionalText?.takeIf(String::isNotBlank), accountAlias(it.sourceAccountId))
                        .joinToString(" · ").ifBlank { typeName },
                    amountMinor = it.amountMinor,
                    currency = it.currency,
                    type = it.type,
                    highlighted = true,
                )
            }
            proposed?.let {
                DuplicateComparisonCard(
                    label = "LO QUE VAS A GUARDAR",
                    title = listOfNotNull(
                        (it.merchantProvisionalText ?: proposedMerchant)?.takeIf(String::isNotBlank),
                        accountAlias(it.sourceAccountId),
                    ).joinToString(" · ").ifBlank { typeName },
                    amountMinor = it.amountMinor,
                    currency = it.currency,
                    type = it.type,
                    highlighted = false,
                )
            }
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = emeraldColors.primaryDeep,
                    contentColor = emeraldColors.onPrimaryDeep,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("btn_confirm_duplicate"),
            ) {
                Text(when (type) { MovementType.EXPENSE -> "Sí, es otra compra · guardar"; MovementType.INCOME -> "Sí, es otro ingreso · guardar"; MovementType.TRANSFER -> "Sí, es otra transferencia · guardar" }, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = emeraldColors.surfaceCard,
                    contentColor = emeraldColors.primaryText,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("btn_cancel_duplicate"),
            ) {
                Text("No, volver sin guardar", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DuplicateComparisonCard(
    label: String,
    title: String,
    amountMinor: Long,
    currency: String,
    highlighted: Boolean,
    type: MovementType,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val shape = RoundedCornerShape(16.dp)
    val dashColor = emeraldColors.borderSubtle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(emeraldColors.surfaceCard)
            .then(
                if (highlighted) {
                    Modifier.border(BorderStroke(1.dp, emeraldColors.warningBorder), shape)
                } else {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            color = dashColor,
                            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = stroke,
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                            ),
                        )
                    }
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                color = if (highlighted) emeraldColors.warningText else emeraldColors.secondaryMuted,
            )
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = emeraldColors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        MoneyText(
            amount = "${duplicateAmountSign(type)}${formatMinorUnits(amountMinor)}",
            currencySymbol = currencySymbol(currency),
            color = when (type) { MovementType.EXPENSE -> emeraldColors.expenseText; MovementType.INCOME -> emeraldColors.incomeText; MovementType.TRANSFER -> emeraldColors.transferBlue },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        )
    }
}

/** One compact row ("Supera 2 presupuestos") that expands to the detail of each budget. */
@Composable
private fun BudgetImpactSummary(impacts: List<QuickMovementBudgetImpact>, balanceMasked: Boolean) {
    val emeraldColors = rememberCalmEmeraldColors()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val exceeded = impacts.count { it.projected.isExceeded }
    val title = when {
        exceeded == 1 -> "Supera 1 presupuesto"
        exceeded > 1 -> "Supera $exceeded presupuestos"
        impacts.size == 1 -> "Suma a 1 presupuesto"
        else -> "Suma a ${impacts.size} presupuestos"
    }
    val container = if (exceeded > 0) emeraldColors.warningBg else emeraldColors.incomeBg
    val content = if (exceeded > 0) emeraldColors.warningText else emeraldColors.primaryDeep
    Surface(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(14.dp),
        color = container,
        border = if (exceeded > 0) BorderStroke(1.dp, emeraldColors.warningBorder) else null,
        modifier = Modifier.fillMaxWidth().testTag("budget_impact").semantics {
            stateDescription = if (expanded) "Detalle visible" else "Toca para ver el detalle"
        },
    ) {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Warning.takeIf { exceeded > 0 } ?: Icons.Filled.AccountBalanceWallet,
                    contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = content, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = content)
            }
            AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    impacts.forEach { impact ->
                        val detail = "${impact.name}: ${impact.consumption.percentWhole}% → ${impact.projected.percentWhole}%"
                        val excess = if (!impact.projected.isExceeded) null else formatMoney(
                            -impact.projected.remainingMinor,
                            impact.currency,
                            balanceMasked,
                        )
                        Text(
                            if (excess != null) "$detail · te pasas en $excess" else detail,
                            style = MaterialTheme.typography.bodySmall, color = emeraldColors.primaryText,
                        )
                    }
                    if (exceeded > 0) {
                        Text("El gasto se registra igual: un presupuesto es planificación y no bloquea movimientos.",
                            color = emeraldColors.secondaryMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SavingMovementDialog() {
    val emeraldColors = rememberCalmEmeraldColors()
    AlertDialog(
        onDismissRequest = {},
        icon = {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(28.dp)
                    .semantics { contentDescription = "Guardando movimiento" },
                color = emeraldColors.primaryDeep,
                strokeWidth = 2.5.dp,
            )
        },
        title = {
            Text(
                text = "Guardando movimiento",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = "Estamos guardando el movimiento y preparando su sincronización.",
                style = MaterialTheme.typography.bodyMedium,
                color = emeraldColors.secondaryMuted,
            )
        },
        confirmButton = {},
        containerColor = emeraldColors.surfaceCard,
        modifier = Modifier.testTag("dialog_saving_movement"),
    )
}

private fun QuickMovementUiState.toSubscriptionDraft(): com.kipu.app.feature.recurrences.domain.RecurrenceDraft {
    val today = java.time.LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)
    return com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft(
        concept = merchantName, type = "EXPENSE",
        amountMinor = com.kipu.app.core.finance.domain.MoneyInputParser.parseMinorUnits(amountText) ?: 0L,
        currency = currency, sourceAccountId = selectedSourceCardId ?: selectedSourceAccountId,
        destinationAccountId = null, categoryId = selectedCategoryId, merchantId = selectedMerchantId,
        merchantProvisionalText = merchantProvisionalText, amountMode = "FIXED", frequency = "MONTHLY",
        customInterval = 1, customUnit = "DAY", startDate = today, nextDueDate = today, reminderLeadDays = 2,
    )
}
