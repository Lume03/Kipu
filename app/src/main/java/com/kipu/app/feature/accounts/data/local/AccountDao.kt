package com.kipu.app.feature.accounts.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(account: AccountEntity)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND id = :id")
    suspend fun getById(userId: String, id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND linked_account_id = :parentId AND preset_id = :provider AND type = 'DIGITAL_WALLET' AND is_archived = 0 LIMIT 1")
    suspend fun getActiveAffiliatedWallet(userId: String, parentId: String, provider: String): AccountEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM accounts WHERE user_id = :userId AND type = 'DIGITAL_WALLET' AND preset_id = :presetId AND is_archived = 0 AND (:excludedAccountId IS NULL OR id != :excludedAccountId))")
    suspend fun hasOtherActiveWalletForChannel(userId: String, presetId: String, excludedAccountId: String? = null): Boolean

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND id = :id AND NOT EXISTS (SELECT 1 FROM instrument_sync_outbox o WHERE o.user_id=accounts.user_id AND o.aggregate_id=accounts.id AND o.command_type='CREATE_ACCOUNT' AND o.state='DISCARDED')")
    fun observeById(userId: String, id: String): Flow<AccountEntity?>

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND NOT EXISTS (SELECT 1 FROM instrument_sync_outbox o WHERE o.user_id=accounts.user_id AND o.aggregate_id=accounts.id AND o.command_type='CREATE_ACCOUNT' AND o.state IN ('CONFLICT','FAILED_PERMANENT','BLOCKED','DISCARDED')) ORDER BY is_archived ASC, created_at DESC")
    fun observeAll(userId: String): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND is_archived = 0 ORDER BY created_at DESC")
    fun observeActive(userId: String): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND is_archived = 0 AND type NOT IN ('CASH', 'GOALS_VIRTUAL', 'CREDIT_LIABILITY')")
    suspend fun getActiveComputable(userId: String): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE user_id = :userId AND is_archived = 1 AND NOT EXISTS (SELECT 1 FROM instrument_sync_outbox o WHERE o.user_id=accounts.user_id AND o.aggregate_id=accounts.id AND o.command_type='CREATE_ACCOUNT' AND o.state IN ('CONFLICT','FAILED_PERMANENT','BLOCKED','DISCARDED')) ORDER BY created_at DESC")
    fun observeArchived(userId: String): Flow<List<AccountEntity>>


    @Query("SELECT COUNT(*) FROM accounts WHERE user_id = :userId AND creation_operation_id = :creationOperationId")
    suspend fun countByCreationOperationId(userId: String, creationOperationId: String): Int

    @Query("UPDATE accounts SET alias = :alias, preset_id = :presetId, card_last_four = :cardLastFour, color = :color, icon = :icon, updated_at = :nowMicros WHERE user_id = :userId AND id = :id")
    suspend fun updateAppearance(userId: String, id: String, alias: String, presetId: String?, color: String?, icon: String?, nowMicros: Long, cardLastFour: String? = null)

    @Query("UPDATE accounts SET is_archived = :isArchived, updated_at = :nowMicros WHERE user_id = :userId AND id = :id")
    suspend fun setArchived(userId: String, id: String, isArchived: Boolean, nowMicros: Long)

    @Query("UPDATE accounts SET remote_revision = :revision, updated_at = :nowMicros WHERE user_id = :userId AND id = :id")
    suspend fun updateRemoteRevision(userId: String, id: String, revision: Long, nowMicros: Long): Int

    @Query("UPDATE accounts SET linked_account_id = :linkedAccountId, preset_id = COALESCE(:presetId, preset_id), remote_revision = :revision, updated_at = :nowMicros WHERE user_id = :userId AND id = :id")
    suspend fun applyRemoteAffiliation(userId: String, id: String, linkedAccountId: String?, presetId: String?, revision: Long, nowMicros: Long): Int

    @Query("DELETE FROM accounts WHERE user_id = :userId AND id = :id")
    suspend fun delete(userId: String, id: String)
}
