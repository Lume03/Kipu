package com.kipu.app.feature.accounts.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card as DomainCard
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.accounts.domain.model.FinancialDashboardData
import com.kipu.app.feature.accounts.presentation.AccountUiEvent
import com.kipu.app.feature.accounts.presentation.AccountsViewModel
import com.kipu.app.feature.accounts.presentation.DashboardUiState
import com.kipu.app.feature.accounts.presentation.InstrumentsUiState
import com.kipu.app.feature.accounts.presentation.detail.DeleteInstrumentSheet
import com.kipu.app.feature.movements.presentation.QuickMovementBottomSheet
import com.kipu.app.feature.notifications.presentation.UnreadNotificationBadge
import com.kipu.app.ui.component.KipuErrorState
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.RootTabTopBar
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: AccountsViewModel,
    onNavigateToNewAccount: () -> Unit,
    onNavigateToNewCard: () -> Unit,
    onAccountClick: (String) -> Unit = {},
    onCardClick: (String) -> Unit = onAccountClick,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    feedbackMessage: String? = null,
    onFeedbackConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
    onNavigateToPlans: () -> Unit = {},
    onToggleMasked: (() -> Unit)? = null,
    openRegisterMovement: Boolean = false,
    onConsumeRegisterMovement: () -> Unit = {},
    onNavigateToCalendar: (() -> Unit)? = null,
    pendingRecurringPayments: Int = 0,
    onNavigateToRecurrences: () -> Unit = {},
    profileViewModel: DashboardProfileViewModel = hiltViewModel(),
    onNavigateToNewTransport: () -> Unit = onNavigateToNewAccount,
) {
    val scope = rememberCoroutineScope()
    val state by viewModel.dashboardUiState.collectAsStateWithLifecycle()
    val instruments by viewModel.instrumentsUiState.collectAsStateWithLifecycle()
    val creditNotifications by viewModel.creditNotifications.collectAsStateWithLifecycle()
    val creditNotificationsError by viewModel.creditNotificationsError.collectAsStateWithLifecycle()
    var showQuotaSelection by remember { mutableStateOf(false) }
    var showRegisterMovementSheet by rememberSaveable { mutableStateOf(false) }
    var isArchivedExpanded by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ArchivedRow?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val vmMasked by viewModel.isMasked.collectAsStateWithLifecycle()
    val isMasked = vmMasked || LocalBalanceMasked.current
    val emeraldColors = rememberCalmEmeraldColors()
    val displayName by profileViewModel.displayName.collectAsStateWithLifecycle()

    LaunchedEffect(feedbackMessage) {
        feedbackMessage?.let {
            snackbarHostState.showSnackbar(it)
            onFeedbackConsumed()
        }
    }
    LaunchedEffect(viewModel) { viewModel.refreshCreditUtilizationNotifications() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is AccountUiEvent.ShowMessage -> event.message
                is AccountUiEvent.Error -> event.message
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    // Respond to root navigation register movement trigger
    LaunchedEffect(openRegisterMovement) {
        if (openRegisterMovement) {
            showRegisterMovementSheet = true
            onConsumeRegisterMovement()
        }
    }

    val toggleMasked: () -> Unit = { onToggleMasked?.invoke() ?: viewModel.toggleMasked() }

    CompositionLocalProvider(LocalBalanceMasked provides isMasked) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                RootTabTopBar {
                    DashboardTopBar(
                        displayName = displayName,
                        unreadNotificationCount = unreadNotificationCount,
                        onNavigateToNotifications = onNavigateToNotifications,
                        onNavigateToSettings = onNavigateToSettings,
                    )
                }
            },
            containerColor = emeraldColors.background,
            modifier = modifier,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    state.isLoading || instruments.isLoading -> Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState(), enabled = false)
                            .padding(horizontal = 16.dp),
                    ) {
                        DashboardLoadingSkeleton()
                    }
                    // H8: nothing is shown as zero when the source failed; retry re-reads it.
                    state.errorMessage != null && state.dashboardData == null -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        KipuErrorState(
                            title = "No pudimos cargar tu dinero",
                            message = "Tus datos están a salvo en tu cuenta. Revisa tu conexión e inténtalo de nuevo. " +
                                "Mientras tanto no mostramos cifras para no confundirte con ceros.",
                            onRetry = { viewModel.retryDashboard() },
                            modifier = Modifier.padding(top = 20.dp).testTag(DASHBOARD_ERROR_TAG),
                        )
                    }
                    else -> Column {
                        state.errorMessage?.let { message ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = viewModel::retryDashboard) { Text("Reintentar") }
                            }
                        }
                        creditNotificationsError?.let { message ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = viewModel::retryDashboard) { Text("Reintentar") }
                            }
                        }
                        if (pendingRecurringPayments > 0) TextButton(onClick = onNavigateToRecurrences,
                            modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(if (pendingRecurringPayments == 1) "1 pago recurrente pendiente" else "$pendingRecurringPayments pagos recurrentes pendientes")
                        }
                        DashboardContent(
                            data = state.dashboardData,
                            instruments = instruments,
                            creditNotifications = creditNotifications,
                            isMasked = isMasked,
                            isFirstUse = shouldShowEmptyDashboard(state, instruments),
                            isArchivedExpanded = isArchivedExpanded,
                            onToggleArchived = { isArchivedExpanded = !isArchivedExpanded },
                            onDeleteArchived = { deleteTarget = it },
                            onReactivateArchived = { row ->
                                val account = instruments.archivedAccounts.firstOrNull { !row.isCard && it.id.value == row.id }
                                val card = instruments.archivedCards.firstOrNull { row.isCard && it.id.value == row.id }
                                val sharesActiveGroup = card is DebitCard &&
                                    instruments.activeAccounts.any { it.id == card.linkedAccountId }
                                val isComputable = !sharesActiveGroup &&
                                    (account?.isComputableForQuota ?: card?.isComputableForQuota ?: true)
                                viewModel.reactivateInstrument(row.id, row.isCard, isComputable)
                            },
                            onToggleMasked = toggleMasked,
                            onAccountClick = onAccountClick,
                            onCardClick = onCardClick,
                            onManageQuota = { showQuotaSelection = true },
                            onNavigateToPlans = onNavigateToPlans,
                            onNavigateToNewAccount = onNavigateToNewAccount,
                            onNavigateToNewTransport = onNavigateToNewTransport,
                            onNavigateToNewCard = onNavigateToNewCard,
                            onNavigateToCalendar = onNavigateToCalendar,
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { row ->
        DeleteInstrumentSheet(
            instrumentId = row.id,
            isCard = row.isCard,
            name = row.title,
            preview = viewModel::instrumentDeletionPreview,
            onConfirm = {
                deleteTarget = null
                viewModel.deleteInstrument(row.id, row.isCard)
            },
            onDismiss = { deleteTarget = null },
        )
    }

    if (showQuotaSelection) {
        val accounts = instruments.activeAccounts.filter { it.isComputableForQuota }
        val cards = instruments.activeCards.filterIsInstance<CreditCard>()
        InstrumentQuotaSelectionDialog(
            accounts = accounts,
            cards = cards,
            selectedIds = instruments.selectedFreeInstrumentIds,
            maxQuota = instruments.maxFreeQuota,
            onDismiss = { showQuotaSelection = false },
            onSave = { ids ->
                viewModel.saveFreeInstrumentSelection(ids)
                showQuotaSelection = false
            },
        )
    }

    if (showRegisterMovementSheet) {
        QuickMovementBottomSheet(
            onDismissRequest = { showRegisterMovementSheet = false },
            onNavigateToNewAccount = onNavigateToNewAccount,
            onSaved = { _ ->
                showRegisterMovementSheet = false
            },
            onMessage = { message ->
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardTopBar(
    displayName: String?,
    unreadNotificationCount: Int,
    onNavigateToNotifications: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val initials = dashboardInitials(displayName)
    val settingsContentDescription = stringResource(R.string.settings_access_content_description)
    val compactLayout = isCompactAccountsLayout()
    val profileAvatar: @Composable () -> Unit = {
        Surface(
            shape = CircleShape,
            color = emeraldColors.incomeBg,
            border = BorderStroke(1.5.dp, emeraldColors.incomeBorder),
            modifier = Modifier.size(46.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (initials != null) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
                        color = emeraldColors.primaryDeep,
                    )
                } else {
                    Icon(Icons.Outlined.PersonOutline, contentDescription = null,
                        tint = emeraldColors.primaryDeep, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
    val topBarActions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The badge and settings control keep their 48dp touch targets in both layouts.
            UnreadNotificationBadge(
                unreadCount = unreadNotificationCount,
                onClick = onNavigateToNotifications,
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = onNavigateToSettings,
                modifier = Modifier.size(48.dp).semantics { contentDescription = settingsContentDescription },
            ) {
                Surface(
                    shape = CircleShape,
                    color = emeraldColors.surfaceCard,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            tint = emeraldColors.primaryText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth().background(emeraldColors.background).statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        maxItemsInEachRow = if (compactLayout) 1 else 2,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            profileAvatar()
            Column(Modifier.weight(1f)) {
                if (!compactLayout) {
                    Text(
                        text = "Bienvenido",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = emeraldColors.secondaryMuted,
                    )
                }
                Text(
                    text = "Mi dinero",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 21.sp),
                    color = emeraldColors.primaryText,
                    maxLines = if (compactLayout) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.weight(0.55f), contentAlignment = Alignment.CenterEnd) {
            topBarActions()
        }
    }
}

internal fun shouldShowEmptyDashboard(
    state: DashboardUiState,
    instruments: InstrumentsUiState,
): Boolean {
    val data = state.dashboardData
    return data != null && !state.isLoading && !instruments.isLoading && state.errorMessage == null &&
        data.liquidAccounts.isEmpty() &&
        data.creditCards.isEmpty() &&
        instruments.activeAccounts.isEmpty() &&
        instruments.activeCards.isEmpty() &&
        instruments.archivedAccounts.isEmpty() &&
        instruments.archivedCards.isEmpty()
}

/** H5: first use. Same layout as the dashboard, with an explicit first step instead of empty lists. */
@Composable
internal fun EmptyDashboardContent(
    onNavigateToNewAccount: () -> Unit,
    onNavigateToNewCard: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToPlans: () -> Unit = {},
    onNavigateToCalendar: (() -> Unit)? = null,
) {
    DashboardContent(
        data = null,
        instruments = InstrumentsUiState(isLoading = false),
        creditNotifications = emptyList(),
        isMasked = LocalBalanceMasked.current,
        isFirstUse = true,
        isArchivedExpanded = false,
        onToggleArchived = {},
        onToggleMasked = {},
        onAccountClick = {},
        onCardClick = {},
        onManageQuota = {},
        onNavigateToPlans = onNavigateToPlans,
        onNavigateToNewAccount = onNavigateToNewAccount,
        onNavigateToNewCard = onNavigateToNewCard,
        modifier = modifier,
        onNavigateToCalendar = onNavigateToCalendar,
    )
}

/** H1–H6: hero, calendar, plan, accounts with their wallets, credit cards and archive. */
@Composable
private fun DashboardContent(
    data: FinancialDashboardData?,
    instruments: InstrumentsUiState,
    creditNotifications: List<CreditUtilizationNotification>,
    isMasked: Boolean,
    isFirstUse: Boolean,
    isArchivedExpanded: Boolean,
    onToggleArchived: () -> Unit,
    onToggleMasked: () -> Unit,
    onAccountClick: (String) -> Unit,
    onCardClick: (String) -> Unit,
    onManageQuota: () -> Unit,
    onNavigateToPlans: () -> Unit,
    onNavigateToNewAccount: () -> Unit,
    onNavigateToNewCard: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToCalendar: (() -> Unit)? = null,
    onNavigateToNewTransport: () -> Unit = onNavigateToNewAccount,
    onReactivateArchived: (ArchivedRow) -> Unit = {},
    onDeleteArchived: (ArchivedRow) -> Unit = {},
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val computableCount = data?.activeComputableCount ?: instruments.activeComputableCount
    val maxQuota = data?.maxFreeQuota ?: instruments.maxFreeQuota

    val liquidAccounts = data?.liquidAccounts.orEmpty()
    val (transportCards, accounts) = remember(liquidAccounts) {
        liquidAccounts.partition { it.account.type == AccountType.TRANSPORT_CARD }
    }
    val activeCreditCards = data?.creditCards.orEmpty().filter { !it.card.isArchived }
    val groups = remember(accounts) { groupAccountsWithWallets(accounts) }

    // The plan quota is shown before any add flow starts, never as a permanent banner.
    var showQuotaLimit by remember { mutableStateOf(false) }
    val quotaFull = maxQuota > 0 && computableCount >= maxQuota
    val addCard = { if (quotaFull) showQuotaLimit = true else onNavigateToNewCard() }
    if (showQuotaLimit) {
        AlertDialog(
            onDismissRequest = { showQuotaLimit = false },
            title = { Text("Llegaste al límite del Plan Free") },
            text = { Text("Tienes $computableCount de $maxQuota cuentas y tarjetas activas. Archiva una o revisa los planes para agregar otra.") },
            confirmButton = {
                TextButton(onClick = { showQuotaLimit = false; onNavigateToPlans() }) { Text("Ver planes") }
            },
            dismissButton = { TextButton(onClick = { showQuotaLimit = false }) { Text("Entendido") } },
        )
    }

    // Affiliated wallets share their account's balance, so they never add to these figures.
    val bankByCurrency = remember(accounts) {
        sumByCurrency(accounts) { it.account.type != AccountType.CASH && it.account.linkedAccountId == null }
    }
    val cashByCurrency = remember(liquidAccounts) {
        sumByCurrency(liquidAccounts) { it.account.type == AccountType.CASH }
    }
    val availableByCurrency = remember(liquidAccounts) { availableMoneyByCurrency(liquidAccounts) }
    val hasUsd =
        liquidAccounts.any { it.balance.currency == Currency.USD } ||
        instruments.activeAccounts.any { it.currency == Currency.USD }

    val archivedRows = remember(data, instruments) {
        val archivedDebtByCard = data?.creditCards.orEmpty()
            .filter { it.card.isArchived && it.debt.minorUnits > 0L }
            .associate { it.card.id to it.debt }
        instruments.archivedAccounts.map { account ->
            val issuer = AccountPreset.normalizedFor(account.type, account.preset)
                ?.takeIf { it != AccountPreset.CASH && it != AccountPreset.GENERIC }?.defaultName
            ArchivedRow(
                id = account.id.value,
                title = account.alias,
                subtitle = listOfNotNull(issuer, account.type.dashboardLabel(), account.currency.name).joinToString(" · "),
                isCard = false,
            )
        } + instruments.archivedCards.map { card ->
            ArchivedRow(
                id = card.id.value,
                title = card.alias ?: "${card.issuer} ${card.network}",
                subtitle = "${card.issuer} · ${card.network} •••• ${card.lastFourDigits}",
                isCard = true,
            )
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "rejected_instruments") {
            com.kipu.app.ui.component.RejectedInstrumentList { id, card ->
                if (card) onCardClick(id)
                else onAccountClick(id)
            }
        }
        item(key = "dashboard_hero") {
            DashboardHero(
                totalPen = Money(availableByCurrency[Currency.PEN] ?: 0L, Currency.PEN),
                totalUsd = if (hasUsd) Money(availableByCurrency[Currency.USD] ?: 0L, Currency.USD) else null,
                bankByCurrency = bankByCurrency,
                cashByCurrency = cashByCurrency,
                isMasked = isMasked,
                onToggleMasked = onToggleMasked,
                modifier = if (isFirstUse) Modifier.testTag("dashboard_empty_balance") else Modifier,
            )
        }

        if (onNavigateToCalendar != null) {
            item(key = "calendar_entry") { DashboardCalendarEntryCard(onClick = onNavigateToCalendar) }
        }

        if (creditNotifications.isNotEmpty()) {
            items(creditNotifications, key = { it.id }) { notification ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCardClick(notification.cardId) },
                    colors = CardDefaults.cardColors(containerColor = emeraldColors.warningBg),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, emeraldColors.warningBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            notification.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = emeraldColors.warningText,
                        )
                        Text(notification.body, style = MaterialTheme.typography.bodySmall, color = emeraldColors.primaryText)
                    }
                }
            }
        }

        item(key = "accounts_section_header") {
            DashboardSectionHeader(
                title = "Cuentas y efectivo",
                addLabel = "Agregar",
                onAdd = onNavigateToNewAccount,
                manageLabel = "Gestionar cupos",
                onManage = onManageQuota,
                // Only after a downgrade leaves more active instruments than the plan allows.
                showManage = maxQuota > 0 && computableCount > maxQuota,
            )
        }
        if (groups.isEmpty()) {
            item(key = "accounts_empty") { DashboardNoAccountsCard(onAddAccount = onNavigateToNewAccount) }
        } else {
            items(groups, key = { it.account.account.id.value }) { group ->
                DashboardAccountGroupCard(group = group, isMasked = isMasked, onAccountClick = onAccountClick)
            }
        }

        if (transportCards.isNotEmpty()) {
            item(key = "transport_section_header") {
                DashboardSectionHeader(
                    title = "Transporte",
                    addLabel = "Agregar",
                    onAdd = onNavigateToNewTransport,
                    manageLabel = "",
                    onManage = {},
                    showManage = false,
                )
            }
            items(transportCards, key = { it.account.id.value }) { transportCard ->
                DashboardAccountGroupCard(
                    group = DashboardAccountGroup(transportCard),
                    isMasked = isMasked,
                    onAccountClick = onAccountClick,
                )
            }
        }

        item(key = "cards_section_header") {
            // Each card opens its own detail, so the header only adds cards.
            DashboardSectionHeader(
                title = "Tarjetas de crédito",
                addLabel = "Agregar",
                onAdd = addCard,
                manageLabel = "",
                onManage = {},
                showManage = false,
                addTag = if (isFirstUse) "dashboard_empty_add_card" else null,
            )
        }
        if (activeCreditCards.isEmpty()) {
            item(key = "cards_empty") { DashboardNoCardsNotice() }
        } else {
            items(activeCreditCards, key = { it.card.id.value }) { creditItem ->
                DashboardCreditCardRow(item = creditItem, onClick = { onCardClick(creditItem.card.id.value) })
            }
        }

        if (archivedRows.isNotEmpty()) {
            item(key = "archived_section") {
                DashboardArchivedSection(
                    rows = archivedRows,
                    expanded = isArchivedExpanded,
                    onToggle = onToggleArchived,
                    onOpen = { row -> if (row.isCard) onCardClick(row.id) else onAccountClick(row.id) },
                    onReactivate = onReactivateArchived,
                    onDelete = onDeleteArchived,
                )
            }
        }

        // Bottom space above floating nav bar
        item(key = "bottom_space") {
            Spacer(modifier = Modifier.height(72.dp).testTag("dashboard_bottom_space"))
        }
    }
}

@Composable
internal fun InstrumentQuotaSelectionDialog(
    accounts: List<Account>,
    cards: List<DomainCard>,
    selectedIds: Set<String>,
    maxQuota: Int,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val allIds = remember(accounts, cards) {
        (accounts.map { it.id.value } + cards.map { it.id.value }).toSet()
    }
    val selected = remember(allIds, selectedIds) {
        mutableStateListOf<String>().apply {
            val existing = selectedIds.intersect(allIds)
            addAll(if (existing.isNotEmpty()) existing else allIds.take(maxQuota))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Instrumentos disponibles",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = emeraldColors.primaryText,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Elige hasta $maxQuota. Los demás conservarán su historial y saldos, pero no podrán usarse mientras superes el límite Free.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = emeraldColors.secondaryMuted,
                )
                Spacer(modifier = Modifier.height(8.dp))
                accounts.forEach { account ->
                    val id = account.id.value
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            modifier = Modifier.semantics { contentDescription = account.alias },
                            enabled = id in selected || selected.size < maxQuota,
                            checked = id in selected,
                            onCheckedChange = { checked ->
                                if (checked && selected.size < maxQuota) selected.add(id)
                                else if (!checked) selected.remove(id)
                            },
                        )
                        Text(account.alias, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = emeraldColors.primaryText)
                    }
                }
                cards.forEach { card ->
                    val id = card.id.value
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            modifier = Modifier.semantics { contentDescription = card.alias ?: "${card.issuer} ${card.lastFourDigits}" },
                            enabled = id in selected || selected.size < maxQuota,
                            checked = id in selected,
                            onCheckedChange = { checked ->
                                if (checked && selected.size < maxQuota) selected.add(id)
                                else if (!checked) selected.remove(id)
                            },
                        )
                        Text(
                            card.alias ?: "${card.issuer} •••• ${card.lastFourDigits}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = emeraldColors.primaryText,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected.toSet()) }) {
                Text("Guardar", fontWeight = FontWeight.Bold, color = emeraldColors.primaryDeep)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = emeraldColors.secondaryMuted)
            }
        },
    )
}
