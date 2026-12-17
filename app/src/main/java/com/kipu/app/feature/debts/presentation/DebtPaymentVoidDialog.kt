package com.kipu.app.feature.debts.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun DebtPaymentVoidAction(payment: DebtSettlementActivity, onVoid: (DebtSettlementActivity) -> Unit) {
    DebtPaymentSyncNote(payment)
    if (payment.canBeVoided()) {
        TextButton(onClick = { onVoid(payment) }, modifier = Modifier.testTag("debt_void_payment_${payment.eventId}")) {
            Text("Anular pago", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun DebtPaymentSyncNote(payment: DebtSettlementActivity) {
    val syncMessage = when (payment.syncStatus) {
        "CONFLICT" -> "Conflicto de sincronización. Revisa el movimiento vinculado."
        "FAILED", "FAILED_PERMANENT", "REJECTED" -> "No se pudo sincronizar. Revisa el movimiento vinculado."
        "PENDING", "RETRY", "IN_FLIGHT" -> "Pendiente de sincronización"
        else -> null
    }
    syncMessage?.let {
        Text(it, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/** Compact "more" menu so voiding stays available without competing with the payment row. */
@Composable
internal fun DebtPaymentOverflowMenu(payment: DebtSettlementActivity, onVoid: (DebtSettlementActivity) -> Unit) {
    if (!payment.canBeVoided()) return
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(48.dp).testTag("debt_payment_menu_${payment.eventId}"),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones del pago")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Anular pago", color = MaterialTheme.colorScheme.error) },
                onClick = {
                    expanded = false
                    onVoid(payment)
                },
                modifier = Modifier.testTag("debt_void_payment_${payment.eventId}"),
            )
        }
    }
}

private fun DebtSettlementActivity.canBeVoided(): Boolean =
    eventType == "PAYMENT" && transactionId != null && !isVoided

@Composable
fun DebtPaymentVoidDialog(
    payment: DebtSettlementActivity,
    isVoiding: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isVoiding) onDismiss() },
        modifier = Modifier.testTag("debt_void_payment_dialog_${payment.eventId}"),
        title = { Text("¿Anular pago?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Se revertirán el principal y el interés de este pago o cobro. El saldo pendiente se restaurará y la deuda volverá a estar activa si estaba cerrada. El registro se conservará en el historial.")
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isVoiding, modifier = Modifier.testTag("debt_void_payment_confirm")) {
                Text(if (isVoiding) "Anulando…" else "Anular pago")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isVoiding) { Text("Cancelar") } },
    )
}
