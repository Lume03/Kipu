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
import androidx.compose.material3.MaterialTheme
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

/** "¿Qué quieres crear?" menu opened by the root (+) in Planning; fixed order, no suggestion. */
@Composable
fun PlanningCreateSheet(
    barHeight: Dp,
    onDismiss: () -> Unit,
    onSelect: (PlanningTab) -> Unit,
    onCreateRecurrence: (() -> Unit)? = null,
) {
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
                PlanningCreateRow(
                    icon = tab.createIcon(),
                    title = tab.createTitle(),
                    subtitle = tab.createSubtitle(),
                    tag = "planning_create_${tab.name.lowercase()}",
                    onClick = { onSelect(tab) },
                )
            }
            onCreateRecurrence?.let { createRecurrence ->
                PlanningCreateRow(
                    icon = Icons.Default.Autorenew,
                    title = "Suscripción",
                    subtitle = "Un pago periódico como streaming, internet o alquiler",
                    tag = "planning_create_recurrence",
                    onClick = createRecurrence,
                )
            }
        }
    }
}

@Composable
private fun PlanningCreateRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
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
                    color = scheme.onSurfaceVariant,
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
