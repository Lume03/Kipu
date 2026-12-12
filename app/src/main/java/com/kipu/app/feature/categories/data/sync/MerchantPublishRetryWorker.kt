package com.kipu.app.feature.categories.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository
import com.kipu.app.feature.categories.domain.MerchantSearchCandidate
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.usecase.UpdateMovementClassification
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Schedules background retries when publishing a Logo.dev merchant fails at save time
 * (for instance due to offline state or transient 503), so the movement still saves immediately.
 */
interface MerchantPublishRetryScheduler {
    fun schedule(
        ownerId: String,
        movementId: String,
        categoryId: String?,
        candidate: MerchantSearchCandidate,
    )
}

object NoOpMerchantPublishRetryScheduler : MerchantPublishRetryScheduler {
    override fun schedule(
        ownerId: String,
        movementId: String,
        categoryId: String?,
        candidate: MerchantSearchCandidate,
    ) = Unit
}

@Singleton
class WorkManagerMerchantPublishRetryScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : MerchantPublishRetryScheduler {
    override fun schedule(
        ownerId: String,
        movementId: String,
        categoryId: String?,
        candidate: MerchantSearchCandidate,
    ) {
        val data = workDataOf(
            MerchantPublishRetryWorker.KEY_OWNER_ID to ownerId,
            MerchantPublishRetryWorker.KEY_MOVEMENT_ID to movementId,
            MerchantPublishRetryWorker.KEY_CATEGORY_ID to categoryId,
            MerchantPublishRetryWorker.KEY_NAME to candidate.name,
            MerchantPublishRetryWorker.KEY_DOMAIN to candidate.domain,
            MerchantPublishRetryWorker.KEY_QUERY to candidate.query,
        )
        val request = OneTimeWorkRequestBuilder<MerchantPublishRetryWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("merchant_publish_retry_$movementId", ExistingWorkPolicy.REPLACE, request)
    }
}

@HiltWorker
class MerchantPublishRetryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val sessions: AuthenticatedSessionProvider,
    private val discovery: MerchantDiscoveryRepository,
    private val updateClassification: UpdateMovementClassification,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val ownerId = inputData.getString(KEY_OWNER_ID) ?: return Result.failure()
        val movementId = inputData.getString(KEY_MOVEMENT_ID) ?: return Result.failure()
        val categoryId = inputData.getString(KEY_CATEGORY_ID)
        val name = inputData.getString(KEY_NAME) ?: return Result.failure()
        val domain = inputData.getString(KEY_DOMAIN) ?: return Result.failure()
        val query = inputData.getString(KEY_QUERY) ?: name

        val activeUser = sessions.currentSession()?.userId?.toString()
        if (activeUser != ownerId) {
            return Result.success()
        }

        val candidate = MerchantSearchCandidate(name = name, domain = domain, query = query)
        return try {
            val merchant = try {
                discovery.add(candidate)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IllegalStateException) {
                val msg = error.message.orEmpty()
                // Non-retryable catalog rejections or expired search cache fall back cleanly to a private merchant.
                if (msg.contains("privado") || msg.contains("válido") || msg.contains("expiraron") ||
                    msg.contains("Vuelve a buscar") || msg.contains("CANDIDATE_NOT_CACHED")
                ) {
                    discovery.createPrivate(name)
                } else {
                    throw error
                }
            }
            val assignResult = updateClassification.assignClassification(
                movementId = MovementId(movementId),
                categoryId = categoryId?.let(::CategoryId),
                merchantId = merchant.id,
                provisionalText = null,
            )
            if (assignResult.isFailure) {
                throw assignResult.exceptionOrNull() ?: IllegalStateException("Failed to assign merchant classification")
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SecureLog.w("MerchantPublishRetry", "Deferred merchant publish retry #${runAttemptCount + 1} failed")
            if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val KEY_OWNER_ID = "owner_id"
        const val KEY_MOVEMENT_ID = "movement_id"
        const val KEY_CATEGORY_ID = "category_id"
        const val KEY_NAME = "name"
        const val KEY_DOMAIN = "domain"
        const val KEY_QUERY = "query"
        private const val MAX_ATTEMPTS = 4
    }
}
