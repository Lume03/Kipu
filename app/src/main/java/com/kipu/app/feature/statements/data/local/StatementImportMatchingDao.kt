package com.kipu.app.feature.statements.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.ColumnInfo

data class StatementMovementCandidate(
    val id: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "merchant_id") val merchantId: String?,
    @ColumnInfo(name = "merchant_name") val merchantName: String?,
    @ColumnInfo(name = "merchant_provisional_text") val merchantText: String?,
    val note: String?,
    @ColumnInfo(name = "source_account_id") val sourceAccountId: String?,
)

@Dao
interface StatementImportMatchingDao {
    @Query("""SELECT EXISTS(SELECT 1 FROM transactions WHERE user_id=:ownerId AND source_account_id=:accountId
        AND amount_minor=:amountMinor AND currency_code=:currency AND type=:type AND status='ACTIVE'
        AND occurred_at>=:fromMillis AND occurred_at<:untilMillis)""")
    suspend fun hasAccountDuplicate(ownerId: String, accountId: String, amountMinor: Long, currency: String, type: String,
        fromMillis: Long, untilMillis: Long): Boolean

    @Query("""SELECT t.id, t.occurred_at, t.amount_minor, t.merchant_id, m.name AS merchant_name,
        t.merchant_provisional_text, t.note, t.source_account_id
        FROM transactions t LEFT JOIN merchant_catalog_cache m ON m.id=t.merchant_id AND (m.user_id IS NULL OR m.user_id=t.user_id)
        WHERE t.user_id=:ownerId AND t.card_id=:cardId AND t.amount_minor=:amountMinor
        AND t.currency_code=:currency AND t.status='ACTIVE' AND t.sync_status NOT IN ('FAILED_PERMANENT','CONFLICT')
        AND t.operation_kind=:operationKind AND COALESCE(t.installment_count,1)=:installments
        AND t.occurred_at>=:fromMillis AND t.occurred_at<:untilMillis
        AND (:installments > 1 OR NOT EXISTS (
            SELECT 1 FROM statement_import_lines s WHERE s.owner_id=t.user_id AND s.import_id=:importId
            AND s.registered_movement_id=t.id AND s.status='REGISTERED'
        ))
        ORDER BY t.occurred_at, t.id""")
    suspend fun cardCandidates(ownerId: String, cardId: String, amountMinor: Long, currency: String, operationKind: String,
        installments: Int, fromMillis: Long, untilMillis: Long, importId: String): List<StatementMovementCandidate>

    @Query("""SELECT t.id, t.occurred_at, t.amount_minor, t.merchant_id, NULL AS merchant_name,
        t.merchant_provisional_text, t.note, t.source_account_id
        FROM transactions t
        WHERE t.user_id=:ownerId AND t.type='EXPENSE' AND t.card_id IS NULL AND t.source_account_id IS NOT NULL
        AND t.amount_minor=:amountMinor AND t.currency_code=:currency AND t.status='ACTIVE'
        AND t.sync_status NOT IN ('FAILED_PERMANENT','CONFLICT') AND t.occurred_at>=:fromMillis AND t.occurred_at<:untilMillis
        AND NOT EXISTS (SELECT 1 FROM statement_import_lines s WHERE s.owner_id=t.user_id AND s.import_id=:importId
            AND s.registered_movement_id=t.id AND s.status='REGISTERED')
        ORDER BY t.occurred_at, t.id""")
    suspend fun paymentDebits(ownerId: String, amountMinor: Long, currency: String,
        fromMillis: Long, untilMillis: Long, importId: String): List<StatementMovementCandidate>

    @Query("""SELECT t.source_account_id FROM transactions t
        JOIN accounts a ON a.id=t.source_account_id AND a.user_id=t.user_id
        WHERE t.user_id=:ownerId AND t.card_id=:cardId AND t.currency_code=:currency
        AND t.operation_kind='CARD_PAYMENT' AND t.status='ACTIVE' AND t.sync_status NOT IN ('FAILED_PERMANENT','CONFLICT')
        AND a.is_archived=0 AND a.deleted_at IS NULL
        GROUP BY t.source_account_id ORDER BY COUNT(*) DESC, MAX(t.occurred_at) DESC, t.source_account_id LIMIT 1""")
    suspend fun preferredPaymentAccount(ownerId: String, cardId: String, currency: String): String?
}
