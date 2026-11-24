package com.kipu.app.feature.accounts.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.DeleteOutcome
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@Composable
internal fun ArchiveInstrumentSheet(
    name: String,
    identity: @Composable () -> Unit,
    balance: Money?,
    affiliatedWallets: List<Account>,
    onTransfer: (() -> Unit)?,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    InstrumentConfirmationSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            identity()
            Text(name, style = MaterialTheme.typography.titleSmall, color = colors.primaryText)
        }
        InstrumentConfirmationTitle("¿Archivar $name?")
        Column(
            modifier = Modifier.testTag("archive_confirmation_content"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Sus movimientos se conservan y puedes reactivar $name desde Archivadas.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryMuted,
            )
            affiliatedWallets.forEach { wallet ->
                Text(
                    "${wallet.alias} está afiliada a esta cuenta y comparte su saldo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.warningText,
                )
            }
            if (balance != null && balance.minorUnits != 0L) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.warningBg,
                    border = BorderStroke(1.dp, colors.warningBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("Aún tiene", style = MaterialTheme.typography.bodyMedium, color = colors.warningText)
                            MoneyText(balance, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.warningText)
                        }
                        if (onTransfer != null) {
                            TextButton(onClick = onTransfer, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Transferir saldo", color = colors.warningText, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = onArchive,
            colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        ) { Text("Archivar", fontWeight = FontWeight.Bold) }
        InstrumentCancelButton(onDismiss)
        HorizontalDivider(color = colors.borderSubtle)
        TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Eliminar", color = colors.expenseText, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun DeleteInstrumentSheet(
    instrumentId: String,
    isCard: Boolean,
    name: String,
    preview: suspend (String, Boolean) -> Result<DeleteOutcome>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val result by produceState<Result<DeleteOutcome>?>(null, instrumentId, isCard) {
        value = preview(instrumentId, isCard)
    }
    val outcome = result?.getOrNull()
    val failure = result?.exceptionOrNull()
    InstrumentConfirmationSheet(onDismiss) {
        InstrumentConfirmationTitle("¿Eliminar $name?")
        Text(
            when (outcome) {
                DeleteOutcome.PHYSICAL -> "Se eliminará $name por completo. No tiene movimientos."
                DeleteOutcome.HIDDEN -> "$name desaparecerá de tus listas. Sus movimientos pasados se conservan y tus análisis no cambian."
                null -> if (failure == null) "Revisando el historial…" else instrumentDeletionError(failure)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (failure == null) colors.secondaryMuted else colors.expenseText,
        )
        if (outcome != null) {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            ) { Text("Eliminar", fontWeight = FontWeight.Bold) }
        }
        InstrumentCancelButton(onDismiss)
    }
}

internal fun instrumentDeletionError(error: Throwable): String = when (error.message?.substringBefore(':')) {
    "CARD_HAS_OUTSTANDING_DEBT" -> "Primero liquida la deuda de la tarjeta."
    "ACCOUNT_HAS_ACTIVE_AFFILIATED_WALLETS" -> "Primero archiva o elimina las billeteras afiliadas."
    "INSTRUMENT_NOT_FOUND", "INSTRUMENT_ALREADY_DELETED" -> "Este instrumento ya no está disponible."
    "INSTRUMENT_NOT_DELETABLE" -> "Este instrumento no se puede eliminar."
    "No active owner session" -> "Inicia sesión para eliminarlo."
    else -> "No se pudo eliminar. Intenta de nuevo."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstrumentConfirmationSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = rememberCalmEmeraldColors()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun InstrumentConfirmationTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = rememberCalmEmeraldColors().primaryText,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun InstrumentCancelButton(onDismiss: () -> Unit) {
    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Cancelar", color = rememberCalmEmeraldColors().primaryText, fontWeight = FontWeight.Bold)
    }
}
