package com.kipu.app.feature.goals.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface GoalOutboxDao {
    @Query("UPDATE goal_command_outbox SET state='RETRYABLE', next_attempt_at=NULL, lease_until=NULL, updated_at=:now WHERE user_id=:userId AND operation_id IN (:operationIds) AND state IN ('CONFLICT','BLOCKED')")
    suspend fun retryConflicts(userId: String, operationIds: List<String>, now: Long): Int
    @Query("UPDATE goal_command_outbox SET state='PENDING', next_attempt_at=NULL, last_error_code=NULL, updated_at=:now WHERE user_id=:userId AND state='WAITING_FOR_AUTH'")
    suspend fun resumeAuth(userId: String, now: Long): Int
    @Query("UPDATE goal_command_outbox SET state='WAITING_FOR_AUTH' WHERE user_id=:userId AND state IN ('PENDING','RETRYABLE')")
    suspend fun waitForAuth(userId: String)
    @Query("SELECT * FROM goal_command_outbox WHERE user_id=:userId AND state NOT IN ('APPLIED','DUPLICATE','DISCARDED')")
    suspend fun getUnresolvedForUser(userId: String): List<GoalOutboxEntity>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(command: GoalOutboxEntity)

    @Update
    suspend fun update(command: GoalOutboxEntity): Int

    @Query("SELECT * FROM goal_command_outbox WHERE user_id = :userId AND operation_id = :operationId LIMIT 1")
    suspend fun get(userId: String, operationId: String): GoalOutboxEntity?

    @Query("SELECT * FROM goal_command_outbox WHERE user_id = :userId AND state IN ('PENDING','LEASED','RETRYABLE')")
    suspend fun getPendingForUser(userId: String): List<GoalOutboxEntity>

    @Query(
        """
        SELECT c.* FROM goal_command_outbox c
        WHERE c.user_id = :userId
          AND NOT EXISTS (SELECT 1 FROM goal_command_outbox prior
            WHERE prior.user_id=c.user_id AND (
                prior.goal_id IN (c.goal_id, json_extract(c.payload,'$.payload.destination_goal_id'), json_extract(c.payload,'$.payload.replacement_goal_id'))
                OR json_extract(prior.payload,'$.payload.destination_goal_id') IN (c.goal_id, json_extract(c.payload,'$.payload.destination_goal_id'), json_extract(c.payload,'$.payload.replacement_goal_id'))
                OR json_extract(prior.payload,'$.payload.replacement_goal_id') IN (c.goal_id, json_extract(c.payload,'$.payload.destination_goal_id'), json_extract(c.payload,'$.payload.replacement_goal_id'))
              )
              AND (prior.created_at<c.created_at OR (prior.created_at=c.created_at AND prior.rowid<c.rowid))
              AND prior.state NOT IN ('APPLIED','DUPLICATE','DISCARDED'))
          AND (
              (state IN ('PENDING', 'RETRYABLE') AND (next_attempt_at IS NULL OR next_attempt_at <= :now))
              OR (state = 'LEASED' AND lease_until <= :now)
          )
        ORDER BY created_at ASC
        LIMIT :limit
        """,
    )
    suspend fun getReady(userId: String, now: Long, limit: Int): List<GoalOutboxEntity>

    @Query("UPDATE goal_command_outbox SET state='LEASED', lease_until=:leaseUntil, attempt_count=attempt_count+1, updated_at=:now WHERE user_id=:userId AND operation_id=:operationId AND (state IN ('PENDING','RETRYABLE') OR (state='LEASED' AND lease_until <= :now))")
    suspend fun lease(userId: String, operationId: String, now: Long, leaseUntil: Long): Int

    @Transaction
    suspend fun claimPending(userId: String, now: Long, limit: Int = 10): List<GoalOutboxEntity> {
        require(limit > 0) { "Claim limit must be positive" }
        val leaseUntil = Math.addExact(now, 60_000L)
        val candidates = getReady(userId, now, limit)
        return candidates.mapNotNull { command ->
            if (lease(userId, command.operationId, now, leaseUntil) == 1) {
                command.copy(
                    state = "LEASED",
                    attemptCount = command.attemptCount + 1,
                    leaseUntil = leaseUntil,
                    updatedAt = now,
                )
            } else {
                null
            }
        }
    }

    @Query("UPDATE goal_command_outbox SET state=:state, next_attempt_at=:nextAttemptAt, lease_until=NULL, last_error_code=:errorCode, result_payload=:resultPayload, updated_at=:now WHERE user_id=:userId AND operation_id=:operationId")
    suspend fun updateResult(
        userId: String,
        operationId: String,
        state: String,
        nextAttemptAt: Long?,
        errorCode: String?,
        resultPayload: String?,
        now: Long,
    ): Int

    @Query("SELECT COUNT(*) FROM goal_command_outbox WHERE user_id=:userId AND goal_id=:goalId AND state IN ('PENDING','LEASED','RETRYABLE','WAITING_FOR_AUTH')")
    suspend fun countPending(userId: String, goalId: String): Int

    @Query("DELETE FROM goal_command_outbox WHERE user_id=:userId AND operation_id=:operationId")
    suspend fun delete(userId: String, operationId: String): Int

    @Query("DELETE FROM goal_command_outbox WHERE user_id=:userId AND operation_id=:operationId AND state IN ('APPLIED','DUPLICATE')")
    suspend fun deleteApplied(userId: String, operationId: String): Int
}
