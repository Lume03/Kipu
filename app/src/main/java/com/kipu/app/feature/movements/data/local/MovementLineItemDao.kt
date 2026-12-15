package com.kipu.app.feature.movements.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "movement_receipt_keys",
    primaryKeys = ["owner_id", "transaction_id"],
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["user_id", "id"],
        childColumns = ["owner_id", "transaction_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["owner_id", "receipt_key"])],
)
data class MovementReceiptKey(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "receipt_key") val key: String,
)

@Entity(
    tableName = "movement_line_items",
    primaryKeys = ["owner_id", "transaction_id", "position"],
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["user_id", "id"],
        childColumns = ["owner_id", "transaction_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("transaction_id")],
)
data class MovementLineItemEntity(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    val position: Int,
    val description: String,
    val quantity: Double,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
)

@Entity(
    tableName = "movement_line_item_outbox",
    primaryKeys = ["owner_id", "transaction_id"],
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["user_id", "id"],
        childColumns = ["owner_id", "transaction_id"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class MovementLineItemCommand(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "request_id") val requestId: String,
    @ColumnInfo(name = "error_code") val errorCode: String? = null,
)

@Dao
interface MovementLineItemDao {
    @Insert
    suspend fun insertReceiptKey(receipt: MovementReceiptKey)

    @Query("SELECT receipt_key FROM movement_receipt_keys WHERE owner_id = :owner AND transaction_id = :id")
    suspend fun receiptKey(owner: String, id: String): String?

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM movement_receipt_keys k JOIN transactions t
            ON k.owner_id = t.user_id AND k.transaction_id = t.id
            WHERE k.owner_id = :owner AND k.receipt_key = :key AND t.status NOT IN ('VOIDED', 'FAILED')
        )
    """)
    suspend fun hasReceipt(owner: String, key: String): Boolean

    @Query("SELECT * FROM movement_line_items WHERE owner_id = :owner ORDER BY transaction_id, position")
    suspend fun listOwnerItems(owner: String): List<MovementLineItemEntity>

    @Query("SELECT * FROM movement_line_items WHERE owner_id = :owner AND transaction_id = :id ORDER BY position")
    fun observe(owner: String, id: String): Flow<List<MovementLineItemEntity>>

    @Query("SELECT * FROM movement_line_items WHERE owner_id = :owner AND transaction_id = :id ORDER BY position")
    suspend fun list(owner: String, id: String): List<MovementLineItemEntity>

    @Query("DELETE FROM movement_line_items WHERE owner_id = :owner AND transaction_id = :id")
    suspend fun delete(owner: String, id: String)

    @Insert
    suspend fun insert(items: List<MovementLineItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(command: MovementLineItemCommand)

    @Query("SELECT * FROM movement_line_item_outbox WHERE owner_id = :owner AND transaction_id = :id")
    suspend fun command(owner: String, id: String): MovementLineItemCommand?

    @Query("SELECT COUNT(*) FROM movement_line_item_outbox WHERE owner_id = :owner")
    suspend fun pendingCount(owner: String): Int

    // For a revision, its idempotency key is also the receipt request ID.
    // A pull can mark the movement synced even when this specific revision was rejected.
    @Query("""
        SELECT o.* FROM movement_line_item_outbox o
        JOIN transactions t ON t.user_id = o.owner_id AND t.id = o.transaction_id
        LEFT JOIN movement_outbox r ON r.user_id = o.owner_id AND r.aggregate_id = o.transaction_id
            AND r.idempotency_key = o.request_id AND r.command_type = 'REVISE_TRANSACTION'
        WHERE o.owner_id = :owner AND o.error_code IS NULL AND t.sync_status = 'SYNCED'
          AND (r.id IS NULL OR r.state = 'SYNCED')
        ORDER BY o.transaction_id
    """)
    suspend fun ready(owner: String): List<MovementLineItemCommand>

    @Query("""
        SELECT EXISTS(SELECT 1 FROM movement_line_item_outbox o
        JOIN transactions t ON t.user_id = o.owner_id AND t.id = o.transaction_id
        LEFT JOIN movement_outbox r ON r.user_id = o.owner_id AND r.aggregate_id = o.transaction_id
            AND r.idempotency_key = o.request_id AND r.command_type = 'REVISE_TRANSACTION'
        WHERE o.owner_id = :owner AND o.error_code IS NULL
          AND (r.state IN ('PENDING','IN_FLIGHT','RETRY')
            OR ((r.id IS NULL OR r.state = 'SYNCED') AND t.sync_status IN ('PENDING','IN_FLIGHT'))))
    """)
    suspend fun waitingForParent(owner: String): Boolean

    @Query("DELETE FROM movement_line_item_outbox WHERE owner_id = :owner AND transaction_id = :id AND request_id = :requestId")
    suspend fun acknowledge(owner: String, id: String, requestId: String)

    @Query("UPDATE movement_line_item_outbox SET error_code = :error WHERE owner_id = :owner AND transaction_id = :id AND request_id = :requestId")
    suspend fun reject(owner: String, id: String, requestId: String, error: String)
}
