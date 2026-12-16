package com.kipu.app.feature.movements.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class DebtMovementMetadataRow(
    val transactionId: String,
    val counterpartyName: String,
    val installmentNumber: Int?,
    val isInterest: Boolean,
)

@Dao
interface MovementDao {
    @Query("SELECT DISTINCT aggregate_id FROM movement_outbox WHERE user_id=:userId AND aggregate_id IN (:ids) AND state='FAILED_PERMANENT'")
    suspend fun getFailedTransactionIds(userId: String, ids: List<String>): List<String>

    @Query("""
        SELECT DISTINCT i.transaction_id FROM credit_installments i
        JOIN credit_payment_allocations a ON a.user_id=i.user_id AND a.installment_id=i.id
        JOIN transactions payment ON payment.user_id=a.user_id AND payment.id=a.payment_transaction_id
        WHERE i.user_id=:userId AND i.transaction_id IN (:ids)
          AND payment.status IN ('ACTIVE','CONFIRMED','REVISED') AND payment.sync_status NOT IN ('CONFLICT','FAILED_PERMANENT')
        GROUP BY i.transaction_id, i.id HAVING SUM(a.allocated_minor)>0
    """)
    suspend fun getPurchasesWithPayments(userId: String, ids: List<String>): List<String>

    @Query("""
        SELECT t.id FROM transactions t
        WHERE t.user_id = :userId AND t.id IN (:ids)
          AND NOT EXISTS (
              SELECT 1 FROM debt_events e
              WHERE e.user_id = t.user_id AND e.event_type = 'PAYMENT'
                AND (e.transaction_id = t.id OR e.interest_transaction_id = t.id)
          )
    """)
    suspend fun getDebtTransactionsMissingPaymentEvent(userId: String, ids: List<String>): List<String>

    @Query("""
        SELECT t.id AS transactionId,
               d.counterparty_name AS counterpartyName,
               i.installment_number AS installmentNumber,
               CASE WHEN e.interest_transaction_id = t.id THEN 1 ELSE 0 END AS isInterest
        FROM transactions t
        INNER JOIN debt_events e ON e.user_id = t.user_id
            AND e.event_type = 'PAYMENT'
            AND (e.transaction_id = t.id OR e.interest_transaction_id = t.id)
        INNER JOIN debts d ON d.user_id = e.user_id AND d.id = e.debt_id
        LEFT JOIN debt_installments i ON i.user_id = e.user_id AND i.id = e.installment_id
        WHERE t.user_id = :userId AND t.id IN (:ids)
    """)
    suspend fun getDebtMovementMetadata(userId: String, ids: List<String>): List<DebtMovementMetadataRow>

    @Query("""
        SELECT t.source_account_id FROM debt_events e
        INNER JOIN transactions t ON t.user_id = e.user_id AND t.id = e.transaction_id
        WHERE e.user_id = :userId AND e.debt_id = :debtId
          AND e.event_type = 'PAYMENT'
          AND t.status != 'VOIDED'
          AND t.source_account_id IS NOT NULL
        ORDER BY e.occurred_at DESC, e.created_at DESC
        LIMIT 1
    """)
    fun observeLastUsedDebtAccountId(userId: String, debtId: String): Flow<String?>

    @Query("SELECT * FROM local_command_receipts WHERE user_id=:owner AND idempotency_key IN (:keys)")
    suspend fun getCorrelationReceipts(owner: String, keys: List<String>): List<LocalCommandReceiptEntity>
    @Query("SELECT * FROM transactions WHERE user_id=:owner AND id IN (:ids)")
    suspend fun getCorrelationTransactions(owner: String, ids: List<String>): List<TransactionEntity>

    @Query("""
        UPDATE movement_outbox SET state = 'PENDING', next_attempt_at = NULL,
            lease_until = NULL, last_error_code = NULL, updated_at = :now
        WHERE user_id = :userId AND state = 'FAILED_PERMANENT' AND (
            (command_type = 'REGISTER' AND (last_error_code IN ('HTTP_404', 'WALLET_NOT_AFFILIATED')
                OR (last_error_code = 'HTTP_400' AND json_extract(payload, '$.transaction.payment_channel') IN ('YAPE', 'PLIN'))))
            OR (command_type IN ('REVISE_TRANSACTION', 'VOID_TRANSACTION') AND last_error_code = 'INVALID_COMMAND')
        )
    """)
    suspend fun recoverMissingRegistrationEndpoint(userId: String, now: Long): Int

    /** An expired session (401/403) never made a command invalid: send it again once signed in. */
    @Query("""
        UPDATE movement_outbox SET state = 'PENDING', next_attempt_at = NULL,
            lease_until = NULL, last_error_code = NULL, updated_at = :now
        WHERE user_id = :userId AND state = 'FAILED_PERMANENT' AND last_error_code = 'HTTP_401'
    """)
    suspend fun recoverAuthRejectedOutbox(userId: String, now: Long): Int

    /** A renewed session makes the old authentication backoff obsolete. Active leases stay untouched. */
    @Query("""
        UPDATE movement_outbox SET state='PENDING', next_attempt_at = NULL, last_error_code = NULL, updated_at = :now
        WHERE user_id = :userId AND (state = 'WAITING_FOR_AUTH' OR (state = 'RETRY' AND last_error_code = 'HTTP_401'))
            AND (lease_until IS NULL OR lease_until <= :now)
    """)
    suspend fun clearAuthRetryBackoff(userId: String, now: Long): Int

    @Query("""
        SELECT EXISTS(SELECT 1 FROM movement_outbox
            WHERE user_id = :userId AND state IN ('PENDING', 'RETRY', 'IN_FLIGHT', 'WAITING_FOR_AUTH'))
    """)
    suspend fun hasUnfinishedOutbox(userId: String): Boolean

    @Query("""
        UPDATE transactions SET sync_status = 'PENDING'
        WHERE user_id = :userId AND sync_status = 'FAILED_PERMANENT'
            AND id IN (SELECT aggregate_id FROM movement_outbox WHERE user_id = :userId AND state = 'PENDING')
    """)
    suspend fun markOutboxTransactionsPending(userId: String): Int


    @Query(
        """
        SELECT * FROM transactions 
        WHERE user_id = :userId 
        ORDER BY occurred_at DESC, created_at DESC
        """
    )
    fun observeTransactions(userId: String): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions 
        WHERE user_id = :userId 
        ORDER BY occurred_at DESC, created_at DESC 
        LIMIT :limit
        """
    )
    fun observeRecentTransactions(userId: String, limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE user_id = :userId AND id = :transactionId")
    suspend fun getTransactionById(userId: String, transactionId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE user_id = :userId AND id = :transactionId AND " + VISIBLE_MOVEMENT_HISTORY)
    suspend fun getHistoryTransactionById(userId: String, transactionId: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions 
        WHERE user_id = :userId 
          AND source_account_id = :sourceAccountId 
          AND type = :type 
          AND amount_minor = :amountMinor 
          AND currency_code = :currencyCode 
          AND occurred_at BETWEEN (:occurredAt - :windowMillis) AND (:occurredAt + :windowMillis)
          AND status IN ('ACTIVE', 'CONFIRMED', 'REVISED')
        """
    )
    suspend fun findSimilarTransactions(
        userId: String,
        sourceAccountId: String,
        type: String,
        amountMinor: Long,
        currencyCode: String,
        occurredAt: Long,
        windowMillis: Long,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT EXISTS (
            SELECT 1 FROM transactions
            WHERE user_id = :owner AND type = :type AND amount_minor = :amount
              AND currency_code = :currency AND category_id = :category
              AND occurred_at >= :start AND occurred_at < :end
              AND status IN ('ACTIVE', 'CONFIRMED', 'REVISED')
              AND sync_status NOT IN ('FAILED_PERMANENT', 'CONFLICT')
        )
        """
    )
    suspend fun hasTextMovementDuplicate(
        owner: String, type: String, amount: Long, currency: String, category: String, start: Long, end: Long,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity): Int

    @Query("UPDATE transactions SET sync_status = :syncStatus, updated_at = :updatedAt WHERE user_id = :userId AND id = :transactionId")
    suspend fun updateTransactionSyncStatus(userId: String, transactionId: String, syncStatus: String, updatedAt: Long = System.currentTimeMillis())

    @Query("""
        UPDATE transactions SET 
            amount_minor = :amountMinor,
            currency_code = :currencyCode,
            source_account_id = :sourceAccountId,
            destination_account_id = :destinationAccountId,
            category_id = :categoryId,
            merchant_id = :merchantId,
            merchant_provisional_text = :merchantProvisionalText,
            occurred_at = :occurredAt,
            note = :note,
            status = :status,
            revision = :revision,
            sync_status = :syncStatus,
            updated_at = :updatedAt
        WHERE user_id = :userId AND id = :transactionId
    """)
    suspend fun updateTransactionFromRemote(
        userId: String,
        transactionId: String,
        amountMinor: Long,
        currencyCode: String,
        sourceAccountId: String?,
        destinationAccountId: String?,
        categoryId: String?,
        merchantId: String?,
        merchantProvisionalText: String?,
        occurredAt: Long,
        note: String?,
        status: String,
        revision: Long,
        syncStatus: String,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query("SELECT * FROM movement_outbox WHERE user_id=:userId AND aggregate_id=:transactionId ORDER BY created_at,id")
    suspend fun getAllOutboxForTransaction(userId: String, transactionId: String): List<MovementOutboxEntity>

    @Query("SELECT * FROM movement_outbox WHERE user_id = :userId AND aggregate_id = :transactionId AND state IN ('PENDING', 'IN_FLIGHT', 'RETRY') ORDER BY created_at ASC")
    suspend fun getPendingOutboxForTransaction(userId: String, transactionId: String): List<MovementOutboxEntity>

    @Query("UPDATE transactions SET status = 'VOIDED', sync_status = 'FAILED_PERMANENT', revision = :revision, current_revision_id = :revisionId, updated_at = :updatedAt WHERE user_id = :userId AND id = :transactionId AND status NOT IN ('VOIDED','FAILED')")
    suspend fun markTransactionVoidedAfterRejection(userId: String, transactionId: String, revision: Long, revisionId: String, updatedAt: Long = System.currentTimeMillis()): Int

    /** Neutralizes the account-stream fact of a rejected/discarded transaction (fact id equals the transaction id). */
    @Query("UPDATE financial_movements SET status = 'VOIDED' WHERE user_id = :userId AND id = :transactionId AND status = 'POSTED'")
    suspend fun voidFinancialMovementFact(userId: String, transactionId: String): Int

    @Query("UPDATE local_command_receipts SET status = 'REJECTED', updated_at = :updatedAt WHERE user_id = :userId AND transaction_id = :transactionId")
    suspend fun markReceiptsRejectedForTransaction(userId: String, transactionId: String, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("UPDATE local_command_receipts SET status = :status, updated_at = :updatedAt WHERE user_id = :userId AND transaction_id = :transactionId AND command_type = 'REFUND'")
    suspend fun updateRefundReceiptStatus(userId: String, transactionId: String, status: String, updatedAt: Long): Int

    // Ledger Entries
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedgerEntries(entries: List<LedgerEntryEntity>)

    @Query("SELECT * FROM ledger_entries WHERE user_id = :userId AND transaction_id = :transactionId")
    suspend fun getLedgerEntriesForTransaction(userId: String, transactionId: String): List<LedgerEntryEntity>

    @Query("SELECT SUM(signed_amount_minor) FROM ledger_entries WHERE user_id = :userId AND account_id = :accountId")
    suspend fun calculateLedgerSumForAccount(userId: String, accountId: String): Long?

    // Local Command Receipts
    @Query("SELECT * FROM local_command_receipts WHERE user_id = :userId AND idempotency_key = :idempotencyKey")
    suspend fun getReceipt(userId: String, idempotencyKey: String): LocalCommandReceiptEntity?

    @Query("UPDATE local_command_receipts SET status = :status, updated_at = :updatedAt WHERE user_id = :userId AND idempotency_key = :idempotencyKey")
    suspend fun updateCommandReceiptStatus(userId: String, idempotencyKey: String, status: String, updatedAt: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateReceipt(receipt: LocalCommandReceiptEntity)

    // Movement Outbox
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutbox(outbox: MovementOutboxEntity)

    @Query(
        """
        SELECT command.* FROM movement_outbox AS command
        WHERE command.user_id = :userId
          AND (state IN ('PENDING', 'RETRY') OR
               (state = 'IN_FLIGHT' AND lease_until IS NOT NULL AND lease_until <= :now))
          AND (next_attempt_at IS NULL OR next_attempt_at <= :now) 
          AND (lease_until IS NULL OR lease_until <= :now) 
          AND NOT EXISTS (SELECT 1 FROM movement_outbox AS earlier
            WHERE earlier.user_id=command.user_id AND earlier.aggregate_id=command.aggregate_id
            AND (earlier.created_at < command.created_at OR (earlier.created_at=command.created_at AND earlier.rowid < command.rowid))
            AND earlier.state IN ('PENDING','RETRY','IN_FLIGHT','WAITING_FOR_AUTH'))
        ORDER BY created_at ASC, command.rowid ASC
        LIMIT :limit
        """
    )
    suspend fun findClaimableOutbox(userId: String, now: Long, limit: Int): List<MovementOutboxEntity>

    @Transaction
    suspend fun claimPendingOutbox(userId: String, now: Long, limit: Int = 10): List<MovementOutboxEntity> {
        require(limit > 0) { "Claim limit must be positive" }
        val leaseUntil = Math.addExact(now, 60_000L)
        val candidates = findClaimableOutbox(userId, now, limit).distinctBy { it.aggregateId }
        candidates.forEach { command ->
            setOutboxLease(userId, command.id, "IN_FLIGHT", leaseUntil, now)
        }
        return candidates.map { it.copy(state = "IN_FLIGHT", leaseUntil = leaseUntil, updatedAt = now) }
    }

    @Query("UPDATE movement_outbox SET state = :state, lease_until = :leaseUntil, updated_at = :updatedAt WHERE user_id = :userId AND id = :id")
    suspend fun setOutboxLease(userId: String, id: String, state: String, leaseUntil: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE movement_outbox SET state = :state, attempt_count = attempt_count + 1, next_attempt_at = :nextAttemptAt, last_error_code = :errorCode, lease_until = NULL, updated_at = :updatedAt WHERE user_id = :userId AND id = :id")
    suspend fun updateOutboxResult(userId: String, id: String, state: String, nextAttemptAt: Long?, errorCode: String?, updatedAt: Long = System.currentTimeMillis())

    // A response from an expired/replaced lease must not overwrite the new worker.
    @Transaction
    suspend fun completeClaimedOutbox(
        command: MovementOutboxEntity,
        state: String,
        nextAttemptAt: Long?,
        errorCode: String?,
        transactionSyncStatus: String? = null,
    ): Boolean {
        val stored = getOutboxById(command.userId, command.id) ?: return false
        if (stored.state != "IN_FLIGHT" || stored.leaseUntil != command.leaseUntil ||
            stored.updatedAt != command.updatedAt) return false
        if (state == "CONFLICT") {
            val receipt = getReceipt(command.userId, command.idempotencyKey)
            val skipped = receipt?.responsePayload?.let { payload ->
                runCatching {
                    (kotlinx.serialization.json.Json.parseToJsonElement(payload) as? kotlinx.serialization.json.JsonObject)
                        ?.get("skipped_remote_sequence")?.toString()?.toLongOrNull()
                }.getOrNull()
            }
            val cursor = getSyncCheckpoint(command.userId)?.sequence ?: 0L
            saveSyncCheckpoint(MovementSyncCheckpointEntity(command.userId, minOf(cursor, (skipped ?: 1L) - 1L).coerceAtLeast(0L)))
        }
        updateOutboxResult(command.userId, command.id, state, nextAttemptAt, errorCode)
        if (com.kipu.app.core.sync.OutboxPolicy.isTerminal(state)) blockSuccessors(command.userId, command.aggregateId, command.createdAt, command.id)
        if (transactionSyncStatus != null) {
            updateTransactionSyncStatus(command.userId, command.aggregateId, transactionSyncStatus)
        }
        return true
    }

    @Query("""UPDATE movement_outbox SET state='BLOCKED', last_error_code='BLOCKED_BY_PREVIOUS', next_attempt_at=NULL, lease_until=NULL
        WHERE user_id=:userId AND aggregate_id=:aggregateId
        AND (created_at > :createdAt OR (created_at=:createdAt AND rowid > (SELECT rowid FROM movement_outbox WHERE user_id=:userId AND id=:id)))
        AND state IN ('PENDING','RETRY','WAITING_FOR_AUTH')""")
    suspend fun blockSuccessors(userId: String, aggregateId: String, createdAt: Long, id: String)

    @Query("""UPDATE movement_outbox SET state='PENDING', next_attempt_at=NULL, last_error_code=NULL
        WHERE user_id=:userId AND aggregate_id=:aggregateId AND state='BLOCKED'""")
    suspend fun unblock(userId: String, aggregateId: String)

    @Query("UPDATE movement_outbox SET state='WAITING_FOR_AUTH' WHERE user_id=:userId AND state IN ('PENDING','RETRY')")
    suspend fun waitForAuth(userId: String)

    @Query("SELECT * FROM movement_outbox WHERE user_id = :userId AND id = :id")
    suspend fun getOutboxById(userId: String, id: String): MovementOutboxEntity?

    @Query("SELECT * FROM movement_outbox WHERE user_id = :userId AND aggregate_id = :transactionId AND command_type = 'CREATE_REFUND' ORDER BY created_at DESC LIMIT 1")
    suspend fun getRefundOutboxForTransaction(userId: String, transactionId: String): MovementOutboxEntity?

    @Query("""
        SELECT o.* FROM movement_outbox o
        JOIN local_command_receipts r ON r.user_id = o.user_id AND r.idempotency_key = o.idempotency_key
        WHERE o.user_id = :userId AND o.command_type = 'CREATE_REFUND' AND o.state = 'CONFLICT'
          AND r.status NOT IN ('CONFLICT_RECONCILED', 'SYNCED', 'VOIDED')
    """)
    suspend fun getRefundConflictsToReconcile(userId: String): List<MovementOutboxEntity>

    // Balance Projections
    @Query("SELECT * FROM balance_projections WHERE user_id = :userId AND account_id = :accountId")
    suspend fun getBalanceProjection(userId: String, accountId: String): BalanceProjectionEntity?

    @Query("SELECT * FROM balance_projections WHERE user_id = :userId")
    fun observeBalanceProjections(userId: String): Flow<List<BalanceProjectionEntity>>

    @Query("SELECT balance_minor FROM balance_projections WHERE user_id = :userId AND account_id = :accountId")
    fun observeBalanceProjection(userId: String, accountId: String): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBalanceProjection(projection: BalanceProjectionEntity)

    @Query("SELECT * FROM movement_sync_checkpoints WHERE user_id = :userId")
    suspend fun getSyncCheckpoint(userId: String): MovementSyncCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSyncCheckpoint(checkpoint: MovementSyncCheckpointEntity)

    @Query("""
        SELECT * FROM local_command_receipts
        WHERE user_id = :userId
          AND ((command_type = 'CORRECT_DEBT_PRINCIPAL' AND status IN ('SYNCED', 'REJECTED'))
            OR (command_type IN ('REVISE_TRANSACTION', 'VOID_TRANSACTION', 'REGISTER') AND status = 'REJECTED')
            OR (command_type = 'REFUND' AND status IN ('CONFLICT', 'CONFLICT_RECONCILED', 'VOIDED')))
          AND response_payload LIKE '%"skipped_remote_sequence"%'
    """)
    suspend fun getResolvedFeedReplayReceipts(userId: String): List<LocalCommandReceiptEntity>

    // Called inside the same Room transaction that resolves the local command.
    suspend fun rewindSkippedDebtOpening(userId: String, commandId: String) {
        val receipt = getReceipt(userId, commandId) ?: return
        val skipped = skippedRemoteSequence(receipt) ?: return
        val current = getSyncCheckpoint(userId)?.sequence ?: return
        if (current >= skipped) saveSyncCheckpoint(MovementSyncCheckpointEntity(userId, skipped - 1L))
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPulledTransaction(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPulledLedgerEntries(entries: List<LedgerEntryEntity>)

    // Snapshot and identity evidence is insert-only; no replacement under an existing identity.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRevision(revision: TransactionRevisionEntity)

    @Query("SELECT * FROM transaction_revisions WHERE user_id=:userId AND revision_id=:revisionId")
    suspend fun getRevision(userId: String, revisionId: String): TransactionRevisionEntity?

    @Query("SELECT * FROM transaction_revisions WHERE user_id=:userId AND transaction_id=:transactionId ORDER BY local_revision,revision_id")
    suspend fun getRevisions(userId: String, transactionId: String): List<TransactionRevisionEntity>


    @Query("SELECT * FROM movement_official_revisions WHERE user_id=:userId AND transaction_id=:transactionId AND official_revision=:revision")
    suspend fun getOfficialRevision(userId: String, transactionId: String, revision: Long): MovementOfficialRevisionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedgerEffect(effect: MovementLedgerEffectEntity)

    @Query("SELECT * FROM movement_ledger_effects WHERE user_id=:userId AND transaction_id=:transactionId")
    suspend fun getLedgerEffects(userId: String, transactionId: String): List<MovementLedgerEffectEntity>

    @Query("SELECT * FROM movement_ledger_effects WHERE user_id=:userId AND command_id=:commandId AND effect_ordinal=:ordinal")
    suspend fun getLedgerEffect(userId: String, commandId: String, ordinal: Int): MovementLedgerEffectEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedgerAlias(alias: MovementLedgerAliasEntity)

    @Query("SELECT * FROM movement_ledger_aliases WHERE user_id=:userId AND physical_entry_id=:physicalEntryId")
    suspend fun getLedgerAlias(userId: String, physicalEntryId: String): MovementLedgerAliasEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConflictProposal(proposal: MovementConflictProposalEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHydratedConflictProposal(proposal: MovementConflictProposalEntity)

    @Query("SELECT * FROM movement_conflict_proposals WHERE user_id=:userId AND transaction_id=:transactionId AND resolution='UNRESOLVED'")
    suspend fun getConflictProposals(userId: String, transactionId: String): List<MovementConflictProposalEntity>

    @Query("SELECT * FROM movement_conflict_proposals WHERE user_id=:userId AND proposal_id=:proposalId")
    suspend fun getConflictProposalById(userId: String, proposalId: String): MovementConflictProposalEntity?

    @Query("UPDATE movement_conflict_proposals SET resolution=:resolution, updated_at=:updatedAt WHERE user_id=:userId AND proposal_id=:proposalId")
    suspend fun updateConflictProposalResolution(userId: String, proposalId: String, resolution: String, updatedAt: Long = System.currentTimeMillis()): Int

    @Query(
        """
        SELECT * FROM transactions 
        WHERE user_id = :userId 
          AND type = 'EXPENSE' 
          AND status IN ('ACTIVE', 'CONFIRMED', 'REVISED') 
          AND currency_code = :currencyCode 
          AND occurred_at >= :fromInclusive 
          AND occurred_at < :toExclusive
          AND (operation_kind IS NULL OR UPPER(operation_kind) IN (
              'STANDARD', 'CARD_PURCHASE', 'DEBT_AMORTIZATION'
          ))
          AND COALESCE(UPPER(legacy_kind), '') NOT IN (
              'DEBT_DISBURSEMENT', 'DEBT_PAYMENT', 'GOAL_FUNDING', 'REFUND'
          )
        """
    )
    suspend fun getExpensesInPeriod(
        userId: String,
        currencyCode: String,
        fromInclusive: Long,
        toExclusive: Long,
    ): List<TransactionEntity>

    @Query("UPDATE transactions SET capture_source = :source WHERE user_id = :owner AND id = :id AND capture_source = 'MANUAL'")
    suspend fun setCaptureSource(owner: String, id: String, source: String)

    @RawQuery
    suspend fun queryTransactions(query: SupportSQLiteQuery): List<TransactionEntity>

    @RawQuery
    suspend fun queryHistoryCounts(query: SupportSQLiteQuery): List<MovementHistoryCountRow>

    @RawQuery
    suspend fun queryHistoryNetFlows(query: SupportSQLiteQuery): List<MovementHistoryNetFlowRow>

    @Query(
        """
        SELECT source_account_id FROM transactions
        WHERE user_id = :userId AND status = 'ACTIVE' AND source_account_id IS NOT NULL AND
        """ + VISIBLE_MOVEMENT_HISTORY + """
        GROUP BY source_account_id
        ORDER BY COUNT(*) DESC, source_account_id ASC
        LIMIT 1
        """
    )
    suspend fun getMostUsedSourceAccountId(userId: String): String?
}


internal const val SKIPPED_REMOTE_SEQUENCE = "skipped_remote_sequence"

internal fun skippedRemoteSequence(receipt: LocalCommandReceiptEntity): Long? =
    runCatching {
        (kotlinx.serialization.json.Json.parseToJsonElement(receipt.responsePayload.orEmpty()) as? kotlinx.serialization.json.JsonObject)
            ?.get(SKIPPED_REMOTE_SEQUENCE)?.toString()?.toLongOrNull()?.takeIf { it > 0L }
    }.getOrNull()
