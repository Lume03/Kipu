package com.kipu.app.feature.accounts.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface InstrumentSyncDao {
    @Query("""
        SELECT * FROM instrument_sync_outbox WHERE user_id = :userId AND expected_revision = 0
        AND predecessor_operation_id IS NOT NULL AND command_type IN ('UPDATE_APPEARANCE', 'UPDATE_CREDIT_CARD_TERMS')
        AND state IN ('CONFLICT', 'FAILED_PERMANENT')
    """)
    suspend fun getPrematureCreationEdits(userId: String): List<InstrumentSyncOutboxEntity>

    /** Retry only known errors from the pre-affiliation server contract, preserving operation IDs. */
    @Query("""
        UPDATE instrument_sync_outbox SET state = 'PENDING', next_attempt_at = NULL,
            lease_expires_at = NULL, error_code = NULL, updated_at = :nowMicros
        WHERE user_id = :userId AND state = 'FAILED_PERMANENT' AND (
            (command_type = 'CREATE_ACCOUNT' AND error_code LIKE '%42804%' AND error_code LIKE '%account_type%')
            OR (command_type = 'CREATE_ACCOUNT' AND error_code LIKE '%INVALID_WALLET_AFFILIATION%')
            OR (command_type = 'CREATE_ACCOUNT' AND error_code LIKE '%FREE_LIMIT_REACHED%')
            OR (command_type = 'REGISTER_CARD' AND (error_code LIKE '%FREE_LIMIT_REACHED%' OR error_code LIKE '%ACCOUNT_NOT_FOUND%'))
            OR (command_type = 'UPDATE_CREDIT_CARD_TERMS' AND error_code = 'HTTP_404')
            OR (command_type = 'UPDATE_APPEARANCE' AND error_code LIKE '%23502%' AND error_code LIKE '%name%')
        )
    """)
    suspend fun recoverLegacyAffiliationCommands(userId: String, nowMicros: Long): Int


    @Query("UPDATE instrument_sync_outbox SET payload_json = :payload, payload_hash = :hash, expected_revision = :revision WHERE user_id = :userId AND operation_id = :operationId")
    suspend fun updatePayload(userId: String, operationId: String, payload: String, hash: String, revision: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: InstrumentSyncOutboxEntity)

    @Update
    suspend fun update(entity: InstrumentSyncOutboxEntity)

    @Query("SELECT * FROM instrument_sync_outbox WHERE user_id = :userId AND operation_id = :operationId")
    suspend fun getByOperationId(userId: String, operationId: String): InstrumentSyncOutboxEntity?

    @Query("""
        SELECT command.* FROM instrument_sync_outbox AS command
        WHERE command.user_id = :userId
          AND (
            (command.state IN ('PENDING', 'ERROR') AND (command.next_attempt_at IS NULL OR command.next_attempt_at <= :nowMicros))
            OR (command.state = 'IN_FLIGHT' AND command.lease_expires_at IS NOT NULL AND command.lease_expires_at <= :nowMicros)
          )
          AND (
            command.predecessor_operation_id IS NULL OR EXISTS (
              SELECT 1 FROM instrument_sync_outbox AS predecessor
              WHERE predecessor.user_id = command.user_id
                AND predecessor.operation_id = command.predecessor_operation_id
                AND (predecessor.state = 'SYNCED' OR (predecessor.state = 'DISCARDED'
                  AND NOT (command.command_type = 'REGISTER_CARD' AND predecessor.command_type = 'REGISTER_CARD'
                    AND predecessor.aggregate_id != command.aggregate_id)))
            )
          )
          AND NOT EXISTS (SELECT 1 FROM instrument_sync_outbox AS earlier
            WHERE earlier.user_id = command.user_id AND earlier.aggregate_type = command.aggregate_type
            AND earlier.aggregate_id = command.aggregate_id
            AND (earlier.created_at < command.created_at OR (earlier.created_at = command.created_at AND earlier.rowid < command.rowid))
            AND earlier.state IN ('PENDING','ERROR','WAITING_FOR_AUTH','IN_FLIGHT'))
        ORDER BY command.created_at ASC, command.rowid ASC
    """)
    suspend fun getPendingCommands(userId: String, nowMicros: Long): List<InstrumentSyncOutboxEntity>

    @Query("""
        UPDATE instrument_sync_outbox
        SET state = 'IN_FLIGHT', lease_expires_at = :leaseExpiresAt,
            attempt_count = attempt_count + 1, next_attempt_at = NULL, error_code = NULL, updated_at = :nowMicros
        WHERE user_id = :userId AND operation_id = :operationId
          AND (
            (state IN ('PENDING', 'ERROR') AND (next_attempt_at IS NULL OR next_attempt_at <= :nowMicros))
            OR (state = 'IN_FLIGHT' AND lease_expires_at IS NOT NULL AND lease_expires_at <= :nowMicros)
          )
          AND (
            predecessor_operation_id IS NULL OR EXISTS (
              SELECT 1 FROM instrument_sync_outbox AS predecessor
              WHERE predecessor.user_id = instrument_sync_outbox.user_id
                AND predecessor.operation_id = instrument_sync_outbox.predecessor_operation_id
                AND (predecessor.state = 'SYNCED' OR (predecessor.state = 'DISCARDED'
                  AND NOT (instrument_sync_outbox.command_type = 'REGISTER_CARD' AND predecessor.command_type = 'REGISTER_CARD'
                    AND predecessor.aggregate_id != instrument_sync_outbox.aggregate_id)))
            )
          )
          AND NOT EXISTS (SELECT 1 FROM instrument_sync_outbox AS earlier
            WHERE earlier.user_id = instrument_sync_outbox.user_id AND earlier.aggregate_type = instrument_sync_outbox.aggregate_type
            AND earlier.aggregate_id = instrument_sync_outbox.aggregate_id
            AND (earlier.created_at < instrument_sync_outbox.created_at OR (earlier.created_at = instrument_sync_outbox.created_at AND earlier.rowid < instrument_sync_outbox.rowid))
            AND earlier.state IN ('PENDING','ERROR','WAITING_FOR_AUTH','IN_FLIGHT'))
    """)
    suspend fun claimCommand(userId: String, operationId: String, nowMicros: Long, leaseExpiresAt: Long): Int

    @Query("""
        SELECT * FROM instrument_sync_outbox 
        WHERE user_id = :userId AND aggregate_type = :aggregateType AND aggregate_id = :aggregateId
        ORDER BY created_at DESC, rowid DESC LIMIT 1
    """)
    suspend fun getLatestForAggregate(userId: String, aggregateType: String, aggregateId: String): InstrumentSyncOutboxEntity?

    @Query("""
        SELECT * FROM instrument_sync_outbox
        WHERE user_id = :userId AND aggregate_type = 'ACCOUNT' AND aggregate_id IN (:accountIds)
          AND command_type = 'CREATE_ACCOUNT'
    """)
    suspend fun getAccountCreations(userId: String, accountIds: List<String>): List<InstrumentSyncOutboxEntity>

    @Query("""
        UPDATE instrument_sync_outbox 
        SET state = :newState, next_attempt_at = :nextAttemptAt, lease_expires_at = NULL,
            error_code = :errorCode, updated_at = :nowMicros
        WHERE user_id = :userId AND operation_id = :operationId
    """)
    suspend fun writeState(
        userId: String,
        operationId: String,
        newState: String,
        nextAttemptAt: Long?,
        errorCode: String?,
        nowMicros: Long,
    )

    @androidx.room.Transaction
    suspend fun updateState(userId: String, operationId: String, newState: String, nextAttemptAt: Long?, errorCode: String?, nowMicros: Long) {
        writeState(userId, operationId, newState, nextAttemptAt, errorCode, nowMicros)
        if (com.kipu.app.core.sync.OutboxPolicy.isTerminal(newState)) {
            val failed = getByOperationId(userId, operationId) ?: return
            blockSuccessors(userId, failed.aggregateType, failed.aggregateId, failed.createdAt, failed.operationId, nowMicros)
            if (failed.commandType == "REGISTER_CARD") {
                getUnsentCompanionRegistrations(userId, operationId, failed.aggregateId).forEach { companion ->
                    if (companion.state in setOf("PENDING", "ERROR", "WAITING_FOR_AUTH")) {
                        writeState(userId, companion.operationId, "BLOCKED", null, "BLOCKED_BY_PREVIOUS", nowMicros)
                        blockSuccessors(userId, companion.aggregateType, companion.aggregateId, companion.createdAt, companion.operationId, nowMicros)
                    }
                }
            }
        }
    }

    @Query("""UPDATE instrument_sync_outbox SET state='BLOCKED', error_code='BLOCKED_BY_PREVIOUS',
        next_attempt_at=NULL, lease_expires_at=NULL, updated_at=:now
        WHERE user_id=:userId AND aggregate_type=:type AND aggregate_id=:aggregateId
        AND (created_at > :createdAt OR (created_at = :createdAt AND rowid > (SELECT rowid FROM instrument_sync_outbox WHERE user_id=:userId AND operation_id=:id)))
        AND state IN ('PENDING','ERROR','WAITING_FOR_AUTH')""")
    suspend fun blockSuccessors(userId: String, type: String, aggregateId: String, createdAt: Long, id: String, now: Long)

    @Query("""
        SELECT * FROM instrument_sync_outbox
        WHERE user_id = :userId AND predecessor_operation_id = :primaryOperationId
          AND aggregate_type = 'CARD' AND aggregate_id != :primaryCardId AND command_type = 'REGISTER_CARD'
          AND state NOT IN ('SYNCED', 'DISCARDED')
    """)
    suspend fun getUnsentCompanionRegistrations(
        userId: String, primaryOperationId: String, primaryCardId: String,
    ): List<InstrumentSyncOutboxEntity>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM instrument_sync_outbox r
            LEFT JOIN instrument_sync_outbox p ON p.user_id = r.user_id
              AND p.operation_id = r.predecessor_operation_id
            WHERE r.user_id = :userId AND r.aggregate_type = 'CARD'
              AND r.aggregate_id = :cardId AND r.command_type = 'REGISTER_CARD'
              AND r.operation_id = (
                SELECT latest.operation_id FROM instrument_sync_outbox latest
                WHERE latest.user_id = :userId AND latest.aggregate_type = 'CARD'
                  AND latest.aggregate_id = :cardId AND latest.command_type = 'REGISTER_CARD'
                ORDER BY latest.created_at DESC, latest.rowid DESC LIMIT 1
              )
              AND (r.state IN ('BLOCKED', 'FAILED_PERMANENT', 'CONFLICT', 'DISCARDED')
                OR p.state IN ('BLOCKED', 'FAILED_PERMANENT', 'CONFLICT', 'DISCARDED'))
        )
    """)
    suspend fun isCardRegistrationBlocked(userId: String, cardId: String): Boolean

    @Query("""
        UPDATE instrument_sync_outbox SET state = 'DISCARDED', lease_expires_at = NULL
        WHERE user_id = :userId AND aggregate_type = :type AND aggregate_id = :aggregateId AND state != 'SYNCED'
    """)
    suspend fun discardAggregate(userId: String, type: String, aggregateId: String)

    @Query("""
        UPDATE instrument_sync_outbox SET state = 'PENDING', error_code = NULL, next_attempt_at = NULL
        WHERE user_id = :userId AND predecessor_operation_id = :operationId
          AND state = 'BLOCKED' AND error_code = 'BLOCKED_BY_PREVIOUS'
    """)
    suspend fun unblockRegistrationDependents(userId: String, operationId: String)

    @Query("""UPDATE instrument_sync_outbox SET state='PENDING', next_attempt_at=NULL, error_code=NULL
        WHERE user_id=:userId AND state='WAITING_FOR_AUTH'""")
    suspend fun resumeAuth(userId: String)

    @Query("""UPDATE instrument_sync_outbox SET state='WAITING_FOR_AUTH'
        WHERE user_id=:userId AND state IN ('PENDING','ERROR')""")
    suspend fun waitForAuth(userId: String)

    @Query("""UPDATE instrument_sync_outbox SET state='PENDING', error_code=NULL, next_attempt_at=NULL
        WHERE user_id=:userId AND aggregate_type=:type AND aggregate_id=:aggregateId AND state='BLOCKED'""")
    suspend fun unblock(userId: String, type: String, aggregateId: String)

    @Query("""
        UPDATE instrument_sync_outbox
        SET state = 'SYNCED', next_attempt_at = NULL, lease_expires_at = NULL,
            error_code = NULL, updated_at = :nowMicros
        WHERE user_id = :userId AND operation_id = :operationId AND state = 'IN_FLIGHT'
    """)
    suspend fun markSynced(userId: String, operationId: String, nowMicros: Long): Int

    @Query("DELETE FROM instrument_sync_outbox WHERE user_id = :userId AND operation_id = :operationId")
    suspend fun delete(userId: String, operationId: String)


    @Query("""
        SELECT COUNT(*) FROM instrument_sync_outbox command
        WHERE command.user_id = :userId AND command.state IN ('PENDING', 'IN_FLIGHT', 'ERROR')
          AND NOT EXISTS (
            SELECT 1 FROM instrument_sync_outbox predecessor
            WHERE predecessor.user_id = command.user_id AND predecessor.operation_id = command.predecessor_operation_id
              AND predecessor.state IN ('CONFLICT', 'FAILED_PERMANENT', 'REJECTED', 'BLOCKED', 'DISCARDED')
              AND command.command_type = 'REGISTER_CARD' AND predecessor.command_type = 'REGISTER_CARD'
              AND predecessor.aggregate_id != command.aggregate_id
          )
    """)
    suspend fun getPendingCount(userId: String): Int

    /** Unsynced rows for the sign-out warning; unlike [getPendingCount] it includes rows waiting for re-auth. */
    @Query("SELECT COUNT(*) FROM instrument_sync_outbox WHERE user_id = :userId AND state IN ('PENDING', 'IN_FLIGHT', 'ERROR', 'WAITING_FOR_AUTH')")
    suspend fun countUnsynced(userId: String): Int
}
