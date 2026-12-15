package com.kipu.app.feature.assistant.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.AssistantAvatar
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantInsightComparison
import com.kipu.app.feature.assistant.data.AssistantInsightData
import com.kipu.app.feature.assistant.data.AssistantInsightPace
import com.kipu.app.feature.assistant.data.AssistantInsightVisual
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.feature.assistant.data.CardKind
import com.kipu.app.feature.assistant.domain.AssistantActionError
import com.kipu.app.feature.assistant.domain.recurringInsightName
import com.kipu.app.feature.categories.domain.model.InitialCategoryCatalog
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.at
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.theme.rememberPastelTones
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-PE")
private val monthLabel = com.kipu.app.ui.component.kipuDateFormatter("MMM")
private val dateLabel = com.kipu.app.ui.component.kipuDateFormatter("d 'de' MMM")
private val systemCategoryIcons = InitialCategoryCatalog.allEntries.associate { it.id to it.iconKey }

@Composable
internal fun AssistantInsightContent(
    data: AssistantInsightData,
    kind: CardKind,
    budgetActions: @Composable (AssistantInsightBudget) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    when (data) {
        is AssistantInsightData.Distribution -> {
            val cuts = data.cortes.filter(AssistantInsightPace::hasSpending)
            if (cuts.isEmpty()) EmptyRows()
            cuts.forEachIndexed { cutIndex, cut ->
                if (cutIndex > 0) HorizontalDivider(color = colors.borderSubtle)
                Section {
                    if (cuts.size > 1) SubHeader(cut.moneda)
                    PeriodSummary(cut)
                    ComparisonRows(
                        rows = data.categorias.filter { it.moneda == cut.moneda },
                        visuals = data.visuales,
                        logos = emptyMap(),
                        title = R.string.assistant_insight_categories,
                    )
                    HorizontalDivider(color = colors.borderSubtle)
                    ComparisonRows(
                        rows = data.comercios.filter { it.moneda == cut.moneda },
                        visuals = emptyMap(),
                        logos = data.logos,
                        title = R.string.assistant_insight_merchants,
                    )
                }
            }
        }
        is AssistantInsightData.Pace -> {
            if (kind == CardKind.MONTH_TREND) {
                Trend(data)
            } else {
                val cuts = data.cortes.filter(AssistantInsightPace::hasSpending)
                if (cuts.isEmpty()) EmptyRows()
                cuts.forEachIndexed { cutIndex, cut ->
                    if (cutIndex > 0) HorizontalDivider(color = colors.borderSubtle)
                    Section {
                        if (cuts.size > 1) SubHeader(cut.moneda)
                        PeriodSummary(cut)
                        ProjectionPanel(cut)
                    }
                }
            }
        }
        is AssistantInsightData.Savings -> {
            val groups = data.oportunidades.groupBy { it.moneda }.entries.toList()
            if (groups.isEmpty()) EmptyRows()
            groups.forEachIndexed { groupIndex, (currency, opportunities) ->
                if (groupIndex > 0) HorizontalDivider(color = colors.borderSubtle)
                if (groups.size > 1) SubHeader(currency)
                opportunities.forEachIndexed { index, row ->
                    val visual = data.visuales[row.categoria_id]
                    val tone = insightTone(visual, index)
                    val typeLabel = stringResource(when (row.tipo) {
                        "gastos_hormiga" -> R.string.assistant_insight_small_expense
                        "aumento_categoria" -> R.string.assistant_insight_growth
                        else -> R.string.assistant_insight_recurring
                    })
                    val subtitle = row.cantidad?.let { count ->
                        "$typeLabel · ${pluralStringResource(R.plurals.assistant_insight_purchases, count, count)}"
                    } ?: typeLabel
                    val cost = when (row.tipo) {
                        "aumento_categoria" -> R.string.assistant_insight_growth_amount
                        "recurrente" -> R.string.assistant_insight_cost_monthly
                        else -> R.string.assistant_insight_cost
                    }
                    val displayName = if (row.tipo == "recurrente") {
                        recurringInsightName(row.nombre).ifBlank { stringResource(R.string.assistant_insight_recurring) }
                    } else {
                        row.nombre
                    }
                    InsightPanel(tone) {
                        InsightRowTitle(
                            name = displayName,
                            icon = categoryIcon(
                                row.categoria_id,
                                visual,
                                if (row.tipo == "recurrente") Icons.Outlined.Autorenew else Icons.Outlined.Category,
                            ),
                            tone = tone,
                            subtitle = subtitle,
                        )
                        Figure(stringResource(cost), row.monto, currency)
                        val estimate = row.ahorro_estimado
                        if (estimate != null) {
                            HorizontalDivider(color = tone.tile)
                            Figure(stringResource(R.string.assistant_insight_potential), estimate, currency, color = tone.ink)
                            Muted(when (row.tipo) {
                                "gastos_hormiga" -> stringResource(
                                    R.string.assistant_insight_small_expense_method,
                                    plainAmount(if (currency == "USD") 500 else 1_500, currency),
                                )
                                "aumento_categoria" -> stringResource(R.string.assistant_insight_growth_method)
                                else -> stringResource(
                                    R.string.assistant_insight_recurring_method,
                                    plainAmount(row.monto.minorUnits, currency),
                                )
                            })
                        } else if (row.tipo == "recurrente") {
                            HorizontalDivider(color = tone.tile)
                            Muted(stringResource(R.string.assistant_insight_recurring_variable))
                        }
                    }
                }
            }
            if (data.oportunidades.any { it.ahorro_estimado != null }) {
                Muted(stringResource(R.string.assistant_insight_savings_note))
            }
        }
        is AssistantInsightData.Budgets -> {
            if (data.meses_con_datos.isEmpty()) EmptyRows()
            if (data.sugerencias.isNotEmpty()) Muted(stringResource(R.string.assistant_insight_budget_period))
            data.meses_con_datos.forEachIndexed { historyIndex, history ->
                if (historyIndex > 0) HorizontalDivider(color = colors.borderSubtle)
                if (data.meses_con_datos.size > 1) SubHeader(history.moneda)
                val rows = data.sugerencias.filter { it.moneda == history.moneda }
                when {
                    history.meses < 3 -> Muted(stringResource(R.string.assistant_insight_budget_history_needed))
                    rows.isEmpty() -> Muted(stringResource(R.string.assistant_insight_budget_no_categories))
                    else -> rows.forEachIndexed { index, row ->
                        val visual = data.visuales[row.id]
                        val tone = insightTone(visual, index)
                        InsightPanel(tone) {
                            InsightRowTitle(
                                name = row.nombre,
                                icon = categoryIcon(row.id, visual, Icons.Outlined.AccountBalanceWallet),
                                tone = tone,
                            )
                            Figure(stringResource(R.string.assistant_insight_budget_limit), row.sugerido, row.moneda, color = tone.ink)
                            Figure(stringResource(R.string.assistant_insight_budget_average), row.promedio, row.moneda, color = colors.secondaryMuted)
                            budgetActions(row)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun InlineBudgetActions(
    state: AssistantProposalState?,
    enabled: Boolean,
    onPropose: () -> Unit,
    onEdit: () -> Unit,
    onConfirm: () -> Unit,
    onView: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    when (state) {
        null -> OutlinedButton(
            onClick = onPropose,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (enabled) colors.primaryDeep.copy(alpha = 0.45f) else colors.borderSubtle),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colors.surfaceCard.copy(alpha = 0.72f),
                contentColor = colors.primaryDeep,
            ),
        ) {
            Text(
                stringResource(R.string.assistant_insight_budget_create),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        AssistantProposalState.Done -> Surface(
            onClick = onView,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            color = colors.incomeBg,
            border = BorderStroke(1.dp, colors.incomeBorder),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.incomeText, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.assistant_insight_budget_created),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.incomeText,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.incomeText, modifier = Modifier.size(18.dp))
            }
        }
        else -> {
            val failure = (state as? AssistantProposalState.Failed)?.error
            if (failure != null) {
                Text(
                    stringResource(failure.messageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            ProposalButtons(
                secondary = R.string.assistant_action_edit,
                primary = R.string.assistant_action_confirm,
                destructive = false,
                confirming = state == AssistantProposalState.Confirming,
                enabled = enabled,
                onSecondary = onEdit,
                onPrimary = onConfirm,
                primaryEnabled = failure !in setOf(AssistantActionError.CHANGED, AssistantActionError.INTERRUPTED),
            )
        }
    }
}

private fun AssistantInsightPace.hasSpending() = actual.minorUnits > 0 || (anterior?.minorUnits ?: 0L) > 0L

@Composable
private fun ProjectionPanel(cut: AssistantInsightPace) {
    val colors = rememberCalmEmeraldColors()
    val projection = cut.proyeccion
    val pending = projection == null && LocalDate.parse(cut.hasta).dayOfMonth < 7
    if (projection == null && !pending) return
    Column(
        Modifier.fillMaxWidth()
            .background(colors.pillTrack, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val label = stringResource(R.string.assistant_insight_projection)
        if (projection != null) {
            Figure(label, projection, cut.moneda)
            Muted(stringResource(R.string.assistant_insight_projection_note))
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.primaryText, modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.assistant_insight_projection_pending),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondaryMuted,
                )
            }
        }
    }
}

@Composable
private fun Trend(data: AssistantInsightData.Pace) {
    val tones = rememberPastelTones()
    val colors = rememberCalmEmeraldColors()
    val groups = data.meses.groupBy { it.moneda }.entries.toList()
    if (groups.isEmpty()) EmptyRows()
    groups.forEachIndexed { groupIndex, (currency, months) ->
        if (groupIndex > 0) HorizontalDivider(color = colors.borderSubtle)
        val max = months.maxOf { it.monto?.minorUnits ?: 0L }.coerceAtLeast(1L)
        Section {
            if (groups.size > 1) SubHeader(currency)
            months.forEachIndexed { index, month ->
                val label = YearMonth.parse(month.mes).format(monthLabel).replaceFirstChar { it.titlecase(spanish) }
                val current = index == months.lastIndex
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Figure(
                        label = if (current) stringResource(R.string.assistant_insight_month_partial, label) else label,
                        amount = month.monto,
                        currency = currency,
                        color = if (current) tones.at(0).ink else colors.primaryText,
                    )
                    month.monto?.let { InsightBar(it.minorUnits, max, tones.at(if (current) 0 else 1).fill) }
                }
            }
        }
    }
}

@Composable
private fun Section(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }

@Composable
private fun InsightPanel(tone: CategoryTone, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(tone.tile.copy(alpha = .44f), RoundedCornerShape(14.dp))
            .border(1.dp, tone.tile, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun InsightRowTitle(name: String, icon: ImageVector, tone: CategoryTone, subtitle: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChatAvatar(null, icon, tone.tile, tone.ink, size = 36)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            RowName(name)
            subtitle?.let { Muted(it) }
        }
    }
}

private fun categoryIcon(id: String?, visual: AssistantInsightVisual?, fallback: ImageVector): ImageVector =
    (visual?.icon ?: systemCategoryIcons[id])?.let(::resolveCategoryIcon) ?: fallback

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodSummary(cut: AssistantInsightPace) {
    val tone = rememberPastelTones().at(0)
    Column(
        Modifier.fillMaxWidth().background(tone.tile, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val today = LocalDate.parse(cut.hasta).format(dateLabel)
        Text(
            stringResource(R.string.assistant_insight_spent_to, today),
            color = tone.ink,
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Amount(cut.actual.minorUnits, cut.moneda, color = tone.ink, style = MaterialTheme.typography.headlineSmall)
            if (!LocalBalanceMasked.current) {
                cut.variacion?.let { DeltaChip(it, cut.moneda) }
            }
        }
        cut.anterior?.let { prior ->
            HorizontalDivider(color = tone.ink.copy(alpha = 0.14f))
            val previous = LocalDate.parse(cut.hasta_anterior).format(dateLabel)
            Figure(stringResource(R.string.assistant_insight_spent_to, previous), prior, cut.moneda, color = tone.ink)
        }
    }
}

@Composable
private fun ComparisonRows(
    rows: List<AssistantInsightComparison>,
    visuals: Map<String, AssistantInsightVisual>,
    logos: Map<String, AssistantAvatar>,
    title: Int,
) {
    val masked = LocalBalanceMasked.current
    val colors = rememberCalmEmeraldColors()
    val merchant = title == R.string.assistant_insight_merchants
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SubHeader(stringResource(title))
        if (rows.isEmpty()) {
            EmptyRows()
            return
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = colors.borderSubtle)
            val visual = visuals[row.id]
            val tone = insightTone(visual, index)
            val icon = if (merchant) Icons.Outlined.Storefront else categoryIcon(row.id, visual, Icons.Outlined.Category)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChatAvatar(logos[row.id], icon, tone.tile, tone.ink, size = 36)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RowName(row.nombre)
                    row.participacion_pct?.takeUnless { masked }?.let {
                        Muted(stringResource(R.string.assistant_insight_share, it))
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Amount(row.actual.minorUnits, row.moneda, style = MaterialTheme.typography.bodyMedium)
                    if (!masked) row.variacion?.let { DeltaChip(it, row.moneda) }
                }
            }
        }
    }
}

@Composable
private fun DeltaChip(amount: AssistantMoney, currency: String) {
    val colors = rememberCalmEmeraldColors()
    val (arrow, tile, border) = when {
        amount.minorUnits > 0 -> Triple("↑", colors.expenseBg, colors.expenseBorder)
        amount.minorUnits < 0 -> Triple("↓", colors.incomeBg, colors.incomeBorder)
        else -> Triple("=", colors.pillTrack, colors.borderSubtle)
    }
    val ink = when {
        amount.minorUnits > 0 -> colors.expenseText
        amount.minorUnits < 0 -> colors.incomeText
        else -> colors.secondaryMuted
    }
    Text(
        "$arrow ${plainAmount(kotlin.math.abs(amount.minorUnits), currency)}",
        Modifier
            .background(tile, RoundedCornerShape(8.dp))
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.SemiBold,
        color = ink,
    )
}

@Composable
private fun insightTone(visual: AssistantInsightVisual?, index: Int): CategoryTone {
    val color = visual?.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
    return categoryTone(color, index)
}

@Composable
private fun Figure(
    label: String,
    amount: AssistantMoney?,
    currency: String,
    color: Color = rememberCalmEmeraldColors().primaryText,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        if (amount == null) {
            Text(stringResource(R.string.assistant_insight_no_figure), style = MaterialTheme.typography.bodySmall, color = color)
        } else {
            Amount(
                amount.minorUnits,
                currency,
                color = color,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun InsightBar(amount: Long, max: Long, color: Color) {
    if (LocalBalanceMasked.current) return
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(rememberCalmEmeraldColors().pillTrack)) {
        if (amount > 0) Box(
            Modifier.fillMaxWidth(amount.toDouble().div(max).coerceIn(0.0, 1.0).toFloat())
                .height(6.dp)
                .background(color, RoundedCornerShape(3.dp)),
        )
    }
}
