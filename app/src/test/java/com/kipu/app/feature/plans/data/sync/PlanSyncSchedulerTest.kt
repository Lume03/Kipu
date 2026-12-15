package com.kipu.app.feature.plans.data.sync

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [28])
class PlanSyncSchedulerTest {
    @Test fun `each signal appends a follow-up run so a running worker cannot swallow it`() {
        val userId = UUID.randomUUID()
        val manager = mockk<WorkManager>(relaxed = true)
        val policy = slot<ExistingWorkPolicy>()
        every { manager.enqueueUniqueWork(any<String>(), capture(policy), any<androidx.work.OneTimeWorkRequest>()) } returns mockk(relaxed = true)

        PlanSyncScheduler(manager).enqueue(userId)
        PlanSyncScheduler(manager).enqueue(userId)

        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy.captured)
        verify(exactly = 2) { manager.enqueueUniqueWork(PlanSyncScheduler.uniqueWorkName(userId), ExistingWorkPolicy.APPEND_OR_REPLACE, any<androidx.work.OneTimeWorkRequest>()) }
    }
}
