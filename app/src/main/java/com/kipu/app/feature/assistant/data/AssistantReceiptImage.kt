package com.kipu.app.feature.assistant.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import java.time.LocalDate
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.kipu.app.feature.receipts.data.orientReceiptBitmap
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

class AssistantReceiptFileProvider : FileProvider()

internal fun encodeAssistantReceipt(resolver: ContentResolver, uri: Uri): AgentReceiptImage? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val side = maxOf(bounds.outWidth, bounds.outHeight)
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (side / inSampleSize >= 3200) inSampleSize *= 2
    }
    val orientation = resolver.openInputStream(uri)?.use { stream ->
        try {
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: java.io.IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
    } ?: ExifInterface.ORIENTATION_NORMAL
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    var bitmap = decoded
    try {
        val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        val qr = scanner.use {
            try {
                Tasks.await(it.process(InputImage.fromBitmap(decoded, 0)))
                    .mapNotNull { code -> code.rawValue?.let { raw -> parseSunatQr(raw, LocalDate.now(LIMA_BUSINESS_ZONE)) } }
                    .distinct().singleOrNull()
            } catch (_: java.util.concurrent.ExecutionException) {
                null
            }
        }
        val scale = 1600f / maxOf(bitmap.width, bitmap.height)
        if (scale < 1f) {
            bitmap = Bitmap.createScaledBitmap(
                decoded, (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1), true,
            )
            if (bitmap !== decoded) decoded.recycle()
        }
        bitmap = orientReceiptBitmap(bitmap, orientation)
        val output = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output) || output.size() > 2 * 1024 * 1024) return null
        return AgentReceiptImage("image/jpeg", Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP), qr)
    } finally {
        bitmap.recycle()
    }
}
