package com.kipu.app.feature.debts.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

private const val SETTLEMENT_VOIDS = """
    SELECT 1 FROM debt_events AS payment
    JOIN movement_outbox AS movement_void ON movement_void.user_id = payment.user_id
        AND movement_void.aggregate_id IN (payment.transaction_id, payment.interest_transaction_id)
    WHERE payment.event_type = 'PAYMENT' AND movement_void.command_type = 'VOID_TRANSACTION'
"""

private const val ACTIVE_SETTLEMENT_VOIDS =
    SETTLEMENT_VOIDS + " AND movement_void.state IN ('PENDING', 'RETRY', 'IN_FLIGHT', 'WAITING_FOR_AUTH')"

private const val SYNCED_SETTLEMENT_VOIDS =
    SETTLEMENT_VOIDS + " AND movement_void.state = 'SYNCED'"

@Dao
interface DebtOutboxDao {
    @Query("SELECT EXISTS(" + ACTIVE_SETTLEMENT_VOIDS +
        " AND payment.user_id = :userId AND payment.debt_id = :debtId)")
    suspend fun hasActiveSettlementVoid(userId: String, debtId: String): Boolean

    @Query("SELECT EXISTS(" + SYNCED_SETTLEMENT_VOIDS +
        " AND payment.user_id = :userId AND payment.debt_id = :debtId)")
    suspend fun hasSyncedSettlementVoid(userId: String, debtId: String): Boolean

    @Query("""
        SELECT EXISTS(SELECT 1 FROM debt_command_outbox
            WHERE user_id = :userId AND debt_id = :debtId AND command_type != 'REMOTE_SNAPSHOT'
              AND state IN ('PENDING', 'RETRY', 'IN_FLIGHT', 'WAITING_FOR_AUTH')
              AND created_at < :beforeCreatedAt)
    """)
    suspend fun hasActivePriorDebtCommand(userId: String, debtId: String, beforeCreatedAt: Long): Boolean

    @Query("""
        SELECT EXISTS(SELECT 1 FROM debt_command_outbox
            WHERE user_id = :userId AND debt_id = :debtId AND command_type != 'REMOTE_SNAPSHOT'
              AND state NOT IN ('SYNCED', 'DISCARDED'))
    """)
    suspend fun hasUnresolvedDebtCommand(userId: String, debtId: String): Boolean

    @Query("""
        SELECT cmd.operation_id FROM debt_command_outbox AS cmd
            JOIN local_command_receipts AS receipt
              ON receipt.user_id = cmd.user_id AND receipt.idempotency_key = cmd.operation_id
            WHERE cmd.user_id = :userId AND receipt.transaction_id = :transactionId
              AND cmd.command_type = 'CORRECT_DEBT_PRINCIPAL' AND cmd.state NOT IN ('SYNCED', 'DISCARDED')
    """)
    suspend fun unresolvedOpeningCorrectionIds(userId: String, transactionId: String): List<String>

    @Query("""
        SELECT cmd.* FROM debt_command_outbox AS cmd
        WHERE cmd.user_id = :userId AND cmd.debt_id = :debtId AND cmd.command_type != 'REMOTE_SNAPSHOT'
          AND cmd.state NOT IN ('SYNCED', 'DISCARDED')
        ORDER BY cmd.created_at, cmd.rowid LIMIT 1
    """)
    suspend fun getEarliestUnresolvedCommand(userId: String, debtId: String): DebtOutboxEntity?

    @Query("""
        SELECT successor.* FROM debt_command_outbox root_command
        JOIN debt_command_outbox successor ON successor.user_id = root_command.user_id AND successor.debt_id = root_command.debt_id
        WHERE root_command.user_id = :userId AND root_command.operation_id = :operationId
          AND (successor.created_at > root_command.created_at OR
               (successor.created_at = root_command.created_at AND successor.rowid >= root_command.rowid))
          AND successor.command_type != 'REMOTE_SNAPSHOT'
          AND successor.state NOT IN ('SYNCED', 'DISCARDED')
        ORDER BY successor.created_at DESC, successor.rowid DESC
    """)
    suspend fun getUnresolvedCommandSuffix(userId: String, operationId: String): List<DebtOutboxEntity>

    @Query("SELECT * FROM debt_command_outbox WHERE user_id=:userId AND debt_id=:debtId AND command_type='REMOTE_SNAPSHOT' AND state='CONFLICT' ORDER BY created_at,rowid")
    suspend fun getRemoteSnapshots(userId: String, debtId: String): List<DebtOutboxEntity>

    @Query("UPDATE debt_command_outbox SET state='DISCARDED', lease_until=NULL, next_attempt_at=NULL WHERE user_id=:userId AND debt_id=:debtId AND command_type<>'REMOTE_SNAPSHOT' AND state NOT IN ('SYNCED','DISCARDED')")
    suspend fun discardPendingForDebt(userId: String, debtId: String)

    @Query("""
        DELETE FROM debt_command_outbox
        WHERE user_id = :userId AND debt_id = :debtId AND command_type = 'REMOTE_SNAPSHOT'
          AND last_error_code = 'DEFERRED_PENDING_REVISION'
    """)
    suspend fun clearDeferredSnapshots(userId: String, debtId: String)


    @Query("UPDATE debt_command_outbox SET state='BLOCKED', last_error_code='BLOCKED_BY_PREVIOUS' WHERE user_id=:userId AND state IN ('PENDING','RETRY','WAITING_FOR_AUTH') AND EXISTS (SELECT 1 FROM debt_command_outbox p WHERE p.user_id=debt_command_outbox.user_id AND p.debt_id=debt_command_outbox.debt_id AND (p.created_at<debt_command_outbox.created_at OR (p.created_at=debt_command_outbox.created_at AND p.rowid<debt_command_outbox.rowid)) AND p.command_type<>'REMOTE_SNAPSHOT' AND p.state IN ('FAILED_PERMANENT','CONFLICT'))")
    suspend fun blockBehindFailures(userId: String)


    @Query("UPDATE debt_command_outbox SET state='WAITING_FOR_AUTH' WHERE user_id=:userId AND state IN ('PENDING','RETRY')")
    suspend fun waitForAuth(userId: String)


    /** Internal feed snapshots are retained for later reconciliation, never dispatched as commands. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRemoteSnapshot(snapshot: DebtOutboxEntity)


    @Query("UPDATE debt_command_outbox SET state='BLOCKED', last_error_code='BLOCKED_BY_PREVIOUS', next_attempt_at=NULL, lease_until=NULL WHERE user_id=:userId AND debt_id=:debtId AND (created_at>:createdAt OR (created_at=:createdAt AND rowid>(SELECT rowid FROM debt_command_outbox WHERE user_id=:userId AND operation_id=:id))) AND state IN ('PENDING','RETRY','WAITING_FOR_AUTH')")
    suspend fun blockSuccessors(userId: String, debtId: String, createdAt: Long, id: String)
    @Query("UPDATE debt_command_outbox SET state='PENDING', last_error_code=NULL WHERE user_id=:userId AND debt_id=:debtId AND state='BLOCKED' AND NOT EXISTS (SELECT 1 FROM debt_command_outbox p WHERE p.user_id=:userId AND p.debt_id=:debtId AND p.state IN ('CONFLICT','FAILED_PERMANENT') AND p.command_type<>'REMOTE_SNAPSHOT')")
    suspend fun unblock(userId: String, debtId: String)

    @Query("SELECT * FROM debt_command_outbox WHERE user_id = :userId AND operation_id = :operationId LIMIT 1")
    suspend fun get(userId: String, operationId: String): DebtOutboxEntity?

    @Query("""
        SELECT c.* FROM debt_command_outbox c
        WHERE c.user_id = :userId
          AND (c.state IN ('PENDING','RETRY') OR (c.state='IN_FLIGHT' AND c.lease_until <= :now))
          AND (c.next_attempt_at IS NULL OR c.next_attempt_at <= :now)
          AND (c.lease_until IS NULL OR c.lease_until <= :now)
          AND NOT EXISTS (SELECT 1 FROM debt_command_outbox prior
            WHERE prior.user_id=c.user_id AND prior.debt_id=c.debt_id
              AND (prior.created_at<c.created_at OR (prior.created_at=c.created_at AND prior.rowid<c.rowid))
              AND prior.command_type<>'REMOTE_SNAPSHOT' AND prior.state NOT IN ('SYNCED','DISCARDED'))
          AND NOT EXISTS (""" + ACTIVE_SETTLEMENT_VOIDS + """
            AND payment.user_id=c.user_id AND payment.debt_id=c.debt_id
            AND movement_void.created_at <= c.created_at
            -- The void itself waits for this payment; do not block the prerequisite.
            AND NOT EXISTS (SELECT 1 FROM debt_command_outbox opening
                WHERE opening.user_id=payment.user_id AND opening.operation_id=payment.transaction_id
                  AND opening.state <> 'SYNCED'))
          ORDER BY c.created_at ASC, c.rowid ASC LIMIT :limit
    """)
    suspend fun getClaimable(userId: String, now: Long, limit: Int): List<DebtOutboxEntity>

    @Query("UPDATE debt_command_outbox SET state = 'RETRY', next_attempt_at = NULL, lease_until = NULL WHERE user_id = :userId AND state = 'WAITING_FOR_AUTH'")
    suspend fun requeueWaitingForAuth(userId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(command: DebtOutboxEntity)

    @Query("UPDATE debt_command_outbox SET state = :state, lease_until = :leaseUntil, updated_at = :now WHERE user_id = :userId AND operation_id = :operationId AND state IN ('PENDING','RETRY','IN_FLIGHT')")
    suspend fun setLease(userId: String, operationId: String, state: String, leaseUntil: Long?, now: Long): Int

    @Query("UPDATE debt_command_outbox SET state = :state, attempt_count = attempt_count + :incrementAttempt, next_attempt_at = :nextAttemptAt, lease_until = NULL, last_error_code = :errorCode, updated_at = :now WHERE user_id = :userId AND operation_id = :operationId")
    suspend fun updateResult(userId: String, operationId: String, state: String, incrementAttempt: Int, nextAttemptAt: Long?, errorCode: String?, now: Long): Int

    /**
     * A missing debt RPC answers 404 until its migration is deployed. Older builds parked those
     * commands as permanent failures; put them back in the queue so they replay once it exists.
     */
    @Query("UPDATE debt_command_outbox SET state = 'RETRY', next_attempt_at = :now, lease_until = NULL, updated_at = :now WHERE user_id = :userId AND last_error_code = 'HTTP_404' AND (state = 'FAILED_PERMANENT' OR (state = 'RETRY' AND next_attempt_at > :now))")
    suspend fun requeueMissingEndpointFailures(userId: String, now: Long): Int

    @Query("UPDATE debts SET sync_state = 'PENDING' WHERE user_id = :userId AND sync_state = 'FAILED' AND id IN (SELECT debt_id FROM debt_command_outbox WHERE user_id = :userId AND state = 'RETRY' AND last_error_code = 'HTTP_404')")
    suspend fun markRequeuedDebtsPending(userId: String): Int

    @Transaction
    suspend fun requeueMissingEndpoint(userId: String, now: Long): Int {
        val requeued = requeueMissingEndpointFailures(userId, now)
        if (requeued > 0) markRequeuedDebtsPending(userId)
        return requeued
    }

    @Transaction
    suspend fun claimPending(userId: String, now: Long, limit: Int = 10): List<DebtOutboxEntity> {
        require(limit > 0) { "Debt command claim limit must be positive" }
        val leaseUntil = Math.addExact(now, 60_000L)
        return getClaimable(userId, now, limit).mapNotNull { candidate ->
            if (setLease(userId, candidate.operationId, "IN_FLIGHT", leaseUntil, now) != 1) {
                null
            } else {
                get(userId, candidate.operationId)?.copy(
                    state = "IN_FLIGHT",
                    leaseUntil = leaseUntil,
                    updatedAt = now,
                )
            }
        }
    }

    @Transaction
    suspend fun completeClaimed(
        command: DebtOutboxEntity,
        state: String,
        nextAttemptAt: Long?,
        errorCode: String?,
        now: Long,
    ): Boolean {
        val stored = get(command.userId, command.operationId) ?: return false
        if (stored.state != "IN_FLIGHT" || stored.leaseUntil != command.leaseUntil || stored.updatedAt != command.updatedAt) {
            return false
        }
        val completed = updateResult(
            userId = command.userId,
            operationId = command.operationId,
            state = state,
            incrementAttempt = if (state == "RETRY" || state == "FAILED_PERMANENT") 1 else 0,
            nextAttemptAt = nextAttemptAt,
            errorCode = errorCode,
            now = now,
        ) == 1
        if(completed && com.kipu.app.core.sync.OutboxPolicy.isTerminal(state)) blockSuccessors(command.userId,command.debtId,command.createdAt,command.operationId)
        return completed
    }

    @Query("SELECT COUNT(*) FROM debt_command_outbox WHERE user_id = :userId AND state IN ('PENDING','IN_FLIGHT','RETRY')")
    suspend fun countPending(userId: String): Int

    @Query("SELECT COUNT(*) FROM debt_command_outbox WHERE user_id=:userId AND debt_id=:debtId AND state IN ('PENDING','IN_FLIGHT','RETRY')")
    suspend fun countPendingForDebt(userId: String, debtId: String): Int
}
