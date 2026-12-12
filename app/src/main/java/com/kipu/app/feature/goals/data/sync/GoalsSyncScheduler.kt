package com.kipu.app.feature.goals.data.sync

import androidx.room.withTransaction
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.BuildConfig
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.remote.FinancialApiResponse
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.accounts.data.remote.PullChangesRequestDto
import com.kipu.app.feature.goals.data.local.GoalLocalDataSource
import com.kipu.app.feature.goals.data.local.GoalOutboxDao
import com.kipu.app.feature.goals.data.remote.GoalCommandRemoteResult
import com.kipu.app.feature.goals.data.remote.GoalsApi
import com.kipu.app.feature.goals.data.remote.GoalsApiResponse
import com.kipu.app.feature.goals.domain.model.GoalCommandType
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@Singleton
class GoalsSyncScheduler @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    fun schedule(userId: String) {
        if (!BuildConfig.GOALS_REMOTE_COMMANDS_ENABLED || userId.isBlank()) return
        val request = OneTimeWorkRequestBuilder<SyncGoalsWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInputData(workDataOf(SyncGoalsWorker.KEY_USER_ID to userId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "${SyncGoalsWorker.WORK_PREFIX}_$userId",
            // New offline edits must not wait behind an old RPC failure's backoff.
            // Stable operation IDs, leases and pending-work retries preserve interrupted sends.
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}

@HiltWorker
class SyncGoalsWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val outboxDao: GoalOutboxDao,
    private val localDataSource: GoalLocalDataSource,
    private val goalsApi: GoalsApi,
    private val financialApi: FinancialInstrumentsApi,
    private val changeFeedApplier: GoalChangeFeedApplier,
    private val database: KipuDatabase,
    private val sessionCoordinator: SessionCoordinator,
    private val movementSyncScheduler: MovementSyncScheduler,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!BuildConfig.GOALS_REMOTE_COMMANDS_ENABLED) return Result.success()

        val activeOwner = sessionCoordinator.currentOwner?.verifiedUserId
        val userId = inputData.getString(KEY_USER_ID) ?: activeOwner
        if (userId.isNullOrBlank()) return Result.retry()
        if (activeOwner != userId) return Result.retry()

        localDataSource.repairUnsentLegacyRevisions(userId)
        if (sessionCoordinator.remoteSession.value !is com.kipu.app.core.session.RemoteSession.ReauthenticationRequired) {
            outboxDao.resumeAuth(userId, System.currentTimeMillis())
        }
        var failed = false
        for (index in 0 until MAX_COMMANDS_PER_RUN) {
            if (sessionCoordinator.currentOwner?.verifiedUserId != userId) return Result.retry()
            val now = System.currentTimeMillis()
            val command = outboxDao.claimPending(userId, now, limit = 1).firstOrNull() ?: break
            if (!sendCommand(command)) {
                failed = true
            }
            if (outboxDao.get(userId, command.operationId)?.state == "WAITING_FOR_AUTH") {
                break
            }
        }
        movementSyncScheduler.scheduleSync(userId)
        if (outboxDao.getPendingForUser(userId).isNotEmpty()) failed = true
        return if (failed) Result.retry() else Result.success()
    }

    internal suspend fun sendCommand(command: com.kipu.app.feature.goals.data.local.GoalOutboxEntity): Boolean {
        val type = runCatching { GoalCommandType.valueOf(command.commandType) }.getOrNull()
            ?: return finishRemoteCommand(command, "REJECTED", "UNKNOWN_GOAL_COMMAND", null)

        val payload = runCatching { Json.parseToJsonElement(command.payload).jsonObject }.getOrNull()
            ?: return finishRemoteCommand(command, "REJECTED", "INVALID_LOCAL_COMMAND", null)

        val response = goalsApi.execute(command.userId, type, payload)
        if (sessionCoordinator.currentOwner?.verifiedUserId != command.userId) return true
        return when (response) {
            is GoalsApiResponse.Success -> applyCommandResult(command, response.data)
            is GoalsApiResponse.Error -> {
                when {
                    response.statusCode == 401 -> finishRemoteCommand(
                        command, "WAITING_FOR_AUTH", "HTTP_401", null,
                    )
                    response.statusCode == 409 -> finishRemoteCommand(
                        command, "CONFLICT", "HTTP_409", null,
                    )
                    response.statusCode in setOf(400, 422) -> finishRemoteCommand(
                        command, "REJECTED", "HTTP_${response.statusCode}", null,
                    )
                    else -> finishRemoteCommand(
                        command, "RETRYABLE", "HTTP_${response.statusCode}", null,
                    )
                }
            }
            is GoalsApiResponse.NetworkFailure -> finishRemoteCommand(
                command, "RETRYABLE", response.exception.javaClass.simpleName.take(64), null,
            )
        }
    }

    private suspend fun applyCommandResult(
        command: com.kipu.app.feature.goals.data.local.GoalOutboxEntity,
        result: GoalCommandRemoteResult,
    ): Boolean {
        val state = when (result.status.uppercase()) {
            "APPLIED" -> "APPLIED"
            "DUPLICATE" -> "DUPLICATE"
            "CONFLICT" -> "CONFLICT"
            "REJECTED" -> "REJECTED"
            "RETRYABLE" -> "RETRYABLE"
            else -> "RETRYABLE"
        }
        val error = result.error?.take(96)
            ?: result.result?.take(96)
            ?: if (state == "RETRYABLE") "UNKNOWN_REMOTE_RESULT" else null
        return finishRemoteCommand(command, state, error, result.revision, result.goals.orEmpty())
    }

    private suspend fun finishRemoteCommand(
        command: com.kipu.app.feature.goals.data.local.GoalOutboxEntity,
        state: String,
        errorCode: String?,
        remoteRevision: Long?,
        remoteGoals: List<com.kipu.app.feature.goals.data.remote.GoalCommandGoalRemoteResult> = emptyList(),
    ): Boolean = database.withTransaction {
        checkCommandOwner(command.userId)
        val result = localDataSource.finishRemoteCommand(command, state, errorCode, remoteRevision, remoteGoals)
        checkCommandOwner(command.userId)
        result
    }

    private fun checkCommandOwner(userId: String) {
        if (sessionCoordinator.currentOwner?.verifiedUserId != userId) throw kotlinx.coroutines.CancellationException("Inactive goal owner")
    }

    companion object {
        const val KEY_USER_ID = "goal_sync_user_id"
        const val WORK_PREFIX = "goal-sync"
        private const val MAX_COMMANDS_PER_RUN = 10
        private const val MAX_CHANGE_PAGES = 20
    }
}
