package com.kipu.app.feature.movements.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FREQUENCY_LABELS = listOf(
    "WEEKLY" to "Semanal", "BIWEEKLY" to "Quincenal", "MONTHLY" to "Mensual", "ANNUALLY" to "Anual", "CUSTOM" to "Personalizada",
)
private val WEEKDAY_LETTERS = listOf("L", "M", "X", "J", "V", "S", "D")
private val ES = Locale("es", "PE")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickRecurrencePanel(
    config: QuickRecurrenceConfig,
    occurredAt: Long,
    onChange: (QuickRecurrenceConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCalmEmeraldColors()
    val movementDate = remember(occurredAt) { Instant.ofEpochMilli(occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate() }
    val due = remember(config, movementDate) { nextRecurrenceDueDate(config, movementDate) }
    val weekday = config.weekday ?: movementDate.dayOfWeek.value
    val dayOfMonth = config.dayOfMonth ?: movementDate.dayOfMonth
    val label = MaterialTheme.typography.titleSmall
    Card(
        modifier = modifier.fillMaxWidth().testTag("recurrence_inline_panel"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Frecuencia", style = label, color = colors.primaryText)
            FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FREQUENCY_LABELS.forEach { (value, text) ->
                    RecurrenceChip(text, config.frequency == value, Modifier.testTag("recurrence_freq_${value.lowercase()}")) {
                        onChange(config.copy(frequency = value))
                    }
                }
            }
            when (config.frequency) {
                "WEEKLY" -> FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WEEKDAY_LETTERS.forEachIndexed { index, letter ->
                        val dayName = DayOfWeek.of(index + 1).getDisplayName(java.time.format.TextStyle.FULL, ES)
                        RecurrenceChip(letter, weekday == index + 1,
                            Modifier.testTag("recurrence_weekday_${index + 1}").semantics { contentDescription = dayName }) {
                            onChange(config.copy(weekday = index + 1))
                        }
                    }
                }
                "MONTHLY" -> {
                    Stepper("Día $dayOfMonth", dayOfMonth > 1, dayOfMonth < 31, "recurrence_day", "Un día menos del mes", "Un día más del mes",
                        onMinus = { onChange(config.copy(dayOfMonth = dayOfMonth - 1)) },
                        onPlus = { onChange(config.copy(dayOfMonth = dayOfMonth + 1)) })
                    if (dayOfMonth > 28) Text("Usa el último día en meses cortos", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                }
                "CUSTOM" -> {
                    val unit = when (config.customUnit) {
                        "DAY" -> "Un día"
                        "WEEK" -> "Una semana"
                        else -> "Un mes"
                    }
                    Stepper(config.customInterval.toString(), config.customInterval > 1, config.customInterval < config.customMax, "recurrence_interval",
                        "$unit menos",
                        "$unit más",
                        onMinus = { onChange(config.copy(customInterval = config.customInterval - 1)) },
                        onPlus = { onChange(config.copy(customInterval = config.customInterval + 1)) })
                    FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecurrenceChip("Días", config.customUnit == "DAY", Modifier.testTag("recurrence_unit_day")) {
                            onChange(config.copy(customUnit = "DAY"))
                        }
                        RecurrenceChip("Semanas", config.customUnit == "WEEK", Modifier.testTag("recurrence_unit_week")) {
                            onChange(config.copy(customUnit = "WEEK", customInterval = config.customInterval.coerceAtMost(5200)))
                        }
                        RecurrenceChip("Meses", config.customUnit == "MONTH", Modifier.testTag("recurrence_unit_month")) {
                            onChange(config.copy(customUnit = "MONTH", customInterval = config.customInterval.coerceAtMost(1200)))
                        }
                    }
                    if (config.customInterval !in 1..config.customMax) Text("Debe ser 1 o más", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Text("Importe", style = label, color = colors.primaryText)
            FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RecurrenceChip("Fijo", config.amountMode == "FIXED", Modifier.testTag("recurrence_amount_fixed")) { onChange(config.copy(amountMode = "FIXED")) }
                RecurrenceChip("Aproximado", config.amountMode == "APPROXIMATE", Modifier.testTag("recurrence_amount_approximate")) { onChange(config.copy(amountMode = "APPROXIMATE")) }
            }
            Text("Avisar antes", style = label, color = colors.primaryText)
            Stepper(
                when (config.reminderLeadDays) { 0 -> "El mismo día"; 1 -> "1 día"; else -> "${config.reminderLeadDays} días" },
                config.reminderLeadDays > 0, config.reminderLeadDays < 30, "recurrence_lead", "Menos días de aviso", "Más días de aviso",
                onMinus = { onChange(config.copy(reminderLeadDays = config.reminderLeadDays - 1)) },
                onPlus = { onChange(config.copy(reminderLeadDays = config.reminderLeadDays + 1)) },
            )
            val summary = due?.let {
                val fmt = com.kipu.app.ui.component.kipuDateFormatter("EEE d MMM yyyy")
                val remind = if (config.reminderLeadDays > 0) " · aviso ${it.minusDays(config.reminderLeadDays.toLong()).format(com.kipu.app.ui.component.kipuDateFormatter("EEE d MMM"))}" else ""
                "Próximo: ${it.format(fmt)}$remind"
            } ?: "Completa la frecuencia"
            Surface(shape = RoundedCornerShape(12.dp), color = colors.incomeBg, contentColor = colors.incomeText, modifier = Modifier.fillMaxWidth()) {
                Text(summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).testTag("recurrence_summary"))
            }
        }
    }
}

@Composable
private fun RecurrenceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 48.dp).widthIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) colors.incomeBg else colors.surfaceCard)
            .border(1.dp, if (selected) colors.primaryDeep else colors.borderSubtle, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primaryDeep else colors.primaryText, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Stepper(value: String, canDecrease: Boolean, canIncrease: Boolean, tag: String, minusLabel: String, plusLabel: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onMinus, enabled = canDecrease, modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
            .testTag("${tag}_minus").semantics { contentDescription = minusLabel }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("−") }
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("${tag}_value"))
        OutlinedButton(onClick = onPlus, enabled = canIncrease, modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
            .testTag("${tag}_plus").semantics { contentDescription = plusLabel }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("+") }
    }
}
