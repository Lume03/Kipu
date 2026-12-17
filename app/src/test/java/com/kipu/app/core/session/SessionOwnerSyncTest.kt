package com.kipu.app.core.session

import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.data.sync.requireSyncOwner
import io.mockk.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [28])
class SessionOwnerSyncTest {
    @Test fun `logout and owner switch cancel previous owner recurrence reminders`() = runTest {
        val reminders = mockk<com.kipu.app.feature.recurrences.data.sync.RecurrenceReminderScheduler>(relaxed = true)
        val repository = mockk<com.kipu.app.feature.recurrences.domain.RecurrenceRepository>(relaxed = true)
        val coordinator = SessionCoordinatorImpl(null, recurrenceReminderScheduler = dagger.Lazy { reminders }, recurrenceRepository = dagger.Lazy { repository })
        coordinator.setActiveOwner("A")
        coordinator.setActiveOwner("B")
        coordinator.clearActiveOwner(true)
        verify(exactly = 1) { reminders.cancelOwner("A") }
        verify(exactly = 1) { reminders.cancelOwner("B") }
        coVerify(exactly = 1) { repository.reconcileOwnerReminders("A") }
        coVerify(exactly = 1) { repository.reconcileOwnerReminders("B") }
    }
    @Test fun `owner switch cancels previous sync and late response is rejected`() = runTest {
        val scheduler = mockk<MovementSyncScheduler>(relaxed = true)
        val instruments = mockk<com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler>(relaxed = true)
        val coordinator = SessionCoordinatorImpl(scheduler, instruments)
        coordinator.setActiveOwner("A")
        requireSyncOwner(coordinator, "A")
        coordinator.setActiveOwner("B")
        verify(exactly = 1) { scheduler.cancelSync("A"); instruments.cancelSync("A") }
        assertTrue(runCatching { requireSyncOwner(coordinator, "A") }.exceptionOrNull() is CancellationException)
        requireSyncOwner(coordinator, "B")
    }
    @Test fun `logout revokes owner before cancelling work`() = runTest {
        val scheduler = mockk<MovementSyncScheduler>(relaxed = true)
        val instruments = mockk<com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler>(relaxed = true)
        val coordinator = SessionCoordinatorImpl(scheduler, instruments)
        coordinator.setActiveOwner("A")
        every { scheduler.cancelSync("A") } answers { assertNull(coordinator.currentOwner) }
        coordinator.clearActiveOwner(true)
        verify { scheduler.cancelSync("A"); instruments.cancelSync("A") }
        assertTrue(runCatching { requireSyncOwner(coordinator, "A") }.exceptionOrNull() is CancellationException)
    }
    @Test fun `same owner activation does not cancel its sync`() = runTest {
        val scheduler = mockk<MovementSyncScheduler>(relaxed = true)
        val instruments = mockk<com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler>(relaxed = true)
        val coordinator = SessionCoordinatorImpl(scheduler, instruments)
        coordinator.setActiveOwner("A")
        coordinator.setActiveOwner("A")
        verify(exactly = 0) { scheduler.cancelSync(any()); instruments.cancelSync(any()) }
    }
    @Test fun `owner remains protected until its preference is resolved`() = runTest {
        val coordinator = SessionCoordinatorImpl()
        coordinator.setActiveOwner("A")
        assertTrue(coordinator.localAccess.value is LocalAccess.Protected)
        coordinator.updateLockState(false)
        assertTrue(coordinator.localAccess.value is LocalAccess.Protected)
        coordinator.resolveLocalProtection("other", false)
        assertTrue(coordinator.localAccess.value is LocalAccess.Protected)
        coordinator.resolveLocalProtection("A", false)
        assertTrue(coordinator.localAccess.value is LocalAccess.Available)
        coordinator.setActiveOwner("B")
        assertTrue(coordinator.localAccess.value is LocalAccess.Protected)
    }
    @Test fun `lock and protection state are visible across dispatchers`() = runTest {
        val coordinator = SessionCoordinatorImpl()
        coordinator.setActiveOwner("A")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            coordinator.resolveLocalProtection("A", false)
        }
        coordinator.updateRemoteSession(RemoteSession.RefreshRequired("A"))
        assertTrue(coordinator.localAccess.value is LocalAccess.Available)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { coordinator.updateLockState(true) }
        coordinator.updateRemoteSession(RemoteSession.Absent)
        assertTrue(coordinator.localAccess.value is LocalAccess.Protected)
    }
}
