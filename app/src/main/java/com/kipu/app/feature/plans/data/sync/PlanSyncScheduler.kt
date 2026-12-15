package com.kipu.app.feature.plans.data.sync

import androidx.work.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class PlanSyncScheduler @Inject constructor(private val workManager: WorkManager) {
    /**
     * Appends instead of keeping: a run that already started may have read the session before a remote
     * transition (for example a delayed token refresh), so each signal must guarantee a follow-up run.
     */
    fun enqueue(userId: UUID) = workManager.enqueueUniqueWork(uniqueWorkName(userId), ExistingWorkPolicy.APPEND_OR_REPLACE, oneShotRequest(userId))
    fun ensurePeriodic() = workManager.enqueueUniquePeriodicWork("plan-selection-reconcile", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncPlanSelectionWorker>(15, TimeUnit.MINUTES).setConstraints(network()).build())
    companion object {
        const val USER_ID = "user_id"
        fun uniqueWorkName(userId: UUID) = "plan-selection-sync-$userId"
        fun oneShotRequest(userId: UUID) = OneTimeWorkRequestBuilder<SyncPlanSelectionWorker>().setInputData(workDataOf(USER_ID to userId.toString())).setConstraints(network()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        private fun network() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}
