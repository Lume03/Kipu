package com.kipu.app.feature.statements.presentation

import androidx.compose.material3.AlertDialog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.categories.presentation.components.MerchantDiscoveryUi
import com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet
import com.kipu.app.feature.movements.presentation.AccountSelectorPurpose
import com.kipu.app.feature.movements.presentation.CategoryOption
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.feature.receipts.presentation.tealTint
import com.kipu.app.feature.statements.domain.*
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class StatementFilter(val label: String) { ALL("Todos"), SELECTED("Marcados"), REVIEW("Para revisar") }
internal val statementDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("es-PE"))
private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private fun LocalDate.short() = "$dayOfMonth ${MONTHS[monthValue - 1]}"
private fun LocalDate.long() = "${short()} $year"

private fun StatementImportLine.needsCategoryInReview() = needsPurchaseCategory() &&
    duplicateDecision !in setOf(StatementDuplicateDecision.LINK, StatementDuplicateDecision.SKIP)

private fun StatementImportLine.needsReview(state: StatementReviewUiState) =
    (possibleDuplicate && duplicateDecision == null) || kind == StatementLineKind.UNKNOWN ||
        (needsCategoryInReview() && categoryId == null) || id in state.failures || id in state.missingCategoryIds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementReviewScreen(
    state: StatementReviewUiState,
    onBack: () -> Unit,
    onCard: (String) -> Unit,
    onSelect: (StatementImportLine, Boolean) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onEdit: (String, StatementImportLineEdit, () -> Unit) -> Unit,
    onBatchCategory: (String) -> Unit,
    onConfirm: () -> Unit,
    onDiscard: () -> Unit,
    onDismissMessage: () -> Unit,
    onPlans: () -> Unit,
    onViewMovements: () -> Unit = onBack,
    onAcceptSuggestion: (String) -> Unit = {},
    onRejectSuggestion: (String) -> Unit = {},
    onChooseMerchant: (String, String) -> Unit = { _, _ -> },
    onRemoveMerchant: (String) -> Unit = {},
    onRememberAlias: (String, Boolean) -> Unit = { _, _ -> },
    onRememberCategory: (String, Boolean) -> Unit = { _, _ -> },
    merchantDiscovery: MerchantDiscoveryUi? = null,
    queueProgress: String? = null,
    nextStatementLabel: String = "Siguiente estado",
    onNextStatement: (() -> Unit)? = null,
    onDuplicateDecision: (String, StatementDuplicateDecision) -> Unit = { _, _ -> },
    onDuplicateTarget: (String, String) -> Unit = { _, _ -> },
    onAdjustOpeningDebt: (() -> Unit)? = null,
) {
    val palette = rememberCalmEmeraldColors()
    var filter by remember { mutableStateOf(StatementFilter.ALL) }
    var cardPicker by remember { mutableStateOf(false) }
    var categoryPicker by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<String?>(null) }
    var sourceLineId by remember { mutableStateOf<String?>(null) }
    var discardDialog by remember { mutableStateOf(false) }
    var confirmSheet by remember { mutableStateOf(false) }
    var registerRequested by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val savedLine = remember { mutableStateOf(0) }
    val statement = state.snapshot?.statement
    val lines = state.snapshot?.lines.orEmpty()
    val editable = statement?.status == StatementImportStatus.PENDING && !state.busy
    BackHandler(enabled = state.busy) { /* Do not interrupt a ledger batch by leaving the screen. */ }
    LaunchedEffect(state.busy) { if (!state.busy) registerRequested = false }
    LaunchedEffect(savedLine.value) { if (savedLine.value > 0) snackbar.showSnackbar("Cambios guardados", duration = SnackbarDuration.Short) }
    Scaffold(containerColor = palette.background, snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = 4.dp)) },
        topBar = {
            TopAppBar(title = { Text("Revisar estado de cuenta", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack, enabled = !state.busy) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    if (statement?.status == StatementImportStatus.PENDING && state.successCount == null) {
                        IconButton(onClick = { discardDialog = true }, enabled = !state.busy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.DeleteOutline, "Descartar importación")
                        }
                    }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.background, titleContentColor = palette.primaryText,
                    navigationIconContentColor = palette.primaryText, actionIconContentColor = palette.primaryText))
        },
        bottomBar = {
            if (statement?.status == StatementImportStatus.PENDING && state.successCount == null) ReviewBottomBar(state) { confirmSheet = true }
        },
    ) { padding ->
        when {
            state.successCount != null && state.summary != null -> StatementConfirmedSummary(
                state, Modifier.padding(padding), queueProgress, onViewMovements, onNextStatement ?: onBack,
                if (onNextStatement == null) "Listo" else nextStatementLabel, onAdjustOpeningDebt,
            )
            state.successCount != null -> StatementSuccess(state, lines, onViewMovements, onNextStatement ?: onBack)
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("statement_review_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                queueProgress?.let { item { StatementToneChip(it, "teal") } }
                if (lines.any { it.historical }) item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatementToneChip("Histórico", "blue")
                        Text("Anteriores a tu tarjeta en Kipu: quedan en tu historial y no cambian tu saldo.",
                            style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                    }
                }
                if (onNextStatement != null) item {
                    TextButton(onClick = onNextStatement, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (statement?.status == StatementImportStatus.PENDING) "Dejar pendiente y continuar" else nextStatementLabel)
                    }
                }
                state.message?.let { message -> item {
                    StatementNotice(message, onDismiss = onDismissMessage, failed = state.failures.isNotEmpty())
                    if (state.showPremium) TextButton(onClick = onPlans) { Text("Ver planes") }
                } }
                statementLearningWarningsText(state.learningWarnings, lines, state.merchants)?.let { text -> item {
                    StatementNotice(text, Modifier.testTag("statement_learning_warnings"), tone = "warn")
                } }
                if (statement != null) {
                    item { ReviewHero(state, statement, lines, editable, onPickCard = { cardPicker = true }) }
                    val mismatch = listOf(statement.reconciledPen, statement.reconciledUsd).any { it == false }
                    if (mismatch) item {
                        BannerRow(Icons.Filled.WarningAmber, "warn", "Los totales no coinciden",
                            "Revisa los movimientos marcados antes de registrar: algo no cuadra con el PDF.")
                    }
                    if (statement.status == StatementImportStatus.COMPLETED) item { StatementNotice("Ya importaste este estado de cuenta") }
                    if (statement.status == StatementImportStatus.DISCARDED) item { StatementNotice("Esta importación fue descartada") }
                    if (statement.status == StatementImportStatus.PENDING) {
                        item { FilterRow(filter, lines, state) { filter = it } }
                        item {
                            ToolsRow(state, editable, onSelectAll, onCategorize = { categoryPicker = true })
                        }
                    }
                    val visible = lines.filter { line -> when (filter) {
                        StatementFilter.ALL -> true
                        StatementFilter.SELECTED -> line.selected && line.status == StatementImportLineStatus.PENDING
                        StatementFilter.REVIEW -> line.needsReview(state)
                    } }
                    if (lines.isEmpty()) item { EmptyCycle(statement.isDeposit, onBack) }
                    else if (visible.isEmpty()) item { Text("No hay movimientos en este filtro.", color = palette.secondaryMuted, modifier = Modifier.padding(8.dp)) }
                    visible.groupBy { it.occurredDate }.forEach { (day, rows) ->
                        item(key = "day-$day") { DayGroup(day, rows, state, editable, onSelect, onEdit = { editId = it },
                            onAcceptSuggestion = onAcceptSuggestion, onRejectSuggestion = onRejectSuggestion,
                            onDuplicateDecision = onDuplicateDecision, onDuplicateTarget = onDuplicateTarget, onPickSource = { sourceLineId = it }) }
                    }
                }
            }
        }
    }
    if (cardPicker && state.snapshot != null) {
        if (statement?.isDeposit == true) AccountSelectorBottomSheet(
            onDismissRequest = { cardPicker = false }, accounts = emptyList(), debitCards = state.debitCards,
            selectedCardId = statement.cardId, title = "Elegir tarjeta de débito", subtitle = "Los movimientos se registrarán en su cuenta vinculada",
            showNewAccountAction = false, onDebitCardSelected = { cardPicker = false; onCard(it.id.value) })
        else AccountSelectorBottomSheet(
            onDismissRequest = { cardPicker = false }, accounts = emptyList(), creditCards = state.statementCards,
            selectedCardId = statement?.cardId, title = "Elegir tarjeta de crédito", subtitle = "Asigna los movimientos a tu tarjeta Kipu",
            showNewAccountAction = false, onCardSelected = { cardPicker = false; onCard(it.id.value) })
    }
    // Abonos take income categories: offer the kinds the uncategorized lines need; the ViewModel applies each only where it fits.
    val missingIncome = state.selected.filter { it.categoryId == null && it.needsCategoryInReview() }.map { it.kind == StatementLineKind.ACCOUNT_CREDIT }.toSet()
    if (categoryPicker && state.snapshot != null) StatementCategoryPicker(when {
        missingIncome == setOf(true) -> state.incomeCategories
        true in missingIncome -> (state.categories + state.incomeCategories).distinctBy { it.id }
        else -> state.categories
    }, null,
        onSelect = { categoryPicker = false; onBatchCategory(it.id) }, onDismiss = { categoryPicker = false },
        subtitle = when (missingIncome) {
            setOf(true) -> "Selecciona una categoría o subcategoría para clasificar tus ingresos"
            setOf(true, false) -> "Selecciona una categoría o subcategoría para clasificar tus movimientos"
            else -> "Selecciona una categoría o subcategoría para clasificar tu gasto"
        })
    lines.find { it.id == editId && it.status == StatementImportLineStatus.PENDING }?.let { line ->
        if (statement?.status == StatementImportStatus.PENDING && state.successCount == null) StatementLineEditSheet(line, state, source = statement,
            onDismiss = { editId = null }, onSave = { edit -> onEdit(line.id, edit) { editId = null; savedLine.value = savedLine.value + 1 } },
            onChooseMerchant = { onChooseMerchant(line.id, it) }, onRemoveMerchant = { onRemoveMerchant(line.id) },
            onAcceptSuggestion = { onAcceptSuggestion(line.id) }, onRejectSuggestion = { onRejectSuggestion(line.id) },
            onRememberAlias = { onRememberAlias(line.id, it) }, onRememberCategory = { onRememberCategory(line.id, it) },
            merchantDiscovery = merchantDiscovery)
    }
    // Card payment source picked straight from the row: the same edit the line sheet saves, with only the account changed.
    lines.find { it.id == sourceLineId && it.status == StatementImportLineStatus.PENDING }?.let { line ->
        if (editable) AccountSelectorBottomSheet(onDismissRequest = { sourceLineId = null },
            accounts = state.accounts.filter { it.currency == line.currency },
            selectedAccountId = line.sourceAccountId ?: line.suggestedSourceAccountId, allowCreditCards = false,
            purpose = AccountSelectorPurpose.CARD_PAYMENT, title = "Cuenta de origen", subtitle = "Elige desde dónde pagaste la tarjeta",
            showNewAccountAction = false, onAccountSelected = { account ->
                sourceLineId = null
                onEdit(line.id, StatementImportLineEdit(line.description, line.amountMinor, line.occurredDate, line.categoryId, line.kind,
                    line.merchantId, account.linkedAccountId?.value ?: account.id.value)) { savedLine.value = savedLine.value + 1 }
            })
    }
    if (confirmSheet) StatementConfirmSheet(state, onDismiss = { confirmSheet = false }, onCategorize = { confirmSheet = false; categoryPicker = true },
        onConfirm = { confirmSheet = false; registerRequested = true; onConfirm() })
    if (registerRequested && state.busy) StatementRegisteringOverlay()
    if (discardDialog) StatementDiscardDialog(busy = state.busy, onDismiss = { discardDialog = false }, onDiscard = { discardDialog = false; onDiscard() })
}

// ---------------------------------------------------------------------------------------------
// Header: the statement at a glance
// ---------------------------------------------------------------------------------------------

@Composable
private fun ReviewHero(state: StatementReviewUiState, statement: StatementImport, lines: List<StatementImportLine>, editable: Boolean, onPickCard: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val deposit = statement.isDeposit
    Surface(shape = RoundedCornerShape(24.dp), color = palette.surfaceCard, border = BorderStroke(1.dp, palette.borderSubtle), modifier = Modifier.fillMaxWidth().testTag("statement_hero")) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatementBankTile(statement.issuer)
                Column(Modifier.weight(1f)) {
                    Text(if (deposit) "${statement.issuer} · Cuenta de ahorros" else "${statement.issuer} •••• ${statement.cardLastFour}",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Filled.CalendarToday, null, Modifier.size(14.dp), tint = palette.secondaryMuted)
                        Text("${statement.cycleStart.short()} – ${statement.cycleEnd.long()}", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                    }
                    if (deposit) Text("Cuenta •••• ${statement.accountReference.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted,
                        modifier = Modifier.testTag("statement_account_reference"))
                }
                statement.dueDate?.let { StatementToneChip("Vence ${it.short()}", "warn", Icons.Filled.AccessTime) }
            }
            if (deposit) DepositTotals(statement, lines)
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val isMasked = LocalBalanceMasked.current
                listOf(Currency.PEN to statement.reconciledPen, Currency.USD to statement.reconciledUsd).forEach { (currency, matches) ->
                    val rows = lines.filter { it.currency == currency && it.kind != StatementLineKind.INSTALLMENT_MONTHLY_CHARGE }
                    if (rows.isNotEmpty()) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(currency.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = palette.secondaryMuted, letterSpacing = .6.sp)
                        val totalDisplay = statementCurrencyTotal(rows, currency, isMasked = isMasked)
                        Text(
                            totalDisplay,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.primaryText,
                            maxLines = 1,
                            modifier = Modifier.semantics {
                                if (isMasked) {
                                    contentDescription = "Total oculto en ${currency.name}"
                                }
                            },
                        )
                        if (matches == true) StatementToneChip("Verificado", "ok", Icons.Filled.Check) else StatementToneChip("Totales no cuadran", "warn", Icons.Filled.WarningAmber)
                    }
                }
            }
            HorizontalDivider(color = palette.borderSubtle)
            Text("TARJETA DE KIPU", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = palette.secondaryMuted, letterSpacing = .6.sp)
            val card = state.selectedCard
            if (card == null) Surface(onClick = onPickCard, enabled = editable, shape = RoundedCornerShape(16.dp), color = statementTone("warn").bg,
                border = BorderStroke(1.5.dp, statementTone("warn").border), modifier = Modifier.fillMaxWidth().testTag("statement_card_required")) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(statementTone("warn").border.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CreditCard, null, Modifier.size(22.dp), tint = statementTone("warn").fg)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (deposit) "Elige tu tarjeta de débito" else "Elige la tarjeta", fontWeight = FontWeight.Bold, color = palette.primaryText)
                        Text(if (deposit && state.debitCards.isEmpty()) "Agrega los últimos 4 dígitos de tu tarjeta de débito en Mi dinero › editar cuenta" else if (deposit) "Los movimientos se registrarán en su cuenta vinculada" else "Necesaria para registrar",
                            style = MaterialTheme.typography.bodySmall, color = statementTone("warn").fg)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = statementTone("warn").fg)
                }
            } else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.tealTint(.08f)).border(1.5.dp, palette.tealTint(.3f), RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp, 40.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF64BAB0)))), contentAlignment = Alignment.BottomStart) {
                    Text("•••• ${card.lastFourDigits}", Modifier.padding(start = 6.dp, bottom = 4.dp), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text("${card.alias ?: card.issuer} •••• ${card.lastFourDigits}", fontWeight = FontWeight.Bold, color = palette.primaryText, maxLines = 1)
                    // A savings statement carries no card digits to compare: name the account that receives the movements instead.
                    if (card is DebitCard) Text("Cuenta ${state.accounts.find { it.id == card.linkedAccountId }?.alias ?: "vinculada"} · ${card.currency.name}",
                        style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted, maxLines = 1, modifier = Modifier.testTag("statement_linked_account"))
                    else if (card.lastFourDigits == statement.cardLastFour) StatementToneChip("Coincide con el PDF", "ok", Icons.Filled.Check)
                    else Text(card.currency.name, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                }
                TextButton(onClick = onPickCard, enabled = editable, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cambiar", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Savings statement at a glance: per currency, what left (cargos) and what came in (abonos), checked against the PDF summary. */
@Composable
private fun DepositTotals(statement: StatementImport, lines: List<StatementImportLine>) {
    val palette = rememberCalmEmeraldColors()
    val isMasked = LocalBalanceMasked.current
    val labelStyle = MaterialTheme.typography.bodySmall
    val textMeasurer = rememberTextMeasurer()
    val flowLabels = listOf("Cargos", "Abonos")
    val labelWidth = with(LocalDensity.current) {
        flowLabels.maxOf { textMeasurer.measure(it, style = labelStyle, maxLines = 1).size.width }.toDp()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(Currency.PEN to statement.reconciledPen, Currency.USD to statement.reconciledUsd).forEach { (currency, matches) ->
            if (lines.any { it.currency == currency } || currency in statement.accountTotals) Column(Modifier.weight(1f).testTag("statement_deposit_totals_${currency.name}"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(currency.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = palette.secondaryMuted, letterSpacing = .6.sp)
                val totals = statement.accountTotals[currency]
                if (totals != null) {
                    Text("Saldo anterior → Saldo final", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                    val balancesDisplay = if (isMasked) "•••••• → ••••••" else listOf(totals.previousBalanceMinor, totals.closingBalanceMinor).joinToString(" → ") { balance ->
                        balance?.let { statementSymbol(currency) + statementPlainAmount(it) } ?: "—"
                    }
                    Text(
                        balancesDisplay,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText,
                        modifier = Modifier.semantics {
                            if (isMasked) {
                                contentDescription = "Saldos ocultos"
                            }
                        },
                    )
                }
                flowLabels.forEachIndexed { index, label ->
                    val credit = index == 1
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, Modifier.width(labelWidth), style = labelStyle, color = palette.secondaryMuted, softWrap = false)
                        val total = if (credit) totals?.creditsMinor else totals?.debitsMinor
                        val flowDisplay = total?.let { (if (credit) "+" else "−") + statementSymbol(currency) + (if (isMasked) "••••••" else statementPlainAmount(it)) }
                            ?: statementFlowTotal(lines, currency, credit, isMasked = isMasked)
                        Text(
                            flowDisplay,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (credit) palette.incomeText else palette.primaryText,
                            maxLines = 1,
                            modifier = Modifier.semantics {
                                if (isMasked) {
                                    contentDescription = if (credit) "Abonos ocultos" else "Cargos ocultos"
                                }
                            },
                        )
                    }
                }
                if (matches == true) StatementToneChip("Verificado", "ok", Icons.Filled.Check) else StatementToneChip("Totales no cuadran", "warn", Icons.Filled.WarningAmber)
            }
        }
    }
}

@Composable
private fun BannerRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tone: String, title: String, text: String) {
    val t = statementTone(tone)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.bg).border(1.5.dp, t.border, RoundedCornerShape(18.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = t.fg)
        Column {
            Text(title, fontWeight = FontWeight.ExtraBold, color = t.fg)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = t.fg)
        }
    }
}

@Composable
private fun FilterRow(filter: StatementFilter, lines: List<StatementImportLine>, state: StatementReviewUiState, onChange: (StatementFilter) -> Unit) {
    val palette = rememberCalmEmeraldColors()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StatementFilter.entries.forEach { choice ->
            val count = when (choice) {
                StatementFilter.ALL -> lines.size
                StatementFilter.SELECTED -> state.selected.size
                StatementFilter.REVIEW -> lines.count { it.needsReview(state) }
            }
            val on = filter == choice
            val warn = choice == StatementFilter.REVIEW && count > 0
            Surface(onClick = { onChange(choice) }, shape = RoundedCornerShape(21.dp), color = if (on) palette.primaryDeep else palette.surfaceCard,
                contentColor = if (on) palette.onPrimaryDeep else palette.primaryText, border = BorderStroke(1.5.dp, if (on) palette.primaryDeep else palette.borderSubtle),
                modifier = Modifier.heightIn(min = 42.dp).testTag("statement_filter_${choice.name.lowercase()}")) {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(choice.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).clip(CircleShape).background(
                        if (on) palette.onPrimaryDeep.copy(alpha = .22f) else if (warn) statementTone("warn").bg else palette.pillTrack).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                        Text(count.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold,
                            color = if (on) palette.onPrimaryDeep else if (warn) statementTone("warn").fg else palette.secondaryMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolsRow(state: StatementReviewUiState, editable: Boolean, onSelectAll: (Boolean) -> Unit, onCategorize: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val pendingLines = state.snapshot?.lines.orEmpty().filter { it.status == StatementImportLineStatus.PENDING && state.selectable(it) }
    val selectedCount = pendingLines.count { it.selected }
    val toggle = when { pendingLines.isEmpty() || selectedCount == 0 -> ToggleableState.Off; selectedCount == pendingLines.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
    val missing = state.selected.count { it.categoryId == null && it.needsPurchaseCategory() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.weight(1f, fill = false).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = editable) { onSelectAll(toggle != ToggleableState.On) }.padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TriStateCheckbox(state = toggle, onClick = { onSelectAll(toggle != ToggleableState.On) }, enabled = editable,
                modifier = Modifier.semantics { contentDescription = "Seleccionar todo" })
            Text("Seleccionar todo", fontWeight = FontWeight.SemiBold, color = palette.primaryText, maxLines = 2)
        }
        Surface(onClick = onCategorize, enabled = editable && missing > 0, shape = RoundedCornerShape(20.dp), color = palette.tealTint(.14f), contentColor = palette.primaryDeep,
            modifier = Modifier.heightIn(min = 44.dp).testTag("statement_categorize")) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(17.dp))
                Text(if (missing > 0) "Categorizar $missing" else "Todo categorizado", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DayGroup(day: LocalDate, rows: List<StatementImportLine>, state: StatementReviewUiState, editable: Boolean,
    onSelect: (StatementImportLine, Boolean) -> Unit, onEdit: (String) -> Unit, onAcceptSuggestion: (String) -> Unit, onRejectSuggestion: (String) -> Unit,
    onDuplicateDecision: (String, StatementDuplicateDecision) -> Unit,
    onDuplicateTarget: (String, String) -> Unit, onPickSource: (String) -> Unit) {
    val palette = rememberCalmEmeraldColors()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(day.long().uppercase(Locale.ROOT), Modifier.padding(start = 6.dp, top = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold,
            color = palette.secondaryMuted, letterSpacing = .6.sp)
        Column(Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(palette.surfaceCard).border(1.dp, palette.borderSubtle, RoundedCornerShape(22.dp))) {
            rows.forEachIndexed { index, line ->
                StatementLineRow(line, state, editable, onSelect = { onSelect(line, it) }, onEdit = { onEdit(line.id) },
                    onAcceptSuggestion = { onAcceptSuggestion(line.id) }, onRejectSuggestion = { onRejectSuggestion(line.id) },
                    onPickSource = { onPickSource(line.id) })
                if (line.status == StatementImportLineStatus.PENDING &&
                    (line.matchedMovement != null || line.duplicateDecision != null)) {
                    StatementMatchActions(line, editable && state.selectedCard != null &&
                        (state.supportsCurrency(line.currency) || line.historical),
                        onTarget = { onDuplicateTarget(line.id, it) }) { onDuplicateDecision(line.id, it) }
                }
                if (index < rows.lastIndex) HorizontalDivider(color = palette.borderSubtle)
            }
        }
    }
}

@Composable
private fun StatementLineRow(line: StatementImportLine, state: StatementReviewUiState, enabled: Boolean, onSelect: (Boolean) -> Unit, onEdit: () -> Unit,
    onAcceptSuggestion: () -> Unit, onRejectSuggestion: () -> Unit, onPickSource: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val error = state.failures[line.id]?.message() ?: "Elige una categoría para continuar".takeIf { line.id in state.missingCategoryIds }
    val credit = line.isCredit()
    val category = state.categoriesFor(line.kind).find { it.id == line.categoryId }
    val editableLine = enabled && line.status == StatementImportLineStatus.PENDING && line.kind != StatementLineKind.POINTS_REDEMPTION
    Row(Modifier.fillMaxWidth().background(if (error != null) statementTone("bad").bg.copy(alpha = .35f) else Color.Transparent)
        .clickable(enabled = editableLine, onClick = onEdit).testTag("statement_line_${line.id}").padding(horizontal = 12.dp, vertical = 12.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked = line.selected && line.status == StatementImportLineStatus.PENDING, onCheckedChange = onSelect, enabled = enabled && state.selectable(line),
            colors = CheckboxDefaults.colors(checkedColor = palette.primaryDeep, checkmarkColor = palette.onPrimaryDeep),
            modifier = Modifier.semantics { contentDescription = "Seleccionar ${line.description}" })
        val merchant = state.merchants.firstOrNull { it.id.value == line.merchantId }
        when {
            merchant != null -> StatementMerchantLogo(merchant, size = 40.dp)
            line.kind == StatementLineKind.CARD_PAYMENT -> StatementKindTile(Icons.Filled.SwapHoriz, "teal")
            category == null && !line.needsCategoryInReview() -> StatementKindTile(Icons.Filled.ReceiptLong, "gray")
            else -> StatementCategoryTile(category, size = 40.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.description, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.primaryText, maxLines = 2)
            merchant?.let { StatementLineMerchant(line.id, it, category?.displayName) }
            if (line.status == StatementImportLineStatus.PENDING) line.pendingSuggestion(state.merchants)?.let { suggested ->
                StatementMerchantSuggestion(line.id, suggested, enabled = editableLine, onAccept = onAcceptSuggestion, onReject = onRejectSuggestion)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val installment = line.installmentNumber
                val count = line.installmentCount
                when {
                    installment != null && count != null -> StatementToneChip("Cuota $installment/$count", "blue")
                    line.kind == StatementLineKind.CARD_PAYMENT -> StatementToneChip("Transferencia", "ok", Icons.Filled.SwapHoriz)
                    else -> StatementKindChip(line.kind, count)
                }
                if (line.historical) StatementToneChip("Histórico", "blue")
                if (line.matchedMovement == null && line.possibleDuplicate) StatementToneChip("Posible duplicado", "bad", Icons.Filled.WarningAmber)
                if (line.maybeOwnTransfer()) Box(Modifier.testTag("statement_own_transfer_${line.id}")) { StatementToneChip("¿Transferencia propia?", "blue", Icons.Filled.SwapHoriz) }
                if (line.status == StatementImportLineStatus.REGISTERED) StatementToneChip("Registrado", "ok", Icons.Filled.Check)
            }
            // Historical card payments are kept out of the ledger, so they never ask for a source account.
            if (line.kind == StatementLineKind.CARD_PAYMENT && !line.historical) {
                val source = line.sourceAccountId ?: line.suggestedSourceAccountId
                StatementSourceChip(state.accounts.find { (it.linkedAccountId?.value ?: it.id.value) == source },
                    enabled = editableLine, onClick = onPickSource, modifier = Modifier.testTag("statement_source_${line.id}"))
            }
            if (line.kind != StatementLineKind.POINTS_REDEMPTION && line.needsCategoryInReview() && (merchant == null || category == null)) {
                Text(category?.displayName ?: "Sin categoría", style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    color = if (category == null) statementTone("warn").fg else palette.secondaryMuted, fontWeight = if (category == null) FontWeight.Bold else FontWeight.Normal)
            }
            val note = when {
                line.kind == StatementLineKind.POINTS_REDEMPTION -> "El canje de puntos no se registra."
                line.kind == StatementLineKind.REFUND && line.historical -> "Sin la compra original, queda solo en tu historial."
                !state.supportsCurrency(line.currency) && !line.historical -> "Otra moneda que la tarjeta."
                else -> null
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (error != null) Text(error, color = statementTone("bad").fg, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        val isMasked = LocalBalanceMasked.current
        val plainAmountDisplay = if (isMasked) "••••••" else statementPlainAmount(line.amountMinor)
        Column(horizontalAlignment = Alignment.End) {
            Text(
                "${if (credit) "+" else "−"}${statementSymbol(line.currency)}$plainAmountDisplay",
                fontWeight = FontWeight.ExtraBold,
                color = if (credit) palette.incomeText else palette.primaryText,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                modifier = Modifier.semantics {
                    if (isMasked) {
                        contentDescription = if (credit) "Abono oculto" else "Cargo oculto"
                    }
                },
            )
        }
    }
    val number = line.installmentNumber
    val count = line.installmentCount
    if (number != null && count != null) Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        line.installmentTeaBps?.let { tea ->
            val rate = String.format(Locale.forLanguageTag("es-PE"), "%.2f", tea / 100.0)
            Text("TEA $rate % · ${if (tea > 0 || (line.installmentInterestMinor ?: 0) > 0) "con interés" else "sin interés"}",
                style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
        }
        if (number > 1 && number < count && line.duplicateDecision != StatementDuplicateDecision.LINK &&
            (line.matchedMovement == null || line.duplicateDecision == StatementDuplicateDecision.IMPORT_ANYWAY)) {
            Text("Cuotas 1–$number facturadas · ${count - number} pendientes", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatementMatchActions(line: StatementImportLine, enabled: Boolean,
    onTarget: (String) -> Unit,
    onDecision: (StatementDuplicateDecision) -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val match = line.matchedMovement
    val masked = LocalBalanceMasked.current
    var choosingTarget by remember(line.id) { mutableStateOf(false) }
    // One line naming what is already in Kipu, then the three answers as compact text chips on one row.
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp).testTag("statement_match_${line.id}")) {
        val matchText = if (match == null) {
            if (line.duplicateDecision == StatementDuplicateDecision.LINK) "La coincidencia ya no está disponible"
            else "Elige cómo registrarlo"
        } else {
            val label = if (match.ambiguous) "Varias coincidencias" else "Ya registrado"
            "$label · ${match.description} · ${match.occurredDate.short()} · ${statementAmount(match.currency, match.amountMinor, masked)}"
        }
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Link, null, Modifier.size(15.dp), tint = statementTone("warn").fg)
            Text(matchText, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.primaryText,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((decision, action) in listOf(
                StatementDuplicateDecision.LINK to "Enlazar",
                StatementDuplicateDecision.IMPORT_ANYWAY to "Importar igual",
                StatementDuplicateDecision.SKIP to "Omitir",
            )) {
                if (decision == StatementDuplicateDecision.IMPORT_ANYWAY && line.historical && line.kind == StatementLineKind.CARD_PAYMENT) continue
                val chosen = line.duplicateDecision == decision
                TextButton(onClick = {
                    if (decision == StatementDuplicateDecision.LINK && match?.ambiguous != false) choosingTarget = true
                    else onDecision(decision)
                }, enabled = enabled &&
                    (decision != StatementDuplicateDecision.LINK || match?.ambiguous == false || line.duplicateCandidates.isNotEmpty()),
                    shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.textButtonColors(containerColor = if (chosen) palette.tealTint(.14f) else Color.Transparent,
                        contentColor = if (chosen) palette.primaryDeep else palette.secondaryMuted),
                    modifier = Modifier.semantics { selected = chosen }) {
                    if (chosen) { Icon(Icons.Filled.Check, null, Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)) }
                    Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.SemiBold)
                }
            }
        }
    }
    if (choosingTarget) AlertDialog(
        onDismissRequest = { choosingTarget = false },
        title = { Text("Elige la compra que quieres enlazar") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                line.duplicateCandidates.forEachIndexed { index, candidate ->
                    TextButton(onClick = { choosingTarget = false; onTarget(candidate.id) }) {
                        Text("Compra ${index + 1} · ${candidate.description} · ${candidate.occurredDate.short()} · " +
                            statementAmount(candidate.currency, candidate.amountMinor, masked))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosingTarget = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun EmptyCycle(deposit: Boolean, onBack: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(palette.pillTrack), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ReceiptLong, null, Modifier.size(34.dp), tint = palette.secondaryMuted)
        }
        Text(if (deposit) "No hay movimientos en este periodo" else "No hay movimientos en este ciclo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, color = palette.primaryText)
        Text(if (deposit) "El estado se leyó bien, pero no trae cargos ni abonos en este periodo." else "El estado se leyó bien, pero no trae compras en este ciclo.", style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted, textAlign = TextAlign.Center)
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Volver", fontWeight = FontWeight.Bold) }
    }
}

// ---------------------------------------------------------------------------------------------
// Bottom bar, confirmation, registering and success
// ---------------------------------------------------------------------------------------------

@Composable
private fun ReviewBottomBar(state: StatementReviewUiState, onRegister: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val deposit = state.snapshot?.statement?.isDeposit == true
    Surface(color = palette.surfaceCard, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val isMasked = LocalBalanceMasked.current
                Text("${state.selected.size} seleccionados", fontWeight = FontWeight.ExtraBold, color = palette.primaryText, modifier = Modifier.testTag("statement_selected_count"))
                val summaryText = if (isMasked) "Importes ocultos" else if (deposit) statementFlowTotals(state.selected) else statementTotals(state.selected)
                Text(summaryText, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted, modifier = Modifier.testTag("statement_selected_summary"))
            }
            Button(onClick = onRegister, enabled = state.canConfirm, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primaryDeep, contentColor = palette.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("statement_confirm")) {
                if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), color = palette.onPrimaryDeep, strokeWidth = 2.dp)
                else { Text(if (state.selected.isEmpty() && state.hasExplicitOmissions) "Confirmar omisiones" else "Registrar ${state.selected.size} movimientos",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            }
            when {
                state.selectedCard == null -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.WarningAmber, null, Modifier.size(14.dp), tint = statementTone("warn").fg)
                    Text(if (deposit) "Elige la tarjeta de débito para continuar" else "Elige la tarjeta para continuar", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = statementTone("warn").fg)
                }
                state.selected.isEmpty() && !state.hasExplicitOmissions -> Text("Marca al menos un movimiento para registrar.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatementConfirmSheet(state: StatementReviewUiState, onDismiss: () -> Unit, onCategorize: () -> Unit, onConfirm: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val selected = state.selected
    val missing = selected.count { it.categoryId == null && it.needsCategoryInReview() }
    val registerLabel = if (selected.isEmpty()) "Confirmar omisiones" else "Registrar ${selected.size} movimientos"
    val deposit = state.snapshot?.statement?.isDeposit == true
    val linkedAccount = (state.selectedCard as? DebitCard)?.let { card -> state.accounts.find { it.id == card.linkedAccountId } }
    val isMasked = LocalBalanceMasked.current
    fun group(title: String, kinds: Set<StatementLineKind>): Triple<String, Int, String>? {
        val rows = selected.filter { it.kind in kinds }
        if (rows.isEmpty()) return null
        return Triple(title, rows.size, rows.groupBy { it.currency }.entries.joinToString(" · ") { (c, r) -> statementCurrencyTotal(r, c, isMasked = isMasked) })
    }
    fun flow(title: String, credit: Boolean): Triple<String, Int, String>? {
        val rows = selected.filter { it.isCredit() == credit }
        if (rows.isEmpty()) return null
        return Triple(title, rows.size, rows.map { it.currency }.distinct().joinToString(" · ") { statementFlowTotal(rows, it, credit, isMasked = isMasked) })
    }
    val groups = if (deposit) listOfNotNull(flow("Cargos", false), flow("Abonos", true)) else listOfNotNull(
        group("Compras", setOf(StatementLineKind.PURCHASE, StatementLineKind.INSTALLMENT_PURCHASE)),
        group("Devoluciones", setOf(StatementLineKind.REFUND)), group("Pagos de tarjeta", setOf(StatementLineKind.CARD_PAYMENT)),
        group("Intereses", setOf(StatementLineKind.INTEREST)), group("Seguros y comisiones", setOf(StatementLineKind.INSURANCE, StatementLineKind.FEE)),
        group("Por revisar", setOf(StatementLineKind.UNKNOWN)),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = palette.surfaceCard,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), modifier = Modifier.testTag("statement_confirm_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(registerLabel, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
                state.selectedCard?.let { card ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.tealTint(.08f)).border(1.5.dp, palette.tealTint(.3f), RoundedCornerShape(16.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.CreditCard, null, tint = palette.primaryDeep)
                        Column {
                            Text("SE REGISTRAN EN", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = palette.primaryDeep, letterSpacing = .6.sp)
                            Text("${card.alias ?: card.issuer} •••• ${card.lastFourDigits}", fontWeight = FontWeight.Bold, color = palette.primaryText)
                            linkedAccount?.let { Text("Cuenta ${it.alias}", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted) }
                        }
                    }
                }
                Column {
                    groups.forEach { (title, count, total) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), color = palette.primaryText)
                            Text("$count", color = palette.secondaryMuted, modifier = Modifier.padding(end = 12.dp))
                            Text(total, fontWeight = FontWeight.Bold, color = palette.primaryText, maxLines = 1)
                        }
                        HorizontalDivider(color = palette.borderSubtle)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(palette.pillTrack).padding(12.dp)) {
                        Text("${selected.size - missing}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
                        Text("listos", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (missing > 0) statementTone("warn").bg else palette.pillTrack)
                        .clickable(enabled = missing > 0, onClick = onCategorize).padding(12.dp)) {
                        Text("$missing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = if (missing > 0) statementTone("warn").fg else palette.primaryText)
                        Text(if (missing > 0) "sin categoría · Categorizar" else "sin categoría", style = MaterialTheme.typography.bodySmall,
                            color = if (missing > 0) statementTone("warn").fg else palette.secondaryMuted, fontWeight = if (missing > 0) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                Text(when {
                    selected.isEmpty() -> "Los movimientos sin marcar se omitirán de esta importación."
                    deposit -> "Se registrarán ${selected.size} movimientos en ${linkedAccount?.alias ?: "la cuenta vinculada"}: los cargos como gastos y los abonos como ingresos. Podrás editarlos después."
                    else -> "Las líneas históricas se guardan para tu historial. Las compras y pagos nuevos desde el alta de la tarjeta pueden actualizar tus saldos."
                }, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = onConfirm, enabled = missing == 0, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primaryDeep, contentColor = palette.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("statement_confirm_sheet_register")) {
                Text(if (missing > 0) "Categoriza $missing para registrar" else registerLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Seguir revisando", fontWeight = FontWeight.Bold, color = palette.secondaryMuted) }
        }
    }
}

@Composable
private fun StatementRegisteringOverlay() {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF073F3A)))).testTag("statement_registering"), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(32.dp)) {
                CircularProgressIndicator(Modifier.size(72.dp), color = Color(0xFF5EEAD4), trackColor = Color.White.copy(alpha = .2f), strokeWidth = 7.dp)
                Text("Registrando movimientos…", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Text("No cierres Kipu. Esto toma unos segundos.", color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StatementConfirmedSummary(
    state: StatementReviewUiState,
    modifier: Modifier,
    queueProgress: String?,
    onViewMovements: () -> Unit,
    onDone: () -> Unit,
    doneLabel: String,
    onAdjustOpeningDebt: (() -> Unit)?,
) {
    val summary = requireNotNull(state.summary)
    val palette = rememberCalmEmeraldColors()
    LazyColumn(modifier.fillMaxSize().testTag("statement_success"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            StatementSummaryHero("Estado de cuenta confirmado", state.snapshot?.statement?.label(), chip = queueProgress)
        }
        item {
            Surface(color = palette.surfaceCard, shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, palette.borderSubtle)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatementCounts(listOf(summary))
                    if (state.snapshot?.statement?.isDeposit != true && (summary.bankTotals.isNotEmpty() || summary.kipuDebt.isNotEmpty())) {
                        HorizontalDivider(color = palette.borderSubtle)
                        StatementDebtComparison(summary, onAdjustOpeningDebt?.takeIf { summary.canAdjustOpeningDebt }, enabled = !state.busy)
                    }
                }
            }
        }
        statementLearningWarningsText(state.learningWarnings, state.snapshot?.lines.orEmpty(), state.merchants)?.let { text ->
            item { StatementNotice(text, Modifier.testTag("statement_learning_warnings"), tone = "warn") }
        }
        item {
            Button(onClick = onDone, enabled = !state.busy, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primaryDeep, contentColor = palette.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(doneLabel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
            TextButton(onClick = onViewMovements, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Ver movimientos", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun StatementSuccess(state: StatementReviewUiState, lines: List<StatementImportLine>, onViewMovements: () -> Unit, onDone: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val registered = lines.filter { it.status == StatementImportLineStatus.REGISTERED }
    val categorized = registered.count { it.categoryId != null }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF073F3A))))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(48.dp))
            Box(Modifier.size(112.dp).clip(CircleShape).background(Color.White.copy(alpha = .18f)).border(3.dp, Color.White.copy(alpha = .55f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, Modifier.size(58.dp), tint = Color.White)
            }
            Spacer(Modifier.height(26.dp))
            Text("${state.successCount} movimientos registrados", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, modifier = Modifier.testTag("statement_success"))
            statementLearningWarningsText(state.learningWarnings, lines, state.merchants)?.let { text ->
                Spacer(Modifier.height(16.dp))
                StatementNotice(text, Modifier.testTag("statement_learning_warnings"), tone = "warn")
            }
            Spacer(Modifier.height(10.dp))
            Text(if (state.snapshot?.statement?.isDeposit == true) "Ya están en tu cuenta como gastos e ingresos." else "Puedes revisar los movimientos desde tu tarjeta.", color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (registered.isNotEmpty()) Row(Modifier.padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SuccessStat("$categorized", "con categoría", Modifier.weight(1f))
                SuccessStat("${registered.size - categorized}", "sin categoría", Modifier.weight(1f))
            }
            Spacer(Modifier.height(32.dp))
            Button(onClick = onViewMovements, shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0B5F58)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Ver movimientos", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium) }
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Listo", color = Color.White.copy(alpha = .9f), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun SuccessStat(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .14f)).border(1.dp, Color.White.copy(alpha = .2f), RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(value, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StatementDiscardDialog(busy: Boolean, onDismiss: () -> Unit, onDiscard: () -> Unit) {
    val palette = rememberCalmEmeraldColors()
    val bad = statementTone("bad")
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = palette.surfaceCard, shadowElevation = 20.dp, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("statement_discard_dialog")) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(22.dp)).background(bad.bg), contentAlignment = Alignment.Center) { Icon(Icons.Filled.DeleteOutline, null, Modifier.size(30.dp), tint = bad.fg) }
                Text("¿Descartar esta importación?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, color = palette.primaryText)
                Text("Se descartarán los movimientos pendientes y lo que ya elegiste. Los movimientos que ya registraste se conservan; tu saldo no cambia.",
                    style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Button(onClick = onDiscard, enabled = !busy, shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("statement_confirm_discard")) {
                    Icon(Icons.Filled.DeleteOutline, null, Modifier.size(19.dp)); Spacer(Modifier.width(9.dp)); Text("Sí, descartar", fontWeight = FontWeight.Bold)
                }
                Button(onClick = onDismiss, shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = palette.pillTrack, contentColor = palette.primaryText),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("Seguir revisando", fontWeight = FontWeight.Bold) }
                Text("Si solo quieres pausar, sal con la flecha: te guardamos un borrador.", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun StatementNotice(text: String, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null, failed: Boolean = false,
    tone: String = if (failed) "bad" else "teal") {
    val t = statementTone(tone)
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.bg).border(1.dp, t.border, RoundedCornerShape(16.dp)).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = t.fg)
        if (onDismiss != null) TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Entendido", fontWeight = FontWeight.Bold, color = t.fg) }
    }
}

@Composable
internal fun StatementCategoryPicker(categories: List<CategoryOption>, selected: String?, onSelect: (CategoryOption) -> Unit, onDismiss: () -> Unit,
    subtitle: String = "Selecciona una categoría o subcategoría para clasificar tu gasto") {
    PastelCategoryPickerBottomSheet(categories = categories, selectedCategoryId = selected, onSelect = onSelect, subtitle = subtitle,
        onCreateCategory = { _, _, _, _, _ -> Result.failure(UnsupportedOperationException()) },
        onDismiss = onDismiss, allowCreate = false, directSelectionMode = true)
}
internal fun statementTotals(lines: List<StatementImportLine>): String = lines.groupBy { it.currency }.entries.joinToString(" · ") { (currency, rows) ->
    val amount = rows.fold(BigDecimal.ZERO) { total, line ->
        total + BigDecimal.valueOf(line.amountMinor).let { if (line.kind == StatementLineKind.REFUND || line.kind == StatementLineKind.CARD_PAYMENT) -it else it }
    }.movePointLeft(2).toPlainString()
    "${currency.name} $amount"
}.ifEmpty { "Sin importe" }

/** Savings statement: per currency, cargos and abonos apart; they are different movements, never netted. */
internal fun statementFlowTotals(lines: List<StatementImportLine>): String = lines.groupBy { it.currency }.entries.joinToString(" · ") { (currency, rows) ->
    "${currency.name} −${statementPlainAmount(rows.filterNot { it.isCredit() }.sumOf { it.amountMinor })} / +${statementPlainAmount(rows.filter { it.isCredit() }.sumOf { it.amountMinor })}"
}.ifEmpty { "Sin importe" }
