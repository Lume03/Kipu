package com.kipu.app.feature.assistant.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantInsightComparison
import com.kipu.app.feature.assistant.data.AssistantInsightData
import com.kipu.app.feature.assistant.data.AssistantInsightPace
import com.kipu.app.feature.assistant.data.AssistantInsightVisual
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.at
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.theme.rememberPastelTones
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-PE")
private val monthLabel = DateTimeFormatter.ofPattern("MMM", spanish)
private val dateLabel = DateTimeFormatter.ofPattern("d 'de' MMM", spanish)

@Composable
internal fun AssistantInsightContent(
    data: AssistantInsightData,
    enabled: Boolean,
    hasBudgetProposal: (AssistantInsightBudget) -> Boolean,
    onBudgetSuggestion: (AssistantInsightBudget) -> Unit,
) {
    when (data) {
        is AssistantInsightData.Distribution -> {
            data.cortes.forEach { cut ->
                Section {
                    InsightHeading(cut.moneda)
                    PaceFigures(cut, showProjection = false)
                    ComparisonRows(data.categorias.filter { it.moneda == cut.moneda }, data.visuales,
                        R.string.assistant_insight_categories)
                    ComparisonRows(data.comercios.filter { it.moneda == cut.moneda }, emptyMap(),
                        R.string.assistant_insight_merchants)
                }
            }
            if (data.cortes.isEmpty()) EmptyRows()
        }
        is AssistantInsightData.Pace -> {
            val tones = rememberPastelTones()
            data.cortes.forEach { cut ->
                val months = data.meses.filter { it.moneda == cut.moneda }
                val max = months.maxOfOrNull { it.monto?.minorUnits ?: 0L }?.coerceAtLeast(1) ?: 1L
                Section {
                    InsightHeading(cut.moneda)
                    PaceFigures(cut, showProjection = true)
                    HorizontalDivider(color = rememberCalmEmeraldColors().borderSubtle)
                    months.forEachIndexed { index, month ->
                        val label = YearMonth.parse(month.mes).format(monthLabel).replaceFirstChar { it.titlecase(spanish) }
                        val current = index == months.lastIndex
                        Figure(if (current) stringResource(R.string.assistant_insight_month_partial, label) else label,
                            month.monto, cut.moneda)
                        month.monto?.let { InsightBar(it.minorUnits, max, tones.at(if (current) 0 else 1).fill) }
                    }
                }
            }
            if (data.cortes.isEmpty()) EmptyRows()
        }
        is AssistantInsightData.Savings -> {
            if (data.oportunidades.isEmpty()) EmptyRows()
            data.oportunidades.groupBy { it.moneda }.forEach { (currency, opportunities) ->
                InsightHeading(currency)
                opportunities.forEachIndexed { index, row ->
                    val tone = insightTone(data.visuales[row.categoria_id], index)
                    Column(
                        Modifier.fillMaxWidth().background(tone.tile, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(assistantDisplayText(row.nombre), style = MaterialTheme.typography.titleSmall, color = tone.ink)
                        val label = when (row.tipo) {
                            "gastos_hormiga" -> R.string.assistant_insight_small_expense
                            "aumento_categoria" -> R.string.assistant_insight_growth
                            else -> R.string.assistant_insight_recurring
                        }
                        Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = tone.ink)
                        Figure(stringResource(when (row.tipo) {
                            "aumento_categoria" -> R.string.assistant_insight_growth_amount
                            "recurrente" -> R.string.assistant_insight_cost_monthly
                            else -> R.string.assistant_insight_cost
                        }), row.monto, currency, color = tone.ink)
                        row.cantidad?.let {
                            Text(pluralStringResource(R.plurals.assistant_insight_purchases, it, it),
                                color = tone.ink, style = MaterialTheme.typography.bodySmall)
                        }
                        row.ahorro_estimado?.let {
                            Figure(stringResource(R.string.assistant_insight_potential), it, currency, color = tone.ink)
                        }
                    }
                }
            }
            if (data.oportunidades.any { it.ahorro_estimado != null }) Muted(stringResource(R.string.assistant_insight_savings_note))
        }
        is AssistantInsightData.Budgets -> {
            if (data.meses_con_datos.isEmpty()) EmptyRows()
            data.meses_con_datos.forEach { history ->
                InsightHeading(history.moneda)
                val rows = data.sugerencias.filter { it.moneda == history.moneda }
                when {
                    history.meses < 3 -> Muted(stringResource(R.string.assistant_insight_budget_history_needed))
                    rows.isEmpty() -> Muted(stringResource(R.string.assistant_insight_budget_no_categories))
                    else -> {
                        Muted(stringResource(R.string.assistant_insight_budget_period))
                        rows.forEachIndexed { index, row ->
                            val tone = insightTone(data.visuales[row.id], index)
                            Column(
                                Modifier.fillMaxWidth().background(tone.tile, RoundedCornerShape(12.dp)).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(assistantDisplayText(row.nombre), style = MaterialTheme.typography.titleSmall, color = tone.ink)
                                Figure(stringResource(R.string.assistant_insight_budget_average), row.promedio, row.moneda, color = tone.ink)
                                Figure(stringResource(R.string.assistant_insight_budget_limit), row.sugerido, row.moneda, color = tone.ink)
                                val proposed = hasBudgetProposal(row)
                                TextButton(onClick = { onBudgetSuggestion(row) }, enabled = enabled && !proposed) {
                                    Text(stringResource(if (proposed) R.string.assistant_insight_budget_in_chat else R.string.assistant_insight_budget_create))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun InsightHeading(text: String) =
    Text(text, color = rememberCalmEmeraldColors().primaryText, style = MaterialTheme.typography.titleSmall)

@Composable
private fun PaceFigures(cut: AssistantInsightPace, showProjection: Boolean) {
    val today = LocalDate.parse(cut.hasta).format(dateLabel)
    val previous = LocalDate.parse(cut.hasta_anterior).format(dateLabel)
    Figure(stringResource(R.string.assistant_insight_spent_to, today), cut.actual, cut.moneda)
    Figure(stringResource(R.string.assistant_insight_spent_to, previous), cut.anterior, cut.moneda)
    cut.variacion?.let {
        Figure(stringResource(R.string.assistant_insight_difference), it, cut.moneda, signed = true)
    }
    if (showProjection) {
        Figure(stringResource(R.string.assistant_insight_projection), cut.proyeccion, cut.moneda)
        if (cut.proyeccion != null) Muted(stringResource(R.string.assistant_insight_projection_note))
    }
}

@Composable
private fun ComparisonRows(
    rows: List<AssistantInsightComparison>,
    visuals: Map<String, AssistantInsightVisual>,
    title: Int,
) {
    InsightHeading(stringResource(title))
    if (rows.isEmpty()) {
        EmptyRows()
        return
    }
    val max = rows.maxOf { maxOf(it.actual.minorUnits, it.anterior?.minorUnits ?: 0L) }.coerceAtLeast(1L)
    val masked = LocalBalanceMasked.current
    rows.forEachIndexed { index, row ->
        val tone = insightTone(visuals[row.id], index)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val caption = row.participacion_pct?.takeUnless { masked }?.let {
                stringResource(R.string.assistant_insight_share, row.nombre, it)
            } ?: row.nombre
            Text(assistantDisplayText(caption), style = MaterialTheme.typography.titleSmall, color = rememberCalmEmeraldColors().primaryText)
            Figure(stringResource(R.string.assistant_insight_current_month), row.actual, row.moneda)
            InsightBar(row.actual.minorUnits, max, tone.fill)
            row.anterior?.let {
                Figure(stringResource(R.string.assistant_insight_previous_month), it, row.moneda)
                InsightBar(it.minorUnits, max, tone.fill.copy(alpha = .56f))
            }
            row.variacion?.let {
                Figure(stringResource(R.string.assistant_insight_difference), it, row.moneda, signed = true)
            }
        }
    }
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
    signed: Boolean = false,
    color: Color = rememberCalmEmeraldColors().primaryText,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        if (amount == null) {
            Text(stringResource(R.string.assistant_insight_no_figure), style = MaterialTheme.typography.bodySmall, color = color)
        } else {
            val prefix = if (signed && amount.minorUnits > 0) "+" else if (amount.minorUnits < 0) "−" else ""
            Amount(amount.minorUnits, currency, color = color, prefix = prefix,
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun InsightBar(amount: Long, max: Long, color: Color) {
    if (LocalBalanceMasked.current) return
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(rememberCalmEmeraldColors().pillTrack)) {
        if (amount > 0) Box(Modifier.fillMaxWidth(amount.toDouble().div(max).coerceIn(0.0, 1.0).toFloat())
            .height(6.dp).background(color, RoundedCornerShape(3.dp)))
    }
}
