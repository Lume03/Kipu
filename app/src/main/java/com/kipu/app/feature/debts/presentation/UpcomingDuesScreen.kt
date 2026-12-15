package com.kipu.app.feature.debts.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.debts.domain.model.*
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.toDisplay
import com.kipu.app.ui.theme.CalmEmeraldColors
import com.kipu.app.ui.theme.rememberPlanningColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val upcomingDueDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-PE"))
private val dayFormatter = DateTimeFormatter.ofPattern("d", Locale.forLanguageTag("es-PE"))
private val monthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.forLanguageTag("es-PE"))
private val nextDueFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))

/** Time groups of the list: overdue first, then the coming week, then everything else. */
private enum class DueGroup(val title: String) {
    OVERDUE("Vencidas"), THIS_WEEK("Esta semana"), LATER("Más adelante")
}

private fun UpcomingDue.group(today: LocalDate): DueGroup = when (period(today)) {
    DuePeriod.OVERDUE -> DueGroup.OVERDUE
    DuePeriod.THIS_WEEK -> DueGroup.THIS_WEEK
    else -> DueGroup.LATER
}

private fun moneyLabel(money: Money, masked: Boolean): String =
    money.toDisplay(isMasked = masked)

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingDuesScreen(
    state: UpcomingDuesUiState,
    onNavigateBack: () -> Unit,
    onOriginSelected: (DueOriginFilter) -> Unit,
    onStatusSelected: (DueStatusFilter) -> Unit,
    onTypeSelected: (DebtObligationType?) -> Unit,
    onCurrencySelected: (Currency?) -> Unit,
    onOpenDebt: (String) -> Unit,
    onOpenCard: (String) -> Unit,
    onSettleDebt: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberPlanningColors()
    // Only pending and overdue payments are listed; paid ones never appear here.
    val pending = state.rows.filter { it.status != DueStatus.PAID }
    fun countFor(origin: DueOriginFilter): Int = state.originCounts[origin] ?: when (origin) {
        DueOriginFilter.ALL -> pending.size
        DueOriginFilter.DEBTS -> pending.count { it.origin == DueOrigin.DEBT }
        DueOriginFilter.CARDS -> pending.count { it.origin == DueOrigin.CARD }
    }
    val totalCount = countFor(DueOriginFilter.ALL)
    val nothingAtAll = totalCount == 0 || (state.origin == DueOriginFilter.ALL && state.obligationType == null && pending.isEmpty())
    val showTypeFilter = state.obligationType != null ||
        state.receivableTotals.isNotEmpty() ||
        pending.any { it.obligationType == DebtObligationType.RECEIVABLE }
    Scaffold(
        modifier = modifier.testTag("upcoming_dues_screen"), containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Próximos vencimientos", fontWeight = FontWeight.ExtraBold, color = colors.primaryText) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = colors.primaryText) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
    ) { insets ->
        when {
            state.isLoading -> DuesSkeleton(Modifier.padding(insets), colors)
            state.error != null -> DuesMessage(
                Modifier.padding(insets).testTag("upcoming_dues_error"),
                icon = { Icon(Icons.Outlined.CloudOff, null, tint = colors.secondaryMuted, modifier = Modifier.size(30.dp)) },
                iconBackground = colors.pillTrack,
                title = "No pudimos cargar tus vencimientos",
                body = "Revisa tu conexión e inténtalo otra vez. Tus datos guardados no se han perdido.",
                action = "Reintentar", onAction = onRetry,
            )
            nothingAtAll -> DuesMessage(
                Modifier.padding(insets).testTag("upcoming_dues_empty"),
                icon = { Icon(Icons.Default.Check, null, tint = colors.incomeText, modifier = Modifier.size(32.dp)) },
                iconBackground = colors.incomeBg,
                title = "No tienes pagos por vencer",
                body = "Cuando una deuda o una cuota de tarjeta tenga fecha de pago, la verás aquí.",
                action = "Volver a Deudas", onAction = onNavigateBack,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(insets),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item("summary") { DuesSummaryCard(pending.dueHeadline(state.today), colors) }
                item("filters") {
                    DueOriginSegmented(state.origin, ::countFor, onOriginSelected, colors)
                }
                if (showTypeFilter) {
                    item("type_filter") {
                        DueObligationFilterRow(state.obligationType, onTypeSelected, colors)
                    }
                }
                if (pending.isEmpty()) item("filter_empty") {
                    val title = when {
                        state.obligationType == DebtObligationType.RECEIVABLE -> "Sin cobros pendientes"
                        state.obligationType == DebtObligationType.PAYABLE -> "Sin pagos pendientes"
                        state.origin == DueOriginFilter.DEBTS -> "Sin vencimientos de deudas"
                        else -> "Sin vencimientos de tarjetas"
                    }
                    val body = when {
                        state.obligationType == DebtObligationType.RECEIVABLE -> "Cuando registres una cuenta por cobrar con fecha, aparecerá aquí."
                        state.origin == DueOriginFilter.DEBTS -> "Cuando registres una deuda con cuotas, sus fechas aparecerán aquí."
                        else -> "Las cuotas de tus compras con tarjeta aparecerán aquí."
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        modifier = Modifier.fillMaxWidth().testTag("upcoming_dues_filter_empty"),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.primaryText,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                body,
                                style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                val groups = pending.groupBy { it.group(state.today) }
                DueGroup.entries.forEach { group ->
                    val rows = groups[group].orEmpty()
                    if (rows.isNotEmpty()) item("group_${group.name}") {
                        DueGroupCard(group, rows, state.today, colors) { row ->
                            if (row.origin == DueOrigin.DEBT) onOpenDebt(row.destinationId) else onOpenCard(row.destinationId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DueObligationFilterRow(
    selected: DebtObligationType?,
    onSelect: (DebtObligationType?) -> Unit,
    colors: CalmEmeraldColors,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            null to "Todos",
            DebtObligationType.PAYABLE to "Por pagar",
            DebtObligationType.RECEIVABLE to "Por cobrar",
        ).forEach { (type, label) ->
            FilterChip(
                selected = selected == type,
                onClick = { onSelect(type) },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.pillTrack,
                    selectedLabelColor = colors.primaryDeep,
                ),
            )
        }
    }
}

@Composable
private fun DuesSummaryCard(headline: DueHeadline, colors: CalmEmeraldColors) {
    val masked = LocalBalanceMasked.current
    val receivableOnly = headline.count == 0 && headline.receivableCount > 0
    Surface(
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, colors.borderSubtle), modifier = Modifier.fillMaxWidth().testTag("upcoming_dues_summary"),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!receivableOnly) {
                DueSummarySection(
                    heading = "POR PAGAR",
                    headingColor = MaterialTheme.colorScheme.primary,
                    totals = headline.toPayTotals.ifEmpty { listOf(Money(0L, Currency.PEN)) },
                    count = headline.count,
                    singularLabel = "pago",
                    pluralLabel = "pagos",
                    overdueCount = headline.overdueCount,
                    overdueSingular = "1 vencida",
                    overduePlural = "${headline.overdueCount} vencidas",
                    overdueTotals = headline.overdueToPayTotals,
                    nextDue = headline.nextDue,
                    masked = masked,
                    colors = colors,
                )
            }
            if (headline.receivableCount > 0) {
                if (!receivableOnly) {
                    HorizontalDivider(color = colors.borderSubtle)
                }
                DueSummarySection(
                    heading = "POR COBRAR",
                    headingColor = colors.incomeText,
                    totals = headline.toReceiveTotals.ifEmpty { listOf(Money(0L, Currency.PEN)) },
                    count = headline.receivableCount,
                    singularLabel = "cobro",
                    pluralLabel = "cobros",
                    overdueCount = headline.overdueReceivableCount,
                    overdueSingular = "1 vencido",
                    overduePlural = "${headline.overdueReceivableCount} vencidos",
                    overdueTotals = headline.overdueToReceiveTotals,
                    nextDue = headline.nextReceivableDue,
                    masked = masked,
                    colors = colors,
                )
            }
        }
    }
}

@Composable
private fun DueSummarySection(
    heading: String,
    headingColor: Color,
    totals: List<Money>,
    count: Int,
    singularLabel: String,
    pluralLabel: String,
    overdueCount: Int,
    overdueSingular: String,
    overduePlural: String,
    overdueTotals: List<Money>,
    nextDue: LocalDate?,
    masked: Boolean,
    colors: CalmEmeraldColors,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(heading, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = headingColor, letterSpacing = 0.8.sp)
        totals.forEach { total ->
            MoneyText(
                total,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp),
                fontWeight = FontWeight.ExtraBold, color = colors.primaryText,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val itemsLabel = if (count == 1) "1 $singularLabel" else "$count $pluralLabel"
            val next = nextDue?.takeIf { overdueCount == 0 }
                ?.let { " · el próximo, ${it.format(nextDueFormatter).trimEnd('.')}" }.orEmpty()
            Text(itemsLabel + next, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
            if (overdueCount > 0) {
                val late = if (overdueCount == 1) overdueSingular else overduePlural
                val amount = overdueTotals.joinToString("") { " · ${moneyLabel(it, masked)}" }
                Surface(shape = RoundedCornerShape(50), color = colors.expenseBg) {
                    Text(
                        late + amount,
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp).semantics {
                            if (masked) contentDescription = "$late · monto oculto"
                        },
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.expenseText,
                    )
                }
            }
        }
    }
}

/** Same look as the Planning tabs: grey track with a raised selected pill. */
@Composable
private fun DueOriginSegmented(
    selected: DueOriginFilter,
    countFor: (DueOriginFilter) -> Int,
    onSelect: (DueOriginFilter) -> Unit,
    colors: CalmEmeraldColors,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.pillTrack).padding(4.dp).testTag("upcoming_dues_filter"),
    ) {
        DueOriginFilter.entries.forEach { origin ->
            val isSelected = origin == selected
            val label = "${origin.label} ${countFor(origin)}"
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .then(if (isSelected) Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(origin) }
                    .semantics { this.selected = isSelected; contentDescription = label }
                    .testTag("upcoming_dues_filter_${origin.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) colors.primaryDeep else colors.secondaryMuted,
                )
            }
        }
    }
}

@Composable
private fun DueGroupCard(
    group: DueGroup,
    rows: List<UpcomingDue>,
    today: LocalDate,
    colors: CalmEmeraldColors,
    onOpen: (UpcomingDue) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                group.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (group == DueGroup.OVERDUE) colors.expenseText else colors.primaryText,
                modifier = Modifier.semantics { heading() },
            )
            Surface(shape = CircleShape, color = colors.pillTrack) {
                Text(
                    "${rows.size}", Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.secondaryMuted,
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, colors.borderSubtle), modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = colors.borderSubtle)
                    UpcomingDueRow(row, today, colors) { onOpen(row) }
                }
            }
        }
    }
}

internal fun upcomingDueRowDescription(row: UpcomingDue, isMasked: Boolean): String {
    val installment = row.installmentNumber?.let { "Cuota $it/${row.installmentCount}" }
    val direction = when {
        row.origin == DueOrigin.CARD -> row.origin.label
        row.obligationType == DebtObligationType.RECEIVABLE -> "Te deben"
        else -> "Debes"
    }
    val amountPart = if (isMasked) {
        "monto oculto"
    } else {
        "pendiente ${row.outstanding.toDisplay(isMasked = false)}"
    }
    return "$direction, ${row.title}${installment?.let { ", $it" }.orEmpty()}, ${row.status.label}, " +
        "vence ${row.dueDate.format(upcomingDueDateFormatter)}, $amountPart"
}

@Composable
private fun UpcomingDueRow(row: UpcomingDue, today: LocalDate, colors: CalmEmeraldColors, onOpen: () -> Unit) {
    val masked = LocalBalanceMasked.current
    val overdue = row.status == DueStatus.OVERDUE
    val isReceivable = row.origin == DueOrigin.DEBT && row.obligationType == DebtObligationType.RECEIVABLE
    val installment = row.installmentNumber?.let { "Cuota $it/${row.installmentCount}" }
    // Card rows are titled "Comercio · Tarjeta": the store leads, the card goes below.
    val name = if (row.origin == DueOrigin.CARD) row.title.substringBefore(" · ") else row.title
    val directionLabel = when {
        row.origin == DueOrigin.CARD -> row.title.substringAfter(" · ", "").takeIf(String::isNotBlank)
        isReceivable -> "Te deben"
        else -> "Debes"
    }
    val subtitle = listOfNotNull(directionLabel, installment).joinToString(" · ")
    val days = ChronoUnit.DAYS.between(today, row.dueDate)
    val relative = when {
        days < 0 -> if (days == -1L) "Hace 1 día" else "Hace ${-days} días"
        days == 0L -> "Hoy"
        days == 1L -> "Mañana"
        else -> "En $days días"
    }
    val description = upcomingDueRowDescription(row, isMasked = masked)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp)
            .testTag("upcoming_due_${row.id}")
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.size(width = 48.dp, height = 52.dp)
                .background(if (overdue) colors.expenseBg else colors.pillTrack, RoundedCornerShape(12.dp))
                .clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(
                row.dueDate.format(dayFormatter), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = if (overdue) colors.expenseText else colors.primaryText,
            )
            Text(
                row.dueDate.format(monthFormatter).uppercase().trimEnd('.'), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                color = if (overdue) colors.expenseText else colors.secondaryMuted,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.primaryText,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (row.origin == DueOrigin.DEBT) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isReceivable) colors.incomeBg else colors.expenseBg,
                    ) {
                        Text(
                            if (isReceivable) "Te deben" else "Debes",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isReceivable) colors.incomeText else colors.expenseText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(subtitle, fontSize = 12.sp, color = colors.secondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MoneyText(
                row.outstanding, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                fontWeight = FontWeight.ExtraBold, color = colors.primaryText,
            )
            Text(
                relative, fontSize = 12.sp, fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal,
                color = if (overdue) colors.expenseText else colors.secondaryMuted,
            )
        }
    }
}

@Composable
private fun DuesSkeleton(modifier: Modifier, colors: CalmEmeraldColors) {
    @Composable
    fun Block(height: Int, radius: Int = 14) =
        Box(Modifier.fillMaxWidth().height(height.dp).background(colors.pillTrack, RoundedCornerShape(radius.dp)))
    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("upcoming_dues_loading").semantics { contentDescription = "Cargando vencimientos" },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Block(96, 20)
        Block(52, 22)
        repeat(4) { Block(68) }
    }
}

@Composable
private fun DuesMessage(
    modifier: Modifier,
    icon: @Composable () -> Unit,
    iconBackground: Color,
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
) {
    val colors = rememberPlanningColors()
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(64.dp).background(iconBackground, CircleShape), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(16.dp))
        Text(
            title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = colors.primaryText, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(action, fontWeight = FontWeight.Bold) }
    }
}
