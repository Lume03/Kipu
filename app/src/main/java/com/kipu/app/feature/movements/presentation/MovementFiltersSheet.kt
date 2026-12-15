package com.kipu.app.feature.movements.presentation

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
import com.kipu.app.ui.component.currencySymbol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.role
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
    var openSection by rememberSaveable { mutableStateOf<String?>(null) }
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

    fun toggleSection(id: String) {
        openSection = if (openSection == id) null else id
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
    val shortDateFormatter = remember { com.kipu.app.ui.component.kipuDateFormatter("dd MMM") }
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
                                openSection = SECTION_PERIOD
                                showCustomDates = true
                            } else if (validation.errors.keys.any { it in setOf("min", "max", "currency") }) {
                                openSection = SECTION_AMOUNT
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
                            val currSym = "${currencySymbol(draft.currency ?: "PEN")} "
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
        // Scrollable content body: a compact list of sections, only one open at a time.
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
            FilterGroup(reducedMotion) {
                // Fecha
                FilterSection(
                    tag = "btn_toggle_filter_period",
                    icon = Icons.Rounded.CalendarMonth,
                    title = "Fecha",
                    summary = periodSubtitle,
                    active = isPeriodActive,
                    open = openSection == SECTION_PERIOD,
                    onToggle = { toggleSection(SECTION_PERIOD) },
                    modifier = Modifier.testTag("filter_period_card"),
                ) {
                    val customSelected = showCustomDates || (isPeriodActive && activePreset == null)
                    Column(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MovementDatePreset.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { preset ->
                                    FilterOptionTile(
                                        label = preset.label,
                                        selected = if (preset == MovementDatePreset.CUSTOM) customSelected
                                            else !showCustomDates && activePreset == preset,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(if (preset == MovementDatePreset.CUSTOM) {
                                                "btn_filter_dates"
                                            } else "filter_period_${preset.name.lowercase()}"),
                                        onClick = {
                                            showCustomDates = preset == MovementDatePreset.CUSTOM
                                            updateDraft(preset.apply(draft, today))
                                        },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (customSelected) {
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

                FilterGroupDivider()

                // Tipo de movimiento: mutually exclusive, shown as a radio list.
                val typeOptions = listOf(
                    Triple<MovementType?, String, Color?>(null, "Todos", null),
                    Triple(MovementType.EXPENSE, "Gastos", semanticColors.expenseText),
                    Triple(MovementType.INCOME, "Ingresos", semanticColors.incomeText),
                    Triple(MovementType.TRANSFER, "Transferencias", semanticColors.transferBlue),
                )
                FilterSection(
                    tag = "btn_toggle_filter_type",
                    icon = Icons.Rounded.SwapVert,
                    title = "Tipo de movimiento",
                    summary = typeOptions.first { it.first == draft.movementType }.second,
                    active = draft.movementType != null,
                    open = openSection == SECTION_TYPE,
                    onToggle = { toggleSection(SECTION_TYPE) },
                ) {
                    Column(Modifier.fillMaxWidth().selectableGroup()) {
                        typeOptions.forEach { (type, label, dot) ->
                            FilterRadioRow(
                                label = label,
                                selected = draft.movementType == type,
                                dotColor = dot,
                                modifier = Modifier.testTag("filter_type_${type?.name?.lowercase() ?: "all"}"),
                                onClick = { updateDraft(draft.copy(movementType = type)) },
                            )
                        }
                    }
                }
            }

            // Filtros avanzados
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Free: the usable filters come first; the Premium ones wait in one collapsed row.
                if (allowed) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Text(
                        text = "Filtros avanzados",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = themeColors.inkPrimary
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = semanticColors.incomeBg) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = if (allowed) Icons.Rounded.Verified else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = themeColors.primary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = if (allowed) "PRO ACTIVO" else "PREMIUM",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = themeColors.primary
                            )
                        }
                    }
                }

                if (!allowed) {
                    // LOCKED / FREE STATE: one disclosure row instead of five locked rows and an upsell.
                    var premiumExpanded by rememberSaveable { mutableStateOf(false) }
                    FilterGroup(reducedMotion, Modifier.testTag("filter_premium_disclosure")) {
                        FilterSectionRow(
                            Icons.Rounded.Lock,
                            PREMIUM_FILTERS_TITLE,
                            PREMIUM_FILTERS_SUMMARY,
                            active = false,
                            trailing = if (premiumExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            onClick = { premiumExpanded = !premiumExpanded },
                        )
                    }
                    if (premiumExpanded) FilterGroup(reducedMotion, Modifier.testTag("filter_advanced_card")) {
                        LockedAdvancedRow(Icons.Rounded.AccountBalanceWallet, "Cuenta o tarjeta", "Todas") { showUpsell = true }
                        FilterGroupDivider()
                        LockedAdvancedRow(Icons.Rounded.Category, "Categoría", "Todas las categorías") { showUpsell = true }
                        FilterGroupDivider()
                        LockedAdvancedRow(Icons.Rounded.Payments, "Importe / Rango", "Cualquier importe") { showUpsell = true }
                        FilterGroupDivider()
                        LockedAdvancedRow(Icons.Rounded.Storefront, "Comercio", "Por comercio o nota") { showUpsell = true }
                        FilterGroupDivider()
                        LockedAdvancedRow(Icons.Rounded.Edit, "Fuente", "Todas") { showUpsell = true }
                    }
                    if (premiumExpanded) OutlinedButton(
                        onClick = { showUpsell = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semanticColors.incomeBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = themeColors.selectedSurface,
                            contentColor = themeColors.primary,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MilitaryTech,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = "Ver Premium", fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                        reducedMotion = reducedMotion,
                        openSection = openSection,
                        onToggleSection = ::toggleSection,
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

private const val SECTION_PERIOD = "period"
private const val SECTION_TYPE = "type"
private const val SECTION_AMOUNT = "amount"
private const val SECTION_STATE = "state"
private const val SECTION_SOURCE = "source"
private const val SECTION_SYNC = "sync"

/** Rounded container holding a list of filter rows, like the grouped rows in Ajustes. */
@Composable
private fun FilterGroup(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = rememberKipuColors()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .fillMaxWidth()
            .then(if (reducedMotion) Modifier else Modifier.animateContentSize()),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun FilterGroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp),
        thickness = 1.dp,
        color = rememberKipuColors().border,
    )
}

/** Compact row: tinted icon, title, current value and trailing affordance. */
@Composable
private fun FilterSectionRow(
    icon: ImageVector,
    title: String,
    summary: String,
    active: Boolean,
    trailing: ImageVector,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onClick: () -> Unit,
) {
    val colors = rememberKipuColors()
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .then(
                if (expanded != null) {
                    Modifier.semantics { stateDescription = if (expanded) "Expandido" else "Colapsado" }
                } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (active) colors.primary else colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) colors.onPrimary else colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkPrimary,
                maxLines = if (largeFont) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (active) colors.primary else colors.inkSecondary,
                maxLines = if (largeFont) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(trailing, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(20.dp))
    }
}

/** Expandable section; the caller owns which section is open so only one opens at a time. */
@Composable
private fun FilterSection(
    tag: String,
    icon: ImageVector,
    title: String,
    summary: String,
    active: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        FilterSectionRow(
            icon = icon,
            title = title,
            summary = summary,
            active = active,
            trailing = if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            modifier = Modifier.testTag(tag),
            expanded = open,
            onClick = onToggle,
        )
        if (open) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/** Locked row in Free state with padlock */
@Composable
private fun LockedAdvancedRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    FilterSectionRow(icon, title, summary, active = false, trailing = Icons.Rounded.Lock, onClick = onClick)
}

/** Uniform-width option for exclusive presets (dates). */
@Composable
private fun FilterOptionTile(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = rememberKipuColors()
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primary else colors.surfaceSubtle,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.border),
        modifier = modifier
            .heightIn(min = 44.dp)
            .semantics { role = Role.RadioButton },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) colors.onPrimary else colors.inkPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/** Radio row for mutually exclusive options. */
@Composable
private fun FilterRadioRow(
    label: String,
    selected: Boolean,
    dotColor: Color?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = rememberKipuColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = colors.primary, unselectedColor = colors.inkSecondary),
            modifier = Modifier.padding(start = 4.dp),
        )
        if (dotColor != null) Box(Modifier.size(8.dp).background(dotColor, CircleShape))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = colors.inkPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Standard-height Material filter chip (32dp visual, 48dp touch target). */
@Composable
private fun CompactFilterChip(
    selected: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
        shape = RoundedCornerShape(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier,
    )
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
    open: Boolean,
    onToggle: () -> Unit,
    onChange: (Set<T>) -> Unit,
) {
    val selection = options.filter { it in selected }
    val summary = when (selection.size) {
        0 -> emptySummary
        1 -> label(selection.first())
        else -> "${selection.size} seleccionados"
    }
    FilterSection(tag, icon, title, summary, selection.isNotEmpty(), open, onToggle) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                CompactFilterChip(
                    selected = option in selected,
                    label = label(option),
                    modifier = Modifier.testTag(optionTag(option)),
                    onClick = { onChange(selected.toggle(option)) },
                )
            }
        }
    }
}

/** Reference row (account, category, merchant) that opens its own picker. */
@Composable
private fun ReferenceFilterRow(
    title: String,
    displayTitle: String,
    icon: ImageVector,
    emptySummary: String,
    options: List<MovementReferenceOption>,
    selected: Set<String>,
    onChange: (Set<String>) -> Unit,
    selectorContent: (@Composable (onDismiss: () -> Unit) -> Unit)?,
) {
    ReferenceSelector(
        title = title,
        displayTitle = displayTitle,
        icon = icon,
        emptySummary = emptySummary,
        options = options,
        selected = selected,
        enabled = true,
        onChange = onChange,
        selectorContent = selectorContent,
        trigger = { summary, active, onClick ->
            FilterSectionRow(
                icon = icon,
                title = displayTitle,
                summary = summary,
                active = active,
                trailing = Icons.Rounded.ChevronRight,
                modifier = Modifier.testTag("btn_reference_$title"),
                onClick = onClick,
            )
        },
    )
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
    reducedMotion: Boolean,
    openSection: String?,
    onToggleSection: (String) -> Unit,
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
    Column(
        modifier = Modifier.fillMaxWidth().testTag("filter_advanced_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterGroup(reducedMotion) {
            ReferenceFilterRow(
                title = stringResource(R.string.history_accounts),
                displayTitle = "Cuenta o tarjeta",
                icon = Icons.Rounded.AccountBalanceWallet,
                emptySummary = "Todas",
                options = instruments,
                selected = selectedAccounts + draft.cardIds,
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

            FilterGroupDivider()

            // Categorías
            ReferenceFilterRow(
                title = stringResource(R.string.history_categories),
                displayTitle = "Categoría",
                icon = Icons.Rounded.Category,
                emptySummary = "Todas las categorías",
                options = categories,
                selected = draft.categoryIds,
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

            FilterGroupDivider()

            val currencyOptions = currencies + setOfNotNull(draft.currency)
            val currency = filterAmountCurrency(draft.currency, currencies)
            val symbol = currencySymbol(currency)
            val hasAmount = draft.minAmount.isNotBlank() || draft.maxAmount.isNotBlank()
            val amountSummary = when {
                !hasAmount -> "Cualquier importe"
                LocalBalanceMasked.current -> "Importe oculto"
                draft.minAmount.isBlank() -> "Hasta $symbol ${draft.maxAmount}"
                draft.maxAmount.isBlank() -> "Desde $symbol ${draft.minAmount}"
                else -> "$symbol ${draft.minAmount} – ${draft.maxAmount}"
            }
            FilterSection(
                tag = "btn_filter_amount",
                icon = Icons.Rounded.Payments,
                title = "Importe / Rango",
                summary = amountSummary,
                active = hasAmount,
                open = openSection == SECTION_AMOUNT,
                onToggle = { onToggleSection(SECTION_AMOUNT) },
            ) {
                if (currencyOptions.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        currencyOptions.sorted().forEach { code ->
                            CompactFilterChip(
                                selected = code == currency,
                                label = if (code == "USD") "Dólares" else "Soles",
                                modifier = Modifier.testTag("filter_currency_$code"),
                                onClick = { onDraftChange(draft.copy(currency = code)) },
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

            FilterGroupDivider()

            // Comercios
            ReferenceFilterRow(
                title = stringResource(R.string.history_merchants),
                displayTitle = "Comercio",
                icon = Icons.Rounded.Storefront,
                emptySummary = "Por comercio o nota",
                options = merchants,
                selected = draft.merchantIds,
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
        }

        Text(
            "Más filtros",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = themeColors.inkPrimary,
            modifier = Modifier.padding(top = 8.dp, start = 4.dp),
        )
        FilterGroup(reducedMotion) {
            FilterChoices(
                "btn_filter_state", Icons.Rounded.CheckCircle, "Estado del movimiento", "Todos",
                MovementFinancialState.entries, draft.financialStates, MovementFinancialState::filterLabel,
                { "chip_filter_${it.name.lowercase()}" },
                open = openSection == SECTION_STATE, onToggle = { onToggleSection(SECTION_STATE) },
            ) { onDraftChange(draft.copy(financialStates = it)) }
            FilterGroupDivider()
            FilterChoices(
                "btn_filter_source", Icons.Rounded.Edit, "Fuente", "Todas",
                MovementSource.entries, draft.sources, MovementSource::filterLabel,
                { "chip_filter_source_${it.name.lowercase()}" },
                open = openSection == SECTION_SOURCE, onToggle = { onToggleSection(SECTION_SOURCE) },
            ) { onDraftChange(draft.copy(sources = it)) }
            FilterGroupDivider()
            FilterChoices(
                "btn_filter_sync", Icons.Rounded.Sync, "Sincronización", "Todos",
                MovementSyncStatus.entries, draft.syncStatuses, MovementSyncStatus::filterLabel,
                { "chip_filter_sync_${it.name.lowercase()}" },
                open = openSection == SECTION_SYNC, onToggle = { onToggleSection(SECTION_SYNC) },
            ) { onDraftChange(draft.copy(syncStatuses = it)) }
        }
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
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = themeColors.surface,
        modifier = Modifier.testTag("dialog_movement_filter_pro_upsell")
    ) {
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

internal const val PREMIUM_FILTERS_TITLE = "Filtros Premium"
internal const val PREMIUM_FILTERS_SUMMARY = "Cuenta, categoría, importe, comercio y fuente"
