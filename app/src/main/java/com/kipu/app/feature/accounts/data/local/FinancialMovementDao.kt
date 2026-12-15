package com.kipu.app.feature.accounts.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.ColumnInfo
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.kipu.app.feature.movements.data.local.LedgerEntryEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FinancialMovementDao {
    @Query("""
        SELECT movement.amount_minor_units FROM financial_movements movement
        JOIN financial_movements original ON original.user_id = movement.user_id
          AND original.opening_account_id = :accountId AND original.kind = 'OPENING'
        WHERE movement.user_id = :userId AND movement.status = 'POSTED'
          AND (movement.id = original.id OR (movement.kind = 'ADJUSTMENT' AND movement.adjusts_movement_id = original.id))
          AND NOT EXISTS (SELECT 1 FROM financial_movements reversal
            WHERE reversal.user_id = movement.user_id AND reversal.kind = 'REVERSAL'
              AND reversal.status = 'POSTED' AND reversal.reverses_movement_id = movement.id)
        ORDER BY CASE WHEN movement.kind = 'ADJUSTMENT' THEN 1 ELSE 0 END DESC,
          movement.created_at DESC, movement.operation_sequence DESC LIMIT 1
    """)
    fun observeEffectiveOpeningMinor(userId: String, accountId: String): Flow<Long?>


    @androidx.room.Upsert
    suspend fun upsertPulledOpening(movement: FinancialMovementEntity)

    @androidx.room.Upsert
    suspend fun upsertPulledOpeningTransaction(transaction: TransactionEntity)

    @androidx.room.Upsert
    suspend fun upsertPulledOpeningLedger(entry: LedgerEntryEntity)

    @Query("DELETE FROM ledger_entries WHERE user_id=:userId AND id=:id")
    suspend fun deleteSyntheticOpeningLedger(userId: String, id: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRaw(movement: FinancialMovementEntity)

    @Query("""
        INSERT OR IGNORE INTO financial_movements (
            id, operation_id, operation_sequence, user_id, kind, amount_minor_units, currency,
            account_id, card_id, opening_account_id, effective_at, status,
            reverses_movement_id, adjusts_movement_id, category_id, merchant_id,
            merchant_provisional_text, merchant_raw_text, created_at
        )
        SELECT t.id, COALESCE(r.idempotency_key, t.id), 0, t.user_id, 'CREDIT_PURCHASE',
            t.amount_minor, t.currency_code, NULL, t.card_id, NULL, t.occurred_at * 1000,
            'POSTED', NULL, NULL, t.category_id, t.merchant_id,
            t.merchant_provisional_text, NULL, t.created_at * 1000
        FROM transactions t
        LEFT JOIN local_command_receipts r
            ON r.user_id = t.user_id AND r.transaction_id = t.id
        WHERE t.user_id = :userId AND t.card_id = :cardId
            AND t.operation_kind = 'CARD_PURCHASE' AND t.status = 'ACTIVE'
    """)
    suspend fun backfillPostedCardPurchases(userId: String, cardId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedgerEntry(entry: LedgerEntryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: TransactionEntity)

    @Query("""INSERT OR REPLACE INTO balance_projections
        (user_id, account_id, balance_minor, currency_code, last_transaction_at, updated_at)
        SELECT a.user_id, a.id, COALESCE(SUM(le.signed_amount_minor), 0), a.currency,
            MAX(le.created_at), :now
        FROM accounts a
        LEFT JOIN ledger_entries le ON le.user_id = a.user_id AND le.account_id = a.id
        WHERE a.user_id = :userId AND a.id = :accountId
        GROUP BY a.user_id, a.id, a.currency""")
    suspend fun rebuildAccountProjection(userId: String, accountId: String, now: Long)

    @Transaction
    suspend fun insert(movement: FinancialMovementEntity, creditLiability: Boolean = false) {
        insertRaw(movement)
        val accountId = movement.accountId ?: return
        if (movement.status != "POSTED") return
        require(movement.amountMinorUnits in -99_999_999_999_999L..99_999_999_999_999L) {
            "Account movement exceeds supported monetary range"
        }
        val amount = if (creditLiability) -movement.amountMinorUnits else movement.amountMinorUnits
        if (amount == 0L) {
            rebuildAccountProjection(movement.userId, accountId, System.currentTimeMillis())
            return
        }
        val transactionId = "legacy:${movement.id}"
        val createdAtMillis = movement.createdAt / 1_000L
        insertTransaction(
            TransactionEntity(
                id = transactionId,
                userId = movement.userId,
                type = if (amount < 0L) "EXPENSE" else "INCOME",
                amountMinor = kotlin.math.abs(amount),
                currencyCode = movement.currency,
                sourceAccountId = accountId,
                categoryId = movement.categoryId,
                merchantId = movement.merchantId,
                legacyKind = movement.kind,
                occurredAt = movement.effectiveAt / 1_000L,
                syncStatus = "MIGRATED_LOCAL",
                createdAt = createdAtMillis,
                updatedAt = createdAtMillis,
            )
        )
        insertLedgerEntry(
            LedgerEntryEntity(
                id = transactionId,
                userId = movement.userId,
                transactionId = transactionId,
                accountId = accountId,
                role = if (creditLiability) "LIABILITY" else if (amount < 0L) "SOURCE" else "DESTINATION",
                signedAmountMinor = amount,
                currencyCode = movement.currency,
                createdAt = createdAtMillis,
            )
        )
        rebuildAccountProjection(movement.userId, accountId, System.currentTimeMillis())
    }


    @Query("SELECT * FROM financial_movements WHERE user_id = :userId AND id = :id")
    suspend fun getById(userId: String, id: String): FinancialMovementEntity?

    @Query("UPDATE financial_movements SET status = :status WHERE user_id = :userId AND operation_id = :operationId")
    suspend fun updateOperationStatus(userId: String, operationId: String, status: String): Int

    @Query("""
        SELECT * FROM financial_movements 
        WHERE user_id = :userId AND account_id = :accountId AND status = 'POSTED'
        ORDER BY effective_at DESC, operation_sequence DESC
    """)
    fun observeByAccount(userId: String, accountId: String): Flow<List<FinancialMovementEntity>>

    @Query("""
        SELECT movement.*, COALESCE(tx.statement_historical, 0) AS statement_historical
        FROM financial_movements movement
        LEFT JOIN transactions tx ON tx.user_id = movement.user_id AND tx.id = movement.id
        WHERE movement.user_id = :userId AND movement.card_id = :cardId AND movement.status IN ('POSTED','REJECTED')
        ORDER BY movement.effective_at DESC, movement.operation_sequence DESC
    """)
    fun observeByCard(userId: String, cardId: String): Flow<List<CardMovementRow>>

    @Query("""
        SELECT COALESCE((SELECT balance_minor FROM balance_projections
            WHERE user_id = :userId AND account_id = :accountId), 0)
    """)
    fun observeAccountBalance(userId: String, accountId: String): Flow<Long>

    @Query("""
        SELECT COALESCE((SELECT balance_minor FROM balance_projections
            WHERE user_id = :userId AND account_id = :accountId), 0)
    """)
    suspend fun getAccountBalance(userId: String, accountId: String): Long

    @Query("SELECT COUNT(*) FROM financial_movements WHERE user_id = :userId AND card_id = :cardId")
    suspend fun countByCard(userId: String, cardId: String): Int
}

data class CardMovementRow(
    @Embedded val movement: FinancialMovementEntity,
    @ColumnInfo(name = "statement_historical") val statementHistorical: Boolean,
)
