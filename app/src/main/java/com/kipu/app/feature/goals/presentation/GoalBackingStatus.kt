package com.kipu.app.feature.goals.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.goals.domain.model.GoalBackingAccount
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.theme.rememberPlanningColors

/**
 * Accounts that back this goal's reserve. The "virtual reserve" explanation lives behind the info
 * button so the section reads title → accounts; shortfall actions appear only when they can run.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalBackingStatus(
    accounts: List<GoalBackingAccount>,
    modifier: Modifier = Modifier,
    onDeposit: ((String) -> Unit)? = null,
    onRelease: ((String) -> Unit)? = null,
    onReassign: ((String) -> Unit)? = null,
) {
    val colors = rememberPlanningColors()
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Respaldo real", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = colors.primaryText, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton(
                onClick = { showInfo = !showInfo },
                modifier = Modifier.testTag("goal_backing_info").semantics { stateDescription = if (showInfo) "Visible" else "Oculta" },
            ) {
                Icon(Icons.Outlined.Info, contentDescription = "Qué es el respaldo", tint = colors.secondaryMuted, modifier = Modifier.size(20.dp))
            }
        }
        if (showInfo) {
            Text("Reservar no mueve dinero: tus saldos reales no cambian.",
                style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted, modifier = Modifier.testTag("goal_backing_info_text"))
        }
        if (accounts.isEmpty()) {
            Text("Aún no hay dinero reservado en tus cuentas.", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
        }
        accounts.forEach { account ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                    AmountRow("Saldo confirmado", account.confirmedBalance)
                    AmountRow("Reservado para metas", account.reserved)
                    AmountRow("Libre para reservar", account.available, emphasized = true)
                    if (account.shortfall.minorUnits > 0L) {
                        AmountRow("Faltante de respaldo", account.shortfall, colors.expenseText, emphasized = true)
                        Text("Lo comparten todas las metas de esta cuenta.", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            onDeposit?.let { TextButton(onClick = { it(account.id) }) { Text("Ingresar fondos") } }
                            onRelease?.let { TextButton(onClick = { it(account.id) }) { Text("Liberar reservas") } }
                            onReassign?.let { TextButton(onClick = { it(account.id) }) { Text("Reasignar reservas") } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountRow(label: String, money: Money, color: Color? = null, emphasized: Boolean = false) {
    val colors = rememberPlanningColors()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
        MoneyText(money, style = MaterialTheme.typography.bodyMedium, color = color ?: colors.primaryText,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal)
    }
}
