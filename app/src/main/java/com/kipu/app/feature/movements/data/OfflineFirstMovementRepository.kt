package com.kipu.app.feature.movements.data

import com.kipu.app.core.logging.SecureLog
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.accounts.data.local.CardDao
import com.kipu.app.feature.categories.data.local.CategoryDao
import com.kipu.app.feature.categories.data.local.MerchantCatalogDao
import com.kipu.app.feature.debts.data.sync.DebtSyncScheduler
import com.kipu.app.feature.debts.data.sync.NoOpDebtSyncScheduler
import com.kipu.app.feature.movements.data.local.BalanceProjectionStore
import com.kipu.app.feature.movements.data.local.DebtMovementMetadataRow
import com.kipu.app.feature.movements.data.local.MovementLocalDataSource
import com.kipu.app.feature.movements.data.local.TransactionEntity
import com.kipu.app.feature.movements.data.local.toDomain
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.data.local.MovementQuerySqlBuilder
import com.kipu.app.feature.movements.domain.ExpenseConsumptionRepository
import com.kipu.app.feature.movements.domain.MovementHistoryQueryRepository
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import com.kipu.app.feature.movements.domain.MovementRevisionRequestHasher
import com.kipu.app.feature.movements.domain.ExpenseConsumptionChangeListener
import com.kipu.app.feature.movements.domain.NoOpExpenseConsumptionChangeListener
import com.kipu.app.feature.movements.domain.TransactionRequestHasher
import com.kipu.app.feature.movements.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.math.BigInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OfflineFirstMovementRepository @Inject constructor(
    private val localDataSource: MovementLocalDataSource,
    private val balanceProjectionStore: BalanceProjectionStore,
    private val hasher: TransactionRequestHasher,
    private val revisionHasher: MovementRevisionRequestHasher,
    private val syncScheduler: MovementSyncScheduler,
    private val accountDao: AccountDao,
    private val cardDao: CardDao,
    private val categoryDao: CategoryDao,
    private val merchantDao: MerchantCatalogDao,
    private val debtSyncScheduler: DebtSyncScheduler = NoOpDebtSyncScheduler,
    private val expenseChangeListener: ExpenseConsumptionChangeListener = NoOpExpenseConsumptionChangeListener,
) : MovementRepository, MovementMaintenanceRepository, MovementRefundRepository, ExpenseConsumptionRepository, MovementHistoryQueryRepository {

    override suspend fun retryFailed(userId: String, commandId: String): Boolean {
        val changed = localDataSource.retryFailed(userId, commandId)
        if (changed) syncScheduler.scheduleSync(userId)
        return changed
    }

    override suspend fun discardLocal(userId: String, commandId: String): Boolean {
        val changed = localDataSource.discardLocal(userId, commandId)
        if (changed) syncScheduler.scheduleSync(userId)
        return changed
    }

    override fun observeTransactions(userId: String): Flow<List<TransactionItem>> =
        observeItems(userId, localDataSource.observeTransactions(userId))

    override fun observeRecentTransactions(userId: String, limit: Int): Flow<List<TransactionItem>> =
        observeItems(userId, localDataSource.observeRecentTransactions(userId, limit))

    private fun observeItems(userId: String, transactions: Flow<List<TransactionEntity>>): Flow<List<TransactionItem>> =
        combine(
            transactions,
            categoryDao.observePresentationsForUser(userId),
            merchantDao.observeMerchants(userId),
            accountDao.observeAll(userId, includeDeleted = true),
            cardDao.observeAll(userId, includeDeleted = true),
        ) { entities, presentations, merchants, accounts, cards ->
            val categoriesById = presentations.associateBy { it.categoryId }
            val merchantsById = merchants.associateBy { it.id }
            val accountsById = accounts.associateBy { it.id }
            val cardsById = cards.associateBy { it.id }
            val voidBlockCodes = localDataSource.getVoidBlockCodes(userId, entities)
            val debtMetadata = loadDebtMetadata(userId, entities)
            entities.mapNotNull { entity ->
                buildTransactionItem(userId, entity, categoriesById, merchantsById, accountsById, cardsById, voidBlockCodes[entity.id], debtMetadata[entity.id])
            }
        }

    override suspend fun getTransactionById(userId: String, transactionId: String): Transaction? {
        return localDataSource.getTransactionById(userId, transactionId)?.let {
            it.toDomain()
        }
    }

    override suspend fun findRegistrationReplay(command: RegisterTransactionCommand): RegisterTransactionResult? =
        localDataSource.findRegistrationReplay(command, hasher.computeHash(command))

    override suspend fun registerTransaction(command: RegisterTransactionCommand): RegisterTransactionResult {
        val requestHash = hasher.computeHash(command)
        val result = localDataSource.commitTransactionAtomic(command, requestHash)
        if (result is RegisterTransactionResult.Success && !result.isDuplicate) {
            syncScheduler.scheduleSync(command.userId)
            if (command.type == MovementType.EXPENSE) {
                expenseChangeListener.onExpenseConsumptionChanged(command.userId)
            }
        }
        return result
    }

    override suspend fun getPurchaseTransaction(userId: String, transactionId: String): Transaction? =
        localDataSource.getPurchaseTransaction(userId, transactionId)

    override suspend fun getRefundedAmount(userId: String, purchaseTransactionId: String): Long =
        localDataSource.getRefundedAmount(userId, purchaseTransactionId)

    override suspend fun findRefundReplay(
        userId: String,
        idempotencyKey: String,
        requestHash: String,
    ): RefundTransactionResult? = localDataSource.findRefundReplay(userId, idempotencyKey, requestHash)

    override suspend fun commitRefundAtomic(
        command: RefundTransactionCommand,
        requestHash: String,
        refund: Transaction,
    ): RefundTransactionResult {
        val result = localDataSource.commitRefundAtomic(command, requestHash, refund)
        if (result is RefundTransactionResult.Success && !result.isDuplicate) {
            syncScheduler.scheduleSync(command.userId)
            expenseChangeListener.onExpenseConsumptionChanged(command.userId)
        }
        return result
    }

    override suspend fun getRefundRejection(userId: String, refundTransactionId: String): String? =
        localDataSource.getRefundRejection(userId, refundTransactionId)

    override suspend fun voidRejectedRefund(userId: String, refundTransactionId: String): RefundTransactionResult {
        val result = localDataSource.voidRejectedRefund(userId, refundTransactionId)
        if (result is RefundTransactionResult.Success && !result.isDuplicate) {
            expenseChangeListener.onExpenseConsumptionChanged(userId)
        }
        if (result is RefundTransactionResult.Success) syncScheduler.scheduleSync(userId)
        return result
    }

    override suspend fun findSimilarTransactions(
        userId: String,
        sourceAccountId: String,
        type: MovementType,
        amountMinor: Long,
        currency: String,
        occurredAt: Long,
        windowMillis: Long,
    ): List<Transaction> {
        val entities = localDataSource.findSimilarTransactions(
            userId = userId,
            sourceAccountId = sourceAccountId,
            type = type,
            amountMinor = amountMinor,
            currency = currency,
            occurredAt = occurredAt,
            windowMillis = windowMillis,
        )
        return entities.map { it.toDomain() }
    }

    override fun observeBalance(userId: String, accountId: String): Flow<Long?> {
        return balanceProjectionStore.observeBalance(userId, accountId)
    }

    override suspend fun getRevisionHead(userId: String, transactionId: String): MovementRevisionHead? {
        return localDataSource.getRevisionHead(userId, transactionId)
    }

    override suspend fun getRevisionAudit(userId: String, transactionId: String): List<MovementRevisionAudit> =
        localDataSource.getRevisionAudit(userId, transactionId)

    override suspend fun revise(userId: String, command: MovementRevisionCommand.Revise): MovementMutationResult {
        val previousHead = localDataSource.getRevisionHead(userId, command.transactionId)
        val requestHash = revisionHasher.computeHash(command)
        val result = localDataSource.commitRevisionAtomic(userId, command, requestHash)
        if (result is MovementMutationResult.Success && !result.isDuplicate) {
            syncScheduler.scheduleSync(userId)
            if (previousHead?.payload?.affectsBudgetConsumption() == true || result.head.payload.affectsBudgetConsumption()) {
                expenseChangeListener.onExpenseConsumptionChanged(userId)
            }
        }
        return result
    }

    override suspend fun void(userId: String, command: MovementRevisionCommand.Void): MovementMutationResult {
        val requestHash = revisionHasher.computeHash(command)
        val target = localDataSource.getTransactionById(userId, command.transactionId)
        val isDebtSettlement = (target?.operationKind ?: target?.legacyKind) in setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")
        val result = localDataSource.commitVoidAtomic(userId, command, requestHash)
        if (result is MovementMutationResult.Success && !result.isDuplicate) {
            syncScheduler.scheduleSync(userId)
            if (target?.type == MovementType.EXPENSE.name || target?.operationKind.equals("REFUND", ignoreCase = true) ||
                target?.legacyKind.equals("REFUND", ignoreCase = true)
            ) {
                expenseChangeListener.onExpenseConsumptionChanged(userId)
            }
            if (isDebtSettlement) debtSyncScheduler.schedule(userId)
        }
        return result
    }

    override suspend fun queryConsumption(userId: String, query: ExpenseConsumptionQuery): ExpenseConsumptionResult {
        return localDataSource.queryExpenseConsumption(userId, query)
    }

    override suspend fun getConflictProposals(userId: String, transactionId: String): List<com.kipu.app.feature.movements.data.local.MovementConflictProposalEntity> {
        return localDataSource.getConflictProposals(userId, transactionId)
    }

    override suspend fun discardRejectedMovement(userId: String, transactionId: String): Boolean =
        localDataSource.discardRejectedMovement(userId, transactionId)

    override suspend fun discardProposal(userId: String, proposalId: String): Boolean {
        val discarded = localDataSource.discardProposal(userId, proposalId)
        if (discarded) syncScheduler.scheduleSync(userId)
        return discarded
    }

    override suspend fun redoProposal(userId: String, proposalId: String, newIdempotencyKey: String): MovementMutationResult {
        val result = localDataSource.redoProposal(userId, proposalId, newIdempotencyKey)
        if (result is MovementMutationResult.Success) {
            syncScheduler.scheduleSync(userId)
            if (result.head.payload.affectsBudgetConsumption()) {
                expenseChangeListener.onExpenseConsumptionChanged(userId)
            }
        }
        if (result is MovementMutationResult.Rejected && result.code == "AUTHORITATIVE_HEAD_REQUIRED") {
            syncScheduler.scheduleSync(userId)
        }
        return result
    }

    override suspend fun queryHistory(userId: String, query: MovementHistoryQuery): MovementHistoryPage {
        val sqliteQuery = MovementQuerySqlBuilder.build(userId, query)
        val entities = localDataSource.queryTransactions(sqliteQuery)
        val hasMore = entities.size > query.limit
        val pageEntities = if (hasMore) entities.take(query.limit) else entities
        val items = mapEntitiesToItems(userId, pageEntities)

        val nextCursor = if (hasMore && pageEntities.isNotEmpty()) {
            val last = pageEntities.last()
            MovementHistoryCursor(occurredAt = last.occurredAt, transactionId = last.id)
        } else {
            null
        }

        return MovementHistoryPage(
            items = items,
            nextCursor = nextCursor,
            hasMore = hasMore,
            accessDecision = MovementHistoryAccessDecision.Allowed,
            fallbackUsed = false,
        )
    }

    override suspend fun getHistorySummary(userId: String, query: MovementHistoryQuery): MovementHistorySummary {
        val unpagedQuery = query.copy(cursor = null)
        val totalCount = localDataSource.queryHistoryCount(MovementQuerySqlBuilder.buildCount(userId, unpagedQuery))
        val netByCurrency = localDataSource.queryHistoryNetFlows(MovementQuerySqlBuilder.buildNetFlow(userId, unpagedQuery))
            .associate { it.currencyCode to BigInteger.valueOf(it.netAmountMinor) }
        return MovementHistorySummary(
            totalCount = totalCount,
            netByCurrency = netByCurrency,
            mostUsedAccountId = localDataSource.getMostUsedSourceAccountId(userId),
        )
    }

    override fun observeHistoryInvalidations(): Flow<Unit> = localDataSource.observeHistoryInvalidations()

    override suspend fun getHistoryItemById(userId: String, transactionId: String): TransactionItem? {
        return localDataSource.getHistoryTransactionById(userId, transactionId)?.let { entity ->
            mapEntitiesToItems(userId, listOf(entity)).singleOrNull()
        }
    }

    private suspend fun mapEntitiesToItems(userId: String, entities: List<TransactionEntity>): List<TransactionItem> {
        if (entities.isEmpty()) return emptyList()
        val presentations = categoryDao.observePresentationsForUser(userId).first().associateBy { it.categoryId }
        val merchants = merchantDao.observeMerchants(userId).first().associateBy { it.id }
        val accounts = accountDao.observeAll(userId, includeDeleted = true).first().associateBy { it.id }
        val cards = cardDao.observeAll(userId, includeDeleted = true).first().associateBy { it.id }
        val voidBlockCodes = localDataSource.getVoidBlockCodes(userId, entities)
        val debtMetadata = loadDebtMetadata(userId, entities)
        return entities.mapNotNull { entity ->
            buildTransactionItem(userId, entity, presentations, merchants, accounts, cards, voidBlockCodes[entity.id], debtMetadata[entity.id])
        }
    }

    private suspend fun loadDebtMetadata(
        userId: String,
        entities: List<TransactionEntity>,
    ): Map<String, DebtMovementMetadataRow> {
        val debtRows = entities.filter {
            it.operationKind in DEBT_SETTLEMENT_KINDS || it.legacyKind in DEBT_SETTLEMENT_KINDS
        }
        if (debtRows.isEmpty()) return emptyMap()
        return localDataSource.getDebtMovementMetadata(userId, debtRows)
    }

    private suspend fun buildTransactionItem(
        userId: String,
        entity: TransactionEntity,
        categoriesById: Map<String, com.kipu.app.feature.categories.data.local.CategoryPresentationEntity>,
        merchantsById: Map<String, com.kipu.app.feature.categories.data.local.MerchantCatalogEntity>,
        accountsById: Map<String, com.kipu.app.feature.accounts.data.local.AccountEntity>,
        cardsById: Map<String, com.kipu.app.feature.accounts.data.local.CardEntity>,
        voidBlockCode: String?,
        debtMetadata: DebtMovementMetadataRow? = null,
    ): TransactionItem? = try {
        val domain = entity.toDomain()
        val sourceAlias = domain.sourceAccountId?.let { accountsById[it]?.alias }
        val destAlias = domain.destinationAccountId?.let { accountsById[it]?.alias }
        val card = domain.cardId?.let(cardsById::get)
        val category = domain.categoryId?.let(categoriesById::get)
        val merchant = domain.merchantId?.let(merchantsById::get)
        TransactionItem(
            transaction = domain,
            voidBlockCode = voidBlockCode,
            sourceAccountAlias = sourceAlias,
            destinationAccountAlias = destAlias,
            cardAlias = card?.alias,
            cardLastFourDigits = card?.lastFourDigits,
            debtCounterpartyName = debtMetadata?.counterpartyName,
            debtInstallmentNumber = debtMetadata?.installmentNumber,
            categoryName = category?.name,
            categoryIcon = category?.icon,
            merchantName = domain.merchantProvisionalText ?: merchant?.name,
            merchantLogoKey = merchant?.logoKey,
            merchantLogoUrl = merchant?.logoPath?.let {
                com.kipu.app.core.storage.data.MerchantLogoUrlResolver.resolve(
                    com.kipu.app.BuildConfig.SUPABASE_URL,
                    it,
                )
            },
            merchantLogoDarkUrl = merchant?.logoDarkPath?.let {
                com.kipu.app.core.storage.data.MerchantLogoUrlResolver.resolve(
                    com.kipu.app.BuildConfig.SUPABASE_URL,
                    it,
                )
            },
            merchantBrandColor = merchant?.brandColor,
        )
    } catch (_: IllegalArgumentException) {
        // No row identifiers, amounts, notes, or exception messages in financial logs.
        SecureLog.w("MovementRepository", "Skipping history row: invalid domain representation")
        null
    }
}

private val DEBT_SETTLEMENT_KINDS = setOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")

private fun MovementRevisionPayload.affectsBudgetConsumption(): Boolean =
    type == MovementType.EXPENSE || operationKind.equals("REFUND", ignoreCase = true)
