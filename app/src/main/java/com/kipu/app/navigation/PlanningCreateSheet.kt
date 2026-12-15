package com.kipu.app.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.ui.component.KipuAnchoredMenu
import com.kipu.app.ui.component.KipuIconTile
import androidx.compose.ui.unit.Dp

/**
 * "¿Qué quieres crear?" menu opened by the root (+) in Planning; fixed order, no suggestion.
 * The (+) never turns into a lock: a tab in [limitedTabs] stays listed and, when picked, explains its
 * Free limit inside the menu with a route to the plans.
 */
@Composable
fun PlanningCreateSheet(
    barHeight: Dp,
    onDismiss: () -> Unit,
    onSelect: (PlanningTab) -> Unit,
    onCreateRecurrence: (() -> Unit)? = null,
    limitedTabs: Set<PlanningTab> = emptySet(),
    onSeePlans: () -> Unit = {},
    onManageRecurrences: (() -> Unit)? = null,
) {
    var explainedTab by rememberSaveable { mutableStateOf<PlanningTab?>(null) }
    KipuAnchoredMenu(onDismiss = onDismiss, barHeight = barHeight) {
        Column(
            Modifier
                .testTag("planning_create_sheet")
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "¿Qué quieres crear?",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            listOf(PlanningTab.GOALS, PlanningTab.BUDGETS, PlanningTab.DEBTS).forEach { tab ->
                val limited = tab in limitedTabs
                PlanningCreateRow(
                    icon = tab.createIcon(),
                    title = tab.createTitle(),
                    subtitle = if (limited) PLANNING_FREE_LIMIT_SUBTITLE else tab.createSubtitle(),
                    tag = "planning_create_${tab.name.lowercase()}",
                    limited = limited,
                    onClick = {
                        if (limited) explainedTab = if (explainedTab == tab) null else tab else onSelect(tab)
                    },
                )
                if (limited && explainedTab == tab) {
                    PlanningLimitNotice(tab = tab, onSeePlans = onSeePlans)
                }
            }
            onCreateRecurrence?.let { createRecurrence ->
                PlanningCreateRow(
                    icon = Icons.Default.Autorenew,
                    title = "Pago recurrente",
                    subtitle = "Streaming, internet, alquiler u otro pago periódico",
                    tag = "planning_create_recurrence",
                    onClick = createRecurrence,
                )
            }
            onManageRecurrences?.let { manage ->
                TextButton(
                    onClick = manage,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("planning_manage_recurrences"),
                ) { Text("Ver mis pagos recurrentes") }
            }
        }
    }
}

/** Subtitle of a creation option whose Free quota is used up. */
internal const val PLANNING_FREE_LIMIT_SUBTITLE = "Límite del Plan Free alcanzado"

@Composable
private fun PlanningLimitNotice(tab: PlanningTab, onSeePlans: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(scheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(12.dp)
            .testTag("planning_limit_notice_${tab.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(tab.limitExplanation(), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
        Button(
            onClick = onSeePlans,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("planning_limit_see_plans"),
        ) { Text("Ver planes") }
    }
}

internal fun PlanningTab.limitExplanation(): String = when (this) {
    PlanningTab.GOALS -> "Llegaste al máximo de metas activas del Plan Free. Completa una o revisa los planes para crear más."
    PlanningTab.BUDGETS -> "Llegaste al máximo de presupuestos activos del Plan Free. Finaliza uno o revisa los planes para crear más."
    PlanningTab.DEBTS -> "Llegaste al máximo de deudas activas del Plan Free. Cierra una o revisa los planes para registrar más."
}

@Composable
private fun PlanningCreateRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
    limited: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        color = scheme.surface,
        contentColor = scheme.onSurface,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(12.dp)
                .testTag(tag),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KipuIconTile(
                icon = icon,
                background = scheme.surfaceVariant,
                tint = scheme.onSurfaceVariant,
                size = 44.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (limited) rememberCalmEmeraldColors().warningText else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun PlanningTab.createIcon(): ImageVector = when (this) {
    PlanningTab.GOALS -> Icons.Default.Flag
    PlanningTab.BUDGETS -> Icons.Default.PieChart
    PlanningTab.DEBTS -> Icons.Default.AccountBalance
}

private fun PlanningTab.createTitle(): String = when (this) {
    PlanningTab.GOALS -> "Meta de ahorro"
    PlanningTab.BUDGETS -> "Presupuesto"
    PlanningTab.DEBTS -> "Deuda o préstamo"
}

private fun PlanningTab.createSubtitle(): String = when (this) {
    PlanningTab.GOALS -> "Aparta dinero para algo"
    PlanningTab.BUDGETS -> "Un límite de gasto"
    PlanningTab.DEBTS -> "Lo que debes o te deben"
}
