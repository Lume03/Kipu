package com.kipu.app.feature.movements.presentation

import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties

import com.kipu.app.ui.theme.KipuThemePreviews
import com.kipu.app.ui.theme.KipuTheme
import com.kipu.app.ui.theme.rememberKipuColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.feature.plans.presentation.PlanPurchaseViewModel
import com.kipu.app.feature.plans.domain.model.CommercialOption
import com.kipu.app.feature.plans.domain.model.LocalizedBillingOffer
import com.kipu.app.R
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.movements.domain.model.*
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.KipuOptionalDateField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.kipu.app.ui.component.KipuFilterChip
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.feature.categories.presentation.components.MerchantPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerState
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*

internal val LocalFilterPurchaseViewModel = staticCompositionLocalOf<PlanPurchaseViewModel?> { null }

/** A sheet owns its draft. Closing it never writes applied filters. */
@Composable
fun MovementFiltersSheet(
    state: MovementHistoryUiState,
    onDismiss: () -> Unit,
    onApply: (MovementFilterDraft) -> FilterDraftValidation,
    onVerify: () -> Unit = {},
    onViewPlans: () -> Unit = {},
    onDismissRecovery: () -> Unit = {},
    catalog: MovementFiltersCatalog? = null,
    countDraft: (suspend (MovementFilterDraft) -> Long?)? = null,
) {
    key(state.ownerId) {
        MovementFiltersSheetContent(state, onDismiss, onApply, onVerify, onViewPlans, onDismissRecovery, catalog, countDraft)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MovementFiltersSheetContent(
    state: MovementHistoryUiState,
    onDismiss: () -> Unit,
    onApply: (MovementFilterDraft) -> FilterDraftValidation,
    onVerify: () -> Unit = {},
    onViewPlans: () -> Unit = {},
    onDismissRecovery: () -> Unit = {},
    catalog: MovementFiltersCatalog? = null,
    countDraft: (suspend (MovementFilterDraft) -> Long?)? = null,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberCalmEmeraldColors()
    val compactLayout = LocalConfiguration.current.screenWidthDp < 380 ||
        LocalConfiguration.current.fontScale >= 1.3f
    var draft by rememberSaveable(state.ownerId, stateSaver = MovementFilterDraftSaver) {
        mutableStateOf(
            MovementFilterDraft.fromApplied(
                filters = state.appliedFilters,
                movementType = state.selectedFilterType,
            )
        )
    }
    var errors by remember { mutableStateOf(emptyMap<String, FilterDraftError>()) }
    var validationAttempted by remember { mutableStateOf(false) }
    var showPeriodOptions by rememberSaveable { mutableStateOf(false) }
    var showCustomDates by rememberSaveable { mutableStateOf(false) }
    var cleared by rememberSaveable { mutableStateOf(false) }
    var showUpsell by remember { mutableStateOf(false) }
    val allowed = state.accessStatus == MovementHistoryAccessDecision.Allowed
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var footerHeightPx by remember { mutableIntStateOf(0) }

    fun updateDraft(updated: MovementFilterDraft) {
        draft = updated
        if (validationAttempted) errors = updated.validate().errors
    }

    val rows = state.allTransactions
    val accounts = remember(rows, catalog) {
        val catalogAccounts = catalog?.accounts.orEmpty()
        val liabilityIds = catalogAccounts.filter { it.type == AccountType.CREDIT_LIABILITY }.map { it.id.value }.toSet()
        (catalogAccounts.map { MovementReferenceOption(it.id.value, it.alias) } + rows.flatMap {
            listOfNotNull(
                it.transaction.sourceAccountId?.let { id -> MovementReferenceOption(id, it.sourceAccountAlias ?: "Cuenta histórica") },
                it.transaction.destinationAccountId?.let { id -> MovementReferenceOption(id, it.destinationAccountAlias ?: "Cuenta histórica") }
            )
        }).distinctBy { it.id }.filterNot { it.id in liabilityIds }
    }
    val categories = remember(rows, catalog) {
        (catalog?.categories.orEmpty().map { MovementReferenceOption(it.id, it.displayName) } + rows.mapNotNull { row ->
            row.transaction.categoryId?.let { MovementReferenceOption(it, row.categoryName ?: "Categoría histórica") }
        }).distinctBy { it.id }
    }
    val cards = remember(rows, catalog) {
        (catalog?.cards.orEmpty().map { MovementReferenceOption(it.id.value, it.alias ?: it.issuer) } + rows.mapNotNull { row ->
            row.transaction.cardId?.let { MovementReferenceOption(it, row.cardAlias ?: "Tarjeta histórica") }
        }).distinctBy { it.id }
    }
    val merchants = remember(rows, catalog) {
        (catalog?.merchants.orEmpty().map { MovementReferenceOption(it.id.value, it.name) } + rows.mapNotNull { row ->
            row.transaction.merchantId?.let { MovementReferenceOption(it, row.merchantName ?: "Comercio histórico") }
        }).distinctBy { it.id }
    }

    val emeraldColors = rememberCalmEmeraldColors()

    // Count of active filter criteria
    val activeFilterCount = remember(draft) {
        var count = 0
        if (draft.fromDate.isNotBlank() || draft.toDate.isNotBlank()) count++
        if (draft.movementType != null) count++
        if (draft.accountIds.isNotEmpty() || draft.cardIds.isNotEmpty() || draft.paymentChannels.isNotEmpty()) count++
        if (draft.categoryIds.isNotEmpty()) count++
        if (draft.merchantIds.isNotEmpty()) count++
        if (draft.minAmount.isNotBlank() || draft.maxAmount.isNotBlank()) count++
        if (draft.financialStates.isNotEmpty()) count++
        if (draft.syncStatuses.isNotEmpty()) count++
        if (draft.sources.isNotEmpty()) count++
        count
    }

    val draftToApply = if (allowed || cleared) draft else MovementFilterDraft.fromApplied(state.appliedFilters).copy(
        fromDate = draft.fromDate, toDate = draft.toDate, movementType = draft.movementType,
    )
    val localCount = remember(rows, draftToApply, allowed) {
        draftToApply.visibleResultCount(rows, allowed).toLong()
    }
    val matchingMovementsCount by produceState(
        initialValue = localCount,
        key1 = draftToApply,
        key2 = state.searchQuery,
        key3 = Triple(state.totalFilteredCount, localCount, state.accessStatus),
    ) {
        value = localCount
        if (countDraft != null) {
            delay(120)
            try {
                countDraft(draftToApply)?.let { value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The visible rows remain available for the preview if the history query fails.
            }
        }
    }

    val today = LocalDate.now()
    val fromDateObj = draft.fromDate.toFilterDate()
    val toDateObj = draft.toDate.toFilterDate()
    val isPeriodActive = draft.fromDate.isNotBlank() || draft.toDate.isNotBlank()
    val activePreset = MovementDatePreset.entries.firstOrNull { it.matches(draft, today) }
    val shortDateFormatter = remember { DateTimeFormatter.ofPattern("dd MMM", Locale("es")) }
    val formattedRange = "${fromDateObj?.format(shortDateFormatter) ?: "…"} — ${toDateObj?.format(shortDateFormatter) ?: "…"}"
    val periodSubtitle = when {
        !isPeriodActive -> "Cualquier fecha"
        activePreset != null -> activePreset.label
        else -> formattedRange
    }

    val reducedMotion = rememberReducedMotionEnabled()

    KipuBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("panel_advanced_filters"),
        footer = {
            // STICKY BOTTOM BAR
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                color = themeColors.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { footerHeightPx = it.height }
                    .testTag("sticky_filter_footer")
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    maxItemsInEachRow = if (compactLayout) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            cleared = true
                            showCustomDates = false
                            draft = MovementFilterDraft()
                            errors = emptyMap()
                            validationAttempted = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, themeColors.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = themeColors.inkSecondary),
                        modifier = (if (compactLayout) Modifier.fillMaxWidth() else Modifier.weight(0.32f))
                            .heightIn(min = 48.dp)
                            .testTag("btn_reset_advanced_filters")
                    ) {
                        Text("Limpiar", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }

                    val hasZeroMatches = matchingMovementsCount == 0L
                    val ctaText = when {
                        activeFilterCount == 0 -> "Ver todos ($matchingMovementsCount movimientos)"
                        matchingMovementsCount == 1L -> "Ver 1 movimiento"
                        matchingMovementsCount > 1L -> "Ver $matchingMovementsCount movimientos"
                        else -> "Ver 0 movimientos"
                    }

                    Button(
                        onClick = {
                            val validation = onApply(draftToApply)
                            validationAttempted = true
                            errors = validation.errors
                            if (validation.errors.keys.any { it == "from" || it == "to" }) {
                                showPeriodOptions = true
                                showCustomDates = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasZeroMatches) themeColors.border else themeColors.primary,
                            contentColor = if (hasZeroMatches) themeColors.inkSecondary else themeColors.onPrimary,
                            disabledContainerColor = themeColors.border,
                            disabledContentColor = themeColors.inkSecondary,
                        ),
                        modifier = (if (compactLayout) Modifier.fillMaxWidth() else Modifier.weight(0.68f))
                            .heightIn(min = 48.dp)
                            .testTag("btn_apply_filters")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = ctaText,
                                modifier = if (compactLayout) Modifier.weight(1f) else Modifier,
                                textAlign = if (compactLayout) TextAlign.Center else TextAlign.Start,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        },
        header = {
            Column(Modifier.fillMaxWidth()) {
                // Header Top Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Filtros de movimientos",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = themeColors.inkPrimary
                        )
                        if (activeFilterCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semanticColors.incomeBg,
                            ) {
                                Text(
                                    text = if (activeFilterCount == 1) "1 activo" else "$activeFilterCount activos",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = semanticColors.incomeText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("btn_close_filters")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.history_filter_cancel),
                            tint = themeColors.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Active Filter Chips Bar (Dismissible)
                AnimatedVisibility(
                    visible = activeFilterCount > 0,
                    enter = if (reducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Date chip
                        if (isPeriodActive) {
                            val chipLabel = activePreset?.label ?: formattedRange
                            ActiveFilterDismissChip(
                                text = chipLabel,
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = {
                                    showCustomDates = false
                                    updateDraft(draft.copy(fromDate = "", toDate = ""))
                                }
                            )
                        }

                        // Movement Type chip
                        draft.movementType?.let { type ->
                            val (typeLabel, bgCol, borderCol, textCol) = when (type) {
                                MovementType.EXPENSE -> listOf("Gastos", semanticColors.expenseBg, semanticColors.expenseBorder, semanticColors.expenseText)
                                MovementType.INCOME -> listOf("Ingresos", semanticColors.incomeBg, semanticColors.incomeBorder, semanticColors.incomeText)
                                MovementType.TRANSFER -> listOf("Transferencias", semanticColors.transferBg, semanticColors.transferBorder, semanticColors.transferBlue)
                            }
                            ActiveFilterDismissChip(
                                text = typeLabel as String,
                                bgColor = bgCol as Color,
                                borderColor = borderCol as Color,
                                textColor = textCol as Color,
                                onDismiss = { updateDraft(draft.copy(movementType = null)) }
                            )
                        }

                        // Account chips
                        draft.accountIds.forEach { accId ->
                            val accName = accounts.firstOrNull { it.id == accId }?.label ?: "Cuenta"
                            ActiveFilterDismissChip(
                                text = accName,
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(accountIds = draft.accountIds - accId)) }
                            )
                        }

                        draft.cardIds.forEach { id ->
                            ActiveFilterDismissChip(
                                text = cards.firstOrNull { it.id == id }?.label ?: "Tarjeta",
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(cardIds = draft.cardIds - id)) },
                            )
                        }
                        draft.sources.forEach { source ->
                            ActiveFilterDismissChip(
                                text = "Fuente ${source.filterLabel()}",
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(sources = draft.sources - source)) }
                            )
                        }
                        draft.paymentChannels.forEach { channel ->
                            ActiveFilterDismissChip(
                                text = "Billetera ${channel.label}",
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(paymentChannels = draft.paymentChannels - channel)) }
                            )
                        }

                        // Category chips
                        draft.categoryIds.forEach { catId ->
                            val catName = categories.firstOrNull { it.id == catId }?.label ?: "Categoría"
                            ActiveFilterDismissChip(
                                text = catName,
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(categoryIds = draft.categoryIds - catId)) }
                            )
                        }

                        // Amount chip
                        if (draft.minAmount.isNotBlank() || draft.maxAmount.isNotBlank()) {
                            val currSym = if (draft.currency == "USD") "$ " else "S/ "
                            val amountLabel = if (LocalBalanceMasked.current) {
                                "Importe oculto"
                            } else {
                                "$currSym${draft.minAmount.ifBlank { "0" }} – $currSym${draft.maxAmount.ifBlank { "∞" }}"
                            }
                            ActiveFilterDismissChip(
                                text = amountLabel,
                                bgColor = themeColors.selectedSurface,
                                borderColor = semanticColors.incomeBorder,
                                textColor = themeColors.primary,
                                onDismiss = { updateDraft(draft.copy(minAmount = "", maxAmount = "", currency = null)) }
                            )
                        }
                    }
                }
            }
        }
    ) {
        // IME visibility belongs to the sheet window, not its launching activity.
        val keyboardOpen = WindowInsets.isImeVisible
        val keyboardBottomPadding = if (keyboardOpen) with(LocalDensity.current) { footerHeightPx.toDp() } + 8.dp else 0.dp
        // Scrollable content body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = keyboardBottomPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // CARD 1: Periodo y Fecha
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = themeColors.surfaceSubtle,
                border = BorderStroke(1.dp, semanticColors.incomeBorder),
                modifier = Modifier.fillMaxWidth().animateContentSize().testTag("filter_period_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header of Card 1 (Clickable to collapse/expand)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { showPeriodOptions = !showPeriodOptions }
                            .semantics { stateDescription = if (showPeriodOptions) "Expandido" else "Colapsado" }
                            .testTag("btn_toggle_filter_period"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isPeriodActive) themeColors.primary else themeColors.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarMonth,
                                        contentDescription = null,
                                        tint = if (isPeriodActive) themeColors.onPrimary else themeColors.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Fecha",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = themeColors.inkPrimary
                                    )
                                    if (isPeriodActive) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(Modifier.size(6.dp).background(themeColors.primary, CircleShape))
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = periodSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = themeColors.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                }
                            }
                        }

                        Icon(
                            imageVector = if (showPeriodOptions) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = themeColors.inkSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    if (showPeriodOptions) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MovementDatePreset.entries.forEach { preset ->
                                FilterPresetChip(
                                    label = preset.label,
                                    selected = if (preset == MovementDatePreset.CUSTOM) {
                                        showCustomDates || (isPeriodActive && activePreset == null)
                                    } else !showCustomDates && activePreset == preset,
                                    modifier = Modifier.testTag(if (preset == MovementDatePreset.CUSTOM) {
                                        "btn_filter_dates"
                                    } else "filter_period_${preset.name.lowercase()}"),
                                    onClick = {
                                        showCustomDates = preset == MovementDatePreset.CUSTOM
                                        updateDraft(preset.apply(draft, today))
                                    },
                                )
                            }
                        }
                        if (showCustomDates || (isPeriodActive && activePreset == null)) {
                            KipuOptionalDateField(
                                value = draft.fromDate,
                                onValueChange = { updateDraft(draft.copy(fromDate = it)) },
                                label = "Desde",
                                calendarContentDescription = "Elegir fecha desde",
                                tag = "filter_date_from",
                                calendarOnly = true,
                            )
                            FilterFieldError("from", errors["from"])
                            KipuOptionalDateField(
                                value = draft.toDate,
                                onValueChange = { updateDraft(draft.copy(toDate = it)) },
                                label = "Hasta",
                                calendarContentDescription = "Elegir fecha hasta",
                                tag = "filter_date_to",
                                calendarOnly = true,
                            )
                            FilterFieldError("to", errors["to"])
                        }
                    }
                }
            }

            // SECTION 2: TIPO DE MOVIMIENTO
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "TIPO DE MOVIMIENTO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    ),
                    color = themeColors.inkSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )

                val isLargeScaleTypes = LocalDensity.current.fontScale >= 1.2f
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = themeColors.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isLargeScaleTypes) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MovementTypeSegment(
                                    title = "Todos",
                                    isSelected = draft.movementType == null,
                                    activeColor = themeColors.primary,
                                    modifier = Modifier.weight(1f),
                                    onClick = { updateDraft(draft.copy(movementType = null)) }
                                )
                                MovementTypeSegment(
                                    title = "Gastos",
                                    isSelected = draft.movementType == MovementType.EXPENSE,
                                    bulletColor = semanticColors.expenseText,
                                    activeColor = semanticColors.expenseText,
                                    modifier = Modifier.weight(1f),
                                    onClick = { updateDraft(draft.copy(movementType = MovementType.EXPENSE)) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MovementTypeSegment(
                                    title = "Ingresos",
                                    isSelected = draft.movementType == MovementType.INCOME,
                                    bulletColor = semanticColors.incomeText,
                                    activeColor = semanticColors.incomeText,
                                    modifier = Modifier.weight(1f),
                                    onClick = { updateDraft(draft.copy(movementType = MovementType.INCOME)) }
                                )
                                MovementTypeSegment(
                                    title = "Transferencias",
                                    isSelected = draft.movementType == MovementType.TRANSFER,
                                    bulletColor = semanticColors.transferBlue,
                                    activeColor = semanticColors.transferBlue,
                                    modifier = Modifier.weight(1f),
                                    onClick = { updateDraft(draft.copy(movementType = MovementType.TRANSFER)) }
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MovementTypeSegment(
                                title = "Todos",
                                isSelected = draft.movementType == null,
                                activeColor = themeColors.primary,
                                modifier = Modifier.weight(1f),
                                onClick = { updateDraft(draft.copy(movementType = null)) }
                            )
                            MovementTypeSegment(
                                title = "Gastos",
                                isSelected = draft.movementType == MovementType.EXPENSE,
                                bulletColor = semanticColors.expenseText,
                                activeColor = semanticColors.expenseText,
                                modifier = Modifier.weight(1f),
                                onClick = { updateDraft(draft.copy(movementType = MovementType.EXPENSE)) }
                            )
                            MovementTypeSegment(
                                title = "Ingresos",
                                isSelected = draft.movementType == MovementType.INCOME,
                                bulletColor = semanticColors.incomeText,
                                activeColor = semanticColors.incomeText,
                                modifier = Modifier.weight(1f),
                                onClick = { updateDraft(draft.copy(movementType = MovementType.INCOME)) }
                            )
                            MovementTypeSegment(
                                title = "Transferencias",
                                isSelected = draft.movementType == MovementType.TRANSFER,
                                bulletColor = semanticColors.transferBlue,
                                activeColor = semanticColors.transferBlue,
                                modifier = Modifier.weight(1.6f),
                                onClick = { updateDraft(draft.copy(movementType = MovementType.TRANSFER)) }
                            )
                        }
                    }
                }
            }

            // SECTION 3: Filtros avanzados
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = themeColors.surfaceSubtle,
                border = BorderStroke(1.dp, semanticColors.incomeBorder),
                modifier = Modifier.fillMaxWidth().animateContentSize().testTag("filter_advanced_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header of Advanced Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Filtros avanzados",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = themeColors.inkPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = semanticColors.incomeBg
                            ) {
                                if (allowed) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Verified,
                                            contentDescription = null,
                                            tint = themeColors.primary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = "PRO ACTIVO",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp
                                            ),
                                            color = themeColors.primary
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "PREMIUM",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = themeColors.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (!allowed) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = semanticColors.warningText,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MilitaryTech,
                                contentDescription = null,
                                tint = themeColors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!allowed) {
                        // LOCKED / FREE STATE ROWS
                        LockedAdvancedRow(
                            icon = Icons.Rounded.AccountBalanceWallet,
                            title = "Cuenta o tarjeta",
                            summary = "Todas",
                            onClick = { showUpsell = true }
                        )
                        LockedAdvancedRow(
                            icon = Icons.Rounded.Category,
                            title = "Categoría",
                            summary = "Todas las categorías",
                            onClick = { showUpsell = true }
                        )
                        LockedAdvancedRow(
                            icon = Icons.Rounded.Payments,
                            title = "Importe / Rango",
                            summary = "Cualquier importe",
                            onClick = { showUpsell = true }
                        )
                        LockedAdvancedRow(
                            icon = Icons.Rounded.Storefront,
                            title = "Comercio",
                            summary = "Por comercio o nota",
                            onClick = { showUpsell = true }
                        )

                        LockedAdvancedRow(
                            icon = Icons.Rounded.Category,
                            title = "Fuente",
                            summary = "Todas",
                            onClick = { showUpsell = true }
                        )
                        // Ver Premium CTA button in card
                        Surface(
                            onClick = { showUpsell = true },
                            shape = RoundedCornerShape(12.dp),
                            color = themeColors.selectedSurface,
                            border = BorderStroke(1.dp, semanticColors.incomeBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MilitaryTech,
                                    contentDescription = null,
                                    tint = themeColors.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Ver Premium",
                                    color = themeColors.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        // Fallback & recovery banner support
                        if (state.fallbackUsed || state.recovery != HistoryAccessRecovery.IDLE ||
                            state.accessStatus is MovementHistoryAccessDecision.RevalidationRequired) {
                            MovementAccessCard(state, onViewPlans, onVerify, onDismissRecovery)
                        }
                    } else {
                        // UNLOCKED / PRO PLAN CONTROLS
                        AdvancedFiltersControls(
                            draft = draft,
                            onDraftChange = ::updateDraft,
                            errors = errors,
                            compactLayout = compactLayout,
                            accounts = accounts,
                            categories = categories,
                            cards = cards,
                            merchants = merchants,
                            catalog = catalog,
                            observedChannels = rows.mapNotNull { item ->
                                WalletPaymentChannel.entries.firstOrNull { it.name == item.transaction.paymentChannel }
                            }.toSet(),
                            currencies = (catalog?.accounts.orEmpty()
                                .filter { it.type != AccountType.CREDIT_LIABILITY }.map { it.currency.name } +
                                catalog?.cards.orEmpty().map { it.currency.name } +
                                rows.map { it.transaction.currency }).toSet(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        if (compactLayout) Spacer(Modifier.height(12.dp))


    }

    // MODAL UPSELL KIPU PRO
    if (showUpsell) {
        val purchaseViewModel: PlanPurchaseViewModel = LocalFilterPurchaseViewModel.current ?: hiltViewModel()
        val purchaseState by purchaseViewModel.uiState.collectAsStateWithLifecycle()
        val annualOffer = purchaseState.offers.firstOrNull {
            it.product.option == CommercialOption.ANNUAL && !it.product.storeProductId.startsWith("dev:")
        }
        KipuProUpsellDialog(
            annualOffer = annualOffer,
            onDismiss = { showUpsell = false },
            onGetPro = {
                showUpsell = false
                onViewPlans()
            }
        )
    }
}

/** Dismissible active filter chip matching Stitch Calm Emerald mockups */
@Composable
private fun ActiveFilterDismissChip(
    text: String,
    bgColor: Color,
    borderColor: Color,
    textColor: Color,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.height(30.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 6.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = textColor
            )
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(18.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Quitar filtro",
                    tint = textColor,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/** Preset chip inside Periodo y Fecha card */
@Composable
private fun FilterPresetChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val themeColors = rememberKipuColors()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) themeColors.primary else themeColors.surface,
        border = BorderStroke(1.dp, if (selected) themeColors.primary else themeColors.border),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) themeColors.onPrimary else themeColors.inkPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Segmented item for TIPO DE MOVIMIENTO */
@Composable
private fun MovementTypeSegment(
    title: String,
    isSelected: Boolean,
    activeColor: Color,
    bulletColor: Color? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val themeColors = rememberKipuColors()
    if (isSelected) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = themeColors.surface,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, themeColors.border),
            modifier = modifier.heightIn(min = 34.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                if (bulletColor != null) {
                    Box(Modifier.size(6.dp).background(bulletColor, CircleShape))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = activeColor,
                    textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .heightIn(min = 34.dp)
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = themeColors.inkSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Locked row in Free state with padlock */
@Composable
private fun LockedAdvancedRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    FilterRow(icon, title, summary, Icons.Rounded.Lock, onClick = onClick)
}

@Composable
private fun FilterRow(
    icon: ImageVector,
    title: String,
    summary: String,
    trailing: ImageVector,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = rememberKipuColors()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, null, tint = colors.primary, modifier = Modifier.size(20.dp))
            Text(title, Modifier.weight(1.25f), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium, color = colors.inkPrimary)
            Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = if (active) colors.primary else colors.inkSecondary, textAlign = TextAlign.End,
                maxLines = if (LocalDensity.current.fontScale >= 1.3f) 3 else 2, overflow = TextOverflow.Ellipsis)
            Icon(trailing, null, tint = colors.inkSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun FilterDisclosure(
    tag: String,
    icon: ImageVector,
    title: String,
    summary: String,
    active: Boolean,
    forceOpen: Boolean = false,
    content: @Composable () -> Unit,
) {
    var open by rememberSaveable(tag) { mutableStateOf(false) }
    LaunchedEffect(forceOpen) { if (forceOpen) open = true }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterRow(
            icon, title, summary,
            if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            Modifier.testTag(tag).semantics { stateDescription = if (open) "Expandido" else "Colapsado" },
            active = active,
            onClick = { open = !open },
        )
        if (open) content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FilterChoices(
    tag: String,
    icon: ImageVector,
    title: String,
    emptySummary: String,
    options: List<T>,
    selected: Set<T>,
    label: (T) -> String,
    optionTag: (T) -> String,
    onChange: (Set<T>) -> Unit,
) {
    val selection = options.filter { it in selected }
    val summary = when (selection.size) {
        0 -> emptySummary
        1 -> label(selection.first())
        else -> "${selection.size} seleccionados"
    }
    FilterDisclosure(tag, icon, title, summary, selection.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                KipuFilterChip(
                    selected = option in selected,
                    onClick = { onChange(selected.toggle(option)) },
                    label = { Text(label(option)) },
                    modifier = Modifier.testTag(optionTag(option)),
                )
            }
        }
    }
}

/** Shared amount field for the compact and regular filter layouts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterAmountInput(
    value: String,
    onValueChange: (String) -> Unit,
    currencySymbol: String,
    label: String,
    error: FilterDraftError?,
    field: String,
    testTag: String,
    hiddenDescription: String,
    modifier: Modifier,
) {
    val themeColors = rememberKipuColors()
    val isMasked = LocalBalanceMasked.current
    val bringIntoView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val imeHeight = WindowInsets.ime.getBottom(density)
    LaunchedEffect(focused, imeHeight) {
        if (focused) {
            withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        leadingIcon = { Text(currencySymbol) },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        visualTransformation = if (isMasked) PasswordVisualTransformation() else VisualTransformation.None,
        supportingText = if (error != null) {
            { FilterFieldError(field, error) }
        } else null,
        isError = error != null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = themeColors.primary,
            unfocusedBorderColor = themeColors.outline,
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .bringIntoViewRequester(bringIntoView)
            .onFocusChanged { focused = it.isFocused }
            .testTag(testTag)
            .privateAmount(isMasked, true, hiddenDescription, onValueChange),
    )
}

/** Controls for Unlocked / Pro Plan filters */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AdvancedFiltersControls(
    draft: MovementFilterDraft,
    onDraftChange: (MovementFilterDraft) -> Unit,
    errors: Map<String, FilterDraftError>,
    compactLayout: Boolean,
    accounts: List<MovementReferenceOption>,
    categories: List<MovementReferenceOption>,
    cards: List<MovementReferenceOption>,
    merchants: List<MovementReferenceOption>,
    catalog: MovementFiltersCatalog? = null,
    currencies: Set<String>,
    observedChannels: Set<WalletPaymentChannel>,
) {
    val themeColors = rememberKipuColors()
    val data = catalog ?: MovementFiltersCatalog()
    val catalogAccounts = data.accounts.filter { it.type != AccountType.CREDIT_LIABILITY }
    val catalogAccountIds = catalogAccounts.map { it.id.value }.toSet()
    val catalogCardIds = data.cards.map { it.id.value }.toSet()
    val affiliated = catalogAccounts.mapNotNull { account ->
        account.walletFilterChannel()?.takeIf { account.linkedAccountId != null }?.let { account.id.value to it }
    }.toMap()
    val knownWalletChannels = catalogAccounts.mapNotNull { it.walletFilterChannel() }.toSet()
    val legacyChannels = ((observedChannels - knownWalletChannels) + draft.paymentChannels - affiliated.values.toSet())
        .associateBy { "channel:${it.name}" }
    val walletChannels = affiliated + legacyChannels
    val accountOptions = accounts + legacyChannels.map { (id, channel) ->
        MovementReferenceOption(id, "Billetera ${channel.label}")
    }
    val instruments = accountOptions + cards
    val selectedAccounts = draft.accountIds +
        walletChannels.filterValues { it in draft.paymentChannels }.keys
    val historicalAccounts = (accounts + draft.accountIds.map { MovementReferenceOption(it, "Cuenta histórica") })
        .distinctBy { it.id }.filterNot { it.id in catalogAccountIds }
    val historicalCards = (cards + draft.cardIds.map { MovementReferenceOption(it, "Tarjeta histórica") })
        .distinctBy { it.id }.filterNot { it.id in catalogCardIds }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReferenceSelector(
            title = stringResource(R.string.history_accounts),
            displayTitle = "Cuenta o tarjeta",
            icon = Icons.Rounded.AccountBalanceWallet,
            emptySummary = "Todas",
            options = instruments,
            selected = selectedAccounts + draft.cardIds,
            enabled = true,
            onChange = {},
            selectorContent = { dismiss ->
                AccountSelectorBottomSheet(
                    accounts = catalogAccounts,
                    creditCards = data.cards,
                    purpose = AccountSelectorPurpose.FILTER,
                    title = AccountSelectorDefaults.title(AccountSelectorPurpose.FILTER),
                    subtitle = AccountSelectorDefaults.subtitle(AccountSelectorPurpose.FILTER),
                    selectedAccountIds = selectedAccounts,
                    selectedCardIds = draft.cardIds,
                    onSelectionConfirmed = { accountIds, cardIds ->
                        onDraftChange(draft.withInstruments(accountIds, cardIds, walletChannels))
                    },
                    onDismissRequest = dismiss,
                    historyAccountOptions = historicalAccounts,
                    historyCardOptions = historicalCards,
                    historyWalletOptions = accountOptions.filter { it.id in legacyChannels },
                )
            },
        )

        // Categorías
        ReferenceSelector(
            title = stringResource(R.string.history_categories),
            displayTitle = "Categoría",
            icon = Icons.Rounded.Category,
            emptySummary = "Todas las categorías",
            options = categories,
            selected = draft.categoryIds,
            enabled = true,
            onChange = { onDraftChange(draft.copy(categoryIds = it)) },
            selectorContent = catalog?.let { data -> { dismiss ->
                PastelCategoryPickerBottomSheet(
                    categories = data.categories, selectedCategoryId = null, onSelect = {},
                    onCreateCategory = { _, _, _, _, _ -> Result.failure(UnsupportedOperationException()) },
                    onDismiss = dismiss, title = "Filtrar por categoría", subtitle = "Puedes elegir varias",
                    allowCreate = false, multiSelect = true, selectedCategoryIds = draft.categoryIds,
                    onConfirmMultiple = { onDraftChange(draft.copy(categoryIds = it)) },
                )
            } },
        )

        val currencyOptions = currencies + setOfNotNull(draft.currency)
        val currency = filterAmountCurrency(draft.currency, currencies)
        val symbol = if (currency == "USD") "$" else "S/"
        val hasAmount = draft.minAmount.isNotBlank() || draft.maxAmount.isNotBlank()
        val amountSummary = when {
            !hasAmount -> "Cualquier importe"
            LocalBalanceMasked.current -> "Importe oculto"
            draft.minAmount.isBlank() -> "Hasta $symbol ${draft.maxAmount}"
            draft.maxAmount.isBlank() -> "Desde $symbol ${draft.minAmount}"
            else -> "$symbol ${draft.minAmount} – ${draft.maxAmount}"
        }
        FilterDisclosure(
            tag = "btn_filter_amount",
            icon = Icons.Rounded.Payments,
            title = "Importe / Rango",
            summary = amountSummary,
            active = hasAmount,
            forceOpen = errors.keys.any { it in setOf("min", "max", "currency") },
        ) {
            if (currencyOptions.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencyOptions.sorted().forEach { code ->
                        KipuFilterChip(
                            selected = code == currency,
                            onClick = { onDraftChange(draft.copy(currency = code)) },
                            label = { Text(if (code == "USD") "Dólares" else "Soles") },
                            modifier = Modifier.testTag("filter_currency_$code"),
                        )
                    }
                }
            }
            FilterFieldError("currency", errors["currency"])
            val fields: @Composable (Modifier) -> Unit = { fieldModifier ->
                FilterAmountInput(
                    value = draft.minAmount,
                    onValueChange = { onDraftChange(draft.withAmount(it, draft.maxAmount, currencies)) },
                    currencySymbol = symbol,
                    label = "Mínimo",
                    error = errors["min"], field = "min", testTag = "input_filter_min_amount",
                    hiddenDescription = "Importe mínimo oculto", modifier = fieldModifier,
                )
                FilterAmountInput(
                    value = draft.maxAmount,
                    onValueChange = { onDraftChange(draft.withAmount(draft.minAmount, it, currencies)) },
                    currencySymbol = symbol,
                    label = "Máximo",
                    error = errors["max"], field = "max", testTag = "input_filter_max_amount",
                    hiddenDescription = "Importe máximo oculto", modifier = fieldModifier,
                )
            }
            if (compactLayout) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { fields(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { fields(Modifier.weight(1f)) }
        }

        // Comercios
        ReferenceSelector(
            title = stringResource(R.string.history_merchants),
            displayTitle = "Comercio",
            icon = Icons.Rounded.Storefront,
            emptySummary = "Por comercio o nota",
            options = merchants,
            selected = draft.merchantIds,
            enabled = true,
            onChange = { onDraftChange(draft.copy(merchantIds = it)) },
            selectorContent = catalog?.let { data -> { dismiss ->
                var query by remember { mutableStateOf("") }
                MerchantPickerBottomSheet(
                    state = MerchantPickerState(query = query, catalogEntries = data.merchants,
                        searchResults = data.merchants.filter { it.name.contains(query.trim(), ignoreCase = true) }),
                    onQueryChange = { query = it },
                    onSelectMerchant = { onDraftChange(draft.copy(merchantIds = draft.merchantIds.toggle(it.id.value))) },
                    onSetProvisionalText = {}, onClearSelection = { onDraftChange(draft.copy(merchantIds = emptySet())) },
                    onDismiss = dismiss, title = "Filtrar por comercio", subtitle = "Puedes elegir varios",
                    allowProvisionalText = false, selectedMerchantIds = draft.merchantIds, dismissOnSelect = false,
                )
            } },
        )

        Text("Más filtros", style = MaterialTheme.typography.titleSmall, color = themeColors.inkSecondary,
            modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        FilterChoices(
            "btn_filter_state", Icons.Rounded.CheckCircle, "Estado del movimiento", "Todos",
            MovementFinancialState.entries, draft.financialStates, MovementFinancialState::filterLabel,
            { "chip_filter_${it.name.lowercase()}" },
        ) { onDraftChange(draft.copy(financialStates = it)) }
        FilterChoices(
            "btn_filter_source", Icons.Rounded.Edit, "Fuente", "Todas",
            MovementSource.entries, draft.sources, MovementSource::filterLabel,
            { "chip_filter_source_${it.name.lowercase()}" },
        ) { onDraftChange(draft.copy(sources = it)) }
        FilterChoices(
            "btn_filter_sync", Icons.Rounded.Sync, "Sincronización", "Todos",
            MovementSyncStatus.entries, draft.syncStatuses, MovementSyncStatus::filterLabel,
            { "chip_filter_sync_${it.name.lowercase()}" },
        ) { onDraftChange(draft.copy(syncStatuses = it)) }
    }
}

/** Upsell Modal matching Figma / Stitch Calm Emerald mockup */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KipuProUpsellDialog(
    onDismiss: () -> Unit,
    onGetPro: () -> Unit,
    annualOffer: LocalizedBillingOffer? = null,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberCalmEmeraldColors()
    ModalBottomSheet(
        properties = kipuBottomSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = themeColors.surface,
        modifier = Modifier.testTag("dialog_movement_filter_pro_upsell")
    ) {
        KipuModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Close button on top-right
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = themeColors.inkSecondary)
                }
            }

            // Scrollable content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Top Badge Icon
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semanticColors.incomeBg,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MilitaryTech,
                            contentDescription = null,
                            tint = themeColors.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                // KIPU PRO Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semanticColors.incomeBg
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = themeColors.primary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "KIPU PRO",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = themeColors.primary
                        )
                    }
                }

                // Title & Description
                Text(
                    text = "Filtra sin límites con Kipu Pro",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = themeColors.inkPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Encuentra cualquier transacción filtrando por cuentas específicas, múltiples categorías, comercios frecuentes y rango de importes exactos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = themeColors.inkSecondary,
                    textAlign = TextAlign.Center
                )

                // Benefits Container
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semanticColors.incomeBg,
                    border = BorderStroke(1.dp, semanticColors.incomeBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        UpsellBenefitItem("Filtro por cuentas bancarias y billeteras")
                        UpsellBenefitItem("Múltiples categorías y subcategorías simultáneas")
                        UpsellBenefitItem("Búsqueda por comercio y notas personalizadas")
                        UpsellBenefitItem("Rango de importes mínimo y máximo sin tope")
                    }
                }

                annualOffer?.let { offer ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = semanticColors.incomeBg,
                        border = BorderStroke(1.5.dp, themeColors.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Plan Anual",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = themeColors.inkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = offer.formattedPrice,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = themeColors.primary,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // CTA Button
            Button(
                onClick = onGetPro,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = themeColors.primary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = themeColors.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Obtener Kipu Pro",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = themeColors.onPrimary
                    )
                }
            }

            // Dismiss link
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Continuar con Plan Free",
                    color = themeColors.inkSecondary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}

@Composable
private fun UpsellBenefitItem(text: String) {
    val themeColors = rememberKipuColors()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = themeColors.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = themeColors.inkPrimary
        )
    }
}

@Composable
private fun FilterFieldError(field: String, error: FilterDraftError?) {
    if (error == null) return
    val message = when (field) {
        "from" -> R.string.history_filter_invalid_start_date
        "to" -> if (error == FilterDraftError.RANGE) R.string.history_filter_invalid_date_range else R.string.history_filter_invalid_end_date
        "max" -> if (error == FilterDraftError.RANGE) R.string.history_filter_invalid_amount_range else R.string.history_filter_invalid_amount
        "currency" -> R.string.history_filter_missing_currency
        else -> R.string.history_filter_invalid_amount
    }
    Text(
        text = stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("error_filter_$field")
    )
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value


@KipuThemePreviews
@Composable
private fun MovementFilterUpsellThemePreview() = KipuTheme {
    KipuProUpsellDialog({}, {})
}
