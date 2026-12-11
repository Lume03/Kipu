package com.kipu.app.feature.debts.data.sync

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.data.local.DebtOutboxDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DebtSyncWorkerAuthTest {
    @Test fun transientRefreshDoesNotMoveCommandsToWaitingUntilReauthenticationIsRequired() = runTest {
        val owner = "owner"
        val remote = MutableStateFlow<RemoteSession>(RemoteSession.Valid(owner, Instant.EPOCH))
        val coordinator = mockk<SessionCoordinator> {
            every { currentOwner } returns LocalOwner(owner)
            every { remoteSession } returns remote
        }
        var revoked = false
        val provider = mockk<AuthenticatedSessionProvider> {
            coEvery { refreshSession() } coAnswers {
                if (revoked) remote.value = RemoteSession.ReauthenticationRequired(owner)
                null
            }
        }
        val outbox = mockk<DebtOutboxDao>(relaxed = true)
        val params = mockk<WorkerParameters>(relaxed = true) {
            every { inputData } returns workDataOf(SyncDebtChangesWorker.KEY_USER_ID to owner)
        }
        val worker = SyncDebtChangesWorker(ApplicationProvider.getApplicationContext<Application>(), params,
            mockk(), mockk(), outbox, mockk(), mockk(), mockk(), mockk(), coordinator, provider, mockk())
        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
        coVerify(exactly = 0) { outbox.waitForAuth(owner) }
        revoked = true
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        coVerify(exactly = 2) { provider.refreshSession() }
        coVerify(exactly = 1) { outbox.waitForAuth(owner) }
        coVerify(exactly = 0) { outbox.claimPending(any(), any(), any()) }
    }
}
