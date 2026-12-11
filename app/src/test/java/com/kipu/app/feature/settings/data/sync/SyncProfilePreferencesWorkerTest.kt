package com.kipu.app.feature.settings.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.settings.domain.ProfilePreferencesRepository
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncProfilePreferencesWorkerTest {
    @Test fun `owner mismatch logs no identifiers and retries`() = runTest {
        val owner = "11111111-1111-4111-8111-111111111111"
        val other = "22222222-2222-4222-8222-222222222222"
        val params = mockk<WorkerParameters>(relaxed = true)
        every { params.inputData } returns Data.Builder().putString(SyncProfilePreferencesWorker.KEY_USER_ID, other).build()
        val coordinator = mockk<SessionCoordinator>()
        every { coordinator.currentOwner } returns LocalOwner(owner)
        val repository = mockk<ProfilePreferencesRepository>()
        mockkObject(SecureLog)
        try {
            val message = slot<String>()
            every { SecureLog.w(any(), capture(message), any()) } just Runs
            val worker = SyncProfilePreferencesWorker(ApplicationProvider.getApplicationContext<Context>(), params, repository, coordinator)
            assertEquals(ListenableWorker.Result.retry(), worker.doWork())
            assertFalse(message.captured.contains(owner))
            assertFalse(message.captured.contains(other))
            coVerify(exactly = 0) { repository.syncPendingPreferences(any()) }
        } finally { unmockkObject(SecureLog) }
    }
}
