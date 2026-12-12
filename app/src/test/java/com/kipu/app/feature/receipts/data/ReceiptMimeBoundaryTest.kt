package com.kipu.app.feature.receipts.data

import android.content.Context
import android.content.ContentResolver
import android.net.Uri
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.feature.receipts.domain.UnsupportedReceiptImageFormat
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ReceiptMimeBoundaryTest {
    @Test fun nonImagesAndUnknownTypesAreRejectedWithoutOpeningBytes() = runTest {
        for (mime in listOf("application/pdf", "text/plain", "application/octet-stream", null)) {
            val uri = mockk<Uri> { every { scheme } returns "content" }
            val resolver = mockk<ContentResolver> { every { getType(uri) } returns mime }
            val context = mockk<Context> { every { contentResolver } returns resolver }
            var rejected = false
            try { AndroidReceiptImageRecognizer(context).recognize(uri) }
            catch (_: UnsupportedReceiptImageFormat) { rejected = true }
            assertTrue("MIME $mime", rejected)
            verify(exactly = 0) { resolver.openInputStream(any()) }
        }
    }

    @Test fun securityExceptionOnGetTypeReturnsUnreadableAndCancellationPropagates() = runTest {
        mockkObject(SecureLog)
        every { SecureLog.w(any(), any(), any()) } just Runs
        try {
            val uri = mockk<Uri> { every { scheme } returns "content" }
            val resolver = mockk<ContentResolver> { every { getType(uri) } throws SecurityException("revoked grant") }
            val context = mockk<Context> { every { contentResolver } returns resolver }

            assertNull(AndroidReceiptImageRecognizer(context).recognize(uri))
            verify(exactly = 0) { resolver.openInputStream(any()) }

            every { resolver.getType(uri) } throws kotlinx.coroutines.CancellationException("cancelled")
            var cancelled = false
            try {
                AndroidReceiptImageRecognizer(context).recognize(uri)
            } catch (_: kotlinx.coroutines.CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
        } finally {
            unmockkObject(SecureLog)
        }
    }
}
