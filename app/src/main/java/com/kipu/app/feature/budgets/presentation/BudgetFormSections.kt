package com.kipu.app.feature.budgets.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.movements.presentation.resolveCatalogIcon
import com.kipu.app.ui.component.KipuDateRangeFields
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.rememberPlanningColors
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
internal fun BudgetIcon(iconId: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Icon(iconId?.let(::resolveCatalogIcon) ?: Icons.Rounded.PieChart, null, modifier, tint = tint)
}

@Composable
internal fun BudgetIconBadge(iconId: String?, tint: Color, background: Color) {
    Surface(shape = RoundedCornerShape(14.dp), color = background, modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) { BudgetIcon(iconId, Modifier.size(24.dp), tint) }
    }
}

@Composable
internal fun BudgetFormSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() })
        content()
    }
}

@Composable
internal fun BudgetFormError(message: String, modifier: Modifier = Modifier) {
    Text(message, modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun BudgetChoiceCard(title: String, subtitle: String?, selected: Boolean, tag: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: () -> Unit) {
    val colors = rememberPlanningColors()
    Surface(shape = RoundedCornerShape(16.dp), color = if (selected) colors.primaryDeep.copy(alpha = 0.08f) else colors.surfaceCard,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.primaryDeep else colors.borderSubtle),
        modifier = modifier.heightIn(min = if (subtitle == null) 48.dp else 64.dp).testTag(tag).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (subtitle == null) Icon(if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                    null, Modifier.size(22.dp), tint = if (selected) colors.primaryDeep else colors.secondaryMuted)
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = colors.primaryText, modifier = Modifier.weight(1f))
            }
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BudgetPeriodSection(form: BudgetFormState, onChange: ((BudgetFormInput) -> BudgetFormInput) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val colors = rememberPlanningColors()
    val input = form.input
    Surface(shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, colors.primaryDeep.copy(alpha = 0.25f)), color = colors.surfaceCard) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(onClick = { expanded = !expanded }, color = Color.Transparent,
                modifier = Modifier.fillMaxWidth().testTag("budget_period_toggle").semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(14.dp), color = colors.incomeBg, modifier = Modifier.size(48.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(24.dp), tint = colors.primaryDeep) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Periodo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(BudgetTexts.periodType(input.periodType), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                    }
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
            }
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
                    BudgetPeriodType.entries.filter { it != BudgetPeriodType.CUSTOM_RANGE }.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { type ->
                                BudgetChoiceCard(BudgetTexts.periodTypeShort(type), null, input.periodType == type, "budget_period_${type.name}",
                                    Modifier.weight(1f).fillMaxHeight()) { onChange { it.copy(periodType = type) } }
                            }
                        }
                    }
                    BudgetChoiceCard("Personalizado", "Elige fecha de inicio y fin", input.periodType == BudgetPeriodType.CUSTOM_RANGE,
                        "budget_period_CUSTOM_RANGE", Modifier.fillMaxWidth()) { onChange { it.copy(periodType = BudgetPeriodType.CUSTOM_RANGE) } }
                }
                if (input.periodType == BudgetPeriodType.CUSTOM_RANGE) {
                    KipuDateRangeFields(
                        start = input.rangeStartText, onStartChange = { value -> onChange { it.copy(rangeStartText = value) } },
                        end = input.rangeEndText, onEndChange = { value -> onChange { it.copy(rangeEndText = value) } },
                        modifier = Modifier.fillMaxWidth(),
                        startLabel = "Desde", endLabel = "Hasta (incluido)",
                        startTag = "budget_range_start", endTag = "budget_range_end",
                        startError = BudgetFormField.RANGE_START in form.fieldErrors,
                        endError = BudgetFormField.RANGE_END in form.fieldErrors,
                    )
                    form.fieldErrors[BudgetFormField.RANGE_START]?.let { BudgetFormError(it) }
                    form.fieldErrors[BudgetFormField.RANGE_END]?.let { BudgetFormError(it) }
                }
                HorizontalDivider(color = colors.borderSubtle)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(if (input.periodType == BudgetPeriodType.CUSTOM_RANGE) Icons.Rounded.Event else Icons.Rounded.Autorenew, null, tint = colors.primaryDeep)
                    Column(Modifier.weight(1f)) {
                        Text(if (input.periodType == BudgetPeriodType.CUSTOM_RANGE) "Un solo periodo" else "Se renueva automáticamente", fontWeight = FontWeight.SemiBold)
                        Text(if (input.periodType == BudgetPeriodType.CUSTOM_RANGE) "Termina en la fecha que elijas" else "Al terminar el periodo comienza uno nuevo",
                            style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                    }
                }
            }
            if (form.scopeOrScheduleChanged) Surface(color = colors.incomeBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.testTag("budget_next_period_notice")) {
                Text("Los cambios de alcance o calendario aplican desde el siguiente periodo; el periodo actual conserva lo que tenía.",
                    Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = colors.incomeText)
            }
        }
    }
}

/** One alert of the editor: its color, short name and whole percent; [index] is null for the fixed 100 %. */
private data class BudgetAlertRow(val label: String, val percent: Int, val color: Color, val index: Int?)

@Composable
internal fun BudgetThresholdEditor(
    raw: String,
    error: String?,
    limitMinor: Long?,
    currency: Currency,
    onChange: (String) -> Unit,
) {
    val colors = rememberPlanningColors()
    val masked = LocalBalanceMasked.current
    val editable = BudgetThresholdRules.editablePercents(raw)
    val rows = editable.mapIndexed { index, percent ->
        BudgetAlertRow(
            label = when (index) { 0 -> "Primer aviso"; editable.lastIndex -> "Cerca del límite"; else -> "Aviso ${index + 1}" },
            percent = percent,
            color = if (index == 0) colors.warningAmber else colors.nearLimitOrange,
            index = index,
        )
    } + BudgetAlertRow("Límite", BudgetThresholdRules.FIXED_PERCENT, colors.expenseCoral, null)
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceCard, border = BorderStroke(1.dp, colors.borderSubtle), modifier = Modifier.testTag("budget_thresholds")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Avisarme al llegar a", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() })
                Text("Toca un porcentaje para cambiarlo.", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
            }
            BudgetThresholdPreviewBar(rows)
            rows.forEach { row ->
                val amount = limitMinor?.takeIf { !masked }?.let {
                    // Round up to the first whole cent that can trigger the alert.
                    BigDecimal.valueOf(it).multiply(BigDecimal.valueOf(row.percent.toLong()))
                        .movePointLeft(2).setScale(0, RoundingMode.CEILING).longValueExact()
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(12.dp).background(row.color, CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(row.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                        amount?.let {
                            Text("Al gastar ${currency.symbol()} ${formatMinorUnits(it)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = colors.secondaryMuted)
                        }
                    }
                    BudgetPercentChip(row, onClick = row.index?.let { index -> { editing = index } })
                }
            }
            error?.let { BudgetFormError(it) }
        }
    }
    editing?.takeIf { it in editable.indices }?.let { index ->
        BudgetThresholdDialog(
            label = rows[index].label,
            initial = editable[index],
            bounds = BudgetThresholdRules.bounds(editable, index),
            index = index,
            onDismiss = { editing = null },
            onConfirm = { percent -> editing = null; onChange(BudgetThresholdRules.update(editable, index, percent)) },
        )
    }
}

/** Single track with a marker at each alert, so the chosen percentages read at a glance. */
@Composable
private fun BudgetThresholdPreviewBar(rows: List<BudgetAlertRow>) {
    val colors = rememberPlanningColors()
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(16.dp).clearAndSetSemantics { },
        contentAlignment = Alignment.CenterStart,
    ) {
        val marker = 14.dp
        Box(Modifier.fillMaxWidth().height(6.dp).background(colors.pillTrack, RoundedCornerShape(3.dp)))
        rows.forEach { row ->
            Box(
                Modifier.offset(x = (maxWidth - marker) * (row.percent / 100f)).size(marker)
                    .background(colors.surfaceCard, CircleShape)
                    .padding(2.dp)
                    .background(row.color, CircleShape),
            )
        }
    }
}

@Composable
private fun BudgetPercentChip(row: BudgetAlertRow, onClick: (() -> Unit)?) {
    val colors = rememberPlanningColors()
    val shape = RoundedCornerShape(12.dp)
    val interaction = if (onClick != null) {
        Modifier.testTag("budget_threshold_${row.index}_value")
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "Cambiar ${row.label}", onClick = onClick)
    } else {
        Modifier.testTag("budget_threshold_fixed").semantics { stateDescription = "Fijo" }
    }
    Surface(
        shape = shape,
        color = colors.surfaceCard,
        border = BorderStroke(if (onClick != null) 1.5.dp else 1.dp, if (onClick != null) colors.primaryDeep else colors.borderSubtle),
        modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 84.dp).then(interaction),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            Text("${row.percent} %", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold, color = if (onClick != null) colors.primaryDeep else colors.primaryText)
            Icon(if (onClick != null) Icons.Rounded.Edit else Icons.Rounded.Lock, null, Modifier.size(16.dp),
                tint = if (onClick != null) colors.primaryDeep else colors.secondaryMuted)
        }
    }
}

@Composable
private fun BudgetThresholdDialog(
    label: String,
    initial: Int,
    bounds: IntRange,
    index: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val colors = rememberPlanningColors()
    var value by rememberSaveable(index) { mutableStateOf(initial.coerceIn(bounds)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
        title = { Text(label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { value = (value - 1).coerceIn(bounds) }, enabled = value > bounds.first,
                        modifier = Modifier.size(48.dp).testTag("budget_threshold_${index}_minus")) {
                        Icon(Icons.Rounded.Remove, "Disminuir $label")
                    }
                    Text("$value %", Modifier.weight(1f).testTag("budget_threshold_dialog_value"),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold, color = colors.primaryText, textAlign = TextAlign.Center)
                    IconButton(onClick = { value = (value + 1).coerceIn(bounds) }, enabled = value < bounds.last,
                        modifier = Modifier.size(48.dp).testTag("budget_threshold_${index}_plus")) {
                        Icon(Icons.Rounded.Add, "Aumentar $label")
                    }
                }
                if (bounds.last > bounds.first) {
                    Slider(
                        value = value.toFloat(),
                        onValueChange = { value = it.roundToInt().coerceIn(bounds) },
                        valueRange = bounds.first.toFloat()..bounds.last.toFloat(),
                        modifier = Modifier.testTag("budget_threshold_slider"),
                    )
                }
                Text("Entre ${bounds.first} % y ${bounds.last} %", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }, modifier = Modifier.testTag("budget_threshold_confirm")) { Text("Listo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

