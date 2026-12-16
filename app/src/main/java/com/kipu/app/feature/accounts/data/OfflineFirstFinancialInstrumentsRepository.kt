package com.kipu.app.feature.accounts.data

import com.kipu.app.feature.accounts.domain.creditOperationLimitError
import com.kipu.app.feature.accounts.domain.model.stableCreditTransactionId
import androidx.room.withTransaction
import com.kipu.app.core.logging.SecureLog
import kotlinx.coroutines.CancellationException
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.feature.accounts.domain.CreditPaymentAllocator
import com.kipu.app.feature.accounts.domain.DuePrincipalInstallment
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.FinancialMovement
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.finance.domain.model.MovementKind
import com.kipu.app.core.finance.domain.model.MovementStatus
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.finance.domain.BillingCycleConfiguration
import com.kipu.app.core.finance.domain.CycleDateBasis
import com.kipu.app.core.finance.domain.InstallmentCalculator
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.accounts.data.local.instrumentQuotaGroups
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.data.local.CardDao
import com.kipu.app.feature.accounts.data.local.CardEntity
import com.kipu.app.feature.accounts.data.local.FinancialMovementDao
import com.kipu.app.feature.accounts.data.local.FinancialMovementEntity
import com.kipu.app.feature.accounts.data.local.InstrumentSyncDao
import com.kipu.app.feature.accounts.data.local.InstrumentSyncOutboxEntity
import com.kipu.app.feature.accounts.data.remote.CreateAccountRequestDto
import com.kipu.app.feature.accounts.data.remote.CreditCommandRequestDto
import com.kipu.app.feature.accounts.data.remote.STATEMENT_CREDIT_CONTRACT_VERSION
import com.kipu.app.feature.accounts.data.remote.CreditTransactionCommandDto
import com.kipu.app.feature.accounts.data.remote.FinancialApiResponse
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.accounts.data.remote.DeleteInstrumentRequestDto
import com.kipu.app.feature.accounts.data.local.InstrumentDeletion
import com.kipu.app.feature.accounts.domain.DeleteOutcome
import com.kipu.app.feature.accounts.data.remote.RecordOpeningAdjustmentRequestDto
import com.kipu.app.feature.accounts.data.remote.RegisterCardRequestDto
import com.kipu.app.feature.accounts.data.remote.PersonalTeaCardCommandDto
import com.kipu.app.feature.accounts.data.remote.UpdatePersonalTeaRequestDto
import com.kipu.app.feature.accounts.data.remote.CreditCardTermsCommandDto
import com.kipu.app.feature.accounts.data.remote.UpdateCreditCardTermsRequestDto
import com.kipu.app.feature.accounts.data.remote.SetArchivedRequestDto
import com.kipu.app.feature.accounts.data.remote.UpdateAppearanceRequestDto
import com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.requireValidAccountMetadata
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.PurchaseTerms
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import com.kipu.app.feature.accounts.data.local.openingDateInLima
import com.kipu.app.feature.accounts.domain.model.CardInstallment
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CardPreset
import com.kipu.app.feature.accounts.domain.model.CardMovementDisplay
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditLiabilityAccountIds
import com.kipu.app.feature.accounts.domain.model.CreditProductReference
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.plans.domain.PlanQuotaPolicy
import com.kipu.app.feature.plans.data.entitlement.DenyUnverifiedEntitlementEvaluator
import com.kipu.app.feature.plans.data.entitlement.EffectiveEntitlementEvaluator
import com.kipu.app.feature.plans.data.entitlement.offlineEntitlementRefreshTicker
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import com.kipu.app.feature.plans.domain.model.QuotaGroup
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
private val DIGITAL_WALLET_CHANNELS = setOf("YAPE", "PLIN")

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class OfflineFirstFinancialInstrumentsRepository @Inject constructor(
    private val database: KipuDatabase,
    private val financialApi: FinancialInstrumentsApi,
    private val accountDao: AccountDao,
    private val cardDao: CardDao,
    private val movementDao: FinancialMovementDao,
    private val syncDao: InstrumentSyncDao,
    private val sessionCoordinator: SessionCoordinator,
    private val syncScheduler: InstrumentSyncScheduler,
    private val quotaPolicy: PlanQuotaPolicy = PlanQuotaPolicy(),
    private val planQuotaSyncScheduler: com.kipu.app.feature.plans.data.sync.PlanQuotaSyncScheduler? = null,
    private val entitlementEvaluator: EffectiveEntitlementEvaluator = DenyUnverifiedEntitlementEvaluator,
) : FinancialInstrumentsRepository {

    override fun observeEffectiveOpeningMinor(userId: String, accountId: String): Flow<Long?> =
        movementDao.observeEffectiveOpeningMinor(userId, accountId)

    override suspend fun retryFailed(userId: String, commandId: String): Boolean {
        if (currentUserId() != userId) return false
        val changed = database.withTransaction {
            val cmd = syncDao.getByOperationId(userId, commandId) ?: return@withTransaction false
            if (!com.kipu.app.core.sync.OutboxPolicy.canRetry(cmd.state)) return@withTransaction false
            syncDao.updateState(userId, commandId, "PENDING", null, null, System.currentTimeMillis() * 1_000L)
            true
        }
        if (changed) scheduleSyncBestEffort(userId)
        return changed
    }

    override suspend fun discardLocal(userId: String, commandId: String): Boolean {
        if (currentUserId() != userId) return false
        val changed = database.withTransaction {
            if (currentUserId() != userId) return@withTransaction false
            val cmd = syncDao.getByOperationId(userId, commandId) ?: return@withTransaction false
            if (!com.kipu.app.core.sync.OutboxPolicy.isTerminal(cmd.state)) return@withTransaction false
            syncDao.updateState(userId, commandId, "DISCARDED", null, cmd.errorCode, System.currentTimeMillis() * 1_000L)
            if (cmd.commandType in setOf("CREATE_ACCOUNT", "REGISTER_CARD")) {
                if (cmd.commandType == "REGISTER_CARD") {
                    val companions = syncDao.getUnsentCompanionRegistrations(userId, commandId, cmd.aggregateId)
                    val registrations = listOf(cmd) + companions
                    // Compensate both currencies before deleting either aggregate.
                    val removableLiabilities = registrations.associate { registration ->
                        val cardId = registration.aggregateId
                        val hasHistory = compensateRejectedCard(userId, cardId)
                        val liability = cardDao.getById(userId, cardId)?.accountId
                            ?.let { accountDao.getById(userId, it) }?.takeIf { it.type == "CREDIT_LIABILITY" }
                        val canRemove = !hasHistory && movementDao.countByCard(userId, cardId) == 0
                        if (liability != null && !canRemove) {
                            val opening = CreditLiabilityAccountIds.openingMovementId(userId, liability.id)
                            com.kipu.app.core.sync.LocalRejectionCompensator(database)
                                .neutralize(userId, opening, "CARD_SYNC_FAILED")
                            accountDao.update(liability.copy(initialBalanceMinorUnits = 0L, isArchived = true))
                        }
                        cardId to liability?.id?.takeIf { canRemove }
                    }
                    for (registration in registrations) {
                        syncDao.discardAggregate(userId, registration.aggregateType, registration.aggregateId)
                        cardDao.delete(userId, registration.aggregateId)
                        removableLiabilities[registration.aggregateId]?.let { id ->
                            // Legacy opening mirrors reference the liability account; the composite SET NULL FK would null user_id.
                            database.openHelper.writableDatabase.execSQL("UPDATE transactions SET source_account_id=NULL WHERE user_id=? AND source_account_id=?", arrayOf(userId, id))
                            accountDao.delete(userId, id)
                        }
                    }
                } else {
                    syncDao.discardAggregate(userId, cmd.aggregateType, cmd.aggregateId)
                    // Preserve immutable ledger/revision evidence; detach nullable live references before removing the account.
                    val referencedByGoal = database.openHelper.writableDatabase.query(
                        "SELECT 1 FROM goal_events WHERE user_id=? AND backing_account_id=? UNION SELECT 1 FROM goals WHERE user_id=? AND linked_account_id=? LIMIT 1",
                        arrayOf(userId, cmd.aggregateId, userId, cmd.aggregateId)).use { it.moveToFirst() }
                    val hasDependentHistory = database.openHelper.writableDatabase.query(
                        "SELECT 1 FROM financial_movements WHERE user_id=? AND account_id=? AND kind!='OPENING' LIMIT 1",
                        arrayOf(userId, cmd.aggregateId)).use { it.moveToFirst() }
                    if (referencedByGoal || hasDependentHistory) accountDao.setArchived(userId, cmd.aggregateId, true, System.currentTimeMillis() * 1_000L)
                    else {
                        database.openHelper.writableDatabase.execSQL("UPDATE transactions SET source_account_id=NULL WHERE user_id=? AND source_account_id=?", arrayOf(userId,cmd.aggregateId))
                        accountDao.delete(userId, cmd.aggregateId)
                    }
                }
            } else {
                if (cmd.commandType == "DELETE_INSTRUMENT") {
                    instrumentDeletion.setDeletion(userId, cmd.aggregateId, cmd.aggregateType == "CARD", null)
                }
                syncDao.unblock(userId, cmd.aggregateType, cmd.aggregateId)
            }
            check(currentUserId() == userId) { "Owner changed during discard" }
            true
        }
        if (changed) scheduleSyncBestEffort(userId)
        return changed
    }

    private suspend fun compensateRejectedCard(userId: String, cardId: String): Boolean {
        val ids = database.openHelper.readableDatabase.query(
            "SELECT id FROM transactions WHERE user_id=? AND card_id=?",
            arrayOf(userId, cardId),
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val compensator = com.kipu.app.core.sync.LocalRejectionCompensator(database)
        val credit = database.creditDao()
        val now = System.currentTimeMillis()
        val movements = database.movementDao()
        for (id in ids) {
            for (command in movements.getAllOutboxForTransaction(userId, id)) {
                if (command.state in setOf("SYNCED", "DISCARDED")) continue
                com.kipu.app.feature.movements.data.local.reconcileRejectedLineItems(database, command)
                movements.updateOutboxResult(userId, command.id, "DISCARDED", null, "CARD_SYNC_FAILED", now)
            }
            compensator.neutralize(userId, id, "CARD_SYNC_FAILED")
            credit.deleteAllocationsForPayment(userId, id)
            val installments = credit.getInstallmentsForTransaction(userId, id)
            if (installments.any { it.status != "VOIDED" }) {
                credit.updateInstallments(installments.map { it.copy(status = "VOIDED", updatedAt = now) })
            }
        }
        credit.refreshInstallmentStatuses(userId)
        return ids.isNotEmpty()
    }

    private suspend fun requireCardRegistrationWritable(userId: String, cardId: String) {
        check(!syncDao.isCardRegistrationBlocked(userId, cardId)) { "CARD_REGISTRATION_BLOCKED" }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val creditCommandJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    private fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(content.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }


    private fun currentUserId(): String? {
        return (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId
    }

    private suspend fun requireWalletChannelAvailable(
        userId: String,
        presetId: String?,
        excludedAccountId: String? = null,
    ) {
        if (presetId != null && presetId in DIGITAL_WALLET_CHANNELS &&
            accountDao.hasOtherActiveWalletForChannel(userId, presetId, excludedAccountId)
        ) {
            throw IllegalArgumentException("An active $presetId wallet already exists")
        }
    }

    private fun scheduleSyncBestEffort(userId: String) {
        try {
            syncScheduler.scheduleSync(userId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SecureLog.w("FinancialInstruments", "Sync scheduling deferred; committed command remains pending")
        }
    }

    private suspend fun requireCompatibleWalletParent(
        userId: String,
        parentId: String,
        preset: AccountPreset?,
        currency: String,
    ) {
        val requiredPreset = when (preset) {
            AccountPreset.YAPE -> AccountPreset.BCP
            AccountPreset.PLIN -> AccountPreset.BBVA
            else -> throw IllegalArgumentException("Only Yape and Plin can be affiliated")
        }
        val parent = accountDao.getById(userId, parentId)
        require(parent != null && parent.type in setOf(AccountType.SAVINGS.name, AccountType.BANK.name) &&
            AccountPreset.fromId(parent.presetId) == requiredPreset && parent.currency == currency && !parent.isArchived && parent.deletedAt == null
        ) { "Wallet can only link to an active compatible bank account in the same currency" }
    }

    override suspend fun createLiquidAccount(account: Account, operationId: OperationId): Result<Account> {
        if (account.type == AccountType.CREDIT_LIABILITY) {
            return Result.failure(IllegalArgumentException("Credit liability accounts are managed by their card"))
        }
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        if (account.linkedAccountId != null && account.initialBalance.minorUnits != 0L) {
            return Result.failure(IllegalArgumentException("An affiliated wallet cannot have its own opening balance"))
        }
        val nowMicros = System.currentTimeMillis() * 1000L
        val movementId = MovementId.generate().value

        val linkedAccountId = account.linkedAccountId?.value
        val legacyIdentity = "${operationId.value}:${account.id.value}:${account.initialBalance.minorUnits}:${linkedAccountId.orEmpty()}"
        val accountIdentity = if (account.type == AccountType.TRANSPORT_CARD || account.cardLastFour != null) {
            "$legacyIdentity:${account.type}:${account.preset}:${account.currency}:${account.cardLastFour.orEmpty()}"
        } else {
            legacyIdentity
        }
        val payloadHash = sha256(accountIdentity)
        val payload = CreateAccountRequestDto(
            operationId = operationId.value,
            accountId = account.id.value,
            openingMovementId = movementId,
            alias = account.alias,
            type = if (account.type == AccountType.DIGITAL_WALLET) "WALLET" else account.type.name,
            currency = account.currency.name,
            presetId = account.preset?.name,
            color = account.colorToken,
            icon = account.iconToken,
            initialBalanceMinorUnits = account.initialBalance.minorUnits,
            openedAt = account.openedAt.toString(),
            payloadHash = payloadHash,
            linkedAccountId = linkedAccountId,
            cardLastFour = account.cardLastFour,
        )
        val payloadJson = json.encodeToString(payload)

        val commitResult = runCatching {
            database.withTransaction {
                if (linkedAccountId != null) {
                    requireCompatibleWalletParent(userId, linkedAccountId, account.preset, account.currency.name)
                }
                if (account.type == AccountType.DIGITAL_WALLET) {
                    requireWalletChannelAvailable(userId, account.preset?.name)
                }
                // 1. Insert AccountEntity
                accountDao.insert(
                    AccountEntity(
                        id = account.id.value,
                        userId = userId,
                        creationOperationId = operationId.value,
                        alias = account.alias,
                        type = account.type.name,
                        currency = account.currency.name,
                        presetId = account.preset?.name,
                        color = account.colorToken,
                        icon = account.iconToken,
                        initialBalanceMinorUnits = account.initialBalance.minorUnits,
                        openedAt = account.openedAt.toEpochMilli() * 1000L,
                        isArchived = false,
                        remoteRevision = 0L,
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                        linkedAccountId = linkedAccountId,
                        cardLastFour = account.cardLastFour,
                    )
                )

                // 2. Insert exactly one OPENING movement
                movementDao.insert(
                    FinancialMovementEntity(
                        id = movementId,
                        operationId = operationId.value,
                        operationSequence = 0,
                        userId = userId,
                        kind = MovementKind.OPENING.name,
                        amountMinorUnits = account.initialBalance.minorUnits,
                        currency = account.currency.name,
                        accountId = account.id.value,
                        openingAccountId = account.id.value,
                        effectiveAt = account.openedAt.toEpochMilli() * 1000L,
                        status = MovementStatus.POSTED.name,
                        createdAt = nowMicros,
                    )
                )

                // 3. Insert into sync outbox
                val predecessorOpId = syncDao.getLatestForAggregate(userId, "ACCOUNT", account.id.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "CREATE_ACCOUNT",
                        aggregateType = "ACCOUNT",
                        aggregateId = account.id.value,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = 0L,
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }

            account
        }.onFailure { if (it is CancellationException) throw it }
        if (commitResult.isSuccess) scheduleSyncBestEffort(userId)
        return commitResult
    }

    override suspend fun recordOpeningAdjustment(
        accountId: AccountId,
        correctedAmount: Money,
        correctedDate: Instant,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L
        val requestHash = sha256("RECORD_OPENING_ADJUSTMENT:${accountId.value}:${correctedAmount.minorUnits}:${correctedAmount.currency.name}:$correctedDate")

        val commitResult = runCatching {
            database.withTransaction {
                val receipt = database.movementDao().getReceipt(userId, operationId.value)
                if (receipt != null) {
                    require(receipt.commandType == "RECORD_OPENING_ADJUSTMENT" && receipt.requestHash == requestHash) {
                        "Idempotency conflict: operation identity was reused with a different opening adjustment"
                    }
                    require(receipt.status == "APPLIED") { "This opening adjustment was rejected; submit a new operation" }
                    return@withTransaction
                }
                require(syncDao.getByOperationId(userId, operationId.value) == null) {
                    "Idempotency conflict: operation identity already belongs to another command"
                }
                val account = accountDao.getById(userId, accountId.value)
                    ?: throw IllegalArgumentException("Account not found: ${accountId.value}")

                require(correctedAmount.currency.name == account.currency) { "Opening adjustment currency mismatch" }
                require(correctedAmount.minorUnits >= 0L || account.type == "CREDIT_LIABILITY") {
                    "Corrected opening balance must be nonnegative"
                }

                // The original opening anchors the adjustment chain; the effective base may
                // already be a later ADJUSTMENT that has not yet been reversed.
                val movements = database.openHelper.readableDatabase.query(
                    "SELECT id FROM financial_movements WHERE user_id = ? AND opening_account_id = ? AND kind = 'OPENING' LIMIT 1",
                    arrayOf(userId, accountId.value)
                )
                var originalOpeningId: String? = null
                if (movements.moveToFirst()) {
                    originalOpeningId = movements.getString(0)
                }
                movements.close()

                val liabilityCard = if (account.type == "CREDIT_LIABILITY") {
                    cardDao.getActive(userId).single { it.accountId == account.id && it.type == "CREDIT" }
                } else null
                if (liabilityCard != null) requireCardRegistrationWritable(userId, liabilityCard.id)
                if (originalOpeningId == null && liabilityCard != null) {
                    insertCreditOpening(account)
                    originalOpeningId = CreditLiabilityAccountIds.openingMovementId(userId, account.id)
                }
                requireNotNull(originalOpeningId) { "Original opening movement not found for account ${accountId.value}" }

                val activeOpening = database.openHelper.readableDatabase.query(
                    """
                    SELECT movement.id, movement.amount_minor_units
                    FROM financial_movements AS movement
                    WHERE movement.user_id = ?
                      AND (
                        movement.id = ?
                        OR (movement.kind = 'ADJUSTMENT' AND movement.adjusts_movement_id = ?)
                      )
                      AND movement.status = 'POSTED'
                      AND NOT EXISTS (
                        SELECT 1 FROM financial_movements AS reversal
                        WHERE reversal.user_id = movement.user_id
                          AND reversal.kind = 'REVERSAL'
                          AND reversal.status = 'POSTED'
                          AND reversal.reverses_movement_id = movement.id
                      )
                    ORDER BY CASE WHEN movement.kind = 'ADJUSTMENT' THEN 1 ELSE 0 END DESC,
                             movement.created_at DESC,
                             movement.operation_sequence DESC
                    LIMIT 1
                    """.trimIndent(),
                    arrayOf(userId, originalOpeningId, originalOpeningId),
                )
                var activeOpeningId: String? = null
                var activeOpeningAmount = 0L
                if (activeOpening.moveToFirst()) {
                    activeOpeningId = activeOpening.getString(0)
                    activeOpeningAmount = activeOpening.getLong(1)
                }
                activeOpening.close()

                requireNotNull(activeOpeningId) { "Active opening adjustment not found for account ${accountId.value}" }

                val reversalId = MovementId.generate().value
                val adjustmentId = MovementId.generate().value

                // 1. REVERSAL movement
                movementDao.insert(
                    FinancialMovementEntity(
                        id = reversalId,
                        operationId = operationId.value,
                        operationSequence = 0,
                        userId = userId,
                        kind = MovementKind.REVERSAL.name,
                        amountMinorUnits = -activeOpeningAmount,
                        currency = account.currency,
                        accountId = accountId.value,
                        effectiveAt = nowMicros,
                        status = MovementStatus.POSTED.name,
                        reversesMovementId = activeOpeningId,
                        createdAt = nowMicros,
                    ), creditLiability = liabilityCard != null,
                )

                // 2. ADJUSTMENT movement
                movementDao.insert(
                    FinancialMovementEntity(
                        id = adjustmentId,
                        operationId = operationId.value,
                        operationSequence = 1,
                        userId = userId,
                        kind = MovementKind.ADJUSTMENT.name,
                        amountMinorUnits = correctedAmount.minorUnits,
                        currency = account.currency,
                        accountId = accountId.value,
                        effectiveAt = correctedDate.toEpochMilli() * 1000L,
                        status = MovementStatus.POSTED.name,
                        adjustsMovementId = originalOpeningId,
                        createdAt = nowMicros,
                    ), creditLiability = liabilityCard != null,
                )

                // 3. Outbox command
                val payload = RecordOpeningAdjustmentRequestDto(
                    operationId = operationId.value,
                    accountId = accountId.value,
                    reversalMovementId = reversalId,
                    adjustmentMovementId = adjustmentId,
                    newAmountMinorUnits = correctedAmount.minorUnits,
                    newEffectiveAt = correctedDate.toString(),
                )
                val payloadJson = json.encodeToString(payload)
                val payloadHash = sha256(payloadJson)

                database.movementDao().insertOrUpdateReceipt(
                    com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity(
                        userId = userId,
                        idempotencyKey = operationId.value,
                        requestHash = requestHash,
                        status = "APPLIED",
                        commandType = "RECORD_OPENING_ADJUSTMENT",
                        createdAt = nowMicros / 1000L,
                        updatedAt = nowMicros / 1000L,
                    )
                )

                val aggregateType = if (liabilityCard == null) "ACCOUNT" else "CARD"
                val aggregateId = liabilityCard?.id ?: accountId.value
                val predecessorOpId = syncDao.getLatestForAggregate(userId, aggregateType, aggregateId)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "RECORD_OPENING_ADJUSTMENT",
                        aggregateType = aggregateType,
                        aggregateId = aggregateId,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = account.remoteRevision.coerceAtLeast(1),
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }

        }.onFailure { if (it is CancellationException) throw it }
        if (commitResult.isSuccess) scheduleSyncBestEffort(userId)
        return commitResult
    }

    override suspend fun adjustCreditOpeningDebt(ownerId: String, targets: Map<CardId, Money>): Result<Unit> = runCatching {
        require(currentUserId() == ownerId)
        database.withTransaction {
            for ((cardId, target) in targets) {
                requireCardRegistrationWritable(ownerId, cardId.value)
                val card = requireNotNull(cardDao.getById(ownerId, cardId.value))
                require(card.type == "CREDIT" && !card.isArchived && card.deletedAt == null && card.currency == target.currency.name)
                val account = requireNotNull(accountDao.getById(ownerId, requireNotNull(card.accountId)))
                val debt = database.creditDao().getSignedDebtForCard(ownerId, card.id)
                if (debt == target.minorUnits) continue
                val opening = database.financialMovementDao().observeEffectiveOpeningMinor(ownerId, account.id).first() ?: 0L
                recordOpeningAdjustment(AccountId(account.id), Money(Math.addExact(opening, Math.subtractExact(target.minorUnits, debt)), target.currency),
                    Instant.ofEpochMilli(account.openedAt / 1000L), OperationId.generate()).getOrThrow()
            }
        }
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateAccountAppearance(
        accountId: AccountId,
        alias: String,
        preset: AccountPreset?,
        colorToken: String?,
        iconToken: String?,
        operationId: OperationId,
        cardLastFour: String?,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L

        return runCatching {
            database.withTransaction {
                val account = accountDao.getById(userId, accountId.value)
                    ?: throw IllegalArgumentException("Account not found: ${accountId.value}")
                val accountType = AccountType.valueOf(account.type)
                require(AccountPreset.isCompatibleWith(accountType, preset)) { "Account type does not support this preset" }
                val updatedCardLastFour = cardLastFour ?: account.cardLastFour.takeIf { preset == AccountPreset.fromId(account.presetId) }
                requireValidAccountMetadata(accountType, preset, Currency.fromCode(account.currency), account.linkedAccountId != null, updatedCardLastFour)
                if (account.linkedAccountId != null && preset?.name != account.presetId) {
                    requireCompatibleWalletParent(userId, account.linkedAccountId, preset, account.currency)
                }

                if (!account.isArchived && account.type == AccountType.DIGITAL_WALLET.name) {
                    requireWalletChannelAvailable(userId, preset?.name, accountId.value)
                }

                accountDao.updateAppearance(
                    userId = userId,
                    id = accountId.value,
                    alias = alias,
                    presetId = preset?.name,
                    color = colorToken,
                    icon = iconToken,
                    nowMicros = nowMicros,
                    cardLastFour = updatedCardLastFour,
                )

                val payload = UpdateAppearanceRequestDto(
                    operationId = operationId.value,
                    instrumentId = accountId.value,
                    instrumentType = "ACCOUNT",
                    alias = alias,
                    presetId = preset?.name,
                    color = colorToken,
                    icon = iconToken,
                    expectedRevision = account.remoteRevision.coerceAtLeast(1),
                    cardLastFour = updatedCardLastFour,
                )
                val payloadJson = json.encodeToString(payload)
                val payloadHash = sha256(payloadJson)

                val updatePredecessorOpId = syncDao.getLatestForAggregate(userId, "ACCOUNT", accountId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "UPDATE_APPEARANCE",
                        aggregateType = "ACCOUNT",
                        aggregateId = accountId.value,
                        predecessorOperationId = updatePredecessorOpId,
                        expectedRevision = account.remoteRevision.coerceAtLeast(1),
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }
            scheduleSyncBestEffort(userId)
        }
    }

    override suspend fun registerDebitCard(card: DebitCard, operationId: OperationId): Result<DebitCard> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L

        return runCatching {
            database.withTransaction {
                // Verify linked account exists, is active, is SAVINGS or BANK, and currency matches
                val linkedAccount = accountDao.getById(userId, card.linkedAccountId.value)
                    ?: throw IllegalArgumentException("Linked account not found: ${card.linkedAccountId.value}")

                require(!linkedAccount.isArchived && linkedAccount.deletedAt == null) { "Cannot link card to archived account" }
                require(linkedAccount.type in listOf("SAVINGS", "BANK")) { "Linked account must be SAVINGS or BANK" }
                require(linkedAccount.currency == card.currency.name) { "Card currency must match linked account currency" }

                cardDao.insert(
                    CardEntity(
                        id = card.id.value,
                        userId = userId,
                        creationOperationId = operationId.value,
                        type = "DEBIT",
                        alias = card.alias,
                        issuer = card.issuer,
                        network = card.network.name,
                        lastFourDigits = card.lastFourDigits,
                        currency = card.currency.name,
                        accountId = card.linkedAccountId.value,
                        creditLimitMinorUnits = null,
                        billingDay = null,
                        dueDay = null,
                        presetId = card.preset?.name,
                        stylePresetId = card.stylePresetId,
                        color = card.colorToken,
                        icon = card.iconToken,
                        isArchived = false,
                        remoteRevision = 0L,
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )

                val payloadHash = sha256("${operationId.value}:${card.id.value}:${card.lastFourDigits}:${card.stylePresetId.orEmpty()}")
                val payload = RegisterCardRequestDto(
                    operationId = operationId.value,
                    cardId = card.id.value,
                    type = "DEBIT",
                    issuer = card.issuer,
                    network = card.network.name,
                    lastFourDigits = card.lastFourDigits,
                    currency = card.currency.name,
                    alias = card.alias,
                    accountId = card.linkedAccountId.value,
                    creditLimitMinorUnits = null,
                    billingDay = null,
                    dueDay = null,
                    presetId = card.preset?.name,
                    stylePresetId = card.stylePresetId,
                    color = card.colorToken,
                    icon = card.iconToken,
                    payloadHash = payloadHash,
                )
                val payloadJson = json.encodeToString(payload)

                val debitPredecessorOpId = syncDao.getLatestForAggregate(userId, "CARD", card.id.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "REGISTER_CARD",
                        aggregateType = "CARD",
                        aggregateId = card.id.value,
                        predecessorOperationId = debitPredecessorOpId,
                        expectedRevision = 0L,
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }
            scheduleSyncBestEffort(userId)
            card
        }
    }

    override suspend fun registerCreditCard(card: CreditCard, operationId: OperationId): Result<CreditCard> {
        return registerCreditCards(card, operationId, null)
    }

    override suspend fun registerCreditCardWithUsd(card: CreditCard, usdOpeningDebtMinor: Long, operationId: OperationId): Result<CreditCard> {
        if (card.currency != Currency.PEN || !card.issuer.equals("BCP", ignoreCase = true) || card.network != CardNetwork.VISA ||
            usdOpeningDebtMinor !in 0..Money.MAX_MONEY_MINOR) {
            return Result.failure(IllegalArgumentException("Esta tarjeta no admite un segundo saldo en USD"))
        }
        val usdId = CardId(CreditLiabilityAccountIds.usdCompanionCardId(card.userId.value, card.id.value))
        val usdCard = card.copy(
            id = usdId, currency = Currency.USD, openingDebtMinor = usdOpeningDebtMinor,
            creditLimitMinorUnits = 0, personalTeaBps = null,
            liabilityAccountId = AccountId(CreditLiabilityAccountIds.accountId(card.userId.value, usdId.value)),
        )
        return registerCreditCards(card, operationId, usdCard)
    }

    private suspend fun registerCreditCards(card: CreditCard, operationId: OperationId, companion: CreditCard?): Result<CreditCard> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        if (card.userId.value != userId) {
            return Result.failure(IllegalArgumentException("Credit card owner does not match the active session"))
        }
        if (card.personalTeaBps?.let { it !in 0..100_000 } == true) {
            return Result.failure(IllegalArgumentException("La TEA debe estar entre 0% y 1000%"))
        }
        return runCatching {
            database.withTransaction {
                insertCreditCard(card, operationId, withOpening = companion != null || card.openingDebtMinor != 0L)
                if (companion != null) insertCreditCard(companion, OperationId.generate(), withOpening = true, primaryOperation = operationId)
            }
            scheduleSyncBestEffort(userId)
            card
        }.onFailure { if (it is CancellationException) throw it }
    }

    private suspend fun insertCreditCard(card: CreditCard, operationId: OperationId, withOpening: Boolean, primaryOperation: OperationId? = null) {
        val userId = card.userId.value
        val nowMicros = System.currentTimeMillis() * 1000L
        val openingAt = card.createdAt.toEpochMilli() * 1000L
        val liabilityAccountId = card.liabilityAccountId.value
        accountDao.insertIfAbsent(
            AccountEntity(
                id = liabilityAccountId,
                userId = userId,
                creationOperationId = CreditLiabilityAccountIds.creationOperationId(userId, card.id.value),
                alias = "Pasivo tarjeta •••• ${card.lastFourDigits}",
                type = "CREDIT_LIABILITY",
                currency = card.currency.name,
                presetId = null,
                color = null,
                icon = null,
                initialBalanceMinorUnits = card.openingDebtMinor,
                openedAt = openingAt,
                isArchived = false,
                remoteRevision = 0L,
                createdAt = nowMicros,
                updatedAt = nowMicros,
            ),
        )
        val liabilityAccount = requireNotNull(accountDao.getById(userId, liabilityAccountId))
        require(liabilityAccount.type == "CREDIT_LIABILITY" && liabilityAccount.currency == card.currency.name) {
            "Credit card liability account is incompatible"
        }
        if (withOpening) insertCreditOpening(liabilityAccount)
        cardDao.insert(
            CardEntity(
                id = card.id.value,
                userId = userId,
                creationOperationId = operationId.value,
                type = "CREDIT",
                alias = card.alias,
                issuer = card.issuer,
                network = card.network.name,
                lastFourDigits = card.lastFourDigits,
                currency = card.currency.name,
                accountId = liabilityAccountId,
                creditLimitMinorUnits = card.creditLimitMinorUnits,
                billingDay = card.billingDay,
                dueDay = card.dueDay,
                presetId = card.preset?.name,
                stylePresetId = card.stylePresetId,
                color = card.colorToken,
                icon = card.iconToken,
                isArchived = false,
                remoteRevision = 0L,
                createdAt = openingAt,
                updatedAt = nowMicros,
                personalTeaBps = card.personalTeaBps,
                closingDayInclusive = card.closingDayInclusive,
                cycleDateBasis = card.cycleDateBasis.name,
            )
        )

        val payloadHash = sha256("${operationId.value}:${card.id.value}:${card.creditLimitMinorUnits}:${card.stylePresetId.orEmpty()}:${card.openingDebtMinor}")
        val payload = RegisterCardRequestDto(
            operationId = operationId.value,
            cardId = card.id.value,
            type = "CREDIT",
            issuer = card.issuer,
            network = card.network.name,
            lastFourDigits = card.lastFourDigits,
            currency = card.currency.name,
            alias = card.alias,
            accountId = liabilityAccountId,
            creditLimitMinorUnits = card.creditLimitMinorUnits,
            billingDay = card.billingDay,
            dueDay = card.dueDay,
            closingDayInclusive = card.closingDayInclusive,
            cycleDateBasis = card.cycleDateBasis.name,
            presetId = card.preset?.name,
            stylePresetId = card.stylePresetId,
            color = card.colorToken,
            icon = card.iconToken,
            payloadHash = payloadHash,
            openingDebtMinor = card.openingDebtMinor.takeIf { withOpening },
            openedAt = card.createdAt.toString().takeIf { withOpening },
        )
        val payloadJson = json.encodeToString(payload)

        val creditPredecessorOpId = syncDao.getLatestForAggregate(userId, "CARD", card.id.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
        syncDao.insert(
            InstrumentSyncOutboxEntity(
                operationId = operationId.value,
                userId = userId,
                commandType = "REGISTER_CARD",
                aggregateType = "CARD",
                aggregateId = card.id.value,
                predecessorOperationId = creditPredecessorOpId ?: primaryOperation?.value,
                expectedRevision = 0L,
                contractVersion = 1,
                payloadJson = payloadJson,
                payloadHash = payloadHash,
                state = "PENDING",
                createdAt = nowMicros,
                updatedAt = nowMicros,
            )
        )
        card.personalTeaBps?.let { teaBps ->
            enqueuePersonalTea(userId, card.id.value, teaBps, OperationId.generate(), operationId.value, 1L, nowMicros)
        }
    }

    private suspend fun insertCreditOpening(account: AccountEntity) {
        movementDao.insert(FinancialMovementEntity(
            id = CreditLiabilityAccountIds.openingMovementId(account.userId, account.id),
            operationId = account.creationOperationId, operationSequence = 0,
            userId = account.userId, kind = MovementKind.OPENING.name, amountMinorUnits = account.initialBalanceMinorUnits,
            currency = account.currency, accountId = account.id, openingAccountId = account.id,
            effectiveAt = account.openedAt, status = MovementStatus.POSTED.name, createdAt = account.createdAt,
        ), creditLiability = true)
    }

    override suspend fun updatePersonalTea(
        cardId: CardId,
        teaBps: Int?,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        if (teaBps != null && teaBps !in 0..100_000) {
            return Result.failure(IllegalArgumentException("TEA must be from 0% through 1000%"))
        }
        val nowMicros = System.currentTimeMillis() * 1_000L

        return runCatching {
            database.withTransaction {
                requireCardRegistrationWritable(userId, cardId.value)
                val card = cardDao.getById(userId, cardId.value)
                    ?: throw IllegalArgumentException("Card not found: ${cardId.value}")
                require(card.type == "CREDIT" && !card.isArchived && card.deletedAt == null) { "Only an active credit card can have a personal TEA" }
                check(cardDao.updatePersonalTea(userId, cardId.value, teaBps, nowMicros) == 1) {
                    "Could not update personal TEA"
                }

                val predecessor = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)
                    ?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                enqueuePersonalTea(userId, cardId.value, teaBps, operationId, predecessor, card.remoteRevision.coerceAtLeast(1), nowMicros)
            }
            scheduleSyncBestEffort(userId)
        }
    }

    private suspend fun enqueuePersonalTea(
        userId: String,
        cardId: String,
        teaBps: Int?,
        operationId: OperationId,
        predecessor: String?,
        expectedRevision: Long,
        nowMicros: Long,
    ) {
        val payload = UpdatePersonalTeaRequestDto(
            idempotencyKey = operationId.value,
            requestHash = "pending",
            card = PersonalTeaCardCommandDto(cardId, teaBps),
        )
        val canonicalPayload = json.encodeToString(payload)
        val request = payload.copy(requestHash = sha256(canonicalPayload))
        val payloadJson = creditCommandJson.encodeToString(request)
        syncDao.insert(
            InstrumentSyncOutboxEntity(
                operationId = operationId.value,
                userId = userId,
                commandType = "UPDATE_CARD_PERSONAL_TEA",
                aggregateType = "CARD",
                aggregateId = cardId,
                predecessorOperationId = predecessor,
                expectedRevision = expectedRevision,
                contractVersion = 1,
                payloadJson = payloadJson,
                payloadHash = sha256(payloadJson),
                state = "PENDING",
                createdAt = nowMicros,
                updatedAt = nowMicros,
            ),
        )
    }

    override suspend fun updateDebitCardIdentity(cardId: CardId, lastFourDigits: String, operationId: OperationId): Result<Unit> {
        if (!Card.isValidLastFourDigits(lastFourDigits)) return Result.failure(IllegalArgumentException("Ingresa exactamente 4 dígitos"))
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1_000L
        return runCatching {
            database.withTransaction {
                requireCardRegistrationWritable(userId, cardId.value)
                val card = cardDao.getById(userId, cardId.value) ?: error("Card not found")
                require(card.type == "DEBIT" && !card.isArchived && card.deletedAt == null) { "Only active debit cards can be edited" }
                check(cardDao.updateDebitDigits(userId, cardId.value, lastFourDigits, nowMicros) == 1)
                val payload = com.kipu.app.feature.accounts.data.remote.UpdateDebitCardIdentityRequestDto(
                    operationId.value, cardId.value, lastFourDigits, card.remoteRevision.coerceAtLeast(1))
                val payloadJson = json.encodeToString(payload)
                syncDao.insert(InstrumentSyncOutboxEntity(
                    operationId = operationId.value, userId = userId, commandType = "UPDATE_DEBIT_CARD_IDENTITY",
                    aggregateType = "CARD", aggregateId = cardId.value,
                    predecessorOperationId = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId,
                    expectedRevision = card.remoteRevision.coerceAtLeast(1), contractVersion = 1,
                    payloadJson = payloadJson, payloadHash = sha256(payloadJson), state = "PENDING",
                    createdAt = nowMicros, updatedAt = nowMicros,
                ))
            }
            scheduleSyncBestEffort(userId)
        }
    }

    override suspend fun updateCreditCardTerms(
        cardId: CardId,
        creditLimitMinorUnits: Long,
        billingDay: Int,
        dueDay: Int,
        lastFourDigits: String?,
        alias: String?,
        operationId: OperationId,
        closingDayInclusive: Boolean?,
        cycleDateBasis: CycleDateBasis?,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        if (creditLimitMinorUnits < 0L) return Result.failure(IllegalArgumentException("La línea de crédito no puede ser negativa"))
        if (billingDay !in 1..31 || dueDay !in 1..31) return Result.failure(IllegalArgumentException("Los días de corte y pago deben estar entre 1 y 31"))
        val nowMicros = System.currentTimeMillis() * 1_000L

        return runCatching {
            database.withTransaction {
                requireCardRegistrationWritable(userId, cardId.value)
                val card = cardDao.getById(userId, cardId.value)
                    ?: throw IllegalArgumentException("Card not found: ${cardId.value}")
                require(card.type == "CREDIT" && !card.isArchived && card.deletedAt == null) { "Only an active credit card can have terms updated" }
                val digitsToSave = lastFourDigits?.trim()?.takeIf { it.length == 4 } ?: card.lastFourDigits
                val aliasToSave = alias?.trim()?.ifBlank { null } ?: card.alias
                check(
                    cardDao.updateCreditTerms(
                        userId = userId,
                        id = cardId.value,
                        creditLimitMinorUnits = creditLimitMinorUnits,
                        billingDay = billingDay,
                        dueDay = dueDay,
                        lastFourDigits = digitsToSave,
                        alias = aliasToSave,
                        nowMicros = nowMicros,
                        closingDayInclusive = closingDayInclusive,
                        cycleDateBasis = cycleDateBasis?.name,
                    ) == 1,
                ) { "Could not update credit card terms" }

                val payload = UpdateCreditCardTermsRequestDto(
                    idempotencyKey = operationId.value,
                    requestHash = "pending",
                    card = CreditCardTermsCommandDto(
                        id = cardId.value,
                        creditLimitMinorUnits = creditLimitMinorUnits,
                        billingDay = billingDay,
                        dueDay = dueDay,
                        closingDayInclusive = closingDayInclusive ?: card.closingDayInclusive,
                        cycleDateBasis = cycleDateBasis?.name ?: card.cycleDateBasis,
                        expectedRevision = card.remoteRevision.coerceAtLeast(1),
                        alias = aliasToSave,
                        lastFourDigits = digitsToSave,
                    ),
                )
                val canonicalPayload = json.encodeToString(payload)
                val request = payload.copy(requestHash = sha256(canonicalPayload))
                val payloadJson = creditCommandJson.encodeToString(request)
                val predecessor = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "UPDATE_CREDIT_CARD_TERMS",
                        aggregateType = "CARD",
                        aggregateId = cardId.value,
                        predecessorOperationId = predecessor,
                        expectedRevision = card.remoteRevision.coerceAtLeast(1),
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = sha256(payloadJson),
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    ),
                )
            }
            scheduleSyncBestEffort(userId)
        }
    }

    override suspend fun getCreditProductCatalog(): Result<List<CreditProductReference>> {
        return when (val response = financialApi.fetchCreditProducts()) {
            is FinancialApiResponse.Success -> runCatching {
                response.data
                    .filter { it.institutionCode in setOf("BCP", "BBVA", "INTERBANK") }
                    .map { item ->
                        CreditProductReference(
                            id = item.id,
                            institutionCode = item.institutionCode,
                            institutionName = item.institutionName?.takeIf(String::isNotBlank)
                                ?: when (item.institutionCode.uppercase()) {
                                    "BCP" -> "Banco de Crédito del Perú"
                                    "BBVA" -> "BBVA Perú"
                                    "INTERBANK" -> "Interbank"
                                    "SCOTIABANK" -> "Scotiabank Perú"
                                    else -> item.institutionCode
                                },
                            productName = item.productName,
                            cardNetwork = item.cardNetwork,
                            penTeaMinBps = item.referenceTeaPenMinBps,
                            penTeaMaxBps = item.referenceTeaPenMaxBps,
                            usdTeaMinBps = item.referenceTeaUsdMinBps,
                            usdTeaMaxBps = item.referenceTeaUsdMaxBps,
                            publishedTeaSummary = item.publishedTeaSummary,
                            publishedTceaSummary = item.publishedTceaSummary,
                            membershipFeePenMinor = item.membershipFeePenMinor,
                            membershipFeeUsdMinor = item.membershipFeeUsdMinor,
                            membershipCondition = item.membershipCondition,
                            sourceUrl = item.sourceUrl,
                            verificationStatus = item.verificationStatus,
                            catalogAsOf = item.catalogAsOf?.let(LocalDate::parse),
                            effectiveTo = item.effectiveTo?.let(LocalDate::parse),
                        )
                    }
                    .sortedWith(compareBy<CreditProductReference>({ it.institutionCode }, { it.productName }))
            }
            is FinancialApiResponse.Error -> Result.failure(IllegalStateException("Credit catalog request failed (${response.statusCode}): ${response.message}"))
            is FinancialApiResponse.NetworkFailure -> Result.failure(response.exception)
        }
    }

    override suspend fun getCreditUtilizationNotifications(cardId: String?): Result<List<CreditUtilizationNotification>> {
        return when (val response = financialApi.fetchCreditUtilizationNotifications(cardId)) {
            is FinancialApiResponse.Success -> Result.success(
                response.data
                    .filter {
                        it.notificationType == "CREDIT_UTILIZATION_THRESHOLD_CROSSED" &&
                            it.referenceEntityType == "CARD" && !it.isRead && it.referenceEntityId != null
                    }
                    .map {
                        CreditUtilizationNotification(
                            id = it.id,
                            cardId = requireNotNull(it.referenceEntityId),
                            title = it.title,
                            body = it.body,
                            eventKey = it.eventKey,
                            createdAt = it.createdAt,
                        )
                    },
            )
            is FinancialApiResponse.Error -> Result.failure(IllegalStateException("Credit notifications request failed (${response.statusCode}): ${response.message}"))
            is FinancialApiResponse.NetworkFailure -> Result.failure(response.exception)
        }
    }

    override suspend fun updateCardAppearance(
        cardId: CardId,
        alias: String?,
        preset: CardPreset?,
        colorToken: String?,
        iconToken: String?,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L

        return runCatching {
            database.withTransaction {
                requireCardRegistrationWritable(userId, cardId.value)
                val card = cardDao.getById(userId, cardId.value)
                    ?: throw IllegalArgumentException("Card not found: ${cardId.value}")

                cardDao.updateAppearance(
                    userId = userId,
                    id = cardId.value,
                    alias = alias,
                    presetId = preset?.name,
                    color = colorToken,
                    icon = iconToken,
                    nowMicros = nowMicros,
                )

                val payload = UpdateAppearanceRequestDto(
                    operationId = operationId.value,
                    instrumentId = cardId.value,
                    instrumentType = "CARD",
                    alias = alias ?: "",
                    presetId = preset?.name,
                    color = colorToken,
                    icon = iconToken,
                    expectedRevision = card.remoteRevision.coerceAtLeast(1),
                )
                val payloadJson = json.encodeToString(payload)
                val payloadHash = sha256(payloadJson)

                val predecessorOpId = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "UPDATE_APPEARANCE",
                        aggregateType = "CARD",
                        aggregateId = cardId.value,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = card.remoteRevision.coerceAtLeast(1),
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }
            scheduleSyncBestEffort(userId)
        }
    }

    private val instrumentDeletion = InstrumentDeletion(database)

    override suspend fun deleteUnusedCard(cardId: CardId, operationId: OperationId): Result<Unit> =
        queueInstrumentDeletion(cardId.value, true, operationId, physicalOnly = true).map { }

    override suspend fun instrumentDeletionPreview(instrumentId: String, isCard: Boolean): Result<DeleteOutcome> =
        runCatching {
            val owner = requireNotNull(currentUserId()) { "No active owner session" }
            database.withTransaction { checkInstrumentDeletion(owner, instrumentId, isCard) }
        }

    override suspend fun deleteInstrument(
        instrumentId: String,
        isCard: Boolean,
        operationId: OperationId,
    ): Result<DeleteOutcome> = queueInstrumentDeletion(instrumentId, isCard, operationId, physicalOnly = false)

    private suspend fun checkInstrumentDeletion(owner: String, id: String, isCard: Boolean): DeleteOutcome {
        val liabilityId = if (isCard) {
            val card = requireNotNull(cardDao.getById(owner, id)) { "INSTRUMENT_NOT_FOUND" }
            check(card.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
            requireCardCanBeArchived(owner, card)
            instrumentDeletion.liabilityId(owner, id)
        } else {
            val account = requireNotNull(accountDao.getById(owner, id)) { "INSTRUMENT_NOT_FOUND" }
            check(account.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
            check(account.type !in setOf("CREDIT_LIABILITY", "GOALS_VIRTUAL")) { "INSTRUMENT_NOT_DELETABLE" }
            check(!instrumentDeletion.hasActiveAffiliatedWallet(owner, id)) {
                "ACCOUNT_HAS_ACTIVE_AFFILIATED_WALLETS: Primero archiva o elimina las billeteras afiliadas."
            }
            null
        }
        return if (instrumentDeletion.hasHistory(owner, id, isCard, liabilityId)) DeleteOutcome.HIDDEN
        else DeleteOutcome.PHYSICAL
    }

    private suspend fun requireCardCanBeArchived(owner: String, card: CardEntity) {
        check(card.type != "CREDIT" || database.creditDao().getOutstandingBalanceForCard(owner, card.id) <= 0L) {
            "CARD_HAS_OUTSTANDING_DEBT: Debes liquidar la deuda de la tarjeta antes de archivarla."
        }
    }

    private suspend fun queueInstrumentDeletion(
        instrumentId: String,
        isCard: Boolean,
        operationId: OperationId,
        physicalOnly: Boolean,
    ): Result<DeleteOutcome> = runCatching {
        val owner = requireNotNull(currentUserId()) { "No active owner session" }
        val nowMicros = System.currentTimeMillis() * 1_000L
        val type = if (isCard) "CARD" else "ACCOUNT"
        val outcome = database.withTransaction {
            val previous = syncDao.getByOperationId(owner, operationId.value)
            if (previous != null) {
                require(previous.aggregateId == instrumentId && previous.aggregateType == type &&
                    previous.commandType == "DELETE_INSTRUMENT") { "OPERATION_COLLISION" }
                val request = json.decodeFromString<DeleteInstrumentRequestDto>(previous.payloadJson)
                require(request.physicalOnly == physicalOnly) { "OPERATION_COLLISION" }
                check(com.kipu.app.core.sync.OutboxPolicy.canPrecede(previous.state)) {
                    previous.errorCode ?: previous.state
                }
                return@withTransaction if (request.keepHistory) DeleteOutcome.HIDDEN else DeleteOutcome.PHYSICAL
            }
            val preview = checkInstrumentDeletion(owner, instrumentId, isCard)
            require(!physicalOnly || preview == DeleteOutcome.PHYSICAL) { "CARD_HAS_HISTORY" }
            val payload = json.encodeToString(
                DeleteInstrumentRequestDto(operationId.value, instrumentId, type, preview == DeleteOutcome.HIDDEN, physicalOnly),
            )
            val predecessor = syncDao.getLatestForAggregate(owner, type, instrumentId)
                ?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }
            syncDao.insert(
                InstrumentSyncOutboxEntity(
                    operationId = operationId.value,
                    userId = owner,
                    commandType = "DELETE_INSTRUMENT",
                    aggregateType = type,
                    aggregateId = instrumentId,
                    predecessorOperationId = predecessor?.operationId,
                    expectedRevision = 0L,
                    contractVersion = 1,
                    payloadJson = payload,
                    payloadHash = sha256(payload),
                    state = "PENDING",
                    createdAt = nowMicros,
                    updatedAt = nowMicros,
                ),
            )
            // Hide immediately. Keep the snapshot until the server checks for history on other devices.
            instrumentDeletion.setDeletion(owner, instrumentId, isCard, -nowMicros)
            preview
        }
        scheduleSyncBestEffort(owner)
        outcome
    }

    override suspend fun payCreditCard(
        cardId: CardId,
        sourceAccountId: AccountId,
        paymentAmount: Money,
        effectiveAt: Instant,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        creditOperationLimitError(paymentAmount.minorUnits, paymentAmount.currency)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        val nowMicros = System.currentTimeMillis() * 1000L
        val nowMillis = System.currentTimeMillis()
        val transactionId = stableCreditTransactionId(userId, operationId.value, "payment")
        val transactionCommand = CreditTransactionCommandDto(
            id = transactionId,
            type = "TRANSFER",
            amountMinor = paymentAmount.minorUnits,
            currencyCode = paymentAmount.currency.name,
            sourceAccountId = sourceAccountId.value,
            occurredAt = effectiveAt.toString(),
            cardId = cardId.value,
            operationKind = "CARD_PAYMENT",
            installmentCount = 1,
        )
        val payloadHash = sha256(
            """{"contract_version":1,"transaction":${creditCommandJson.encodeToString(transactionCommand)}}""",
        )

        val commitResult = runCatching {
            database.withTransaction {
                val priorReceipt = database.movementDao().getReceipt(userId, operationId.value)
                if (priorReceipt != null) {
                    require(priorReceipt.requestHash == payloadHash) {
                        "Idempotency conflict: operation identity was reused with a different payment"
                    }
                    require(priorReceipt.status == "APPLIED") { "This payment was rejected; submit a new operation after reviewing the error" }
                    return@withTransaction
                }
                val priorCommand = syncDao.getByOperationId(userId, operationId.value)
                if (priorCommand != null) {
                    require(priorCommand.payloadHash == payloadHash) {
                        "Idempotency conflict: operation identity was reused with a different payment"
                    }
                    require(priorCommand.state !in setOf("FAILED_PERMANENT", "CONFLICT")) {
                        "This payment was rejected; submit a new operation after reviewing the error"
                    }
                    return@withTransaction
                }

                val sourceAccount = accountDao.getById(userId, sourceAccountId.value)
                    ?: throw IllegalArgumentException("Source account not found: " + sourceAccountId.value)
                requireCardRegistrationWritable(userId, cardId.value)
                val creditCard = cardDao.getById(userId, cardId.value)
                    ?: throw IllegalArgumentException("Credit card not found: " + cardId.value)
                require(!sourceAccount.isArchived && sourceAccount.deletedAt == null) { "Cannot pay from archived account" }
                require(sourceAccount.type == "BANK" || sourceAccount.type == "SAVINGS") {
                    "Only an active bank or savings account can pay a credit card"
                }
                require(creditCard.type == "CREDIT") { "Only credit cards accept debt payments" }
                val liabilityAccountId = requireNotNull(creditCard.accountId) {
                    "Credit card liability account is missing"
                }
                val liabilityAccount = accountDao.getById(userId, liabilityAccountId)
                    ?: throw IllegalArgumentException("Credit card liability account not found")
                require(liabilityAccount.type == "CREDIT_LIABILITY" && liabilityAccount.currency == creditCard.currency) {
                    "Credit card liability account is incompatible"
                }
                require(!creditCard.isArchived && creditCard.deletedAt == null) { "Cannot pay archived credit card" }
                require(paymentAmount.minorUnits > 0L) { "Payment amount must be positive" }
                val lockedIds = lockedInstrumentIds(userId)
                require(cardId.value !in lockedIds) { "Card is locked by the Free plan selection" }
                require(sourceAccountId.value !in lockedIds) { "Source account is locked by the Free plan selection" }
                require(sourceAccount.currency == paymentAmount.currency.name) { "Source account currency mismatch" }
                require(creditCard.currency == paymentAmount.currency.name) { "Credit card currency mismatch" }

                val sourceBalance = movementDao.getAccountBalance(userId, sourceAccountId.value)
                require(sourceBalance >= paymentAmount.minorUnits) { "Insufficient funds in source account" }

                val creditDao = database.creditDao()
                val outstandingInstallments = creditDao.getOutstandingInstallmentsForCard(userId, cardId.value)
                val currentDebt = creditDao.getOutstandingBalanceForCard(userId, cardId.value)
                require(currentDebt >= paymentAmount.minorUnits) { "Payment amount exceeds current card debt" }

                val command = CreditCommandRequestDto(
                    idempotencyKey = operationId.value,
                    requestHash = payloadHash,
                    transaction = transactionCommand,
                )
                val transaction = com.kipu.app.feature.movements.data.local.TransactionEntity(
                    id = transactionId,
                    userId = userId,
                    type = "TRANSFER",
                    amountMinor = paymentAmount.minorUnits,
                    currencyCode = paymentAmount.currency.name,
                    sourceAccountId = sourceAccountId.value,
                    occurredAt = effectiveAt.toEpochMilli(),
                    status = "ACTIVE",
                    syncStatus = "PENDING",
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                    cardId = cardId.value,
                    operationKind = "CARD_PAYMENT",
                    installmentCount = 1,
                )
                val movementDao = database.movementDao()
                movementDao.insertTransaction(transaction)
                movementDao.insertLedgerEntries(
                    listOf(
                        com.kipu.app.feature.movements.data.local.LedgerEntryEntity(
                            id = stableCreditTransactionId(userId, operationId.value, "cash-ledger"),
                            userId = userId,
                            transactionId = transactionId,
                            accountId = sourceAccountId.value,
                            role = "SOURCE",
                            signedAmountMinor = -paymentAmount.minorUnits,
                            currencyCode = paymentAmount.currency.name,
                            createdAt = nowMillis,
                        ),
                        com.kipu.app.feature.movements.data.local.LedgerEntryEntity(
                            id = stableCreditTransactionId(userId, operationId.value, "liability-ledger"),
                            userId = userId,
                            transactionId = transactionId,
                            accountId = liabilityAccountId,
                            role = "LIABILITY",
                            signedAmountMinor = paymentAmount.minorUnits,
                            currencyCode = paymentAmount.currency.name,
                            createdAt = nowMillis,
                        ),
                    ),
                )
                database.financialMovementDao().rebuildAccountProjection(
                    userId = userId,
                    accountId = sourceAccountId.value,
                    now = nowMillis,
                )
                database.financialMovementDao().rebuildAccountProjection(
                    userId = userId,
                    accountId = liabilityAccountId,
                    now = nowMillis,
                )

                val installmentPayment = minOf(paymentAmount.minorUnits, outstandingInstallments.sumOf { it.outstandingMinor })
                val allocationPlan = if (installmentPayment == 0L) emptyList() else CreditPaymentAllocator.allocate(
                    installmentPayment,
                    outstandingInstallments.map { item ->
                        DuePrincipalInstallment(
                            id = item.installment.id,
                            dueDateEpochDay = item.installment.dueDate,
                            purchaseOccurredAtMillis = item.purchaseOccurredAt,
                            installmentNumber = item.installment.installmentNumber,
                            outstandingPrincipalMinor = item.outstandingMinor,
                        )
                    },
                )
                val installmentsById = outstandingInstallments.associateBy { it.installment.id }
                val allocations = mutableListOf<com.kipu.app.feature.accounts.data.local.CreditPaymentAllocationEntity>()
                allocationPlan.forEach { allocation ->
                    val item = requireNotNull(installmentsById[allocation.installmentId])
                    allocations += com.kipu.app.feature.accounts.data.local.CreditPaymentAllocationEntity(
                        id = stableCreditTransactionId(
                            userId,
                            operationId.value,
                            "allocation:" + item.installment.id,
                        ),
                        userId = userId,
                        paymentTransactionId = transactionId,
                        installmentId = item.installment.id,
                        allocatedMinor = allocation.allocatedMinor,
                        createdAt = nowMillis,
                    )
                    creditDao.updateInstallmentStatus(
                        userId = userId,
                        installmentId = item.installment.id,
                        status = if (allocation.fullyPaid) "PAID" else "PARTIAL",
                        revision = item.installment.revision + 1L,
                        updatedAt = nowMillis,
                    )
                }
                creditDao.insertAllocations(allocations)
                creditDao.refreshInstallmentStatuses(userId)

                movementDao.insertOrUpdateReceipt(
                    com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity(
                        userId = userId,
                        idempotencyKey = operationId.value,
                        requestHash = payloadHash,
                        transactionId = transactionId,
                        status = "APPLIED",
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                )
                val predecessorOpId = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "PAY_CREDIT_CARD",
                        aggregateType = "CARD",
                        aggregateId = cardId.value,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = creditCard.remoteRevision,
                        contractVersion = 1,
                        payloadJson = creditCommandJson.encodeToString(command),
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    ),
                )
            }
        }
        if (commitResult.isSuccess) scheduleSyncBestEffort(userId)
        return commitResult
    }

    override suspend fun confirmCreditPurchase(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant,
        installments: Int,
        operationId: OperationId,
        categoryId: String,
        merchantId: String?,
        note: String?,
    ): Result<Unit> = confirmCreditPurchaseWithTerms(
        cardId, amount, merchant, effectiveAt, PurchaseTerms.interestFree(installments),
        operationId, categoryId, merchantId, note,
    )

    override suspend fun confirmCreditPurchaseWithTerms(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant,
        terms: PurchaseTerms,
        operationId: OperationId,
        categoryId: String,
        merchantId: String?,
        note: String?,
        processedAt: Instant?,
    ): Result<Unit> = registerCreditPurchase(cardId, amount, merchant, effectiveAt, terms, operationId,
        categoryId, merchantId, note, processedAt)

    override suspend fun confirmStatementCreditPurchase(
        cardId: CardId, amount: Money, merchant: String, effectiveAt: Instant, processedAt: Instant?,
        operationId: OperationId, categoryId: String, merchantId: String?, historical: Boolean, bill: StatementInstallment?, sourceDescription: String?,
    ): Result<Unit> = registerCreditPurchase(cardId, amount, merchant, effectiveAt,
        bill?.terms ?: PurchaseTerms.interestFree(), operationId, categoryId, merchantId, sourceDescription, processedAt, historical, bill)

    private suspend fun registerCreditPurchase(
        cardId: CardId, amount: Money, merchant: String, effectiveAt: Instant, terms: PurchaseTerms,
        operationId: OperationId, categoryId: String, merchantId: String?, note: String?, processedAt: Instant?,
        historical: Boolean = false, bill: StatementInstallment? = null,
    ): Result<Unit> {
        val installments = terms.installmentsCount
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        creditOperationLimitError(amount.minorUnits, amount.currency)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        val nowMicros = System.currentTimeMillis() * 1000L
        val nowMillis = System.currentTimeMillis()
        val transactionId = stableCreditTransactionId(userId, operationId.value, "purchase")
        val transactionCommand = CreditTransactionCommandDto(
            id = transactionId,
            type = "EXPENSE",
            amountMinor = amount.minorUnits,
            currencyCode = amount.currency.name,
            categoryId = categoryId,
            merchantId = merchantId,
            merchantProvisionalText = merchant.trim().takeIf { merchantId == null },
            occurredAt = effectiveAt.toString(),
            note = note?.takeIf(String::isNotBlank),
            cardId = cardId.value,
            operationKind = "CARD_PURCHASE",
            installmentCount = installments,
            purchaseType = terms.purchaseType.name,
            financing = terms.financing.name,
            teaBps = terms.teaBps,
            rateSource = terms.rateSource?.name,
            roundingPolicy = terms.roundingPolicy.name,
            processedAt = processedAt?.toString(),
            statementHistorical = historical,
            statementBill = bill?.toDto(),
        )
        val contractVersion = if (historical || bill != null) STATEMENT_CREDIT_CONTRACT_VERSION else 1
        // A local collision check over a typed JSON command. PostgreSQL independently
        // computes the authoritative receipt hash from its canonical JSONB value.
        val payloadHash = sha256(
            """{"contract_version":$contractVersion,"transaction":${creditCommandJson.encodeToString(transactionCommand)}}""",
        )

        val commitResult = runCatching {
            database.withTransaction {
                val priorReceipt = database.movementDao().getReceipt(userId, operationId.value)
                if (priorReceipt != null) {
                    require(priorReceipt.requestHash == payloadHash) {
                        "Idempotency conflict: operation identity was reused with a different purchase"
                    }
                    require(priorReceipt.status == "APPLIED") { "This purchase was rejected; submit a new operation after reviewing the error" }
                    return@withTransaction
                }
                val priorCommand = syncDao.getByOperationId(userId, operationId.value)
                if (priorCommand != null) {
                    require(priorCommand.payloadHash == payloadHash) {
                        "Idempotency conflict: operation identity was reused with a different purchase"
                    }
                    require(priorCommand.state !in setOf("FAILED_PERMANENT", "CONFLICT")) {
                        "This purchase was rejected; submit a new operation after reviewing the error"
                    }
                    return@withTransaction
                }

                requireCardRegistrationWritable(userId, cardId.value)
                val card = cardDao.getById(userId, cardId.value)
                    ?: throw IllegalArgumentException("Card not found: " + cardId.value)
                require(card.type == "CREDIT") { "Only credit cards can record credit purchases" }
                val liabilityAccountId = requireNotNull(card.accountId) {
                    "Credit card liability account is missing"
                }
                val liabilityAccount = accountDao.getById(userId, liabilityAccountId)
                    ?: throw IllegalArgumentException("Credit card liability account not found")
                require(liabilityAccount.type == "CREDIT_LIABILITY" && liabilityAccount.currency == card.currency) {
                    "Credit card liability account is incompatible"
                }
                require(!card.isArchived && card.deletedAt == null) { "Cannot record purchase on archived card" }
                require(cardId.value !in lockedInstrumentIds(userId)) {
                    "Card is locked by the Free plan selection"
                }
                require(historical || card.currency == amount.currency.name) { "Card currency mismatch" }
                require(amount.minorUnits > 0L) { "Purchase amount must be positive" }
                require(installments in 1..36) { "Installments must be between 1 and 36: $installments" }
                require(merchant.isNotBlank()) { "Merchant cannot be blank" }
                require(categoryId.isNotBlank()) { "A purchase category is required" }
                val category = database.categoryDao().getCategoryById(categoryId)
                    ?: throw IllegalArgumentException("Purchase category not found")
                require(category.isActive) { "Purchase category is inactive" }
                require(category.userId == null || category.userId == userId) {
                    "Purchase category belongs to another owner"
                }
                require(category.categoryType != "INCOME") { "Purchase category must classify an expense" }
                require(!isPlanLockedCategory(userId, category)) { "Purchase category is locked by the Free plan selection" }
                val creditDao = database.creditDao()
                val currentDebt = creditDao.getOutstandingBalanceForCard(userId, cardId.value)
                val creditLimit = requireNotNull(card.creditLimitMinorUnits) {
                    "Credit card limit is not configured"
                }
                require(creditLimit >= 0L) {
                    "Credit card limit cannot be negative"
                }

                val peruDate = effectiveAt.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate()
                require(!historical || card.openingDateInLima()?.let { peruDate < it } == true) {
                    "Historical purchase must precede the card opening date"
                }
                val principalSchedule = InstallmentCalculator.simulateForPurchase(
                    cardId = cardId,
                    principal = amount,
                    installmentsCount = installments,
                    configuration = BillingCycleConfiguration(
                        closingDay = card.billingDay ?: 1,
                        dueDay = card.dueDay ?: 1,
                        closingDayInclusive = card.closingDayInclusive,
                        cycleDateBasis = CycleDateBasis.fromValue(card.cycleDateBasis),
                    ),
                    operationDate = peruDate,
                    processingDate = processedAt?.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)?.toLocalDate(),
                    terms = terms,
                )
                // Validate the aggregate obligation before any financial write, including interest.
                if (!historical) Money(Math.addExact(currentDebt, principalSchedule.totalFinanced.minorUnits), amount.currency)

                val command = CreditCommandRequestDto(
                    contractVersion = contractVersion,
                    idempotencyKey = operationId.value,
                    requestHash = payloadHash,
                    transaction = transactionCommand,
                )
                val transaction = com.kipu.app.feature.movements.data.local.TransactionEntity(
                    id = transactionId,
                    userId = userId,
                    type = "EXPENSE",
                    amountMinor = amount.minorUnits,
                    currencyCode = amount.currency.name,
                    categoryId = categoryId,
                    merchantId = merchantId,
                    merchantProvisionalText = merchant.trim().takeIf { merchantId == null },
                    occurredAt = effectiveAt.toEpochMilli(),
                    note = note?.takeIf(String::isNotBlank),
                    status = "ACTIVE",
                    syncStatus = "PENDING",
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                    cardId = cardId.value,
                    operationKind = "CARD_PURCHASE",
                    installmentCount = installments,
                    statementHistorical = historical,
                )
                database.movementDao().insertTransaction(transaction)
                if (!historical) {
                    movementDao.insertRaw(
                        FinancialMovementEntity(
                            id = transactionId,
                            operationId = operationId.value,
                            operationSequence = 0,
                            userId = userId,
                            kind = MovementKind.CREDIT_PURCHASE.name,
                            amountMinorUnits = amount.minorUnits,
                            currency = amount.currency.name,
                            cardId = cardId.value,
                            effectiveAt = Math.multiplyExact(effectiveAt.toEpochMilli(), 1_000L),
                            status = MovementStatus.POSTED.name,
                            categoryId = categoryId,
                            merchantId = merchantId,
                            merchantProvisionalText = merchant.trim().takeIf { merchantId == null },
                            createdAt = nowMicros,
                        ),
                    )
                    database.movementDao().insertLedgerEntries(
                        listOf(
                            com.kipu.app.feature.movements.data.local.LedgerEntryEntity(
                                id = stableCreditTransactionId(userId, operationId.value, "liability-ledger"),
                                userId = userId,
                                transactionId = transactionId,
                                accountId = liabilityAccountId,
                                role = "LIABILITY",
                                signedAmountMinor = -amount.minorUnits,
                                currencyCode = amount.currency.name,
                                createdAt = nowMillis,
                            ),
                        ),
                    )
                    database.financialMovementDao().rebuildAccountProjection(
                        userId = userId,
                        accountId = liabilityAccountId,
                        now = nowMillis,
                    )
                }
                val schedule = principalSchedule.schedule.map { installment ->
                    com.kipu.app.feature.accounts.data.local.CreditInstallmentEntity(
                        id = stableCreditTransactionId(
                            userId,
                            operationId.value,
                            "installment:" + installment.installmentNumber,
                        ),
                        userId = userId,
                        transactionId = transactionId,
                        installmentNumber = installment.installmentNumber,
                        dueDate = installment.dueDate.toEpochDay(),
                        principalMinor = installment.principalPortion.minorUnits,
                        interestMinor = installment.interestPortion.minorUnits,
                        billingClosingDate = installment.billingClosingDate?.toEpochDay(),
                        purchaseType = terms.purchaseType.name,
                        financing = terms.financing.name,
                        installmentsCount = terms.installmentsCount,
                        teaBps = terms.teaBps,
                        rateSource = terms.rateSource?.name,
                        roundingPolicy = terms.roundingPolicy.name,
                        status = "PENDING",
                        revision = 1L,
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    )
                }
                creditDao.insertInstallments(if (bill == null) schedule else reconcileStatementSchedule(
                    schedule, bill, amount.minorUnits, card.billingDay ?: 1, card.dueDay ?: 1,
                ))
                database.movementDao().insertOrUpdateReceipt(
                    com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity(
                        userId = userId,
                        idempotencyKey = operationId.value,
                        requestHash = payloadHash,
                        transactionId = transactionId,
                        status = "APPLIED",
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                )

                val predecessorOpId = syncDao.getLatestForAggregate(userId, "CARD", cardId.value)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "CONFIRM_CREDIT_PURCHASE",
                        aggregateType = "CARD",
                        aggregateId = cardId.value,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = card.remoteRevision.coerceAtLeast(1),
                        contractVersion = contractVersion,
                        payloadJson = creditCommandJson.encodeToString(command),
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    ),
                )
            }
        }
        if (commitResult.isSuccess) scheduleSyncBestEffort(userId)
        return commitResult
    }

    override suspend fun reconcileStatementInstallment(
        cardId: CardId, purchaseId: String, amount: Money, bill: StatementInstallment, operationId: OperationId,
    ): Result<Int> {
        val owner = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val result = runCatching {
            database.withTransaction {
                val purchase = requireNotNull(database.movementDao().getTransactionById(owner, purchaseId))
                require(purchase.cardId == cardId.value && purchase.operationKind == "CARD_PURCHASE" &&
                    purchase.status == "ACTIVE" && purchase.installmentCount == bill.count &&
                    purchase.amountMinor == amount.minorUnits && purchase.currencyCode == amount.currency.name)
                requireCardRegistrationWritable(owner, cardId.value)
                val card = requireNotNull(cardDao.getById(owner, cardId.value))
                require(card.deletedAt == null && !card.isArchived)
                val credit = database.creditDao()
                val current = credit.getInstallmentsForTransaction(owner, purchaseId)
                val first = current.first()
                val observed = current.single { it.installmentNumber == bill.number }
                val estimates = if (bill.teaBps != null && bill.terms.teaBps != observed.teaBps) {
                    val rounding = com.kipu.app.feature.accounts.domain.model.RoundingPolicy.valueOf(first.roundingPolicy)
                    InstallmentCalculator.simulate(cardId, amount, bill.count, java.time.LocalDate.ofEpochDay(first.dueDate),
                        card.dueDay ?: 1, terms = bill.terms.copy(roundingPolicy = rounding)).schedule
                } else emptyList()
                val updated = reconcileStatementSchedule(
                    current, bill, purchase.amountMinor, card.billingDay ?: 1, card.dueDay ?: 1, estimates,
                )
                if (current == updated) return@withTransaction 0
                val now = System.currentTimeMillis()
                credit.updateInstallments(updated.map { it.copy(updatedAt = now) })
                credit.refreshInstallmentStatuses(owner)
                val tx = CreditTransactionCommandDto(id = purchaseId, type = "EXPENSE", amountMinor = purchase.amountMinor,
                    currencyCode = purchase.currencyCode, occurredAt = Instant.ofEpochMilli(purchase.occurredAt).toString(),
                    cardId = cardId.value, operationKind = "STATEMENT_INSTALLMENT", installmentCount = bill.count, statementBill = bill.toDto())
                enqueueStatementCredit(owner, card, operationId, tx, "RECONCILE_STATEMENT_INSTALLMENT", now)
                updated.count { row -> row.statementBilledAt != null &&
                    current.none { it.id == row.id && it.statementBilledAt != null } }
            }
        }
        if (result.isSuccess) scheduleSyncBestEffort(owner)
        return result
    }

    override suspend fun recordHistoricalStatementRefund(
        cardId: CardId, purchaseId: String?, amount: Money, effectiveAt: Instant, operationId: OperationId,
    ): Result<Unit> {
        val owner = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val now = System.currentTimeMillis()
        val id = stableCreditTransactionId(owner, operationId.value, "refund")
        val tx = CreditTransactionCommandDto(
            id = id, type = "INCOME", amountMinor = amount.minorUnits, currencyCode = amount.currency.name,
            occurredAt = effectiveAt.toString(), cardId = cardId.value, operationKind = "REFUND", installmentCount = 1,
            statementHistorical = true, refundPurchaseId = purchaseId, note = if (purchaseId == null) "Devolución histórica sin compra original" else null,
        )
        val result = runCatching {
            database.withTransaction {
                val movements = database.movementDao()
                val hash = sha256(creditCommandJson.encodeToString(tx))
                movements.getReceipt(owner, operationId.value)?.let {
                    require(it.requestHash == hash && it.status == "APPLIED")
                    return@withTransaction
                }
                requireCardRegistrationWritable(owner, cardId.value)
                val card = requireNotNull(cardDao.getById(owner, cardId.value))
                val date = effectiveAt.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate()
                require(card.deletedAt == null && !card.isArchived && card.openingDateInLima()?.let { date < it } == true)
                val links = database.transactionLinkDao()
                val purchase = purchaseId?.let { requireNotNull(movements.getTransactionById(owner, it)) }
                if (purchase != null) {
                    val refunded = links.getValidRefundAmounts(owner, listOf(purchase.id)).singleOrNull()?.amountMinor ?: 0L
                    require(purchase.statementHistorical && purchase.cardId == cardId.value && purchase.operationKind == "CARD_PURCHASE" &&
                        purchase.status == "ACTIVE" && purchase.syncStatus !in setOf("CONFLICT", "FAILED_PERMANENT") &&
                        purchase.currencyCode == amount.currency.name && effectiveAt.toEpochMilli() >= purchase.occurredAt &&
                        amount.minorUnits in 1..(purchase.amountMinor - refunded))
                } else require(amount.minorUnits > 0)
                movements.insertTransaction(com.kipu.app.feature.movements.data.local.TransactionEntity(
                    id = id, userId = owner, type = "INCOME", amountMinor = amount.minorUnits, currencyCode = amount.currency.name,
                    merchantId = purchase?.merchantId, merchantProvisionalText = purchase?.merchantProvisionalText,
                    occurredAt = effectiveAt.toEpochMilli(), createdAt = now, updatedAt = now, cardId = cardId.value,
                    operationKind = "REFUND", statementHistorical = true, note = tx.note,
                ))
                if (purchase != null) links.insert(com.kipu.app.feature.movements.data.local.TransactionLinkEntity(owner, purchase.id, id, "REFUND", now))
                movements.insertOrUpdateReceipt(com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity(
                    userId = owner, idempotencyKey = operationId.value, requestHash = hash, transactionId = id,
                    status = "APPLIED", createdAt = now, updatedAt = now,
                ))
                enqueueStatementCredit(owner, card, operationId, tx, "REGISTER_STATEMENT_REFUND", now)
            }
        }
        if (result.isSuccess) scheduleSyncBestEffort(owner)
        return result
    }

    private suspend fun enqueueStatementCredit(
        owner: String, card: CardEntity, operationId: OperationId, tx: CreditTransactionCommandDto, commandType: String, now: Long,
    ) {
        val hash = sha256(creditCommandJson.encodeToString(tx))
        val payload = creditCommandJson.encodeToString(CreditCommandRequestDto(contractVersion = STATEMENT_CREDIT_CONTRACT_VERSION, idempotencyKey = operationId.value,
            requestHash = hash, transaction = tx))
        val predecessor = syncDao.getLatestForAggregate(owner, "CARD", card.id)
            ?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
        syncDao.insert(InstrumentSyncOutboxEntity(
            operationId = operationId.value, userId = owner, commandType = commandType,
            aggregateType = "CARD", aggregateId = card.id, predecessorOperationId = predecessor,
            expectedRevision = card.remoteRevision.coerceAtLeast(1), contractVersion = STATEMENT_CREDIT_CONTRACT_VERSION,
            payloadJson = payload, payloadHash = hash, state = "PENDING",
            createdAt = now * 1_000L, updatedAt = now * 1_000L,
        ))
    }
    override suspend fun archiveInstrument(
        instrumentId: String,
        isCard: Boolean,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L

        return runCatching {
            database.withTransaction {
                val remoteRevision = if (isCard) {
                    requireCardRegistrationWritable(userId, instrumentId)
                    val card = cardDao.getById(userId, instrumentId)
                        ?: throw IllegalArgumentException("Card not found: $instrumentId")
                    check(card.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
                    requireCardCanBeArchived(userId, card)
                    cardDao.setArchived(userId, instrumentId, true, nowMicros)
                    card.remoteRevision
                } else {
                    val account = accountDao.getById(userId, instrumentId)
                        ?: throw IllegalArgumentException("Account not found: $instrumentId")
                    check(account.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
                    accountDao.setArchived(userId, instrumentId, true, nowMicros)
                    account.remoteRevision
                }

                val payload = SetArchivedRequestDto(
                    operationId = operationId.value,
                    instrumentId = instrumentId,
                    instrumentType = if (isCard) "CARD" else "ACCOUNT",
                    isArchived = true,
                )
                val payloadJson = json.encodeToString(payload)
                val payloadHash = sha256(payloadJson)

                val aggregateType = if (isCard) "CARD" else "ACCOUNT"
                val predecessorOpId = syncDao.getLatestForAggregate(userId, aggregateType, instrumentId)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "SET_ARCHIVED",
                        aggregateType = aggregateType,
                        aggregateId = instrumentId,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = remoteRevision,
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }
            scheduleSyncBestEffort(userId)
        }
    }

    override suspend fun reactivateInstrument(
        instrumentId: String,
        isCard: Boolean,
        operationId: OperationId,
    ): Result<Unit> {
        val userId = currentUserId() ?: return Result.failure(IllegalStateException("No active owner session"))
        val nowMicros = System.currentTimeMillis() * 1000L

        return runCatching {
            database.withTransaction {
                val remoteRevision = if (isCard) {
                    requireCardRegistrationWritable(userId, instrumentId)
                    val card = cardDao.getById(userId, instrumentId)
                        ?: throw IllegalArgumentException("Card not found: $instrumentId")
                    check(card.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
                    cardDao.setArchived(userId, instrumentId, false, nowMicros)
                    card.remoteRevision
                } else {
                    val account = accountDao.getById(userId, instrumentId)
                        ?: throw IllegalArgumentException("Account not found: $instrumentId")
                    check(account.deletedAt == null) { "INSTRUMENT_ALREADY_DELETED" }
                    if (account.type == AccountType.DIGITAL_WALLET.name) {
                        val parent = account.linkedAccountId?.let { accountDao.getById(userId, it) }
                        check(parent?.deletedAt == null) { "AFFILIATED_ACCOUNT_DELETED" }
                        requireWalletChannelAvailable(userId, account.presetId, account.id)
                    }
                    accountDao.setArchived(userId, instrumentId, false, nowMicros)
                    account.remoteRevision
                }

                val payload = SetArchivedRequestDto(
                    operationId = operationId.value,
                    instrumentId = instrumentId,
                    instrumentType = if (isCard) "CARD" else "ACCOUNT",
                    isArchived = false,
                )
                val payloadJson = json.encodeToString(payload)
                val payloadHash = sha256(payloadJson)

                val aggregateType = if (isCard) "CARD" else "ACCOUNT"
                val predecessorOpId = syncDao.getLatestForAggregate(userId, aggregateType, instrumentId)?.takeIf { com.kipu.app.core.sync.OutboxPolicy.canPrecede(it.state) }?.operationId
                syncDao.insert(
                    InstrumentSyncOutboxEntity(
                        operationId = operationId.value,
                        userId = userId,
                        commandType = "SET_ARCHIVED",
                        aggregateType = aggregateType,
                        aggregateId = instrumentId,
                        predecessorOperationId = predecessorOpId,
                        expectedRevision = remoteRevision,
                        contractVersion = 1,
                        payloadJson = payloadJson,
                        payloadHash = payloadHash,
                        state = "PENDING",
                        createdAt = nowMicros,
                        updatedAt = nowMicros,
                    )
                )
            }
            scheduleSyncBestEffort(userId)
        }
    }

    private fun AccountEntity.toDomain(isPlanLocked: Boolean = false): Account {
        val curr = Currency.fromCode(currency)
        return Account(
            id = AccountId(id),
            userId = UserId(userId),
            alias = alias,
            type = AccountType.valueOf(type),
            currency = curr,
            preset = AccountPreset.fromId(presetId),
            colorToken = color,
            iconToken = icon,
            initialBalance = Money(initialBalanceMinorUnits, curr),
            openedAt = Instant.ofEpochMilli(openedAt / 1000L),
            isArchived = isArchived,
            remoteRevision = remoteRevision,
            createdAt = Instant.ofEpochMilli(createdAt / 1000L),
            updatedAt = Instant.ofEpochMilli(updatedAt / 1000L),
            isPlanLocked = isPlanLocked,
            linkedAccountId = linkedAccountId?.let(::AccountId),
            cardLastFour = cardLastFour,
        )
    }

    private fun AccountEntity.isVisibleInDomain(): Boolean =
        runCatching { AccountType.valueOf(type) }.getOrNull()?.let { it != AccountType.CREDIT_LIABILITY } == true

    private fun CardEntity.toDomain(isPlanLocked: Boolean = false): Card {
        val curr = Currency.fromCode(currency)
        return if (type == "DEBIT") {
            DebitCard(
                id = CardId(id),
                userId = UserId(userId),
                alias = alias,
                issuer = issuer,
                network = CardNetwork.valueOf(network),
                lastFourDigits = lastFourDigits,
                currency = curr,
                linkedAccountId = AccountId(requireNotNull(accountId)),
                preset = CardPreset.fromId(presetId),
                stylePresetId = stylePresetId,
                colorToken = color,
                iconToken = icon,
                isArchived = isArchived,
                isPlanLocked = isPlanLocked,
                remoteRevision = remoteRevision,
                createdAt = epochStoredToInstant(createdAt),
                updatedAt = epochStoredToInstant(updatedAt),
            )
        } else {
            CreditCard(
                id = CardId(id),
                userId = UserId(userId),
                alias = alias,
                issuer = issuer,
                network = CardNetwork.valueOf(network),
                lastFourDigits = lastFourDigits,
                currency = curr,
                creditLimitMinorUnits = creditLimitMinorUnits ?: 0L,
                billingDay = billingDay ?: 1,
                dueDay = dueDay ?: 1,
                personalTeaBps = personalTeaBps,
                closingDayInclusive = closingDayInclusive,
                cycleDateBasis = CycleDateBasis.fromValue(cycleDateBasis),
                liabilityAccountId = AccountId(requireNotNull(accountId) { "Credit card liability account is missing" }),
                preset = CardPreset.fromId(presetId),
                stylePresetId = stylePresetId,
                colorToken = color,
                iconToken = icon,
                isArchived = isArchived,
                isPlanLocked = isPlanLocked,
                remoteRevision = remoteRevision,
                createdAt = epochStoredToInstant(createdAt),
                updatedAt = epochStoredToInstant(updatedAt),
            )
        }
    }

    private fun epochStoredToInstant(raw: Long): Instant =
        Instant.ofEpochMilli(if (raw >= 100_000_000_000_000L) raw / 1_000L else raw)

    override fun observeAccounts(activeOnly: Boolean): Flow<List<Account>> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    val flow = if (activeOnly) accountDao.observeActive(access.userId) else accountDao.observeAll(access.userId)
                    combine(flow, observePlanLockedInstrumentIds(access.userId)) { list, locked ->
                        list.filter { it.isVisibleInDomain() }.map { it.toDomain(it.id in locked) }
                    }
                }
                else -> flowOf(emptyList())
            }
        }.distinctUntilChanged()
    }

    override fun observeAccountById(accountId: AccountId): Flow<Account?> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> combine(
                    accountDao.observeById(access.userId, accountId.value),
                    observePlanLockedInstrumentIds(access.userId),
                ) { account, locked -> account?.takeIf { it.isVisibleInDomain() }?.toDomain(accountId.value in locked) }
                else -> flowOf(null)
            }
        }.distinctUntilChanged()
    }

    override fun observeAccountBalance(accountId: AccountId): Flow<Money> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    accountDao.observeById(access.userId, accountId.value).flatMapLatest { account ->
                        if (account == null) return@flatMapLatest flowOf(Money(0L, Currency.PEN))
                        val balanceAccountId = account.linkedAccountId ?: account.id
                        combine(
                            accountDao.observeById(access.userId, balanceAccountId),
                            movementDao.observeAccountBalance(access.userId, balanceAccountId),
                        ) { balanceAccount, balanceMinorUnits ->
                            if (balanceAccount == null) Money(0L, Currency.fromCode(account.currency))
                            else Money(balanceMinorUnits, Currency.fromCode(balanceAccount.currency))
                        }
                    }
                }
                else -> flowOf(Money(0L, Currency.PEN))
            }
        }.distinctUntilChanged()
    }

    override fun observeCards(activeOnly: Boolean): Flow<List<Card>> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    val flow = if (activeOnly) cardDao.observeActive(access.userId) else cardDao.observeAll(access.userId)
                    combine(flow, observePlanLockedInstrumentIds(access.userId)) { list, locked ->
                        list.map { it.toDomain(it.id in locked) }
                    }
                }
                else -> flowOf(emptyList())
            }
        }.distinctUntilChanged()
    }

    override fun observeCardById(cardId: CardId): Flow<Card?> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> combine(
                    cardDao.observeById(access.userId, cardId.value),
                    observePlanLockedInstrumentIds(access.userId),
                ) { card, locked -> card?.toDomain(cardId.value in locked) }
                else -> flowOf(null)
            }
        }.distinctUntilChanged()
    }

    private fun observePlanLockedInstrumentIds(userId: String): Flow<Set<String>> = combine(
        accountDao.observeActive(userId),
        cardDao.observeActive(userId),
        database.planQuotaSelectionDao().observeSelectedResourceIds(userId, QuotaGroup.INSTRUMENTS.name),
        database.featureAccessCacheDao().observe(UUID.fromString(userId)),
        offlineEntitlementRefreshTicker(),
    ) { accounts, cards, selected, cache, _ ->
        val groups = instrumentQuotaGroups(accounts, cards)
        val activeIds = groups.values.toSet()
        val premiumVerified = entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
        quotaPolicy.evaluate(
            group = QuotaGroup.INSTRUMENTS,
            activeResourceIds = activeIds,
            selectedResourceIds = selected.map { groups[it] ?: it },
            limits = FreePlanLimits(),
            premiumVerified = premiumVerified,
        ).planLockedResourceIds.let { locked -> groups.filterValues { it in locked }.keys }
    }.distinctUntilChanged()

    private suspend fun lockedInstrumentIds(userId: String): Set<String> {
        val groups = instrumentQuotaGroups(accountDao.getActiveComputable(userId), cardDao.getActive(userId))
        val activeIds = groups.values.toSet()
        val selected = database.planQuotaSelectionDao()
            .getSelectedResourceIds(userId, QuotaGroup.INSTRUMENTS.name)
        val cache = database.featureAccessCacheDao().get(UUID.fromString(userId))
        val premiumVerified = entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
        return quotaPolicy.evaluate(
            group = QuotaGroup.INSTRUMENTS,
            activeResourceIds = activeIds,
            selectedResourceIds = selected.map { groups[it] ?: it },
            limits = FreePlanLimits(),
            premiumVerified = premiumVerified,
        ).planLockedResourceIds.let { locked -> groups.filterValues { it in locked }.keys }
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

    override fun observeSelectedFreeInstrumentIds(): Flow<Set<String>> =
        sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> database.planQuotaSelectionDao()
                    .observeSelectedResourceIds(access.userId, QuotaGroup.INSTRUMENTS.name)
                    .map { it.toSet() }
                else -> flowOf(emptySet())
            }
        }.distinctUntilChanged()

    override suspend fun saveSelectedFreeInstrumentIds(ids: Set<String>): Result<Unit> = runCatching {
        val userId = currentUserId() ?: error("No active owner session")
        require(ids.size <= FreePlanLimits().instruments) { "Puedes seleccionar hasta ${FreePlanLimits().instruments} instrumentos" }
        val accounts = accountDao.getActiveComputable(userId)
        val cards = cardDao.getActive(userId)
        val activeIds = accounts.map { it.id }.toSet() + cards.map { it.id }
        require(activeIds.containsAll(ids)) { "La selección contiene instrumentos inactivos o que no pertenecen a esta cuenta" }
        val resourceTypes = accounts.associate { it.id to "ACCOUNT" } + cards.associate { it.id to "CARD" }
        database.planQuotaSelectionDao().replaceSelection(
            userId = userId,
            featureKey = QuotaGroup.INSTRUMENTS.name,
            resourceType = "INSTRUMENT",
            resourceIds = ids,
            now = System.currentTimeMillis(),
            resourceTypesById = resourceTypes,
        )
        planQuotaSyncScheduler?.scheduleSync(userId)
    }

    override fun observeCardInstallments(cardId: CardId): Flow<List<CardInstallment>> =
        sessionCoordinator.localAccess.flatMapLatest { access ->
            if (access is LocalAccess.Available) {
                database.creditDao().observeInstallmentBalancesForCard(access.userId, cardId.value)
                    .map { rows -> rows.map { it.toDomainInstallment() } }
            } else flowOf(emptyList())
        }

    override fun observeUpcomingCardInstallments(userId: String): Flow<List<CardInstallment>> =
        sessionCoordinator.localAccess.flatMapLatest { access ->
            if (access is LocalAccess.Available && access.userId == userId) {
                database.creditDao().observeInstallmentBalancesForOwner(userId)
                    .map { rows -> rows.filter { !it.statementHistorical ||
                        (it.installment.installmentsCount > 1 && it.installment.statementBilledAt == null)
                    }.map { it.toDomainInstallment() } }
            } else flowOf(emptyList())
        }

    private fun com.kipu.app.feature.accounts.data.local.CreditInstallmentBalance.toDomainInstallment(): CardInstallment {
        val currency = Currency.fromCode(currencyCode)
        val terms = PurchaseTerms(
            purchaseType = com.kipu.app.feature.accounts.domain.model.PurchaseType.valueOf(installment.purchaseType),
            financing = com.kipu.app.feature.accounts.domain.model.Financing.valueOf(installment.financing),
            installmentsCount = installment.installmentsCount,
            teaBps = installment.teaBps,
            rateSource = installment.rateSource?.let { com.kipu.app.feature.accounts.domain.model.PurchaseRateSource.valueOf(it) },
            roundingPolicy = com.kipu.app.feature.accounts.domain.model.RoundingPolicy.valueOf(installment.roundingPolicy),
        )
        return CardInstallment(
            id = installment.id, cardId = CardId(cardId), cardName = cardName,
            purchaseId = installment.transactionId, merchant = merchant, description = description,
            installmentNumber = installment.installmentNumber, installmentsCount = installment.installmentsCount,
            dueDate = java.time.LocalDate.ofEpochDay(installment.dueDate),
            billingClosingDate = installment.billingClosingDate?.let(java.time.LocalDate::ofEpochDay),
            principal = Money(installment.principalMinor, currency), interest = Money(installment.interestMinor, currency),
            total = Money(Math.addExact(installment.principalMinor, installment.interestMinor), currency),
            paid = Money(paidMinor, currency), refunded = Money(refundedMinor, currency), outstanding = Money(outstandingMinor, currency),
            terms = terms, status = com.kipu.app.feature.accounts.domain.model.CardInstallmentStatus.PENDING,
            settledAt = settledAtMillis?.let(Instant::ofEpochMilli),
            historical = statementHistorical,
            statementBilledAt = installment.statementBilledAt?.let(java.time.LocalDate::ofEpochDay),
            statementAmountVerified = installment.statementAmountVerified,
        ).atDate(java.time.LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE))
    }

    override fun observeCardDebt(cardId: CardId): Flow<Money> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    combine(
                        cardDao.observeById(access.userId, cardId.value),
                            database.creditDao().observeOutstandingBalanceForCard(access.userId, cardId.value),
                    ) { card, debtMinorUnits ->
                        if (card == null) {
                            Money(0L, Currency.PEN)
                        } else {
                            Money(debtMinorUnits, Currency.fromCode(card.currency))
                        }
                    }
                }
                else -> flowOf(Money(0L, Currency.PEN))
            }
        }.distinctUntilChanged()
    }

    override fun observeMovementsByAccount(accountId: AccountId): Flow<List<FinancialMovement>> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    movementDao.observeByAccount(access.userId, accountId.value).map { list ->
                        list.map { entity ->
                            FinancialMovement(
                                id = MovementId(entity.id),
                                operationId = OperationId(entity.operationId),
                                sequence = entity.operationSequence,
                                userId = UserId(entity.userId),
                                kind = MovementKind.valueOf(entity.kind),
                                amountMinorUnits = entity.amountMinorUnits,
                                currency = Currency.fromCode(entity.currency),
                                accountId = entity.accountId?.let { AccountId(it) },
                                cardId = entity.cardId?.let { CardId(it) },
                                effectiveAt = Instant.ofEpochMilli(entity.effectiveAt / 1000L),
                                status = MovementStatus.valueOf(entity.status),
                                reversesMovementId = entity.reversesMovementId?.let { MovementId(it) },
                                adjustsMovementId = entity.adjustsMovementId?.let { MovementId(it) },
                                createdAt = Instant.ofEpochMilli(entity.createdAt / 1000L),
                            )
                        }
                    }
                }
                else -> flowOf(emptyList())
            }
        }.distinctUntilChanged()
    }

    override fun observeMovementsByCard(cardId: CardId): Flow<List<CardMovementDisplay>> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    flow {
                        movementDao.backfillPostedCardPurchases(access.userId, cardId.value)
                        emitAll(
                            combine(
                                movementDao.observeByCard(access.userId, cardId.value),
                                database.categoryDao().observePresentationsForUser(access.userId),
                                database.merchantCatalogDao().observeMerchants(access.userId),
                            ) { list, presentations, merchants ->
                                val presentationsById = presentations.associateBy { it.categoryId }
                                val merchantsById = merchants.associateBy { it.id }
                                list.map { row ->
                                    val entity = row.movement
                                    val merchant = entity.merchantId?.let(merchantsById::get)
                                    val category = entity.categoryId?.let(presentationsById::get)
                                    val merchantName =
                                        entity.merchantProvisionalText?.takeIf { it.isNotBlank() } ?: merchant?.name
                                    CardMovementDisplay(
                                        movement = FinancialMovement(
                                            id = MovementId(entity.id),
                                            operationId = OperationId(entity.operationId),
                                            sequence = entity.operationSequence,
                                            userId = UserId(entity.userId),
                                            kind = MovementKind.valueOf(entity.kind),
                                            amountMinorUnits = entity.amountMinorUnits,
                                            currency = Currency.fromCode(entity.currency),
                                            accountId = entity.accountId?.let { AccountId(it) },
                                            cardId = entity.cardId?.let { CardId(it) },
                                            effectiveAt = Instant.ofEpochMilli(entity.effectiveAt / 1000L),
                                            status = MovementStatus.valueOf(entity.status),
                                            reversesMovementId = entity.reversesMovementId?.let { MovementId(it) },
                                            adjustsMovementId = entity.adjustsMovementId?.let { MovementId(it) },
                                            createdAt = Instant.ofEpochMilli(entity.createdAt / 1000L),
                                            merchantName = merchantName,
                                        ),
                                        merchantName = merchantName,
                                        merchantId = entity.merchantId,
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
                                        categoryIcon = category?.icon,
                                        statementHistorical = row.statementHistorical,
                                    )
                                }
                            }
                        )
                    }
                }
                else -> flowOf(emptyList())
            }
        }.distinctUntilChanged()
    }

    override fun observeActiveComputableCount(): Flow<Int> {
        return sessionCoordinator.localAccess.flatMapLatest { access ->
            when (access) {
                is LocalAccess.Available -> {
                    combine(
                        accountDao.observeActive(access.userId),
                        cardDao.observeActive(access.userId),
                    ) { accounts, cards ->
                        instrumentQuotaGroups(accounts, cards).values.toSet().size
                    }
                }
                else -> flowOf(0)
            }
        }.distinctUntilChanged()
    }

    override suspend fun getActiveComputableCount(): Int {
        val userId = currentUserId() ?: return 0
        return instrumentQuotaGroups(accountDao.getActiveComputable(userId), cardDao.getActive(userId)).values.toSet().size
    }

    override suspend fun hasCardWithIdentity(
        issuer: String,
        network: CardNetwork,
        lastFourDigits: String,
    ): Boolean {
        val userId = currentUserId() ?: return false
        val duplicates = cardDao.findDuplicates(userId, issuer, network.name, lastFourDigits)
        return duplicates.isNotEmpty()
    }
}
