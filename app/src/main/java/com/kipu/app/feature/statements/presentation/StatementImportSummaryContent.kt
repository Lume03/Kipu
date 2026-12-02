package com.kipu.app.feature.statements.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.statements.domain.StatementImportSummary
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cycleMonthFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.forLanguageTag("es-PE"))

internal fun LocalDate.statementMonth(): String =
    format(cycleMonthFormat).replace(".", "").replaceFirstChar { it.titlecase(Locale.ROOT) }

internal fun statementAmount(currency: Currency, amount: Long, masked: Boolean): String =
    statementSymbol(currency) + if (masked) "••••••" else statementPlainAmount(amount)

internal fun StatementImportSummary.debtDifference(currency: Currency): BigDecimal? {
    val bank = bankTotals[currency] ?: return null
    val kipu = kipuDebt[currency] ?: return null
    return BigDecimal.valueOf(bank, 2).subtract(BigDecimal.valueOf(kipu, 2)).abs()
}

@Composable
internal fun StatementQueuePanel(queue: StatementImportQueue, onResume: () -> Unit, onDismiss: () -> Unit, onAdjust: () -> Unit = {}) {
    val palette = rememberCalmEmeraldColors()
    val current = queue.current
    Surface(color = palette.surfaceCard, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, palette.borderSubtle)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (current == null) "Resumen de importación" else "Estados de cuenta por revisar",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.primaryText)
            if (current == null) {
                Text("${queue.confirmed} de ${queue.total} estados confirmados", color = palette.secondaryMuted)
                StatementCounts(queue.summaries)
                queue.summaries.lastOrNull()?.let { summary ->
                    if (summary.bankTotals.isNotEmpty() || summary.kipuDebt.isNotEmpty()) StatementDebtComparison(summary)
                    if (summary.canAdjustOpeningDebt) TextButton(onClick = onAdjust) {
                        Text("Ajustar deuda inicial al saldo del banco")
                    }
                }
            }
            queue.issues.forEach { issue ->
                Text(issue, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
            }
            if (current == null) TextButton(onClick = onDismiss) { Text("Cerrar resumen") }
            else TextButton(onClick = onResume) {
                Text("Revisar estado ${queue.position + 1} de ${queue.statements.size} · ${current.cycleEnd.statementMonth()}")
            }
        }
    }
}

@Composable
internal fun StatementCounts(summaries: Iterable<StatementImportSummary>) {
    val palette = rememberCalmEmeraldColors()
    summaries.statementCounts().forEach { (label, count) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted)
            Text(count.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.primaryText)
        }
    }
}

@Composable
internal fun StatementDebtComparison(summary: StatementImportSummary) {
    val palette = rememberCalmEmeraldColors()
    val masked = LocalBalanceMasked.current
    val currencies = (summary.bankTotals.keys + summary.kipuDebt.keys).sortedBy { it.ordinal }
    currencies.forEach { currency ->
        val bank = summary.bankTotals[currency]
        val kipu = summary.kipuDebt[currency]
        val difference = summary.debtDifference(currency)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val debt = kipu?.let { statementAmount(currency, it, masked) } ?: "sin dato"
            val total = bank?.let { statementAmount(currency, it, masked) } ?: "sin dato"
            Text("${currency.name} · Deuda en Kipu $debt · Saldo del banco $total",
                style = MaterialTheme.typography.bodyMedium, color = palette.primaryText)
            when {
                difference == null -> {
                    StatementToneChip("Sin comparación", "gray")
                    Text(if (kipu == null) "Kipu no tiene una deuda comparable en esta moneda." else "El PDF no informa el saldo total en esta moneda.",
                        style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                }
                difference.signum() == 0 -> StatementToneChip("Coincide", "ok")
                else -> {
                    val amount = if (masked) "••••••" else statementPlainAmount(difference)
                    StatementToneChip("Diferencia de ${statementSymbol(currency)}$amount", "warn")
                    Text("El saldo del banco es del cierre del ciclo. Kipu muestra la deuda actual y excluye los movimientos históricos.",
                        style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                }
            }
        }
    }
}
