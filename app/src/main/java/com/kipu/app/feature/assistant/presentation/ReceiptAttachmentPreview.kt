package com.kipu.app.feature.assistant.presentation

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.ReceiptAttachment
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ReceiptAttachmentStrip(
    attachments: List<ReceiptAttachment>,
    canRemove: Boolean,
    onRemove: (ReceiptAttachment) -> Unit,
) {
    if (attachments.isEmpty()) return
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEachIndexed { index, attachment ->
            key(attachment) {
                val bitmap = receiptBitmap(attachment, 0, 256)?.getOrNull()
                val label = stringResource(R.string.assistant_receipt_preview_number, index + 1)
                Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceCard) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(64.dp).clickable(onClickLabel = label) { selected = index },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (bitmap != null) {
                                Image(bitmap.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.ReceiptLong, label, tint = colors.primaryDeep)
                            }
                            if (attachment.isPdf) {
                                Surface(Modifier.align(Alignment.BottomStart), color = colors.surfaceCard) {
                                    Text("PDF", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        IconButton(onClick = { onRemove(attachment) }, enabled = canRemove) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.assistant_receipt_remove_number, index + 1))
                        }
                    }
                }
            }
        }
    }
    val index = selected
    val attachment = index?.let(attachments::getOrNull)
    if (index != null && attachment != null) {
        ReceiptAttachmentPreview(attachment, index + 1) { selected = null }
    }
}

@Composable
private fun receiptBitmap(attachment: ReceiptAttachment, page: Int, maxSide: Int): Result<Bitmap?>? {
    val bitmap by produceState<Result<Bitmap?>?>(null, attachment, page, maxSide) {
        value = withContext(Dispatchers.IO) { runCatching { attachment.bitmap(page, maxSide) } }
    }
    return bitmap
}

@Composable
private fun ReceiptAttachmentPreview(attachment: ReceiptAttachment, number: Int, onClose: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                val title = stringResource(R.string.assistant_receipt_preview_number, number)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.assistant_receipt_preview_close))
                    }
                }
                if (attachment.isPdf) {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(attachment.pageCount) { page ->
                            val label = stringResource(R.string.assistant_receipt_preview_page, page + 1, attachment.pageCount)
                            Text(label, style = MaterialTheme.typography.labelMedium)
                            val result = receiptBitmap(attachment, page, 1800)
                            val bitmap = result?.getOrNull()
                            if (bitmap != null) {
                                Image(bitmap.asImageBitmap(), label,
                                    Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
                                )
                            } else {
                                ReceiptPreviewStatus(result, Modifier.fillMaxWidth().height(160.dp))
                            }
                        }
                    }
                } else {
                    val result = receiptBitmap(attachment, 0, 1600)
                    val bitmap = result?.getOrNull()
                    if (bitmap != null) {
                        var scale by rememberSaveable { mutableFloatStateOf(1f) }
                        var x by rememberSaveable { mutableFloatStateOf(0f) }
                        var y by rememberSaveable { mutableFloatStateOf(0f) }
                        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(attachment) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 5f)
                                val maxX = size.width * (scale - 1) / 2
                                val maxY = size.height * (scale - 1) / 2
                                x = (x + pan.x).coerceIn(-maxX, maxX)
                                y = (y + pan.y).coerceIn(-maxY, maxY)
                            }
                        }) {
                            Image(bitmap.asImageBitmap(), title, Modifier.fillMaxSize().graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = x
                                translationY = y
                            })
                        }
                    } else {
                        ReceiptPreviewStatus(result, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptPreviewStatus(result: Result<Bitmap?>?, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (result == null) CircularProgressIndicator()
        else Text(stringResource(R.string.assistant_receipt_error))
    }
}
