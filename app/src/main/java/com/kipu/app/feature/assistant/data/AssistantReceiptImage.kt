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
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.kipu.app.R
import java.io.File
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.kipu.app.feature.receipts.data.orientReceiptBitmap
import kotlin.math.roundToInt

class AssistantReceiptFileProvider : FileProvider()

internal const val MAX_RECEIPT_ATTACHMENTS = 5
private const val MAX_RECEIPT_BYTES = 2 * 1024 * 1024
private const val MAX_RECEIPT_PAGES = 5

internal class ReceiptAttachment(
    private val file: File,
    val isPdf: Boolean,
    private val qr: SunatQr?,
    val pageCount: Int = 1,
) {
    fun isAvailable() = file.isFile

    fun payload() = AgentReceiptImage(
        if (isPdf) "application/pdf" else "image/jpeg",
        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP),
        qr,
    )

    fun bitmap(page: Int, maxSide: Int): Bitmap? {
        if (isPdf) return openReceiptPdf(file).use { it.renderReceiptPage(page, maxSide) }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize >= maxSide * 2) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeFile(file.path, options)
    }

    fun delete() { file.delete() }
}

internal class ReceiptAttachmentException(val messageRes: Int) : Exception()

internal fun prepareReceiptAttachment(resolver: ContentResolver, uri: Uri, cache: File): ReceiptAttachment {
    val isPdf = resolver.getType(uri) == "application/pdf" ||
        resolver.openInputStream(uri)?.buffered()?.use { input ->
            "%PDF-".all { input.read() == it.code }
        } == true
    cache.mkdirs()
    val file = File.createTempFile("preview-", if (isPdf) ".pdf" else ".jpg", cache)
    try {
        if (!isPdf) {
            return encodeAssistantReceipt(resolver, uri, file)
                ?: throw ReceiptAttachmentException(R.string.assistant_receipt_error)
        }
        val input = resolver.openInputStream(uri) ?: throw ReceiptAttachmentException(R.string.assistant_receipt_error)
        input.use {
            file.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var size = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    size += count
                    if (size > MAX_RECEIPT_BYTES) throw ReceiptAttachmentException(R.string.assistant_receipt_pdf_size)
                    output.write(buffer, 0, count)
                }
            }
        }
        if (!file.inputStream().buffered().use { stream -> "%PDF-".all { stream.read() == it.code } }) {
            throw ReceiptAttachmentException(R.string.assistant_receipt_error)
        }
        return openReceiptPdf(file).use { renderer ->
            val pages = renderer.pageCount
            if (pages > MAX_RECEIPT_PAGES) throw ReceiptAttachmentException(R.string.assistant_receipt_pdf_pages)
            if (pages == 0) throw ReceiptAttachmentException(R.string.assistant_receipt_error)
            val qr = (0 until pages).asSequence().mapNotNull { page ->
                val bitmap = renderer.renderReceiptPage(page, 1600)
                try { scanReceiptQr(bitmap) } finally { bitmap.recycle() }
            }.firstOrNull()
            ReceiptAttachment(file, isPdf = true, qr = qr, pageCount = pages)
        }
    } catch (error: Exception) {
        file.delete()
        throw error
    }
}

private fun openReceiptPdf(file: File): PdfRenderer {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return try {
        PdfRenderer(descriptor)
    } catch (error: Exception) {
        descriptor.close()
        throw error
    }
}

private fun PdfRenderer.renderReceiptPage(index: Int, maxSide: Int): Bitmap = openPage(index).use { page ->
    val scale = maxSide.toFloat() / maxOf(page.width, page.height)
    Bitmap.createBitmap(
        (page.width * scale).roundToInt().coerceAtLeast(1),
        (page.height * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    ).also { bitmap ->
        bitmap.eraseColor(android.graphics.Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    }
}

private fun scanReceiptQr(bitmap: Bitmap): SunatQr? {
    val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    return BarcodeScanning.getClient(options).use { scanner ->
        try {
            Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)))
                .mapNotNull { code -> code.rawValue?.let { parseSunatQr(it, LocalDate.now(LIMA_BUSINESS_ZONE)) } }
                .distinct().singleOrNull()
        } catch (_: java.util.concurrent.ExecutionException) {
            null
        }
    }
}

private fun encodeAssistantReceipt(resolver: ContentResolver, uri: Uri, file: File): ReceiptAttachment? {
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
        val qr = scanReceiptQr(decoded)
        val scale = 1600f / maxOf(bitmap.width, bitmap.height)
        if (scale < 1f) {
            bitmap = Bitmap.createScaledBitmap(
                decoded, (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1), true,
            )
            if (bitmap !== decoded) decoded.recycle()
        }
        bitmap = orientReceiptBitmap(bitmap, orientation)
        val compressed = file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        if (!compressed || file.length() > MAX_RECEIPT_BYTES) return null
        return ReceiptAttachment(file, isPdf = false, qr = qr)
    } finally {
        bitmap.recycle()
    }
}
