package com.kipu.app.feature.assistant.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.AgentReceiptImage
import com.kipu.app.feature.assistant.data.encodeAssistantReceipt
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AssistantReceiptAttachment(
    enabled: Boolean,
    attached: Boolean,
    onPreparing: () -> Unit,
    onPrepared: (AgentReceiptImage?) -> Unit,
    onRemove: () -> Unit,
    pickFromGallery: Boolean = false,
    onPickerHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val colors = rememberCalmEmeraldColors()
    val scope = rememberCoroutineScope()
    val directory = remember(context) { File(context.cacheDir, "assistant-receipts") }
    var captureName by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }

    fun uri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.assistant-receipts", file)

    fun prepare(imageUri: Uri, capture: File? = null) {
        onPreparing()
        scope.launch {
            val image = try {
                withContext(Dispatchers.IO) { encodeAssistantReceipt(context.contentResolver, imageUri) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            } finally {
                capture?.delete()
            }
            onPrepared(image)
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val capture = captureName?.let { File(directory, it) }
        captureName = null
        if (capture != null) {
            val imageUri = if (success) runCatching { uri(capture) }.getOrNull() else null
            if (imageUri != null) prepare(imageUri, capture) else {
                capture.delete()
                if (success) onPrepared(null)
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { imageUri ->
        if (imageUri != null) prepare(imageUri)
    }
    fun openGallery() {
        try {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: Exception) {
            onPrepared(null)
        }
    }
    LaunchedEffect(pickFromGallery, enabled) {
        if (pickFromGallery && enabled) {
            onPickerHandled()
            openGallery()
        }
    }
    Box {
        IconButton(
            onClick = { if (attached) onRemove() else expanded = true },
            enabled = enabled || attached,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                if (attached) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ReceiptLong,
                stringResource(if (attached) R.string.assistant_receipt_remove else R.string.assistant_receipt_attach),
                tint = if (attached) colors.secondaryMuted else colors.primaryDeep,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.assistant_receipt_camera)) },
                leadingIcon = { Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = colors.primaryDeep) },
                onClick = {
                    expanded = false
                    try {
                        directory.mkdirs()
                        directory.listFiles()?.filter { it.name.startsWith("capture-") }?.forEach { it.delete() }
                        val capture = File.createTempFile("capture-", ".jpg", directory)
                        captureName = capture.name
                        camera.launch(uri(capture))
                    } catch (_: Exception) {
                        captureName?.let { File(directory, it).delete() }
                        captureName = null
                        onPrepared(null)
                    }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.assistant_receipt_gallery)) },
                leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = colors.primaryDeep) },
                onClick = {
                    expanded = false
                    openGallery()
                },
            )
        }
    }
}
