package com.kipu.app.feature.assistant.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.MAX_RECEIPT_ATTACHMENTS
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.io.File

@Composable
internal fun AssistantReceiptAttachment(
    enabled: Boolean,
    onPick: (List<Uri>, File?) -> Unit,
    onError: (Int) -> Unit,
    pickFromGallery: Boolean = false,
    onPickerHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val colors = rememberCalmEmeraldColors()
    val directory = remember(context) { File(context.cacheDir, "assistant-receipts") }
    var captureName by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }

    fun uri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.assistant-receipts", file)

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val capture = captureName?.let { File(directory, it) }
        captureName = null
        if (capture != null) {
            val imageUri = if (success) runCatching { uri(capture) }.getOrNull() else null
            if (imageUri != null) onPick(listOf(imageUri), capture) else {
                capture.delete()
                if (success) onError(R.string.assistant_receipt_error)
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_RECEIPT_ATTACHMENTS),
    ) { uris -> if (uris.isNotEmpty()) onPick(uris, null) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onPick(uris, null)
    }
    fun openGallery() {
        try {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: Exception) {
            onError(R.string.assistant_receipt_error)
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
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ReceiptLong,
                stringResource(R.string.assistant_receipt_attach),
                tint = colors.primaryDeep,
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
                        onError(R.string.assistant_receipt_error)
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
            DropdownMenuItem(
                text = { Text(stringResource(R.string.assistant_receipt_file)) },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = colors.primaryDeep) },
                onClick = {
                    expanded = false
                    try {
                        files.launch(arrayOf("application/pdf", "image/*"))
                    } catch (_: Exception) {
                        onError(R.string.assistant_receipt_error)
                    }
                },
            )
        }
    }
}
