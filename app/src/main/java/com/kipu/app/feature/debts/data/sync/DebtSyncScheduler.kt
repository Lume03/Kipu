package com.kipu.app.feature.debts.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.room.withTransaction
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.core.session.RemoteSession
import kotlinx.coroutines.CancellationException
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.sync.OutboxPolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.kipu.app.feature.accounts.data.remote.FinancialApiResponse
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.accounts.data.remote.PullChangesRequestDto
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.data.local.DebtOutboxDao
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import com.kipu.app.feature.debts.data.local.DebtLocalDataSource
import com.kipu.app.feature.debts.data.remote.DebtApi
import com.kipu.app.feature.debts.data.remote.DebtApiResponse
import com.kipu.app.feature.debts.data.remote.DebtCommandRemoteResult
import com.kipu.app.feature.movements.data.local.MovementDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

interface DebtSyncScheduler {
    fun schedule(userId: String)
}

object NoOpDebtSyncScheduler : DebtSyncScheduler {
    override fun schedule(userId: String) = Unit
}

@Singleton
class WorkManagerDebtSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : DebtSyncScheduler {
    override fun schedule(userId: String) {
        val request = OneTimeWorkRequestBuilder<SyncDebtChangesWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInputData(workDataOf(SyncDebtChangesWorker.KEY_USER_ID to userId))
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "${SyncDebtChangesWorker.WORK_PREFIX}_$userId",
            // Wake new commands even while an earlier missing endpoint was backing off.
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}

@HiltWorker
class SyncDebtChangesWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val database: KipuDatabase,
    private val debtDao: DebtDao,
    private val outboxDao: DebtOutboxDao,
    private val movementDao: MovementDao,
    private val debtApi: DebtApi,
    private val financialApi: FinancialInstrumentsApi,
    private val changeFeedApplier: DebtChangeFeedApplier,
    private val sessionCoordinator: SessionCoordinator,
    private val sessionProvider: AuthenticatedSessionProvider,
    private val reminderReconciler: DebtReminderReconciler,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        val activeOwner = sessionCoordinator.currentOwner?.verifiedUserId
        val targetOwner = inputData.getString(KEY_USER_ID) ?: activeOwner
        if (targetOwner.isNullOrBlank() || activeOwner != targetOwner) {
            SecureLog.w(TAG, "Skipping debt sync for an inactive owner")
            return Result.retry()
        }

        val remoteSession = sessionCoordinator.remoteSession.value
        if (remoteSession !is RemoteSession.Valid || remoteSession.userId != targetOwner ||
            !remoteSession.expiresAt.isAfter(java.time.Instant.now())
        ) {
            val refreshed = try {
                sessionProvider.refreshSession()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return Result.retry()
            }
            if (sessionCoordinator.currentOwner?.verifiedUserId != targetOwner) return Result.retry()
            if (refreshed?.userId?.toString() != targetOwner) {
                val session = sessionCoordinator.remoteSession.value
                if (session is RemoteSession.ReauthenticationRequired && session.previousUserId == targetOwner) {
                    outboxDao.waitForAuth(targetOwner)
                    return Result.success()
                }
                return Result.retry()
            }
        }

        outboxDao.requeueWaitingForAuth(targetOwner)
        outboxDao.blockBehindFailures(targetOwner)
        outboxDao.requeueMissingEndpoint(targetOwner, System.currentTimeMillis())
        var needsRetry = false
        while (!isStopped) {
            currentCoroutineContext().ensureActive()
            if (sessionCoordinator.currentOwner?.verifiedUserId != targetOwner) return Result.retry()
            val now = System.currentTimeMillis()
            val command = outboxDao.claimPending(targetOwner, now, limit = 1).firstOrNull() ?: break
            if (processCommand(command)) needsRetry = true
        }

        com.kipu.app.feature.movements.data.sync.MovementSyncScheduler(applicationContext).scheduleSync(targetOwner)
        if (outboxDao.countPending(targetOwner) > 0) needsRetry = true
        reminderReconciler.reconcile(targetOwner)
        return if (needsRetry) Result.retry() else Result.success()
    }

    /** Returns true only for a transient failure that WorkManager should retry. */
    private suspend fun processCommand(command: DebtOutboxEntity): Boolean {
        val payload = runCatching { Json.parseToJsonElement(command.payload).jsonObject }.getOrNull()
        if (payload == null) {
            finishCommand(command, "FAILED_PERMANENT", "INVALID_LOCAL_PAYLOAD", null)
            return false
        }
        val response = debtApi.execute(command.userId, command.commandType, payload)
        if (sessionCoordinator.currentOwner?.verifiedUserId != command.userId) return true
        return when (response) {
            is DebtApiResponse.Success -> processRemoteResult(command, response.data)
            is DebtApiResponse.Error -> {
                // 404 means the debt RPC is not deployed yet (same policy as goals): keep the command queued.
                val failure = OutboxPolicy.classify(httpStatus = response.statusCode)
                val state = when (failure) {
                    OutboxPolicy.Failure.RETRYABLE -> "RETRY"
                    OutboxPolicy.Failure.WAITING_FOR_AUTH -> "WAITING_FOR_AUTH"
                    OutboxPolicy.Failure.CONFLICT -> "CONFLICT"
                    OutboxPolicy.Failure.PERMANENT -> "FAILED_PERMANENT"
                }
                val retryable = failure == OutboxPolicy.Failure.RETRYABLE || failure == OutboxPolicy.Failure.WAITING_FOR_AUTH
                finishCommand(
                    command,
                    state,
                    "HTTP_${response.statusCode}",
                    null,
                )
                retryable
            }
            is DebtApiResponse.NetworkFailure -> {
                if(response.exception is kotlinx.coroutines.CancellationException) throw response.exception
                finishCommand(command, "RETRY", response.exception.javaClass.simpleName, null)
                true
            }
        }
    }

    private suspend fun processRemoteResult(
        command: DebtOutboxEntity,
        response: DebtCommandRemoteResult,
    ): Boolean {
        if (response.debtId != null && response.debtId != command.debtId) {
            finishCommand(command, "FAILED_PERMANENT", "REMOTE_DEBT_ID_MISMATCH", null)
            return false
        }
        return when (response.status.uppercase()) {
            "APPLIED", "DUPLICATE" -> {
                finishCommand(command, "SYNCED", null, response.revision)
                false
            }
            "CONFLICT" -> {
                finishCommand(command, "CONFLICT", response.error?.code ?: "STALE_REVISION", response.currentRevision, response.currentDebt)
                false
            }
            "REJECTED" -> {
                finishCommand(command, "FAILED_PERMANENT", response.error?.code ?: "REJECTED", response.currentRevision, response.currentDebt)
                false
            }
            else -> {
                finishCommand(command, "RETRY", "UNKNOWN_REMOTE_STATUS", null)
                true
            }
        }
    }

    private suspend fun finishCommand(
        command: DebtOutboxEntity,
        state: String,
        errorCode: String?,
        remoteRevision: Long?,
        remoteDebt: JsonObject? = null,
    ) {
        val now = System.currentTimeMillis()
        val attempt = command.attemptCount + 1
        val nextAttemptAt = if (state == "RETRY") now + retryDelay(attempt) else null
        database.withTransaction {
            if (sessionCoordinator.currentOwner?.verifiedUserId != command.userId) return@withTransaction
            val completed = outboxDao.completeClaimed(command, state, nextAttemptAt, errorCode, now)
            if (!completed) return@withTransaction
            val principalCorrection = command.commandType == DebtLocalDataSource.CORRECT_DEBT_PRINCIPAL
            if (principalCorrection && remoteDebt != null && remoteRevision != null && state != "SYNCED") {
                changeFeedApplier.savePrincipalConflict(command.userId, command.debtId, remoteRevision, remoteDebt)
            }
            if (principalCorrection && state == "SYNCED") {
                movementDao.rewindSkippedDebtOpening(command.userId, command.operationId)
                val receipt = movementDao.getReceipt(command.userId, command.operationId)
                val opening = receipt?.transactionId?.let { movementDao.getTransactionById(command.userId, it) }
                val revision = opening?.currentRevisionId?.let { movementDao.getRevision(command.userId, it) }
                if (opening != null && revision?.commandId == DebtLocalDataSource.stablePrincipalRevisionId(command.operationId)) {
                    movementDao.updateTransaction(opening.copy(acknowledgedRevision = opening.revision, syncStatus = "SYNCED"))
                }
            }
            if (command.commandType == "OPEN_DEBT" && state in setOf("CONFLICT", "FAILED_PERMANENT")) {
                val transactionIds = mutableSetOf<String>()
                database.openHelper.writableDatabase.query(
                    "SELECT transaction_id FROM debt_events WHERE user_id=? AND debt_id=? UNION SELECT interest_transaction_id FROM debt_events WHERE user_id=? AND debt_id=?",
                    arrayOf(command.userId, command.debtId, command.userId, command.debtId)).use {
                    while (it.moveToNext()) if (!it.isNull(0)) transactionIds += it.getString(0)
                }
                transactionIds.forEach { com.kipu.app.core.sync.LocalRejectionCompensator(database).neutralize(command.userId, it, "DEBT_SYNC_FAILED") }
            }
            val debtSyncState = when (state) {
                "SYNCED" -> "SYNCED"
                "CONFLICT" -> "CONFLICT"
                "FAILED_PERMANENT" -> "FAILED"
                else -> "PENDING"
            }
            if (state == "SYNCED" && outboxDao.countPendingForDebt(command.userId, command.debtId) > 0) {
                debtDao.updateSyncState(command.userId, command.debtId, "PENDING")
            } else if (remoteRevision != null && (!principalCorrection || state == "SYNCED")) {
                debtDao.updateRemoteRevision(command.userId, command.debtId, remoteRevision, debtSyncState)
            } else {
                debtDao.updateSyncState(command.userId, command.debtId, debtSyncState)
            }
            if (state == "SYNCED" && !outboxDao.hasUnresolvedDebtCommand(command.userId, command.debtId)) {
                outboxDao.clearDeferredSnapshots(command.userId, command.debtId)
            }
            val receiptStatus = when (state) {
                "SYNCED" -> "SYNCED"
                "CONFLICT" -> "CONFLICT"
                "FAILED_PERMANENT" -> "REJECTED"
                else -> "PENDING"
            }
            movementDao.updateCommandReceiptStatus(command.userId, command.operationId, receiptStatus, now)
            if (sessionCoordinator.currentOwner?.verifiedUserId != command.userId) throw kotlinx.coroutines.CancellationException("Inactive debt owner")
        }
    }

    private fun retryDelay(attempt: Int): Long =
        (BASE_RETRY_DELAY_MS * (1L shl (attempt.coerceIn(0, 10) - 1))).coerceAtMost(MAX_RETRY_DELAY_MS)

    companion object {
        const val KEY_USER_ID = "debt_sync_user_id"
        const val WORK_PREFIX = "debt-sync"
        private const val TAG = "SyncDebtChangesWorker"
        private const val MAX_PAGES_PER_RUN = 10
        private const val BASE_RETRY_DELAY_MS = 30_000L
        private const val MAX_RETRY_DELAY_MS = 3_600_000L
    }
}
