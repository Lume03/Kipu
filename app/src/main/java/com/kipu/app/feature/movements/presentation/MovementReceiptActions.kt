package com.kipu.app.feature.movements.presentation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

internal data class MovementReceiptActions(
    val attached: Boolean,
    val attach: () -> Unit,
    val open: () -> Unit,
)

@Composable
internal fun rememberMovementReceiptActions(
    ownerId: String?,
    transactionId: String?,
    onMessage: (String) -> Unit,
): MovementReceiptActions {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("movement_receipts_v1", Context.MODE_PRIVATE)
    }
    val key = if (ownerId != null && transactionId != null) "$ownerId:$transactionId" else null
    var uriText by remember(key) { mutableStateOf(key?.let { preferences.getString(it, null) }) }
    var requestedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetKey = requestedKey
        requestedKey = null
        if (uri != null && targetKey != null && targetKey == key) {
            val isPdf = runCatching { context.contentResolver.getType(uri)?.substringBefore(';') }
                .getOrNull()?.let { it == "application/pdf" } ?: true
            val persisted = isPdf && runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (persisted) {
                preferences.edit().putString(targetKey, uri.toString()).apply()
                uriText = uri.toString()
                onMessage("Comprobante PDF guardado en este dispositivo")
            } else {
                onMessage("No se pudo guardar el acceso al PDF. Elige otro archivo.")
            }
        }
    }
    return MovementReceiptActions(
        attached = !uriText.isNullOrBlank(),
        attach = {
            if (key != null) {
                requestedKey = key
                picker.launch(arrayOf("application/pdf"))
            }
        },
        open = {
            uriText?.let(Uri::parse)?.let { uri ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/pdf")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(intent, "Abrir comprobante"))
                }.onFailure { onMessage("No se pudo abrir el comprobante PDF") }
            }
        },
    )
}
