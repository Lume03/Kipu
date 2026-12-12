package com.kipu.app.feature.categories.data.sync

import android.app.Application
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.usecase.UpdateMovementClassification
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class MerchantPublishRetryWorkerTest {

    @Test
    fun fallsBackToPrivateMerchantOnCandidateNotCachedAndRetriesWhenAssignFails() = runBlocking {
        val ownerUuid = UUID.fromString("f0000000-0000-4000-8000-000000000001")
        val movementId = "61000000-0000-4000-8000-000000000099"
        val categoryId = "61000000-0000-4000-8000-000000000088"
        val privateMerchant = MerchantCatalogEntry(MerchantId("priv-1"), "Tambo", "tambo")

        val sessions = object : AuthenticatedSessionProvider {
            override suspend fun currentSession() = AuthenticatedSession(ownerUuid, "tok")
            override suspend fun refreshSession() = currentSession()
        }
        val discovery = mockk<MerchantDiscoveryRepository>()
        coEvery { discovery.add(any()) } throws IllegalStateException("Vuelve a buscar el comercio antes de agregarlo")
        coEvery { discovery.createPrivate("Tambo") } returns privateMerchant

        val updateClassification = mockk<UpdateMovementClassification>()
        coEvery {
            updateClassification.assignClassification(
                movementId = MovementId(movementId),
                categoryId = CategoryId(categoryId),
                merchantId = privateMerchant.id,
                provisionalText = null,
            )
        } returnsMany listOf(
            Result.failure(IllegalStateException("db busy")),
            Result.success(Unit),
        )

        val params = mockk<WorkerParameters>(relaxed = true)
        every { params.inputData } returns workDataOf(
            MerchantPublishRetryWorker.KEY_OWNER_ID to ownerUuid.toString(),
            MerchantPublishRetryWorker.KEY_MOVEMENT_ID to movementId,
            MerchantPublishRetryWorker.KEY_CATEGORY_ID to categoryId,
            MerchantPublishRetryWorker.KEY_NAME to "Tambo",
            MerchantPublishRetryWorker.KEY_DOMAIN to "tambo.pe",
            MerchantPublishRetryWorker.KEY_QUERY to "tambo",
        )
        every { params.runAttemptCount } returns 0

        val worker = MerchantPublishRetryWorker(
            appContext = RuntimeEnvironment.getApplication(),
            workerParams = params,
            sessions = sessions,
            discovery = discovery,
            updateClassification = updateClassification,
        )

        // First attempt: assignClassification failure must trigger Result.retry(), not Result.success().
        assertEquals(ListenableWorker.Result.retry(), worker.doWork())

        // Second attempt: candidate-not-cached falls back to createPrivate and succeeds when assign succeeds.
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        coVerify(exactly = 2) { discovery.createPrivate("Tambo") }
    }
}
