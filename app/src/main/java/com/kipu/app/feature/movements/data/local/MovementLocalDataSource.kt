package com.kipu.app.feature.movements.data.local

import com.kipu.app.feature.accounts.data.local.instrumentQuotaGroups
import com.kipu.app.feature.accounts.domain.model.AccountType

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteQuery
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.movements.data.MovementOutboxPayloadFactory
import com.kipu.app.feature.movements.domain.MovementRevisionPlanner
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import com.kipu.app.feature.movements.domain.model.*
import com.kipu.app.feature.plans.domain.PlanQuotaPolicy
import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import com.kipu.app.feature.plans.domain.model.QuotaGroup
import com.kipu.app.feature.plans.data.entitlement.DenyUnverifiedEntitlementEvaluator
import com.kipu.app.feature.plans.data.entitlement.EffectiveEntitlementEvaluator
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MovementLocalDataSource @Inject constructor(
    private val database: KipuDatabase,
    private val movementDao: MovementDao,
    private val balanceProjectionStore: BalanceProjectionStore,
    private val quotaPolicy: PlanQuotaPolicy = PlanQuotaPolicy(),
    private val revisionPlanner: MovementRevisionPlanner = MovementRevisionPlanner(),
    private val entitlementEvaluator: EffectiveEntitlementEvaluator = DenyUnverifiedEntitlementEvaluator,
) : MovementRefundRepository {
    suspend fun retryFailed(userId: String, commandId: String): Boolean = database.withTransaction {
        val cmd = movementDao.getOutboxById(userId, commandId) ?: return@withTransaction false
        if (!com.kipu.app.core.sync.OutboxPolicy.canRetry(cmd.state)) return@withTransaction false
        movementDao.updateOutboxResult(userId, commandId, "PENDING", null, null)
        true
    }

    suspend fun discardLocal(userId: String, commandId: String): Boolean = database.withTransaction {
        val cmd = movementDao.getOutboxById(userId, commandId) ?: return@withTransaction false
        if (!com.kipu.app.core.sync.OutboxPolicy.isTerminal(cmd.state)) return@withTransaction false
        // Rejected refunds carry their own compensation (reversal + outbox discard).
        if (cmd.commandType == "CREATE_REFUND") {
            return@withTransaction voidRejectedRefund(userId, cmd.aggregateId) is RefundTransactionResult.Success
        }
        if (cmd.state == "CONFLICT" &&
            movementDao.getReceipt(userId, cmd.idempotencyKey)?.let(::skippedRemoteSequence) != null
        ) {
            val proposal = movementDao.getConflictProposals(userId, cmd.aggregateId)
                .firstOrNull { it.commandId == cmd.idempotencyKey }
            if (proposal != null) return@withTransaction discardProposal(userId, proposal.proposalId)
        }
        val transaction = movementDao.getTransactionById(userId, cmd.aggregateId)
        if (cmd.commandType == "REGISTER" && transaction?.source == "LOCAL_REJECTION") {
            movementDao.getAllOutboxForTransaction(userId, cmd.aggregateId).filter { com.kipu.app.core.sync.OutboxPolicy.isTerminal(it.state) }.forEach {
                movementDao.updateOutboxResult(userId, it.id, "DISCARDED", null, it.lastErrorCode)
            }
            movementDao.updateTransaction(transaction.copy(status = "FAILED"))
            return@withTransaction true
        }
        // Hydration has already reconciled this conflict to an authoritative server head.
        // Compensating its old local revision would reverse the accepted remote value.
        val head = transaction?.currentRevisionId?.let { movementDao.getRevision(userId, it) }
        if (cmd.state == "CONFLICT" && transaction?.syncStatus == "SYNCED" &&
            head?.provenance == "REMOTE" && transaction.acknowledgedRevision == transaction.revision) {
            val commands = movementDao.getAllOutboxForTransaction(userId, cmd.aggregateId)
            if (commands.any { it.state in setOf("PENDING", "RETRY", "IN_FLIGHT") }) return@withTransaction false
            commands.filter { com.kipu.app.core.sync.OutboxPolicy.isTerminal(it.state) || it.state == "BLOCKED" }.asReversed().forEach {
                reconcileRejectedLineItems(database, it)
                movementDao.updateOutboxResult(userId, it.id, "DISCARDED", null, it.lastErrorCode)
                movementDao.updateCommandReceiptStatus(userId, it.idempotencyKey, "REJECTED", System.currentTimeMillis())
            }
            movementDao.getConflictProposals(userId, cmd.aggregateId).forEach {
                movementDao.updateConflictProposalResolution(userId, it.proposalId, "DISCARDED")
            }
            return@withTransaction true
        }
        if (!MovementRejectionResolver(database, movementDao).discardTerminal(userId, cmd.aggregateId)) return@withTransaction false
        movementDao.unblock(userId, cmd.aggregateId)
        true
    }

    fun observeTransactions(userId: String): Flow<List<TransactionEntity>> {
        return movementDao.observeTransactions(userId).map { rows -> rows.filter { it.status != "FAILED" }.map { withOutboxStatus(it) } }
    }

    fun observeRecentTransactions(userId: String, limit: Int): Flow<List<TransactionEntity>> {
        return movementDao.observeRecentTransactions(userId, limit).map { rows -> rows.filter { it.status != "FAILED" }.map { withOutboxStatus(it) } }
    }

    suspend fun getTransactionById(userId: String, transactionId: String): TransactionEntity? {
        return movementDao.getTransactionById(userId, transactionId)?.let { withOutboxStatus(it) }
    }

    suspend fun getHistoryTransactionById(userId: String, transactionId: String): TransactionEntity? =
        movementDao.getHistoryTransactionById(userId, transactionId)?.let { withOutboxStatus(it) }

    override suspend fun getPurchaseTransaction(userId: String, transactionId: String): Transaction? =
        movementDao.getTransactionById(userId, transactionId)?.toDomain()

    override suspend fun getRefundedAmount(userId: String, purchaseTransactionId: String): Long {
        val amount = database.transactionLinkDao()
            .getValidRefundAmounts(userId, listOf(purchaseTransactionId))
            .firstOrNull()?.amountMinor ?: 0L
        return amount.coerceAtLeast(0L)
    }

    override suspend fun findRefundReplay(
        userId: String,
        idempotencyKey: String,
        requestHash: String,
    ): RefundTransactionResult? {
        val receipt = movementDao.getReceipt(userId, idempotencyKey) ?: return null
        if (receipt.commandType != "REFUND" || receipt.requestHash != requestHash) {
            return RefundTransactionResult.Conflict(RefundTransactionError.IDEMPOTENCY_CONFLICT)
        }
        val transactionId = receipt.transactionId
            ?: return RefundTransactionResult.Rejected(RefundTransactionError.RECEIPT_INCONSISTENT)
        val transaction = movementDao.getTransactionById(userId, transactionId)
            ?: return RefundTransactionResult.Rejected(RefundTransactionError.RECEIPT_INCONSISTENT)
        return RefundTransactionResult.Success(transaction.toDomain(), isDuplicate = true)
    }

    override suspend fun commitRefundAtomic(
        command: RefundTransactionCommand,
        requestHash: String,
        refund: Transaction,
    ): RefundTransactionResult = database.withTransaction {
        val priorReceipt = movementDao.getReceipt(command.userId, command.idempotencyKey)
        if (priorReceipt != null) {
            if (priorReceipt.commandType == "REFUND" && priorReceipt.requestHash == requestHash) {
                val stored = priorReceipt.transactionId?.let { movementDao.getTransactionById(command.userId, it) }
                    ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.RECEIPT_INCONSISTENT)
                return@withTransaction RefundTransactionResult.Success(stored.toDomain(), isDuplicate = true)
            }
            return@withTransaction RefundTransactionResult.Conflict(RefundTransactionError.IDEMPOTENCY_CONFLICT)
        }

        val purchase = movementDao.getTransactionById(command.userId, command.purchaseTransactionId)
            ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_FOUND)
        if (purchase.userId != command.userId) {
            return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.OWNER_MISMATCH)
        }
        if (!purchase.isLocallyRefundEligible()) {
            return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_ELIGIBLE)
        }
        if (!purchase.currencyCode.equals(command.currency, ignoreCase = true) ||
            refund.amountMinor != command.amountMinor || refund.id != command.refundTransactionId ||
            refund.userId != command.userId || !refund.currency.equals(purchase.currencyCode, ignoreCase = true) ||
            refund.type != MovementType.INCOME || refund.operationKind != "REFUND" ||
            refund.cardId != purchase.cardId || refund.sourceAccountId != purchase.sourceAccountId ||
            refund.categoryId != null
        ) {
            return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.INVALID_COMMAND)
        }

        if (!com.kipu.app.feature.movements.domain.isValidRefundDate(purchase.occurredAt, command.occurredAt)) {
            return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.INVALID_REFUND_DATE)
        }
        val refunded = getRefundedAmount(command.userId, purchase.id)
        val remaining = try {
            Math.subtractExact(purchase.amountMinor, refunded)
        } catch (_: ArithmeticException) {
            0L
        }
        if (remaining <= 0L || command.amountMinor > remaining) {
            return@withTransaction RefundTransactionResult.Rejected(
                RefundTransactionError.REFUND_EXCEEDS_REMAINDER,
                remaining.coerceAtLeast(0L),
            )
        }

        val (receivingAccountId, ledgerRole) = run {
            val card = database.cardDao().getById(command.userId, requireNotNull(purchase.cardId))
                ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_ELIGIBLE)
            val liabilityId = card.accountId
                ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_ELIGIBLE)
            val liability = database.accountDao().getById(command.userId, liabilityId)
                ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.OWNER_MISMATCH)
            if (card.type != "CREDIT" || !card.currency.equals(command.currency, true) ||
                liability.type != "CREDIT_LIABILITY" || !liability.currency.equals(command.currency, true)
            ) return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_ELIGIBLE)
            liabilityId to LedgerRole.LIABILITY
        }
        val now = System.currentTimeMillis()
        val refundEntity = TransactionEntity(
            id = refund.id,
            userId = command.userId,
            type = MovementType.INCOME.name,
            amountMinor = command.amountMinor,
            currencyCode = purchase.currencyCode,
            sourceAccountId = purchase.sourceAccountId,
            categoryId = purchase.categoryId,
            merchantId = purchase.merchantId,
            merchantProvisionalText = purchase.merchantProvisionalText,
            occurredAt = command.occurredAt,
            status = TransactionStatus.CONFIRMED.name,
            syncStatus = MovementSyncStatus.PENDING.name,
            createdAt = now,
            updatedAt = now,
            cardId = purchase.cardId,
            operationKind = "REFUND",
            revision = 1L,
        )
        if (refundEntity.sourceAccountId != null && receivingAccountId != refundEntity.sourceAccountId) {
            return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.OWNER_MISMATCH)
        }
        movementDao.insertTransaction(refundEntity)
        database.transactionLinkDao().insert(
            TransactionLinkEntity(
                userId = command.userId,
                sourceTransactionId = purchase.id,
                targetTransactionId = refundEntity.id,
                linkType = "REFUND",
                createdAt = now,
            ),
        )
        movementDao.insertLedgerEntries(
            listOf(
                LedgerEntryEntity(
                    id = UUID.randomUUID().toString(),
                    userId = command.userId,
                    transactionId = refundEntity.id,
                    accountId = receivingAccountId,
                    role = ledgerRole.name,
                    signedAmountMinor = command.amountMinor,
                    currencyCode = purchase.currencyCode,
                    createdAt = now,
                ),
            ),
        )
        balanceProjectionStore.rebuildBalanceFromLedger(command.userId, receivingAccountId, purchase.currencyCode)
        movementDao.insertOrUpdateReceipt(
            LocalCommandReceiptEntity(
                userId = command.userId,
                idempotencyKey = command.idempotencyKey,
                requestHash = requestHash,
                transactionId = refundEntity.id,
                status = "APPLIED",
                contractVersion = 1,
                commandType = "REFUND",
                createdAt = now,
                updatedAt = now,
            ),
        )
        movementDao.insertOutbox(
            MovementOutboxEntity(
                id = UUID.randomUUID().toString(),
                userId = command.userId,
                idempotencyKey = command.idempotencyKey,
                aggregateId = refundEntity.id,
                payload = MovementOutboxPayloadFactory.buildRefund(
                    purchaseTransactionId = purchase.id,
                    refund = refundEntity,
                    idempotencyKey = command.idempotencyKey,
                    requestHash = requestHash,
                ),
                contractVersion = 1,
                commandType = "CREATE_REFUND",
                state = "PENDING",
                createdAt = now,
                updatedAt = now,
            ),
        )
        RefundTransactionResult.Success(refundEntity.toDomain())
    }

    override suspend fun getRefundRejection(userId: String, refundTransactionId: String): String? =
        movementDao.getRefundOutboxForTransaction(userId, refundTransactionId)
            ?.takeIf { command ->
                command.state == "FAILED_PERMANENT" || (command.state == "CONFLICT" &&
                    movementDao.getReceipt(userId, command.idempotencyKey)?.status == "CONFLICT_RECONCILED")
            }
            ?.lastErrorCode

    override suspend fun voidRejectedRefund(userId: String, refundTransactionId: String): RefundTransactionResult =
        database.withTransaction {
            val refund = movementDao.getTransactionById(userId, refundTransactionId)
                ?: return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.PURCHASE_NOT_FOUND)
            val command = movementDao.getRefundOutboxForTransaction(userId, refundTransactionId)
            if (refund.operationKind != "REFUND" || refund.type != MovementType.INCOME.name ||
                command == null || (command.state != "FAILED_PERMANENT" &&
                    (command.state != "CONFLICT" ||
                        movementDao.getReceipt(userId, command.idempotencyKey)?.status != "CONFLICT_RECONCILED"))
            ) return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.REFUND_NOT_REJECTED)
            val rejectedAt = System.currentTimeMillis()
            if (command.state == "CONFLICT" && refund.syncStatus == MovementSyncStatus.SYNCED.name &&
                refund.currentRevisionId?.let { movementDao.getRevision(userId, it)?.provenance } == "REMOTE"
            ) {
                movementDao.updateRefundReceiptStatus(userId, refundTransactionId, "SYNCED", rejectedAt)
                discardRefundOutbox(userId, refundTransactionId, rejectedAt)
                return@withTransaction RefundTransactionResult.Success(refund.toDomain(), isDuplicate = true)
            }
            if (refund.status == TransactionStatus.VOIDED.name) {
                discardRefundOutbox(userId, refundTransactionId, rejectedAt)
                return@withTransaction RefundTransactionResult.Success(refund.toDomain(), isDuplicate = true)
            }
            val entries = movementDao.getLedgerEntriesForTransaction(userId, refundTransactionId)
            if (entries.isEmpty()) {
                return@withTransaction RefundTransactionResult.Rejected(RefundTransactionError.RECEIPT_INCONSISTENT)
            }
            val now = System.currentTimeMillis()
            val reversalEntries = entries.map { entry ->
                LedgerEntryEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    transactionId = refundTransactionId,
                    accountId = entry.accountId,
                    role = "REVERSAL",
                    signedAmountMinor = Math.negateExact(entry.signedAmountMinor),
                    currencyCode = entry.currencyCode,
                    createdAt = now,
                )
            }
            movementDao.insertLedgerEntries(reversalEntries)
            val voided = refund.copy(status = TransactionStatus.VOIDED.name, updatedAt = now)
            movementDao.updateTransaction(voided)
            reversalEntries.distinctBy { it.accountId }.forEach { entry ->
                balanceProjectionStore.rebuildBalanceFromLedger(userId, entry.accountId, entry.currencyCode)
            }
            movementDao.updateRefundReceiptStatus(userId, refundTransactionId, "VOIDED", now)
            discardRefundOutbox(userId, refundTransactionId, now)
            RefundTransactionResult.Success(voided.toDomain())
        }

    /** The rejected refund is neutralized, so its outbox row must leave Sync Recovery. */
    private suspend fun discardRefundOutbox(userId: String, refundTransactionId: String, now: Long) {
        movementDao.getAllOutboxForTransaction(userId, refundTransactionId)
            .filter { it.commandType == "CREATE_REFUND" && it.state in setOf("FAILED_PERMANENT", "CONFLICT") }
            .forEach { movementDao.updateOutboxResult(userId, it.id, "DISCARDED", null, it.lastErrorCode, now) }
    }

    suspend fun findSimilarTransactions(
        userId: String,
        sourceAccountId: String,
        type: MovementType,
        amountMinor: Long,
        currency: String,
        occurredAt: Long,
        windowMillis: Long,
    ): List<TransactionEntity> {
        return movementDao.findSimilarTransactions(
            userId = userId,
            sourceAccountId = sourceAccountId,
            type = type.name,
            amountMinor = amountMinor,
            currencyCode = currency,
            occurredAt = occurredAt,
            windowMillis = windowMillis,
        )
    }

    suspend fun queryTransactions(query: SupportSQLiteQuery): List<TransactionEntity> {
        val rows = movementDao.queryTransactions(query)
        val failed = rows.groupBy { it.userId }.flatMap { (owner, transactions) ->
            transactions.map { it.id }.chunked(500).flatMap { movementDao.getFailedTransactionIds(owner, it) }
                .map { owner to it }
        }.toSet()
        return rows.map { if ((it.userId to it.id) in failed) it.copy(syncStatus = "FAILED_PERMANENT") else it }
    }

    suspend fun queryHistoryCount(query: SupportSQLiteQuery): Long {
        return movementDao.queryHistoryCounts(query).single().totalCount
    }

    suspend fun queryHistoryNetFlows(query: SupportSQLiteQuery): List<MovementHistoryNetFlowRow> {
        return movementDao.queryHistoryNetFlows(query)
    }

    suspend fun getMostUsedSourceAccountId(userId: String): String? {
        return movementDao.getMostUsedSourceAccountId(userId)
    }

    fun observeHistoryInvalidations(): Flow<Unit> {
        return database.invalidationTracker.createFlow(
            "transactions",
            "financial_movements",
            "movement_outbox",
            "accounts",
            "cards",
            "category_presentations",
            "merchant_catalog_cache",
            emitInitialState = true,
        ).map { Unit }
    }

    suspend fun findRegistrationReplay(
        command: RegisterTransactionCommand,
        requestHash: String,
    ): RegisterTransactionResult? = database.withTransaction {
        val receipt = movementDao.getReceipt(command.userId, command.idempotencyKey) ?: return@withTransaction null
        if (receipt.commandType != "REGISTER" || receipt.requestHash != requestHash || receipt.transactionId == null) {
            return@withTransaction RegisterTransactionResult.Conflict("Idempotency conflict")
        }
        val transaction = movementDao.getTransactionById(command.userId, receipt.transactionId)
            ?: return@withTransaction RegisterTransactionResult.Failure("Local receipt requires reconciliation")
        RegisterTransactionResult.Success(transaction.toDomain(), isDuplicate = true)
    }

    suspend fun commitTransactionAtomic(
        command: RegisterTransactionCommand,
        requestHash: String,
    ): RegisterTransactionResult {
        return database.withTransaction {
            // Resolve a committed command before checking mutable resource state:
            // an archived wallet must not turn a legitimate replay into a failure.
            findRegistrationReplay(command, requestHash)?.let { return@withTransaction it }
            if (command.paymentChannel != null) {
                if (command.paymentChannel !in setOf("YAPE", "PLIN") ||
                    database.accountDao().getActiveAffiliatedWallet(
                        command.userId, command.sourceAccountId.orEmpty(), command.paymentChannel,
                    ) == null) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "payment_channel", "La billetera no está afiliada a la cuenta de origen seleccionada",
                    )
                }
            }
            val sourceId = command.sourceAccountId
                ?: return@withTransaction RegisterTransactionResult.ValidationError(
                    "source_account", "La cuenta es obligatoria"
                )
            val sourceAccount = database.accountDao().getById(command.userId, sourceId)
                ?: return@withTransaction RegisterTransactionResult.ValidationError(
                    "source_account", "La cuenta no existe para este usuario"
                )
            if (command.type == MovementType.INCOME && sourceAccount.type == AccountType.TRANSPORT_CARD.name) {
                return@withTransaction RegisterTransactionResult.ValidationError(
                    "destination_account", "Una tarjeta de transporte no admite ingresos directos",
                )
            }
            if (sourceAccount.isArchived || sourceAccount.currency != command.currency) {
                return@withTransaction RegisterTransactionResult.ValidationError(
                    "source_account", "La cuenta está archivada o su moneda no coincide"
                )
            }
            if (isPlanLockedInstrument(command.userId, sourceId)) {
                return@withTransaction RegisterTransactionResult.ValidationError(
                    "source_account", "La cuenta está bloqueada por la selección del plan Free"
                )
            }

            if (command.type == MovementType.TRANSFER) {
                if (command.categoryId != null) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "category", "Las transferencias no admiten categoría"
                    )
                }
                val destinationId = command.destinationAccountId
                    ?: return@withTransaction RegisterTransactionResult.ValidationError(
                        "destination_account", "La cuenta de destino es obligatoria"
                    )
                val destinationAccount = database.accountDao().getById(command.userId, destinationId)
                    ?: return@withTransaction RegisterTransactionResult.ValidationError(
                        "destination_account", "La cuenta de destino no existe para este usuario"
                    )
                if (destinationId == sourceId || destinationAccount.isArchived || destinationAccount.currency != command.currency) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "destination_account", "La cuenta de destino es inválida para esta transferencia"
                    )
                }
                if (isPlanLockedInstrument(command.userId, destinationId)) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "destination_account", "La cuenta está bloqueada por la selección del plan Free"
                    )
                }
            }

            if (command.categoryId != null) {
                val category = database.categoryDao().getCategoryById(command.categoryId)
                if (category == null || !category.isActive ||
                    (category.userId != null && category.userId != command.userId)) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "category", "La categoría no está activa para este usuario"
                    )
                }
                if (category.parentId != null) {
                    val parent = database.categoryDao().getCategoryById(category.parentId)
                    if (parent == null || !parent.isActive || parent.categoryType != category.categoryType) {
                        return@withTransaction RegisterTransactionResult.ValidationError(
                            "category", "La categoría principal está inactiva o tiene un tipo incompatible"
                        )
                    }
                }
                val expectedCategoryType = when (command.type) {
                    MovementType.EXPENSE -> CategoryType.EXPENSE
                    MovementType.INCOME -> CategoryType.INCOME
                    MovementType.TRANSFER -> null
                }
                if (category.categoryType != "GENERAL" && category.categoryType != expectedCategoryType?.name) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "category", "La categoría no corresponde al tipo de movimiento"
                    )
                }
                if (isPlanLockedCategory(command.userId, category)) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "category", "La categoría está bloqueada por la selección del plan Free"
                    )
                }
            }

            if (command.merchantId != null) {
                val merchant = database.merchantCatalogDao().getMerchantById(command.merchantId, command.userId)
                if (merchant == null || !merchant.isActive) {
                    return@withTransaction RegisterTransactionResult.ValidationError(
                        "merchant", "El comercio no está disponible en el catálogo"
                    )
                }
            }

            if (command.merchantId != null && command.merchantProvisionalText != null) {
                return@withTransaction RegisterTransactionResult.ValidationError(
                    "merchant", "Selecciona un comercio o escribe un nombre provisional"
                )
            }

            // 2. Insert transaction
            val now = System.currentTimeMillis()
            val transactionId = command.stableTransactionId ?: UUID.randomUUID().toString()
            val transactionEntity = TransactionEntity(
                id = transactionId,
                userId = command.userId,
                type = command.type.name,
                amountMinor = command.amountMinor,
                currencyCode = command.currency,
                sourceAccountId = command.sourceAccountId,
                destinationAccountId = command.destinationAccountId,
                categoryId = command.categoryId,
                merchantId = command.merchantId,
                merchantProvisionalText = command.merchantProvisionalText,
                occurredAt = command.occurredAt,
                note = command.note,
                status = TransactionStatus.ACTIVE.name,
                syncStatus = MovementSyncStatus.PENDING.name,
                revision = 1L,
                acknowledgedRevision = null,
                currentRevisionId = null,
                source = command.paymentChannel,
                captureSource = command.captureSource.name,
                createdAt = now,
                updatedAt = now,
            )
            movementDao.insertTransaction(transactionEntity)

            // 3. Generate ledger entries
            val ledgerEntries = mutableListOf<LedgerEntryEntity>()
            when (command.type) {
                MovementType.EXPENSE -> {
                    val sourceAcc = requireNotNull(command.sourceAccountId)
                    ledgerEntries.add(
                        LedgerEntryEntity(
                            id = UUID.randomUUID().toString(),
                            userId = command.userId,
                            transactionId = transactionId,
                            accountId = sourceAcc,
                            role = LedgerRole.SOURCE.name,
                            signedAmountMinor = -command.amountMinor,
                            currencyCode = command.currency,
                            createdAt = now,
                        )
                    )
                }
                MovementType.INCOME -> {
                    val destAcc = requireNotNull(command.sourceAccountId) // For income, sourceAccountId is the receiving account
                    ledgerEntries.add(
                        LedgerEntryEntity(
                            id = UUID.randomUUID().toString(),
                            userId = command.userId,
                            transactionId = transactionId,
                            accountId = destAcc,
                            role = LedgerRole.DESTINATION.name,
                            signedAmountMinor = command.amountMinor,
                            currencyCode = command.currency,
                            createdAt = now,
                        )
                    )
                }
                MovementType.TRANSFER -> {
                    val sourceAcc = requireNotNull(command.sourceAccountId)
                    val destAcc = requireNotNull(command.destinationAccountId)
                    ledgerEntries.add(
                        LedgerEntryEntity(
                            id = UUID.randomUUID().toString(),
                            userId = command.userId,
                            transactionId = transactionId,
                            accountId = sourceAcc,
                            role = LedgerRole.SOURCE.name,
                            signedAmountMinor = -command.amountMinor,
                            currencyCode = command.currency,
                            createdAt = now,
                        )
                    )
                    ledgerEntries.add(
                        LedgerEntryEntity(
                            id = UUID.randomUUID().toString(),
                            userId = command.userId,
                            transactionId = transactionId,
                            accountId = destAcc,
                            role = LedgerRole.DESTINATION.name,
                            signedAmountMinor = command.amountMinor,
                            currencyCode = command.currency,
                            createdAt = now,
                        )
                    )
                }
            }
            movementDao.insertLedgerEntries(ledgerEntries)

            // 4. Rebuild each affected projection from the authoritative ledger.
            // The new entries are already visible inside this Room transaction.
            for (entry in ledgerEntries.distinctBy { it.accountId }) {
                balanceProjectionStore.rebuildBalanceFromLedger(
                    userId = command.userId,
                    accountId = entry.accountId,
                    currencyCode = entry.currencyCode,
                )
            }

            // 5. Insert local command receipt
            movementDao.insertOrUpdateReceipt(
                LocalCommandReceiptEntity(
                    contractVersion = 2,
                    userId = command.userId,
                    idempotencyKey = command.idempotencyKey,
                    requestHash = requestHash,
                    transactionId = transactionId,
                    status = "APPLIED",
                    responsePayload = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            // 6. Insert movement outbox
            val outboxPayload = MovementOutboxPayloadFactory.build(
                transaction = transactionEntity,
                idempotencyKey = command.idempotencyKey,
                requestHash = requestHash,
            )
            movementDao.insertOutbox(
                MovementOutboxEntity(
                    contractVersion = 2,
                    id = UUID.randomUUID().toString(),
                    userId = command.userId,
                    idempotencyKey = command.idempotencyKey,
                    aggregateId = transactionId,
                    payload = outboxPayload,
                    state = "PENDING",
                    attemptCount = 0,
                    nextAttemptAt = null,
                    leaseUntil = null,
                    lastErrorCode = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            RegisterTransactionResult.Success(
                transaction = transactionEntity.toDomain(),
                isDuplicate = false,
            )
        }
    }

    internal fun buildRevisionHead(entity: TransactionEntity, hasPendingOutbox: Boolean = false): MovementRevisionHead {
        val financialState = when (entity.status) {
            "CONFIRMED" -> MovementFinancialState.CONFIRMED
            "REVISED" -> MovementFinancialState.REVISED
            "VOIDED" -> MovementFinancialState.VOIDED
            "ACTIVE" -> MovementFinancialState.CONFIRMED
            else -> MovementFinancialState.LEGACY_FAILED
        }
        val debtIncome = entity.type == "INCOME" &&
            (entity.operationKind ?: entity.legacyKind) == "DEBT_DISBURSEMENT"
        val payload = MovementRevisionPayload(
            type = MovementType.valueOf(entity.type),
            operationKind = entity.operationKind ?: entity.legacyKind?.takeIf {
                it.equals("DEBT_DISBURSEMENT", ignoreCase = true) || it.equals("DEBT_PAYMENT", ignoreCase = true)
            },
            amountMinor = entity.amountMinor,
            currency = entity.currencyCode,
            sourceAccountId = entity.sourceAccountId ?: entity.destinationAccountId.takeIf { debtIncome },
            destinationAccountId = entity.destinationAccountId.takeUnless { debtIncome },
            categoryId = entity.categoryId,
            merchantId = entity.merchantId,
            merchantProvisionalText = entity.merchantProvisionalText,
            occurredAt = entity.occurredAt,
            note = entity.note,
        )
        val officialRevision: Long?
        val localProposedRevision: Long?
        val baselineRevision: Long?
        if (entity.acknowledgedRevision != null) {
            officialRevision = entity.acknowledgedRevision
            localProposedRevision = if (entity.revision > entity.acknowledgedRevision) entity.revision else null
            baselineRevision = null
        } else if (hasPendingOutbox) {
            officialRevision = null
            localProposedRevision = entity.revision
            baselineRevision = null
        } else {
            officialRevision = null
            localProposedRevision = null
            baselineRevision = entity.revision
        }
        return MovementRevisionHead(
            transactionId = entity.id,
            userId = entity.userId,
            payload = payload,
            financialState = financialState,
            officialRevision = officialRevision,
            localProposedRevision = localProposedRevision,
            baselineRevision = baselineRevision,
        )
    }

    suspend fun getVoidBlockCodes(userId: String, rows: List<TransactionEntity>): Map<String, String> {
        if (rows.isEmpty()) return emptyMap()
        val refunds = rows.map { it.id }.chunked(500).flatMap {
            database.transactionLinkDao().getValidRefundAmounts(userId, it)
        }.filter { it.amountMinor > 0L }.map { it.purchaseId }.toSet()
        val paid = rows.filter { it.operationKind == "CARD_PURCHASE" }.map { it.id }.chunked(500).flatMap {
            movementDao.getPurchasesWithPayments(userId, it)
        }.toSet()
        val orphanDebtPayments = rows.filter {
            it.status != "VOIDED" && it.operationKind in setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")
        }.map { it.id }.chunked(500).flatMap { movementDao.getDebtTransactionsMissingPaymentEvent(userId, it) }
        return buildMap {
            paid.forEach { put(it, "CARD_PURCHASE_HAS_PAYMENTS") }
            refunds.forEach { put(it, "PURCHASE_HAS_ACTIVE_REFUNDS") }
            orphanDebtPayments.forEach { put(it, "SETTLEMENT_EVENT_NOT_FOUND") }
        }
    }

    suspend fun getDebtMovementMetadata(
        userId: String,
        rows: List<TransactionEntity>,
    ): Map<String, DebtMovementMetadataRow> {
        val ids = rows.filter {
            it.operationKind in DEBT_SETTLEMENT_KINDS || it.legacyKind in DEBT_SETTLEMENT_KINDS
        }.map { it.id }
        if (ids.isEmpty()) return emptyMap()
        return ids.chunked(500)
            .flatMap { chunk -> movementDao.getDebtMovementMetadata(userId, chunk) }
            .associateBy { it.transactionId }
    }

    suspend fun getVoidBlockCode(userId: String, transactionId: String): String? {
        if (getRefundedAmount(userId, transactionId) > 0L) return "PURCHASE_HAS_ACTIVE_REFUNDS"
        val tx = movementDao.getTransactionById(userId, transactionId) ?: return null
        if (tx.status != "VOIDED" && tx.operationKind in setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION") &&
            movementDao.getDebtTransactionsMissingPaymentEvent(userId, listOf(transactionId)).isNotEmpty()
        ) return "SETTLEMENT_EVENT_NOT_FOUND"
        if (tx.operationKind == "CARD_PURCHASE" && database.creditDao().getInstallmentsForTransaction(userId,transactionId)
            .any { database.creditDao().getAllocatedMinorForInstallment(userId,it.id) > 0L }) return "CARD_PURCHASE_HAS_PAYMENTS"
        return null
    }

    suspend fun getRevisionHead(userId: String, transactionId: String): MovementRevisionHead? {
        val txEntity = movementDao.getTransactionById(userId, transactionId) ?: return null
        val pendingOutbox = movementDao.getPendingOutboxForTransaction(userId, txEntity.id)
        return buildRevisionHead(txEntity, hasPendingOutbox = pendingOutbox.isNotEmpty())
    }

    suspend fun getRevisionAudit(userId: String, transactionId: String): List<MovementRevisionAudit> =
        movementDao.getRevisions(userId, transactionId).toMovementRevisionAudit(
            movementDao.getTransactionById(userId, transactionId)?.revision,
        )

    private suspend fun collectReferences(
        userId: String,
        oldSourceAccountId: String?,
        oldDestinationAccountId: String?,
        oldCategoryId: String?,
        oldMerchantId: String?,
        newPayload: MovementRevisionPayload,
    ): MovementRevisionReferences {
        val accountMap = mutableMapOf<String, MovementAccountReference>()
        val categoryMap = mutableMapOf<String, MovementCategoryReference>()
        val merchantMap = mutableMapOf<String, MovementMerchantReference>()

        val accountIds = listOfNotNull(
            oldSourceAccountId,
            oldDestinationAccountId,
            newPayload.sourceAccountId,
            newPayload.destinationAccountId,
        ).distinct()

        for (accId in accountIds) {
            val acc = database.accountDao().getById(userId, accId)
            if (acc != null) {
                val isOld = (accId == oldSourceAccountId || accId == oldDestinationAccountId)
                val receivesOrdinaryIncome = newPayload.type == MovementType.INCOME &&
                    (newPayload.operationKind == null || newPayload.operationKind == "STANDARD") &&
                    accId == newPayload.sourceAccountId
                val eligible = when {
                    receivesOrdinaryIncome && acc.type == AccountType.TRANSPORT_CARD.name -> false
                    isOld -> true
                    else -> !acc.isArchived && !isPlanLockedInstrument(userId, accId)
                }
                accountMap[accId] = MovementAccountReference(
                    userId = acc.userId,
                    currency = acc.currency,
                    eligible = eligible,
                )
            }
        }

        val categoryIds = listOfNotNull(oldCategoryId, newPayload.categoryId).distinct()
        for (catId in categoryIds) {
            val cat = database.categoryDao().getCategoryById(catId)
            if (cat != null) {
                val isOld = (catId == oldCategoryId)
                val eligible = if (isOld) true else (cat.isActive && !isPlanLockedCategory(userId, cat))
                val movementType = if (cat.categoryType.equals("GENERAL", ignoreCase = true)) {
                    newPayload.type
                } else {
                    MovementType.fromString(cat.categoryType)
                }
                categoryMap[catId] = MovementCategoryReference(
                    userId = cat.userId ?: userId,
                    type = movementType,
                    eligible = eligible,
                )
            }
        }

        val merchantIds = listOfNotNull(oldMerchantId, newPayload.merchantId).distinct()
        for (mId in merchantIds) {
            val m = database.merchantCatalogDao().getMerchantById(mId, userId)
            if (m != null) {
                merchantMap[mId] = MovementMerchantReference(
                    userId = m.userId,
                    visible = m.isActive,
                    eligible = m.isActive,
                )
            }
        }

        return MovementRevisionReferences(
            accounts = accountMap,
            categories = categoryMap,
            merchants = merchantMap,
        )
    }

    suspend fun commitRevisionAtomic(
        userId: String,
        command: MovementRevisionCommand.Revise,
        requestHash: String,
    ): MovementMutationResult = commitRevisionAtomic(userId, command, requestHash, debtPrincipalCorrection = false)

    internal suspend fun commitDebtPrincipalCorrection(
        userId: String,
        command: MovementRevisionCommand.Revise,
        requestHash: String,
    ): MovementMutationResult = commitRevisionAtomic(userId, command, requestHash, debtPrincipalCorrection = true)

    internal suspend fun discardDebtPrincipalCorrection(
        userId: String,
        transactionId: String,
        commandId: String,
        previousRevisionId: String?,
        restoreSyncStatus: String,
    ) {
        val current = movementDao.getTransactionById(userId, transactionId) ?: return
        val localRevision = current.currentRevisionId?.let { movementDao.getRevision(userId, it) } ?: return
        if (current.syncStatus == "SYNCED" || localRevision.commandId != commandId) return
        val previous = checkNotNull(localRevision.previousPayload?.let(MovementRevisionSnapshotCodec::decodeSnapshot))
        val now = System.currentTimeMillis()
        val auditId = "discard:$commandId"
        val restored = current.copy(
            amountMinor = previous.amountMinor, status = previous.status, revision = localRevision.baseRevision,
            sourceAccountId = previous.sourceAccountId, destinationAccountId = previous.destinationAccountId,
            currentRevisionId = previousRevisionId,
            syncStatus = restoreSyncStatus, updatedAt = now,
        )
        movementDao.insertRevision(TransactionRevisionEntity(
            userId, auditId, transactionId, auditId, "REVISE", current.revision, current.revision + 1,
            MovementRevisionSnapshotCodec.encode(current), MovementRevisionSnapshotCodec.encode(restored),
            "DEBT_PRINCIPAL_CORRECTION_DISCARDED", "RECONCILIATION", now,
        ))
        val entries = movementDao.getLedgerEntriesForTransaction(userId, transactionId).associateBy { it.id }
        val effects = movementDao.getLedgerEffects(userId, transactionId).filter { it.revisionId == localRevision.revisionId }
        for ((ordinal, effect) in effects.withIndex()) {
            val entry = entries.getValue(effect.ledgerEntryId)
            val entryId = "$auditId:$ordinal"
            movementDao.insertLedgerEntries(listOf(entry.copy(id = entryId, role = "REVERSAL",
                signedAmountMinor = Math.negateExact(entry.signedAmountMinor), createdAt = now)))
            movementDao.insertLedgerEffect(MovementLedgerEffectEntity(userId, auditId, ordinal, transactionId,
                auditId, entryId, effect.commandId, effect.effectOrdinal))
            movementDao.insertLedgerAlias(MovementLedgerAliasEntity(userId, entryId, auditId, ordinal))
        }
        movementDao.updateTransaction(restored)
        val account = checkNotNull(previous.sourceAccountId ?: previous.destinationAccountId)
        balanceProjectionStore.rebuildBalanceFromLedger(userId, account, previous.currencyCode)
    }

    private suspend fun commitRevisionAtomic(
        userId: String,
        command: MovementRevisionCommand.Revise,
        requestHash: String,
        debtPrincipalCorrection: Boolean,
    ): MovementMutationResult {
        return database.withTransaction {
            val existingReceipt = movementDao.getReceipt(userId, command.idempotencyKey)
            if (existingReceipt != null) {
                if (existingReceipt.requestHash == requestHash && existingReceipt.transactionId != null) {
                    val head = getRevisionHead(userId, existingReceipt.transactionId)
                    if (head != null) {
                        return@withTransaction MovementMutationResult.Success(head, isDuplicate = true)
                    }
                }
                return@withTransaction MovementMutationResult.Conflict(
                    current = getRevisionHead(userId, command.transactionId),
                    code = "IDEMPOTENCY_CONFLICT",
                )
            }

            val txEntity = movementDao.getTransactionById(userId, command.transactionId)
                ?: return@withTransaction MovementMutationResult.Rejected("NOT_AUTHORIZED")
            if (txEntity.cardId?.let { database.instrumentSyncDao().isCardRegistrationBlocked(userId, it) } == true) {
                return@withTransaction MovementMutationResult.Rejected("CARD_REGISTRATION_BLOCKED")
            }

            val pendingOutbox = movementDao.getPendingOutboxForTransaction(userId, txEntity.id)
            val currentHead = buildRevisionHead(txEntity, hasPendingOutbox = pendingOutbox.isNotEmpty())

            if (currentHead.financialState == MovementFinancialState.VOIDED) {
                return@withTransaction MovementMutationResult.Rejected("ALREADY_VOIDED_FOR_EDIT")
            }
            if (currentHead.financialState == MovementFinancialState.LEGACY_FAILED) {
                return@withTransaction MovementMutationResult.Rejected("FINANCIAL_EVIDENCE_REQUIRED")
            }
            if (command.expectedRevision != currentHead.commandBaseRevision) {
                return@withTransaction MovementMutationResult.Conflict(
                    current = currentHead,
                    code = "REVISION_CONFLICT",
                )
            }

            val hasSpecializedRelations = txEntity.cardId != null ||
                txEntity.installmentCount != null ||
                !txEntity.legacyKind.isNullOrBlank()
            val cardPurchaseDescriptionOnly = currentHead.payload.type.isCardPurchase(txEntity.operationKind, txEntity.cardId)
            if (cardPurchaseDescriptionOnly && txEntity.revision == 1L && txEntity.syncStatus != "SYNCED") {
                return@withTransaction MovementMutationResult.Rejected("CREDIT_PURCHASE_NOT_SYNCED")
            }
            val isLegacyStandard = txEntity.operationKind == null && !hasSpecializedRelations
            val context = MovementMaintenanceContext(
                hasSpecializedRelations = hasSpecializedRelations,
                legacyStandardVerified = isLegacyStandard,
                cardPurchaseDescriptionOnly = cardPurchaseDescriptionOnly,
                debtPrincipalCorrection = debtPrincipalCorrection,
            )

            val references = collectReferences(
                userId = userId,
                oldSourceAccountId = txEntity.sourceAccountId,
                oldDestinationAccountId = txEntity.destinationAccountId,
                oldCategoryId = txEntity.categoryId,
                oldMerchantId = txEntity.merchantId,
                newPayload = command.payload,
            )

            val existingEntries = movementDao.getLedgerEntriesForTransaction(userId, txEntity.id)
            val appliedEffects = existingEntries.map { entry ->
                MovementFinancialEffect(
                    accountId = entry.accountId,
                    role = localLedgerRole(entry.role, txEntity.type, entry.accountId, txEntity.sourceAccountId),
                    signedAmountMinor = entry.signedAmountMinor,
                    currency = entry.currencyCode,
                )
            }

            val planResult = revisionPlanner.plan(
                owner = userId,
                head = currentHead,
                command = command,
                context = context,
                references = references,
                appliedEffects = appliedEffects,
            )
            val plan = when (planResult) {
                is MovementRevisionPlanningResult.Ready -> planResult.plan
                is MovementRevisionPlanningResult.Rejected -> return@withTransaction MovementMutationResult.Rejected(planResult.code)
                is MovementRevisionPlanningResult.AlreadyVoided -> return@withTransaction MovementMutationResult.Rejected("ALREADY_VOIDED_FOR_EDIT")
            }

            val now = System.currentTimeMillis()
            val revisionId = UUID.randomUUID().toString()
            val previousSnapshot = MovementRevisionSnapshotCodec.encode(txEntity)

            val updatedEntity = txEntity.copy(
                amountMinor = plan.payload.amountMinor,
                currencyCode = plan.payload.currency,
                sourceAccountId = plan.payload.sourceAccountId,
                destinationAccountId = plan.payload.destinationAccountId,
                categoryId = plan.payload.categoryId,
                merchantId = plan.payload.merchantId,
                merchantProvisionalText = plan.payload.merchantProvisionalText,
                occurredAt = plan.payload.occurredAt,
                note = plan.payload.note,
                status = if (cardPurchaseDescriptionOnly) txEntity.status else plan.financialState.name,
                revision = plan.proposedRevision,
                currentRevisionId = revisionId,
                syncStatus = "PENDING",
                updatedAt = now,
            )

            movementDao.insertRevision(
                TransactionRevisionEntity(
                    userId = userId,
                    revisionId = revisionId,
                    transactionId = txEntity.id,
                    commandId = command.idempotencyKey,
                    commandType = "REVISE",
                    baseRevision = command.expectedRevision,
                    localRevision = plan.proposedRevision,
                    previousPayload = previousSnapshot,
                    newPayload = MovementRevisionSnapshotCodec.encode(updatedEntity),
                    changeReason = command.reason,
                    provenance = "LOCAL",
                    createdAt = now,
                )
            )

            for (effect in plan.effects) {
                val entryId = UUID.randomUUID().toString()
                movementDao.insertLedgerEntries(listOf(
                    LedgerEntryEntity(
                        id = entryId,
                        userId = userId,
                        transactionId = txEntity.id,
                        accountId = effect.accountId,
                        role = effect.role.name,
                        signedAmountMinor = effect.signedAmountMinor,
                        currencyCode = effect.currency,
                        createdAt = now,
                    )
                ))
                movementDao.insertLedgerEffect(
                    MovementLedgerEffectEntity(
                        userId = userId,
                        commandId = command.idempotencyKey,
                        effectOrdinal = effect.ordinal,
                        transactionId = txEntity.id,
                        revisionId = revisionId,
                        ledgerEntryId = entryId,
                        reversesCommandId = null,
                        reversesEffectOrdinal = null,
                    )
                )
                movementDao.insertLedgerAlias(
                    MovementLedgerAliasEntity(
                        userId = userId,
                        physicalEntryId = entryId,
                        commandId = command.idempotencyKey,
                        effectOrdinal = effect.ordinal,
                    )
                )
            }

            movementDao.updateTransaction(updatedEntity)

            val touchedAccounts = mutableSetOf<Pair<String, String>>()
            txEntity.sourceAccountId?.let { touchedAccounts.add(it to txEntity.currencyCode) }
            txEntity.destinationAccountId?.let { touchedAccounts.add(it to txEntity.currencyCode) }
            plan.payload.sourceAccountId?.let { touchedAccounts.add(it to plan.payload.currency) }
            plan.payload.destinationAccountId?.let { touchedAccounts.add(it to plan.payload.currency) }
            for ((accId, curr) in touchedAccounts) {
                balanceProjectionStore.rebuildBalanceFromLedger(userId, accId, curr)
            }

            // The debt outbox owns the compound command and sends its revision in the same RPC.
            if (debtPrincipalCorrection) {
                return@withTransaction MovementMutationResult.Success(buildRevisionHead(updatedEntity, hasPendingOutbox = true), isDuplicate = false)
            }

            movementDao.insertOrUpdateReceipt(
                LocalCommandReceiptEntity(
                    contractVersion = 1,
                    userId = userId,
                    idempotencyKey = command.idempotencyKey,
                    requestHash = requestHash,
                    transactionId = txEntity.id,
                    commandType = "REVISE_TRANSACTION",
                    status = "APPLIED",
                    responsePayload = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            val outboxPayload = MovementOutboxPayloadFactory.buildRevise(
                idempotencyKey = command.idempotencyKey,
                transactionId = txEntity.id,
                expectedRevision = command.expectedRevision,
                dependsOnCommandId = command.dependsOnCommandId,
                reason = command.reason,
                requestHash = requestHash,
                payload = plan.payload,
            )
            movementDao.insertOutbox(
                MovementOutboxEntity(
                    contractVersion = 1,
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    idempotencyKey = command.idempotencyKey,
                    aggregateId = txEntity.id,
                    commandType = "REVISE_TRANSACTION",
                    expectedRevision = command.expectedRevision,
                    dependsOnCommandId = command.dependsOnCommandId,
                    revisionId = revisionId,
                    payload = outboxPayload,
                    state = "PENDING",
                    attemptCount = 0,
                    nextAttemptAt = null,
                    leaseUntil = null,
                    lastErrorCode = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            val newHead = buildRevisionHead(updatedEntity, hasPendingOutbox = true)
            MovementMutationResult.Success(head = newHead, isDuplicate = false)
        }
    }

    suspend fun commitVoidAtomic(
        userId: String,
        command: MovementRevisionCommand.Void,
        requestHash: String,
    ): MovementMutationResult {
        return database.withTransaction {
            val existingReceipt = movementDao.getReceipt(userId, command.idempotencyKey)
            if (existingReceipt != null) {
                if (existingReceipt.requestHash == requestHash && existingReceipt.transactionId != null) {
                    val head = getRevisionHead(userId, existingReceipt.transactionId)
                    if (head != null) {
                        return@withTransaction MovementMutationResult.Success(head, isDuplicate = true)
                    }
                }
                return@withTransaction MovementMutationResult.Conflict(
                    current = getRevisionHead(userId, command.transactionId),
                    code = "IDEMPOTENCY_CONFLICT",
                )
            }

            val txEntity = movementDao.getTransactionById(userId, command.transactionId)
                ?: return@withTransaction MovementMutationResult.Rejected("NOT_AUTHORIZED")
            if (txEntity.cardId?.let { database.instrumentSyncDao().isCardRegistrationBlocked(userId, it) } == true) {
                return@withTransaction MovementMutationResult.Rejected("CARD_REGISTRATION_BLOCKED")
            }

            val pendingOutbox = movementDao.getPendingOutboxForTransaction(userId, txEntity.id)
            val currentHead = buildRevisionHead(txEntity, hasPendingOutbox = pendingOutbox.isNotEmpty())

            if (command.expectedRevision != currentHead.commandBaseRevision) {
                return@withTransaction MovementMutationResult.Conflict(
                    current = currentHead,
                    code = "REVISION_CONFLICT",
                )
            }

            if (currentHead.financialState == MovementFinancialState.VOIDED) {
                return@withTransaction MovementMutationResult.Success(currentHead, isDuplicate = true)
            }
            if (txEntity.operationKind in setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")) {
                val settlementEvent = database.debtDao().getSettlementEventForTransaction(userId, txEntity.id)
                    ?.takeIf { it.eventType == "PAYMENT" }
                    ?: return@withTransaction MovementMutationResult.Rejected("SETTLEMENT_EVENT_NOT_FOUND")
                return@withTransaction commitGroupedDebtSettlementVoid(
                    userId = userId,
                    command = command,
                    requestHash = requestHash,
                    selected = txEntity,
                    selectedHead = currentHead,
                    event = settlementEvent,
                )
            }

            if (txEntity.status != "VOIDED" && getRefundedAmount(userId, txEntity.id) > 0L) {
                return@withTransaction MovementMutationResult.Rejected("PURCHASE_HAS_ACTIVE_REFUNDS")
            }
            val cardVoid = txEntity.operationKind == "CARD_PURCHASE"
            val refundVoid = txEntity.operationKind == "REFUND"
            val installments = database.creditDao().getInstallmentsForTransaction(userId, txEntity.id)
            if (cardVoid && installments.any { database.creditDao().getAllocatedMinorForInstallment(userId, it.id) > 0L }) {
                return@withTransaction MovementMutationResult.Rejected("CARD_PURCHASE_HAS_PAYMENTS")
            }
            val hasSpecializedRelations = txEntity.cardId != null ||
                txEntity.installmentCount != null ||
                !txEntity.legacyKind.isNullOrBlank()
            val isLegacyStandard = txEntity.operationKind == null && !hasSpecializedRelations
            val context = MovementMaintenanceContext(
                hasSpecializedRelations = hasSpecializedRelations,
                legacyStandardVerified = isLegacyStandard,
            )

            val references = collectReferences(
                userId = userId,
                oldSourceAccountId = txEntity.sourceAccountId,
                oldDestinationAccountId = txEntity.destinationAccountId,
                oldCategoryId = txEntity.categoryId,
                oldMerchantId = txEntity.merchantId,
                newPayload = currentHead.payload,
            )

            val existingEntries = movementDao.getLedgerEntriesForTransaction(userId, txEntity.id)
            val appliedEffects = existingEntries.map { entry ->
                MovementFinancialEffect(
                    accountId = entry.accountId,
                    role = localLedgerRole(entry.role, txEntity.type, entry.accountId, txEntity.sourceAccountId),
                    signedAmountMinor = entry.signedAmountMinor,
                    currency = entry.currencyCode,
                )
            }

            if (cardVoid || refundVoid) {
                if (txEntity.status !in setOf("ACTIVE", "CONFIRMED", "REVISED")) {
                    return@withTransaction MovementMutationResult.Rejected("FINANCIAL_EVIDENCE_REQUIRED")
                }
                val expectedNet = if (cardVoid) -txEntity.amountMinor else txEntity.amountMinor
                if (existingEntries.isEmpty() || existingEntries.any { it.currencyCode != txEntity.currencyCode } ||
                    existingEntries.sumOf { it.signedAmountMinor } != expectedNet) {
                    return@withTransaction MovementMutationResult.Rejected("LEDGER_MISMATCH")
                }
            }
            val planResult = if ((cardVoid || refundVoid) && txEntity.status != "VOIDED") {
                MovementRevisionPlanningResult.Ready(MovementMutationPlan(
                    payload = currentHead.payload,
                    financialState = MovementFinancialState.VOIDED,
                    proposedRevision = currentHead.commandBaseRevision + 1L,
                    effects = existingEntries.mapIndexed { index, entry ->
                        MovementPlannedEffect(index, entry.accountId,
                            localLedgerRole(entry.role, txEntity.type, entry.accountId, txEntity.sourceAccountId),
                            Math.negateExact(entry.signedAmountMinor), entry.currencyCode)
                    },
                ))
            } else revisionPlanner.plan(
                owner = userId,
                head = currentHead,
                command = command,
                context = context,
                references = references,
                appliedEffects = appliedEffects,
            )
            val plan = when (planResult) {
                is MovementRevisionPlanningResult.Ready -> planResult.plan
                is MovementRevisionPlanningResult.AlreadyVoided -> {
                    return@withTransaction MovementMutationResult.Success(currentHead, isDuplicate = true)
                }
                is MovementRevisionPlanningResult.Rejected -> return@withTransaction MovementMutationResult.Rejected(planResult.code)
            }

            val now = System.currentTimeMillis()
            val revisionId = UUID.randomUUID().toString()
            val previousSnapshot = MovementRevisionSnapshotCodec.encode(txEntity)

            val updatedEntity = txEntity.copy(
                status = MovementFinancialState.VOIDED.name,
                revision = plan.proposedRevision,
                currentRevisionId = revisionId,
                syncStatus = "PENDING",
                updatedAt = now,
            )

            movementDao.insertRevision(
                TransactionRevisionEntity(
                    userId = userId,
                    revisionId = revisionId,
                    transactionId = txEntity.id,
                    commandId = command.idempotencyKey,
                    commandType = "VOID",
                    baseRevision = command.expectedRevision,
                    localRevision = plan.proposedRevision,
                    previousPayload = previousSnapshot,
                    newPayload = MovementRevisionSnapshotCodec.encode(updatedEntity),
                    changeReason = command.reason,
                    provenance = "LOCAL",
                    createdAt = now,
                )
            )

            for (effect in plan.effects) {
                val entryId = UUID.randomUUID().toString()
                movementDao.insertLedgerEntries(listOf(
                    LedgerEntryEntity(
                        id = entryId,
                        userId = userId,
                        transactionId = txEntity.id,
                        accountId = effect.accountId,
                        role = effect.role.name,
                        signedAmountMinor = effect.signedAmountMinor,
                        currencyCode = effect.currency,
                        createdAt = now,
                    )
                ))
                movementDao.insertLedgerEffect(
                    MovementLedgerEffectEntity(
                        userId = userId,
                        commandId = command.idempotencyKey,
                        effectOrdinal = effect.ordinal,
                        transactionId = txEntity.id,
                        revisionId = revisionId,
                        ledgerEntryId = entryId,
                        reversesCommandId = null,
                        reversesEffectOrdinal = null,
                    )
                )
                movementDao.insertLedgerAlias(
                    MovementLedgerAliasEntity(
                        userId = userId,
                        physicalEntryId = entryId,
                        commandId = command.idempotencyKey,
                        effectOrdinal = effect.ordinal,
                    )
                )
            }

            movementDao.updateTransaction(updatedEntity)
            if (cardVoid) installments.forEach {
                database.creditDao().updateInstallmentStatus(userId, it.id, "VOIDED", it.revision + 1L, now)
            }
            database.creditDao().refreshInstallmentStatuses(userId)

            val touchedAccounts = existingEntries.map { it.accountId to it.currencyCode }.toMutableSet()
            txEntity.sourceAccountId?.let { touchedAccounts.add(it to txEntity.currencyCode) }
            txEntity.destinationAccountId?.let { touchedAccounts.add(it to txEntity.currencyCode) }
            for ((accId, curr) in touchedAccounts) {
                balanceProjectionStore.rebuildBalanceFromLedger(userId, accId, curr)
            }

            movementDao.insertOrUpdateReceipt(
                LocalCommandReceiptEntity(
                    contractVersion = 1,
                    userId = userId,
                    idempotencyKey = command.idempotencyKey,
                    requestHash = requestHash,
                    transactionId = txEntity.id,
                    commandType = "VOID_TRANSACTION",
                    status = "APPLIED",
                    responsePayload = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            val outboxPayload = MovementOutboxPayloadFactory.buildVoid(
                idempotencyKey = command.idempotencyKey,
                transactionId = txEntity.id,
                expectedRevision = command.expectedRevision,
                dependsOnCommandId = command.dependsOnCommandId,
                reason = command.reason,
                requestHash = requestHash,
            )
            movementDao.insertOutbox(
                MovementOutboxEntity(
                    contractVersion = 1,
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    idempotencyKey = command.idempotencyKey,
                    aggregateId = txEntity.id,
                    commandType = "VOID_TRANSACTION",
                    expectedRevision = command.expectedRevision,
                    dependsOnCommandId = command.dependsOnCommandId,
                    revisionId = revisionId,
                    payload = outboxPayload,
                    state = "PENDING",
                    attemptCount = 0,
                    nextAttemptAt = null,
                    leaseUntil = null,
                    lastErrorCode = null,
                    createdAt = now,
                    updatedAt = now,
                )
            )

            val newHead = buildRevisionHead(updatedEntity, hasPendingOutbox = true)
            MovementMutationResult.Success(head = newHead, isDuplicate = false)
        }
    }

    suspend fun queryExpenseConsumption(
        userId: String,
        query: ExpenseConsumptionQuery,
    ): ExpenseConsumptionResult {
        val expenses = movementDao.getExpensesInPeriod(
            userId = userId,
            currencyCode = query.currency,
            fromInclusive = query.fromInclusive,
            toExclusive = query.toExclusive,
        )
        val categoryIds = query.categoryIds
        val filtered = if (categoryIds == null) expenses else expenses.filter { it.categoryId in categoryIds }
        val refundsByPurchase = if (filtered.isEmpty()) {
            emptyMap()
        } else {
            database.transactionLinkDao()
                .getValidRefundAmounts(userId, filtered.map(TransactionEntity::id))
                .associate { it.purchaseId to it.amountMinor }
        }
        val totalMinor = filtered.sumOf { expense ->
            val refunded = refundsByPurchase[expense.id] ?: 0L
            if (refunded >= expense.amountMinor) 0L else expense.amountMinor - refunded
        }
        return ExpenseConsumptionResult(totalMinor, datasetVersion = 1L)
    }

    private suspend fun commitGroupedDebtSettlementVoid(
        userId: String,
        command: MovementRevisionCommand.Void,
        requestHash: String,
        selected: TransactionEntity,
        selectedHead: MovementRevisionHead,
        event: com.kipu.app.feature.debts.data.local.DebtEventEntity,
    ): MovementMutationResult {
        val databaseDebtDao = database.debtDao()
        val transactionIds = listOfNotNull(event.transactionId, event.interestTransactionId).distinct()
        if (selected.id !in transactionIds || transactionIds.isEmpty()) {
            return MovementMutationResult.Rejected("SETTLEMENT_LINK_INVALID")
        }
        // Validate every member before writing: returning Rejected from withTransaction does not roll it back.
        val debt = databaseDebtDao.getDebt(userId, event.debtId)
            ?: return MovementMutationResult.Rejected("SETTLEMENT_DEBT_NOT_FOUND")
        data class PlannedVoid(
            val transaction: TransactionEntity,
            val command: MovementRevisionCommand.Void,
            val plan: MovementMutationPlan,
        )
        val plannedVoids = mutableListOf<PlannedVoid>()
        val transactions = transactionIds.map { id ->
            movementDao.getTransactionById(userId, id)
                ?: return MovementMutationResult.Rejected("SETTLEMENT_LINK_INVALID")
        }
        if (transactions.all { it.status == "VOIDED" }) return MovementMutationResult.Success(selectedHead, isDuplicate = true)
        if (transactions.any { it.status == "VOIDED" }) return MovementMutationResult.Rejected("SETTLEMENT_NOT_ACTIVE")
        val now = System.currentTimeMillis()
        val touchedAccounts = mutableSetOf<Pair<String, String>>()

        for (transaction in transactions) {
            val head = if (transaction.id == selected.id) selectedHead else buildRevisionHead(
                transaction,
                hasPendingOutbox = movementDao.getPendingOutboxForTransaction(userId, transaction.id).isNotEmpty(),
            )
            // Match void_debt_settlement_v1's logical effect identity on every replay/pull.
            val groupedCommandId = if (transaction.id == event.transactionId) command.idempotencyKey else {
                val digest = java.security.MessageDigest.getInstance("MD5").digest(
                    "kipu:debt-settlement-void:${command.idempotencyKey}:${transaction.id}".toByteArray(Charsets.UTF_8),
                )
                val bytes = java.nio.ByteBuffer.wrap(digest)
                UUID(bytes.long, bytes.long).toString()
            }
            val transactionCommand = command.copy(
                idempotencyKey = groupedCommandId,
                transactionId = transaction.id,
                expectedRevision = head.commandBaseRevision,
                dependsOnCommandId = null,
            )
            val references = collectReferences(
                userId = userId,
                oldSourceAccountId = transaction.sourceAccountId,
                oldDestinationAccountId = transaction.destinationAccountId,
                oldCategoryId = transaction.categoryId,
                oldMerchantId = transaction.merchantId,
                newPayload = head.payload,
            )
            val effects = movementDao.getLedgerEntriesForTransaction(userId, transaction.id).map { entry ->
                MovementFinancialEffect(
                    accountId = entry.accountId,
                    role = localLedgerRole(entry.role, transaction.type, entry.accountId, transaction.sourceAccountId),
                    signedAmountMinor = entry.signedAmountMinor,
                    currency = entry.currencyCode,
                )
            }
            val plan = when (val result = revisionPlanner.plan(
                owner = userId,
                head = head,
                command = transactionCommand,
                context = MovementMaintenanceContext(hasSpecializedRelations = false, legacyStandardVerified = false),
                references = references,
                appliedEffects = effects,
            )) {
                is MovementRevisionPlanningResult.Ready -> result.plan
                is MovementRevisionPlanningResult.AlreadyVoided -> continue
                is MovementRevisionPlanningResult.Rejected -> return MovementMutationResult.Rejected(result.code)
            }
            plannedVoids += PlannedVoid(transaction, transactionCommand, plan)
        }
        if (plannedVoids.isEmpty()) return MovementMutationResult.Success(selectedHead, isDuplicate = true)
        for ((transaction, transactionCommand, plan) in plannedVoids) {
            val groupedCommandId = transactionCommand.idempotencyKey
            val revisionId = UUID.randomUUID().toString()
            val updated = transaction.copy(
                status = MovementFinancialState.VOIDED.name,
                revision = plan.proposedRevision,
                currentRevisionId = revisionId,
                syncStatus = "PENDING",
                updatedAt = now,
            )
            movementDao.insertRevision(
                TransactionRevisionEntity(
                    userId = userId,
                    revisionId = revisionId,
                    transactionId = transaction.id,
                    commandId = groupedCommandId,
                    commandType = "VOID",
                    baseRevision = transactionCommand.expectedRevision,
                    localRevision = plan.proposedRevision,
                    previousPayload = MovementRevisionSnapshotCodec.encode(transaction),
                    newPayload = MovementRevisionSnapshotCodec.encode(updated),
                    changeReason = command.reason,
                    provenance = "LOCAL",
                    createdAt = now,
                ),
            )
            for ((effectOrdinal, effect) in plan.effects.withIndex()) {
                val entryId = UUID.randomUUID().toString()
                movementDao.insertLedgerEntries(listOf(
                    LedgerEntryEntity(
                        id = entryId,
                        userId = userId,
                        transactionId = transaction.id,
                        accountId = effect.accountId,
                        role = effect.role.name,
                        signedAmountMinor = effect.signedAmountMinor,
                        currencyCode = effect.currency,
                        createdAt = now,
                    ),
                ))
                movementDao.insertLedgerEffect(
                    MovementLedgerEffectEntity(
                        userId = userId,
                        commandId = groupedCommandId,
                        effectOrdinal = effectOrdinal,
                        transactionId = transaction.id,
                        revisionId = revisionId,
                        ledgerEntryId = entryId,
                        reversesCommandId = null,
                        reversesEffectOrdinal = null,
                    ),
                )
                movementDao.insertLedgerAlias(
                    MovementLedgerAliasEntity(
                        userId = userId,
                        physicalEntryId = entryId,
                        commandId = groupedCommandId,
                        effectOrdinal = effectOrdinal,
                    ),
                )
                touchedAccounts += effect.accountId to effect.currency
            }
            movementDao.updateTransaction(updated)
        }

        val updatedSelected = movementDao.getTransactionById(userId, selected.id)
            ?: return MovementMutationResult.Rejected("SETTLEMENT_LINK_INVALID")
        for ((accountId, currency) in touchedAccounts) {
            balanceProjectionStore.rebuildBalanceFromLedger(userId, accountId, currency)
        }
        database.financialMovementDao().updateOperationStatus(userId, requireNotNull(event.transactionId), "VOIDED")

        val events = databaseDebtDao.getEvents(userId, event.debtId)
        var debtDelta = 0L
        for (debtEvent in events) {
            val linked = debtEvent.transactionId?.let { movementDao.getTransactionById(userId, it) }
            if (debtEvent.transactionId == null || linked?.status != "VOIDED") {
                debtDelta = Math.addExact(debtDelta, debtEvent.principalDeltaMinor
                    ?: if (debtEvent.eventType == "PAYMENT") -debtEvent.amountMinor else 0L)
            }
        }
        val remaining = Math.addExact(debt.totalMinor, debtDelta).coerceAtLeast(0L)
        databaseDebtDao.updateDebt(
            debt.copy(
                status = if (remaining == 0L) "SETTLED" else "ACTIVE",
                revision = debt.revision + 1,
                syncState = "PENDING",
                updatedAt = now,
            ),
        )
        for (installment in databaseDebtDao.getInstallments(userId, event.debtId).filter { it.id == event.installmentId }) {
            var paid = 0L
            for (debtEvent in events) {
                if (debtEvent.installmentId != installment.id || debtEvent.eventType != "PAYMENT") continue
                val linked = debtEvent.transactionId?.let { movementDao.getTransactionById(userId, it) }
                if (debtEvent.transactionId == null || linked?.status != "VOIDED") {
                    paid = Math.addExact(paid, debtEvent.principalDeltaMinor?.let { Math.negateExact(it).coerceAtLeast(0L) }
                        ?: debtEvent.amountMinor).coerceAtMost(installment.amountMinor)
                }
            }
            databaseDebtDao.upsertInstallment(
                installment.copy(
                    status = when {
                        paid >= installment.amountMinor -> "PAID"
                        paid > 0L -> "PARTIAL"
                        else -> "PENDING"
                    },
                    revision = installment.revision + 1,
                    updatedAt = now,
                ),
            )
        }

        movementDao.insertOrUpdateReceipt(
            LocalCommandReceiptEntity(
                contractVersion = 1,
                userId = userId,
                idempotencyKey = command.idempotencyKey,
                requestHash = requestHash,
                transactionId = selected.id,
                status = "APPLIED",
                responsePayload = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        movementDao.insertOutbox(
            MovementOutboxEntity(
                contractVersion = 1,
                id = UUID.randomUUID().toString(),
                userId = userId,
                idempotencyKey = command.idempotencyKey,
                aggregateId = selected.id,
                commandType = "VOID_TRANSACTION",
                expectedRevision = command.expectedRevision,
                dependsOnCommandId = command.dependsOnCommandId,
                payload = MovementOutboxPayloadFactory.buildVoid(
                    idempotencyKey = command.idempotencyKey,
                    transactionId = selected.id,
                    expectedRevision = command.expectedRevision,
                    dependsOnCommandId = command.dependsOnCommandId,
                    reason = command.reason,
                    requestHash = requestHash,
                ),
                state = "PENDING",
                attemptCount = 0,
                nextAttemptAt = null,
                leaseUntil = null,
                lastErrorCode = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return MovementMutationResult.Success(buildRevisionHead(updatedSelected, hasPendingOutbox = true), isDuplicate = false)
    }

    suspend fun getConflictProposals(userId: String, transactionId: String): List<MovementConflictProposalEntity> {
        return movementDao.getConflictProposals(userId, transactionId)
    }

    private suspend fun withOutboxStatus(tx: TransactionEntity): TransactionEntity =
        if (movementDao.getAllOutboxForTransaction(tx.userId, tx.id).any { it.state == "FAILED_PERMANENT" })
            tx.copy(syncStatus = "FAILED_PERMANENT") else tx

    suspend fun discardRejectedMovement(userId: String, transactionId: String): Boolean =
        MovementRejectionResolver(database, movementDao).discardTerminal(userId, transactionId)

    private suspend fun proposalBranch(
        userId: String, proposal: MovementConflictProposalEntity,
    ): List<MovementOutboxEntity> {
        val commands = movementDao.getAllOutboxForTransaction(userId, proposal.transactionId)
        val keys = mutableSetOf(proposal.commandId)
        do {
            val added = keys.addAll(commands.filter { it.dependsOnCommandId?.let(keys::contains) == true }
                .map { it.idempotencyKey })
        } while (added)
        return commands.filter {
            it.idempotencyKey in keys && it.state !in setOf("SYNCED", "DISCARDED")
        }
    }

    private suspend fun retireProposalBranch(branch: List<MovementOutboxEntity>, reason: String) {
        val now = System.currentTimeMillis()
        // Reconcile descendants first so their saved receipt can be handed back to the parent.
        branch.asReversed().forEach { command ->
            reconcileRejectedLineItems(database, command)
            movementDao.updateOutboxResult(command.userId, command.id, "DISCARDED", null, reason, now)
            movementDao.updateCommandReceiptStatus(command.userId, command.idempotencyKey, "REJECTED", now)
        }
    }

    suspend fun discardProposal(userId: String, proposalId: String): Boolean = database.withTransaction {
        val proposal = movementDao.getConflictProposalById(userId, proposalId) ?: return@withTransaction false
        if (proposal.resolution != "UNRESOLVED") return@withTransaction false
        val branch = proposalBranch(userId, proposal)
        if (branch.any { it.state == "IN_FLIGHT" }) return@withTransaction false
        val hasSkippedHead = branch.any { movementDao.getReceipt(userId, it.idempotencyKey)?.let(::skippedRemoteSequence) != null }
        if (hasSkippedHead) {
            // Mark the receipts before rewinding, so an already downloaded suffix cannot leap over this replay.
            retireProposalBranch(branch, "PROPOSAL_DISCARDED")
            branch.forEach { movementDao.rewindSkippedDebtOpening(userId, it.idempotencyKey) }
            movementDao.updateTransactionSyncStatus(userId, proposal.transactionId, "CONFLICT")
        } else {
            val terminal = branch.firstOrNull { it.idempotencyKey == proposal.commandId && it.state == "CONFLICT" }
            if (terminal != null && !discardLocal(userId, terminal.id)) return@withTransaction false
            if (terminal == null) {
                val tx = movementDao.getTransactionById(userId, proposal.transactionId) ?: return@withTransaction false
                if (branch.isNotEmpty() && !hasAuthoritativeHead(tx)) return@withTransaction false
                retireProposalBranch(branch, "PROPOSAL_DISCARDED")
            }
        }
        movementDao.updateConflictProposalResolution(userId, proposalId, "DISCARDED")
        true
    }

    private suspend fun hasAuthoritativeHead(tx: TransactionEntity): Boolean {
        if (tx.syncStatus != "SYNCED" || tx.acknowledgedRevision != tx.revision) return false
        val official = tx.currentRevisionId?.let { movementDao.getRevision(tx.userId, it) } ?: return false
        return official.provenance == "REMOTE" && official.localRevision == tx.revision
    }

    private class RedoAborted(val result: MovementMutationResult) : RuntimeException()

    suspend fun redoProposal(userId: String, proposalId: String, newIdempotencyKey: String): MovementMutationResult =
        try {
            database.withTransaction {
                val proposal = movementDao.getConflictProposalById(userId, proposalId)
                    ?.takeIf { it.resolution == "UNRESOLVED" }
                    ?: return@withTransaction MovementMutationResult.Rejected("PROPOSAL_NOT_FOUND")
                val tx = movementDao.getTransactionById(userId, proposal.transactionId)
                    ?: return@withTransaction MovementMutationResult.Rejected("NOT_AUTHORIZED")
                if (tx.status == "VOIDED") return@withTransaction MovementMutationResult.Rejected("ALREADY_VOIDED_FOR_EDIT")
                val branch = proposalBranch(userId, proposal)
                val retiredIds = branch.mapTo(mutableSetOf()) { it.id }
                if (!hasAuthoritativeHead(tx) || branch.any { it.state == "IN_FLIGHT" } ||
                    movementDao.getPendingOutboxForTransaction(userId, tx.id).any { it.id !in retiredIds }
                ) return@withTransaction MovementMutationResult.Rejected("AUTHORITATIVE_HEAD_REQUIRED")

                val payload = try {
                    val dto = kotlinx.serialization.json.Json.decodeFromString<com.kipu.app.feature.movements.data.remote.ReviseOrVoidTransactionRequestDto>(proposal.proposedSnapshot)
                    dto.revisedPayload?.let {
                        MovementRevisionPayload(
                            type = MovementType.valueOf(it.type),
                            operationKind = it.operationKind,
                            amountMinor = it.amountMinor,
                            currency = it.currencyCode,
                            sourceAccountId = it.sourceAccountId,
                            destinationAccountId = it.destinationAccountId,
                            categoryId = it.categoryId,
                            merchantId = it.merchantId,
                            merchantProvisionalText = it.merchantProvisionalText,
                            occurredAt = java.time.Instant.parse(it.occurredAt).toEpochMilli(),
                            note = it.note,
                        )
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) { null }
                    ?: return@withTransaction MovementMutationResult.Rejected("INVALID_PROPOSAL_SNAPSHOT")

                retireProposalBranch(branch, "PROPOSAL_REPLACED")
                val command = MovementRevisionCommand.Revise(
                    idempotencyKey = newIdempotencyKey,
                    transactionId = tx.id,
                    expectedRevision = tx.revision,
                    payload = payload,
                    reason = "Redo proposal $proposalId",
                )
                val result = commitRevisionAtomic(
                    userId, command,
                    com.kipu.app.feature.movements.domain.MovementRevisionRequestHasher().computeHash(command),
                )
                if (result !is MovementMutationResult.Success || result.isDuplicate) throw RedoAborted(result)
                movementDao.updateConflictProposalResolution(userId, proposalId, "RESOLVED_REDO")
                result
            }
        } catch (aborted: RedoAborted) {
            aborted.result
        }

    private suspend fun isPlanLockedCategory(
        userId: String,
        category: com.kipu.app.feature.categories.data.local.CategoryEntity,
    ): Boolean {
        val root = category.parentId?.let { database.categoryDao().getCategoryById(it) } ?: category
        if (root.parentId != null || root.origin != "CUSTOM" || root.userId != userId) return false
        val activeRoots = database.categoryDao().getCategoriesForUser(userId)
            .filter { it.userId == userId && it.parentId == null && it.origin == "CUSTOM" && it.isActive }
        val selected = database.planQuotaSelectionDao()
            .getSelectedResourceIds(userId, QuotaGroup.CUSTOM_CATEGORIES.name)
        val cache = database.featureAccessCacheDao().get(UUID.fromString(userId))
        val premiumVerified = entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
        val rootsOfType = activeRoots.filter { it.categoryType == root.categoryType }
        val quota = quotaPolicy.evaluate(
            group = QuotaGroup.CUSTOM_CATEGORIES,
            activeResourceIds = rootsOfType.map { it.id },
            selectedResourceIds = selected,
            limits = FreePlanLimits(),
            premiumVerified = premiumVerified,
        )
        return root.id in quota.planLockedResourceIds
    }

    private suspend fun isPlanLockedInstrument(userId: String, accountId: String): Boolean {
        val account = database.accountDao().getById(userId, accountId) ?: return false
        if (account.type == "CASH" || account.type == AccountType.TRANSPORT_CARD.name) return false
        val groups = instrumentQuotaGroups(database.accountDao().getActiveComputable(userId), database.cardDao().getActive(userId))
        val activeIds = groups.values.toSet()
        val selected = database.planQuotaSelectionDao()
            .getSelectedResourceIds(userId, QuotaGroup.INSTRUMENTS.name)
        val cache = database.featureAccessCacheDao().get(UUID.fromString(userId))
        val premiumVerified = entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
        return (groups[accountId] ?: accountId) in quotaPolicy.evaluate(
            group = QuotaGroup.INSTRUMENTS,
            activeResourceIds = activeIds,
            selectedResourceIds = selected.map { groups[it] ?: it },
            limits = FreePlanLimits(),
            premiumVerified = premiumVerified,
        ).planLockedResourceIds
    }
}

private val DEBT_SETTLEMENT_KINDS = setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")

private fun TransactionEntity.isLocallyRefundEligible(): Boolean {
    if (statementHistorical || type != MovementType.EXPENSE.name ||
        syncStatus in setOf(MovementSyncStatus.CONFLICT.name, MovementSyncStatus.FAILED_PERMANENT.name) ||
        status !in setOf(TransactionStatus.ACTIVE.name, TransactionStatus.CONFIRMED.name, TransactionStatus.REVISED.name)
    ) return false
    return when (operationKind?.uppercase()) {
        "CARD_PURCHASE" -> cardId != null && sourceAccountId == null && destinationAccountId == null &&
            installmentCount in 1..36 && legacyKind == null
        else -> false
    }
}
