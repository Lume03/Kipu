package com.kipu.app.core.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeystoreEncryptedSessionStorageTest {
    @Test fun `malformed session is deleted but transient failure is propagated`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = java.io.File(context.filesDir, "kipu_session.enc")
        file.writeBytes(byteArrayOf(12, 1, 2))
        assertNull(KeystoreEncryptedSessionStorage(context).load())
        assertFalse(file.exists())
        file.writeBytes(byteArrayOf(12, 1, 2))
        val broken = mockk<Context>()
        every { broken.filesDir } throws IOException("unavailable")
        assertTrue(runCatching { KeystoreEncryptedSessionStorage(broken).load() }.exceptionOrNull() is IOException)
        assertTrue(file.exists())
        file.delete()
    }
}
