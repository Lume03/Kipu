package com.kipu.app.feature.movements.data.sync

import com.kipu.app.core.network.AuthenticatedSessionProvider

import com.kipu.app.core.sync.OutboxPolicy
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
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
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.accounts.data.local.CardDao
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.movements.data.local.MovementDao
import com.kipu.app.feature.movements.data.local.MovementRejectionResolver
import com.kipu.app.feature.movements.data.local.MovementOutboxEntity
import com.kipu.app.feature.movements.data.remote.MovementApi
import com.kipu.app.feature.movements.data.remote.MovementApiResponse
import com.kipu.app.feature.movements.data.remote.RegisterTransactionRequestDto
import com.kipu.app.feature.movements.data.remote.RefundTransactionRequestDto
import com.kipu.app.feature.movements.data.remote.ReviseOrVoidTransactionRequestDto
import com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity
import com.kipu.app.feature.movements.data.local.MovementConflictProposalEntity
import com.kipu.app.feature.movements.domain.model.MovementSyncStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID
import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MovementSyncScheduler @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    fun scheduleSync(userId: String) {
        val workRequest = OneTimeWorkRequestBuilder<SyncMovementsWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(workDataOf(SyncMovementsWorker.KEY_USER_ID to userId))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "${SyncMovementsWorker.WORK_PREFIX}_$userId",
            // A newly committed operation must not wait behind the backoff of
            // an obsolete server failure. Commands remain in Room and leases
            // plus idempotency protect a cancelled in-flight attempt.
            ExistingWorkPolicy.REPLACE,
            workRequest,
        )
    }

    fun cancelSync(userId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(
            "${SyncMovementsWorker.WORK_PREFIX}_$userId"
        )
    }
}

@HiltWorker
class SyncMovementsWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val movementDao: MovementDao,
    private val api: MovementApi,
    private val financialApi: FinancialInstrumentsApi,
    private val accountDao: AccountDao,
    private val cardDao: CardDao,
    private val database: KipuDatabase,
    private val sessionCoordinator: SessionCoordinator,
    private val debtSyncScheduler: com.kipu.app.feature.debts.data.sync.DebtSyncScheduler,
    private val sharedChangeFeed: com.kipu.app.core.sync.SharedChangeFeed,
    private val sessionProvider: AuthenticatedSessionProvider,
    private val lineItems: com.kipu.app.feature.movements.data.MovementLineItemStore? = null,
) : CoroutineWorker(appContext, workerParams) {

    private val hydration = MovementHydration(movementDao, financialApi, accountDao, cardDao, database, sessionCoordinator)

    companion object {
        const val KEY_USER_ID = "key_user_id"
        const val WORK_PREFIX = "movement-sync"
        private val json = Json { ignoreUnknownKeys = true }
    }

    private fun requireOwner(userId: String) = requireSyncOwner(sessionCoordinator, userId)

    private suspend fun <T> ownerRequest(userId: String, request: suspend () -> T): T =
        com.kipu.app.feature.movements.data.sync.ownerRequest(sessionCoordinator, userId, request)

    private suspend fun <T> ownerTransaction(userId: String, block: suspend () -> T): T =
        com.kipu.app.feature.movements.data.sync.ownerTransaction(database, sessionCoordinator, userId, block)

    override suspend fun doWork(): Result {
        val currentVerifiedOwner = sessionCoordinator.currentOwner?.verifiedUserId
        val targetUserId = inputData.getString(KEY_USER_ID) ?: currentVerifiedOwner

        if (targetUserId.isNullOrEmpty()) {
            SecureLog.w("SyncMovementsWorker", "No active verified owner found, deferring sync")
            return Result.retry()
        }

        if (targetUserId != currentVerifiedOwner) {
            SecureLog.w("SyncMovementsWorker", "Target owner differs from verified active owner")
            return Result.failure()
        }

        requireOwner(targetUserId)
        val recovery = applicationContext.getSharedPreferences("movement_contract_recovery", android.content.Context.MODE_PRIVATE)
        val recoveryKey = "wallet-channel-20261021-v4:$targetUserId"
        if (!recovery.getBoolean(recoveryKey, false)) {
            ownerTransaction(targetUserId) { movementDao.recoverMissingRegistrationEndpoint(targetUserId, System.currentTimeMillis()) }
            recovery.edit().putBoolean(recoveryKey, true).apply()
        }

        ownerTransaction(targetUserId) {
            if (movementDao.recoverAuthRejectedOutbox(targetUserId, System.currentTimeMillis()) > 0) {
                movementDao.markOutboxTransactionsPending(targetUserId)
            }
        }

        val remoteSession = sessionCoordinator.remoteSession.value
        val sessionValid = remoteSession is RemoteSession.Valid && remoteSession.userId == targetUserId &&
            remoteSession.expiresAt.isAfter(Instant.now())
        if (!sessionValid && !recoverSession(targetUserId)) {
            ownerTransaction(targetUserId) { movementDao.waitForAuth(targetUserId) }
            return if (sessionCoordinator.remoteSession.value !is RemoteSession.ReauthenticationRequired &&
                movementDao.hasUnfinishedOutbox(targetUserId)) Result.retry() else Result.success()
        }
        ownerTransaction(targetUserId) { movementDao.clearAuthRetryBackoff(targetUserId, System.currentTimeMillis()) }
        var anyFailed = false
        // Lease immediately before each network call, rather than leasing a waiting batch.
        while (!isStopped) {
            currentCoroutineContext().ensureActive()
            val now = System.currentTimeMillis()
            val cmd = ownerTransaction(targetUserId) { movementDao.claimPendingOutbox(targetUserId, now, limit = 1).firstOrNull() } ?: break
            if (!processCommand(cmd, now)) anyFailed = true
        }

        if (isStopped) return Result.retry()
        currentCoroutineContext().ensureActive()
        val hadAppliedFeed = movementDao.getSyncCheckpoint(targetUserId) != null
        if (!sharedChangeFeed.pullChanges(targetUserId)) anyFailed = true
        val refundConflicts = movementDao.getRefundConflictsToReconcile(targetUserId)
        if (refundConflicts.isNotEmpty()) {
            // A conflict alone does not prove the refund was rejected. Inspect the full feed
            // before allowing a local reversal, including on devices with an advanced checkpoint.
            if (hydration.hydrateFully(targetUserId)) ownerTransaction(targetUserId) {
                for (conflict in refundConflicts) {
                    if (movementDao.getOutboxById(targetUserId, conflict.id) == conflict) {
                        movementDao.updateRefundReceiptStatus(targetUserId, conflict.aggregateId, "CONFLICT_RECONCILED",
                            System.currentTimeMillis())
                    }
                }
            } else anyFailed = true
        }
        if (lineItems?.push(targetUserId) == false) anyFailed = true

        val hydrationRepairKey = "refund-links-conflict-head-20261114-v1:$targetUserId"
        if (!recovery.getBoolean(hydrationRepairKey, false)) {
            if (!hadAppliedFeed || hydration.hydrateFully(targetUserId)) {
                recovery.edit().putBoolean(hydrationRepairKey, true).apply()
            } else anyFailed = true
        }

        // Earlier pulls appended the server's copy of offline-registered entries, posting them twice.
        // Runs after pushing, so pending user changes never wait behind this one-time pass.
        val ledgerRepairKey = "ledger-net-20261026-v1:$targetUserId"
        if (!recovery.getBoolean(ledgerRepairKey, false)) {
            // A fresh installation has no previously pulled ledger to repair.
            if (!hadAppliedFeed || hydration.repairDuplicatedLedger(targetUserId)) {
                recovery.edit().putBoolean(ledgerRepairKey, true).apply()
            } else {
                anyFailed = true
            }
        }

        // Delayed retries, an unexpired lease or the batch limit must keep the worker scheduled.
        return if (anyFailed || movementDao.hasUnfinishedOutbox(targetUserId)) Result.retry() else Result.success()
    }

    private suspend fun recoverSession(userId: String): Boolean {
        if (sessionCoordinator.remoteSession.value is RemoteSession.ReauthenticationRequired) return false
        val session = ownerRequest(userId) {
            sessionProvider.currentSession() ?: sessionProvider.refreshSession()
        }
        val recovered = session?.userId?.toString() == userId
        SecureLog.i("SyncMovementsWorker", if (recovered) "Session recovered for movement sync"
            else "Session unavailable for movement sync")
        return recovered
    }

    private suspend fun processCommand(cmd: MovementOutboxEntity, now: Long): Boolean {
        requireOwner(cmd.userId)
        return try {
            when (cmd.commandType) {
                "CREATE_REFUND" -> processRefundCommand(cmd, now)
                "REVISE_TRANSACTION", "VOID_TRANSACTION" -> processRevisionCommand(cmd, now)
                else -> processRegisterCommand(cmd, now)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: kotlinx.serialization.SerializationException) {
            ownerTransaction(cmd.userId) {
                if (cmd.commandType == "CREATE_REFUND") finishRefund(cmd, "FAILED_PERMANENT", null, "INVALID_PAYLOAD", "FAILED_PERMANENT", "REJECTED")
                else MovementRejectionResolver(database, movementDao).rejectClaimed(cmd, "INVALID_PAYLOAD")
            }
            true
        } catch (e: Exception) {
            SecureLog.e("SyncMovementsWorker", "Error processing outbox command: ${e.javaClass.simpleName}")
            retryCommand(cmd, now, "PARSE_ERROR")
            false
        }
    }

    private suspend fun processRefundCommand(cmd: MovementOutboxEntity, now: Long): Boolean {
        val request = json.decodeFromString<RefundTransactionRequestDto>(cmd.payload)
        val purchase = movementDao.getTransactionById(cmd.userId, request.purchaseTransactionId)
        if (purchase == null) {
            return finishRefund(cmd, "FAILED_PERMANENT", null, "PURCHASE_NOT_FOUND", MovementSyncStatus.FAILED_PERMANENT.name, "REJECTED")
        }
        when (purchase.syncStatus) {
            MovementSyncStatus.CONFLICT.name, MovementSyncStatus.FAILED_PERMANENT.name ->
                return finishRefund(cmd, "FAILED_PERMANENT", null, "PURCHASE_NOT_SYNCED", MovementSyncStatus.FAILED_PERMANENT.name, "REJECTED")
            MovementSyncStatus.SYNCED.name -> Unit
            else -> {
                if (purchase.cardId != null) {
                    com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler(applicationContext)
                        .scheduleSync(cmd.userId)
                }
                retryCommand(cmd, now, "PURCHASE_SYNC_PENDING")
                return false
            }
        }

        val response = ownerRequest(cmd.userId) { api.registerRefund(request, cmd.userId) }
        return ownerTransaction(cmd.userId) {
            when (response) {
                is MovementApiResponse.Success -> when (response.data.status) {
                    "APPLIED", "DUPLICATE" -> {
                        if (response.data.transactionId != null && response.data.transactionId != cmd.aggregateId) {
                            finishRefund(cmd, "FAILED_PERMANENT", null, "TRANSACTION_ID_MISMATCH", MovementSyncStatus.FAILED_PERMANENT.name, "REJECTED")
                        } else {
                            finishRefund(cmd, "SYNCED", null, null, MovementSyncStatus.SYNCED.name, "SYNCED")
                        }
                    }
                    "REJECTED" -> if (response.data.error?.retryable == true) {
                        retryCommand(cmd, now, response.data.error?.code ?: "REJECTED")
                        false
                    } else finishRefund(
                        cmd,
                        "FAILED_PERMANENT",
                        null,
                        response.data.error?.code ?: "REJECTED",
                        MovementSyncStatus.FAILED_PERMANENT.name,
                        "REJECTED",
                    )
                    "CONFLICT" -> finishRefund(
                        cmd, "CONFLICT", null, "CONFLICT", MovementSyncStatus.CONFLICT.name, "CONFLICT",
                    )
                    else -> {
                        retryCommand(cmd, now, "UNKNOWN_STATUS")
                        false
                    }
                }
                is MovementApiResponse.Error -> {
                    when (OutboxPolicy.classify(httpStatus = response.statusCode)) {
                        OutboxPolicy.Failure.WAITING_FOR_AUTH -> {
                            movementDao.completeClaimedOutbox(cmd, "WAITING_FOR_AUTH", null, "HTTP_401")
                            return@ownerTransaction true
                        }
                        OutboxPolicy.Failure.CONFLICT -> {
                            return@ownerTransaction finishRefund(
                                cmd, "CONFLICT", null, "HTTP_409", MovementSyncStatus.CONFLICT.name, "CONFLICT",
                            )
                        }
                        else -> Unit
                    }
                    val permanent = isPermanentHttpFailure(response.statusCode)
                    if (permanent) {
                        finishRefund(cmd, "FAILED_PERMANENT", null, "HTTP_${response.statusCode}", MovementSyncStatus.FAILED_PERMANENT.name, "REJECTED")
                    } else {
                        retryCommand(cmd, now, "HTTP_${response.statusCode}")
                        false
                    }
                }
                is MovementApiResponse.NetworkFailure -> {
                    if (response.exception is CancellationException) throw response.exception
                    retryCommand(cmd, now, "NETWORK_ERROR")
                    false
                }
            }
        }
    }

    private suspend fun finishRefund(
        cmd: MovementOutboxEntity,
        outboxState: String,
        nextAttemptAt: Long?,
        errorCode: String?,
        transactionSyncStatus: String,
        receiptStatus: String,
    ): Boolean = ownerTransaction(cmd.userId) {
        val updated = movementDao.completeClaimedOutbox(
            cmd, outboxState, nextAttemptAt, errorCode, transactionSyncStatus,
        )
        if (updated) {
            movementDao.updateRefundReceiptStatus(cmd.userId, cmd.aggregateId, receiptStatus, System.currentTimeMillis())
        }
        updated && outboxState == "SYNCED"
    }

    private suspend fun processRegisterCommand(cmd: MovementOutboxEntity, now: Long): Boolean {
        val requestDto = json.decodeFromString<RegisterTransactionRequestDto>(cmd.payload)
        val transaction = requestDto.transaction
        val sourceId = transaction.sourceAccountId
        val walletId = if (transaction.paymentChannel != null && sourceId != null) {
            accountDao.getActiveAffiliatedWallet(cmd.userId, sourceId, transaction.paymentChannel)?.id
        } else null
        val instrumentDao = database.instrumentSyncDao()
        val creationCommands = instrumentDao.getAccountCreations(
            cmd.userId, listOfNotNull(sourceId, transaction.destinationAccountId, walletId).distinct(),
        )
        // Channel movements also depend on existing affiliation edits, not just creation.
        val channelCommands = if (transaction.paymentChannel != null) {
            listOfNotNull(sourceId, walletId).mapNotNull { instrumentDao.getLatestForAggregate(cmd.userId, "ACCOUNT", it) }
        } else emptyList()
        if (creationCommands.any { OutboxPolicy.isTerminal(it.state) || it.state in setOf("BLOCKED", "DISCARDED") } ||
            channelCommands.any { OutboxPolicy.isTerminal(it.state) || it.state == "BLOCKED" }
        ) {
            ownerTransaction(cmd.userId) { MovementRejectionResolver(database, movementDao).rejectClaimed(cmd, "ACCOUNT_SYNC_FAILED") }
            return true
        }
        if (creationCommands.any { it.state != "SYNCED" } ||
            channelCommands.any { it.state !in setOf("SYNCED", "DISCARDED") }
        ) {
            retryCommand(cmd, now, "ACCOUNT_SYNC_PENDING")
            try {
                com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler(applicationContext)
                    .scheduleSync(cmd.userId, keepExisting = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                // The durable retry remains queued even when WorkManager is unavailable.
            }
            return false
        }
        val response = ownerRequest(cmd.userId) { api.registerTransaction(requestDto, cmd.userId) }
        return ownerTransaction(cmd.userId) {
            when (response) {
                is MovementApiResponse.Success -> when (response.data.status) {
                    "APPLIED", "DUPLICATE" -> {
                        movementDao.completeClaimedOutbox(
                            cmd, "SYNCED", null, null, MovementSyncStatus.SYNCED.name,
                        )
                        true
                    }
                    "CONFLICT" -> {
                        movementDao.completeClaimedOutbox(
                            cmd, "CONFLICT", null, "CONFLICT", MovementSyncStatus.CONFLICT.name,
                        )
                        false
                    }
                    "REJECTED" -> {
                        val error = response.data.error
                        if (error?.retryable == true) {
                            retryCommand(cmd, now, error.code)
                        } else {
                            MovementRejectionResolver(database, movementDao).rejectClaimed(cmd, error?.code ?: "REJECTED")
                        }
                        false
                    }
                    else -> {
                        movementDao.completeClaimedOutbox(cmd, "RETRY", now + 10_000L, "UNKNOWN_STATUS")
                        false
                    }
                }
                is MovementApiResponse.Error -> {
                    when (OutboxPolicy.classify(httpStatus = response.statusCode)) {
                        OutboxPolicy.Failure.WAITING_FOR_AUTH -> {
                            movementDao.completeClaimedOutbox(cmd, "WAITING_FOR_AUTH", null, "HTTP_401")
                            return@ownerTransaction true
                        }
                        OutboxPolicy.Failure.CONFLICT -> {
                            movementDao.completeClaimedOutbox(cmd, "CONFLICT", null, "HTTP_409", MovementSyncStatus.CONFLICT.name)
                            return@ownerTransaction true
                        }
                        else -> Unit
                    }
                    val isPermanent = isPermanentHttpFailure(response.statusCode)
                    if (isPermanent) {
                        MovementRejectionResolver(database, movementDao).rejectClaimed(
                            cmd, "HTTP_${response.statusCode}",
                        )
                    } else {
                        retryCommand(cmd, now, "HTTP_${response.statusCode}")
                    }
                    false
                }
                is MovementApiResponse.NetworkFailure -> {
                    if (response.exception is CancellationException) throw response.exception
                    retryCommand(cmd, now, "NETWORK_ERROR")
                    false
                }
            }
        }
    }

    private suspend fun processRevisionCommand(cmd: MovementOutboxEntity, now: Long): Boolean {
        val settlement = if (cmd.commandType == "VOID_TRANSACTION") {
            database.debtDao().getSettlementEventForTransaction(cmd.userId, cmd.aggregateId)
                ?.takeIf { it.eventType == "PAYMENT" }
        } else null
        if (settlement != null) {
            // Settlements are created by the debt outbox, not the movement outbox.
            val opening = settlement.transactionId?.let { database.debtOutboxDao().get(cmd.userId, it) }
            if (opening?.state == "DISCARDED") {
                // A discarded local payment has no server transaction to void.
                return ownerTransaction(cmd.userId) {
                    val discarded = movementDao.completeClaimedOutbox(cmd, "DISCARDED", null, "DEBT_COMMAND_DISCARDED")
                    if (discarded) movementDao.updateCommandReceiptStatus(cmd.userId, cmd.idempotencyKey, "REJECTED", now)
                    discarded
                }
            }
            if (opening?.state in setOf("CONFLICT", "FAILED_PERMANENT")) {
                ownerTransaction(cmd.userId) {
                    if (movementDao.completeClaimedOutbox(cmd, "CONFLICT", null, "DEBT_SETTLEMENT_DEPENDENCY_FAILED",
                            MovementSyncStatus.CONFLICT.name)) {
                        updateSettlementSyncState(cmd.userId, settlement, "CONFLICT")
                    }
                }
                return false
            }
            if (opening != null && opening.state != "SYNCED") {
                retryCommand(cmd, now, "WAITING_DEBT_SETTLEMENT")
                return false
            }
            if (database.debtOutboxDao().hasActivePriorDebtCommand(cmd.userId, settlement.debtId, cmd.createdAt)) {
                debtSyncScheduler.schedule(cmd.userId)
                retryCommand(cmd, now, "WAITING_PRIOR_DEBT_COMMAND")
                return false
            }
        }
        val requestDto = json.decodeFromString<ReviseOrVoidTransactionRequestDto>(cmd.payload)
        val response = ownerRequest(cmd.userId) { api.reviseOrVoidTransaction(requestDto, cmd.userId) }
        return ownerTransaction(cmd.userId) {
            when (response) {
                is MovementApiResponse.Success -> when (response.data.status) {
                    "APPLIED", "DUPLICATE" -> {
                        val completed = movementDao.completeClaimedOutbox(
                            cmd, "SYNCED", null, null, MovementSyncStatus.SYNCED.name,
                        )
                        if (!completed) return@ownerTransaction false
                        movementDao.insertOrUpdateReceipt(
                            LocalCommandReceiptEntity(
                                userId = cmd.userId,
                                idempotencyKey = cmd.idempotencyKey,
                                requestHash = requestDto.requestHash,
                                transactionId = cmd.aggregateId,
                                status = response.data.result ?: "APPLIED",
                                responsePayload = cmd.payload,
                                contractVersion = requestDto.contractVersion,
                                commandType = cmd.commandType,
                                expectedRevision = cmd.expectedRevision,
                                resultingRevision = response.data.resultingRevision,
                                createdAt = now,
                                updatedAt = now,
                            )
                        )
                        if (settlement != null) {
                            updateSettlementSyncState(cmd.userId, settlement, "SYNCED")
                            debtSyncScheduler.schedule(cmd.userId)
                        }
                        true
                    }
                    "CONFLICT" -> {
                        val completed = movementDao.completeClaimedOutbox(
                            cmd, "CONFLICT", null, "CONFLICT", MovementSyncStatus.CONFLICT.name,
                        )
                        if (!completed) return@ownerTransaction false
                        val existingProposal = movementDao.getConflictProposals(cmd.userId, cmd.aggregateId)
                            .firstOrNull { it.commandId == cmd.idempotencyKey }
                        if (existingProposal == null) {
                            val latestRevision = movementDao.getRevisions(cmd.userId, cmd.aggregateId).lastOrNull()
                            if (latestRevision != null) {
                                movementDao.insertConflictProposal(
                                    com.kipu.app.feature.movements.data.local.MovementConflictProposalEntity(
                                        userId = cmd.userId,
                                        proposalId = UUID.randomUUID().toString(),
                                        transactionId = cmd.aggregateId,
                                        commandId = cmd.idempotencyKey,
                                        baseRevision = cmd.expectedRevision ?: 1L,
                                        proposedRevisionId = latestRevision.revisionId,
                                        proposedSnapshot = cmd.payload,
                                        localRevisionIds = latestRevision.revisionId,
                                        remoteRevisionId = response.data.currentRevision?.toString(),
                                        resolution = "UNRESOLVED",
                                        createdAt = now,
                                        updatedAt = now,
                                    )
                                )
                            }
                        }
                        if (settlement != null) updateSettlementSyncState(cmd.userId, settlement, "CONFLICT")
                        false
                    }
                    "REJECTED" -> {
                        val error = response.data.error
                        if (error?.retryable == true) {
                            retryCommand(cmd, now, error.code)
                        } else if (settlement != null) {
                            if (movementDao.completeClaimedOutbox(cmd, "FAILED_PERMANENT", null, error?.code ?: "REJECTED",
                                    MovementSyncStatus.FAILED_PERMANENT.name)) {
                                updateSettlementSyncState(cmd.userId, settlement, "FAILED_PERMANENT")
                            }
                        } else {
                            MovementRejectionResolver(database, movementDao).rejectClaimed(cmd, error?.code ?: "REJECTED")
                        }
                        false
                    }
                    else -> {
                        movementDao.completeClaimedOutbox(cmd, "RETRY", now + 10_000L, "UNKNOWN_STATUS")
                        false
                    }
                }
                is MovementApiResponse.Error -> {
                    when (OutboxPolicy.classify(httpStatus = response.statusCode)) {
                        OutboxPolicy.Failure.WAITING_FOR_AUTH -> {
                            movementDao.completeClaimedOutbox(cmd, "WAITING_FOR_AUTH", null, "HTTP_401")
                            return@ownerTransaction true
                        }
                        OutboxPolicy.Failure.CONFLICT -> {
                            if (movementDao.completeClaimedOutbox(cmd, "CONFLICT", null, "HTTP_409", MovementSyncStatus.CONFLICT.name) &&
                                settlement != null
                            ) {
                                updateSettlementSyncState(cmd.userId, settlement, "CONFLICT")
                            }
                            return@ownerTransaction true
                        }
                        else -> Unit
                    }
                    val isPermanent = isPermanentHttpFailure(response.statusCode)
                    if (isPermanent && settlement != null) {
                        if (movementDao.completeClaimedOutbox(cmd, "FAILED_PERMANENT", null, "HTTP_${response.statusCode}",
                                MovementSyncStatus.FAILED_PERMANENT.name)) {
                            updateSettlementSyncState(cmd.userId, settlement, "FAILED_PERMANENT")
                        }
                    } else if (isPermanent) {
                        MovementRejectionResolver(database, movementDao).rejectClaimed(
                            cmd, "HTTP_${response.statusCode}",
                        )
                    } else {
                        retryCommand(cmd, now, "HTTP_${response.statusCode}")
                    }
                    false
                }
                is MovementApiResponse.NetworkFailure -> {
                    if (response.exception is CancellationException) throw response.exception
                    retryCommand(cmd, now, "NETWORK_ERROR")
                    false
                }
            }
        }
    }

    private suspend fun updateSettlementSyncState(
        userId: String,
        event: com.kipu.app.feature.debts.data.local.DebtEventEntity,
        syncStatus: String,
    ) {
        for (id in listOfNotNull(event.transactionId, event.interestTransactionId)) {
            movementDao.getTransactionById(userId, id)?.let { movementDao.updateTransaction(it.copy(syncStatus = syncStatus)) }
        }
        val debtDao = database.debtDao()
        when (syncStatus) {
            "CONFLICT" -> debtDao.updateSyncState(userId, event.debtId, "CONFLICT")
            "FAILED_PERMANENT" -> debtDao.updateSyncState(userId, event.debtId, "FAILED")
            // Debt hydration confirms the authoritative lifecycle and revision, not the void RPC.
            else -> debtDao.markPendingUnlessConflict(userId, event.debtId)
        }
    }

    private suspend fun retryCommand(cmd: MovementOutboxEntity, now: Long, errorCode: String) {
        ownerTransaction(cmd.userId) {
            val nextBackoff = now + (5_000L * (1L shl (cmd.attemptCount.coerceAtMost(5))))
            movementDao.completeClaimedOutbox(cmd, "RETRY", nextBackoff, errorCode)
        }
    }
}

/** 401/403 mean the session expired, not that the command is wrong; 408/429 are transient. */
internal fun isPermanentHttpFailure(statusCode: Int): Boolean =
    OutboxPolicy.classify(httpStatus = statusCode) == OutboxPolicy.Failure.PERMANENT

/** A late response is cancellation, never a retry that can write for the next session. */
internal fun requireSyncOwner(coordinator: SessionCoordinator, userId: String) {
    val owner = coordinator.currentOwner
    if (owner == null || owner.explicitlySignedOut || owner.verifiedUserId != userId) {
        throw CancellationException("Sync owner is no longer active")
    }
}

internal suspend fun <T> ownerRequest(coordinator: SessionCoordinator, userId: String, request: suspend () -> T): T {
    requireSyncOwner(coordinator, userId)
    return request().also { requireSyncOwner(coordinator, userId) }
}

internal suspend fun <T> ownerTransaction(
    database: KipuDatabase,
    coordinator: SessionCoordinator,
    userId: String,
    block: suspend () -> T,
): T = database.withTransaction {
    requireSyncOwner(coordinator, userId)
    block().also { requireSyncOwner(coordinator, userId) }
}
