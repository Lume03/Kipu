package com.kipu.app.feature.statements.domain

import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.movements.domain.model.MovementSyncStatus
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionStatus

import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import com.kipu.app.feature.capture.domain.CaptureRegistrationReceipts
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.RegisterRefundTransaction
import com.kipu.app.feature.movements.domain.isRefundEligible
import com.kipu.app.feature.movements.domain.model.RefundTransactionCommand
import com.kipu.app.feature.movements.domain.model.RefundTransactionError
import com.kipu.app.feature.movements.domain.model.RefundTransactionResult
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

enum class StatementLineFailureReason {
    PremiumRequired, CardRequired, CardUnavailable, CurrencyMismatch, CategoryRequired,
    SourceAccountRequired, SourceAccountInvalid, InsufficientFunds, PaymentExceedsDebt,
    RefundPurchaseRequired, ClassificationRequired, InvalidInstallments, InstallmentMismatch, DuplicateReviewRequired, InvalidLine,
    NotSupported, NotFound, ImportNotPending, RegistrationFailed,
}

data class StatementLineFailure(val lineId: String, val reason: StatementLineFailureReason)

enum class StatementLearningWarningKind { ALIAS_CONFLICT, CATEGORY_CONFLICT, ALIAS_SAVE_FAILED, CATEGORY_SAVE_FAILED, LEARNING_FAILED }
data class StatementLearningWarning(val kind: StatementLearningWarningKind, val key: String, val lineIds: List<String>)

data class ConfirmStatementResult(
    val registered: Int,
    val failed: List<StatementLineFailure>,
    val completed: Boolean,
    val error: StatementLineFailureReason? = null,
    val learningWarnings: List<StatementLearningWarning> = emptyList(),
    val summary: StatementImportSummary? = null,
)

object StatementResolutionKey {
    fun of(importId: String, lineFingerprint: String): String = UUID.nameUUIDFromBytes(
        "kipu:statement:$importId:$lineFingerprint".toByteArray(Charsets.UTF_8),
    ).toString()

    internal fun transactionId(ownerId: String, key: String, role: String): String = UUID.nameUUIDFromBytes(
        "kipu:$ownerId:$key:$role".toByteArray(Charsets.UTF_8),
    ).toString()
}

/** Each selected line is its own transaction; partial failures keep the import pending for retry. */
class ConfirmStatementImport @Inject constructor(
    private val store: StatementImportStore,
    private val access: StatementImportAccess,
    private val matching: StatementImportMatching,
    private val registerCredit: ConfirmCreditPurchase,
    private val payCreditCard: PayCreditCard,
    private val registerRefund: RegisterRefundTransaction,
    private val movements: MovementRepository,
    private val refunds: MovementRefundRepository,
    private val receipts: CaptureRegistrationReceipts,
    private val review: PrepareStatementImportReview,
    private val transactions: DatabaseTransactionRunner,
    private val registerTransaction: RegisterTransaction,
) {
    suspend operator fun invoke(ownerId: String, importId: String): ConfirmStatementResult {
        if (!access.canImport(ownerId)) return rejected(StatementLineFailureReason.PremiumRequired)
        val snapshot = store.observe(ownerId, importId).first() ?: return rejected(StatementLineFailureReason.NotFound)
        if (snapshot.statement.ownerId != ownerId) return rejected(StatementLineFailureReason.NotFound)
        if (snapshot.statement.status == StatementImportStatus.COMPLETED) {
            return ConfirmStatementResult(0, emptyList(), true, summary = summary(ownerId, importId))
        }
        if (snapshot.statement.status != StatementImportStatus.PENDING) return rejected(StatementLineFailureReason.ImportNotPending)
        if (snapshot.statement.cardId.isNullOrBlank()) return rejected(StatementLineFailureReason.CardRequired)

        var registered = 0
        val durableLines = mutableListOf<StatementImportLine>()
        val failed = mutableListOf<StatementLineFailure>()
        // Refund matching must see purchases created in this very batch. Payments follow the purchases too.
        val pending = snapshot.lines.filter { it.selected && it.status == StatementImportLineStatus.PENDING }
        // A day's credits fund its debits; process dates and PDF position break ties within each side.
        val selected = if (snapshot.statement.source == StatementSource.DEPOSIT_ACCOUNT) pending.sortedWith(
            compareBy<StatementImportLine> { it.occurredDate }
                .thenBy { if (it.kind == StatementLineKind.ACCOUNT_CREDIT) 0 else 1 }
                .thenBy { it.processDate }.thenBy { it.position },
        ) else pending.sortedBy {
            when {
                it.needsPurchaseCategory() -> 0
                it.kind == StatementLineKind.REFUND -> 1
                else -> 2
            }
        }
        for (candidate in selected) {
            try {
                val resolvedLine = transactions { confirmLine(ownerId, importId, candidate.id) }
                if (resolvedLine != null && resolvedLine.status != StatementImportLineStatus.EXCLUDED) {
                    registered++
                    if (resolvedLine.resolution != StatementLineResolution.LINKED) durableLines += resolvedLine
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (rejected: LineRejected) { failed += StatementLineFailure(candidate.id, rejected.reason) }
            catch (_: Exception) { failed += StatementLineFailure(candidate.id, StatementLineFailureReason.RegistrationFailed) }
        }
        val learningWarnings = try {
            if (durableLines.isNotEmpty() && access.canImport(ownerId)) review.learn(ownerId, durableLines,
                snapshot.lines.filter { it.selected || it.status == StatementImportLineStatus.REGISTERED }) else emptyList()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { listOf(StatementLearningWarning(StatementLearningWarningKind.LEARNING_FAILED, importId, durableLines.map { it.id })) }
        val completed = if (failed.isEmpty()) {
            try {
                transactions {
                    val current = store.observe(ownerId, importId).first()
                    when {
                        current == null -> false
                        current.statement.status == StatementImportStatus.COMPLETED -> true
                        current.lines.any { it.selected && it.status == StatementImportLineStatus.PENDING } -> false
                        else -> store.complete(ownerId, importId)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { false }
        } else false
        return ConfirmStatementResult(registered, failed, completed, learningWarnings = learningWarnings,
            summary = summary(ownerId, importId))
    }

    suspend fun summary(ownerId: String, importId: String): StatementImportSummary? {
        val snapshot = store.observe(ownerId, importId).first() ?: return null
        val lines = snapshot.lines
        val card = snapshot.statement.cardId?.takeIf { snapshot.statement.source == StatementSource.CREDIT_CARD }
            ?.let { id -> matching.activeCreditCards(ownerId).singleOrNull { it.id == id } }
        val debts = if (card == null) emptyMap() else matching.activeCreditCards(ownerId)
            .filter { it.primaryCardId == card.primaryCardId }.mapNotNull { target ->
                matching.cardDebt(ownerId, target.id)?.let { target.currency to it }
            }.toMap()
        return StatementImportSummary(
            newCount = lines.count { it.status == StatementImportLineStatus.REGISTERED &&
                it.resolution in setOf(null, StatementLineResolution.NEW) },
            historicalCount = lines.count { it.resolution == StatementLineResolution.HISTORICAL },
            linkedCount = lines.count { it.resolution == StatementLineResolution.LINKED },
            installmentsMarked = lines.sumOf { it.installmentsMarked },
            installmentsScheduled = lines.sumOf { it.installmentsScheduled },
            skippedCount = lines.count { it.status == StatementImportLineStatus.EXCLUDED },
            bankTotals = snapshot.statement.bankTotals,
            kipuDebt = debts,
            canAdjustOpeningDebt = debts.any { (currency, amount) ->
                snapshot.statement.bankTotals[currency]?.let { it != amount } == true
            } && store.isLatestCompletedCreditStatement(snapshot.statement),
        )
    }

    suspend fun adjustOpeningDebt(ownerId: String, importId: String): Result<StatementImportSummary> = runCatching {
        check(access.canImport(ownerId))
        transactions {
            val snapshot = requireNotNull(store.observe(ownerId, importId).first())
            check(store.isLatestCompletedCreditStatement(snapshot.statement))
            val cards = matching.activeCreditCards(ownerId)
            val selected = cards.single { it.id == snapshot.statement.cardId }
            val targets = cards.filter { it.primaryCardId == selected.primaryCardId }.mapNotNull { card ->
                snapshot.statement.bankTotals[card.currency]?.let { card to it }
            }.toMap()
            check(targets.isNotEmpty())
            matching.adjustOpeningDebt(ownerId, targets).getOrThrow()
            requireNotNull(summary(ownerId, importId))
        }
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun confirmLine(ownerId: String, importId: String, lineId: String): StatementImportLine? {
        if (!access.canImport(ownerId)) reject(StatementLineFailureReason.PremiumRequired)
        val snapshot = store.readForConfirmation(ownerId, importId, lineId) ?: reject(StatementLineFailureReason.NotFound)
        if (snapshot.statement.ownerId != ownerId || snapshot.statement.status != StatementImportStatus.PENDING) {
            reject(StatementLineFailureReason.ImportNotPending)
        }
        val line = snapshot.lines.singleOrNull { it.id == lineId && it.ownerId == ownerId && it.importId == importId }
            ?: reject(StatementLineFailureReason.NotFound)
        if (line.status != StatementImportLineStatus.PENDING || !line.selected) return null
        val legacyKey = StatementResolutionKey.of(importId, line.lineFingerprint)
        val key = StatementResolutionKey.of(snapshot.statement.statementFingerprint, line.lineFingerprint)
        // Recover an applied command before edited values or similarity could mistake it for another movement.
        (receipts.find(ownerId, key) ?: legacyKey.takeUnless { it == key }?.let { receipts.find(ownerId, it) })?.let {
            val billed = line.installmentNumber ?: 0
            if (it.statementHistorical || billed > 0) {
                val resolution = if (it.statementHistorical) StatementLineResolution.HISTORICAL else StatementLineResolution.NEW
                check(store.markLineResolved(ownerId, lineId, it.id, resolution, billed, (line.installmentCount ?: billed) - billed))
            } else check(store.markLineRegistered(ownerId, lineId, it.id))
            // Learn the applied category, not draft edits made after a legacy split commit.
            return line.copy(categoryId = it.categoryId, merchantId = it.merchantId,
                description = it.merchantProvisionalText ?: line.description)
        }
        val cardId = snapshot.statement.cardId?.takeIf(String::isNotBlank) ?: reject(StatementLineFailureReason.CardRequired)
        if (snapshot.statement.source == StatementSource.DEPOSIT_ACCOUNT) {
            val debit = matching.activeDebitCards(ownerId).singleOrNull { it.id == cardId }
                ?: reject(StatementLineFailureReason.CardUnavailable)
            if (debit.currency != line.currency) reject(StatementLineFailureReason.CurrencyMismatch)
            val type = when (line.kind) {
                StatementLineKind.ACCOUNT_DEBIT -> MovementType.EXPENSE
                StatementLineKind.ACCOUNT_CREDIT -> MovementType.INCOME
                else -> reject(StatementLineFailureReason.NotSupported)
            }
            val occurredAt = line.occurredDate.atTime(12, 0).atZone(LIMA).toInstant().toEpochMilli()
            findExistingDepositMovement(ownerId, snapshot, debit.linkedAccountId, type, line, occurredAt)?.let { existing ->
                check(store.markLineRegistered(ownerId, lineId, existing.id))
                return line.copy(
                    categoryId = existing.categoryId,
                    merchantId = existing.merchantId,
                    description = existing.merchantProvisionalText ?: line.description,
                )
            }
            val category = review.effectiveCategory(ownerId, line) ?: reject(StatementLineFailureReason.CategoryRequired)
            if (!access.canImport(ownerId)) reject(StatementLineFailureReason.PremiumRequired)
            // RegisterTransaction uses sourceAccountId for both EXPENSE and INCOME (the credited account for INCOME).
            val result = registerTransaction(RegisterTransactionCommand(
                idempotencyKey = key, userId = ownerId, type = type, amountMinor = line.amountMinor,
                currency = line.currency.name, sourceAccountId = debit.linkedAccountId, categoryId = category,
                merchantId = line.merchantId, merchantProvisionalText = line.description.takeIf { line.merchantId == null },
                occurredAt = occurredAt,
                note = line.description, ignoreSimilarityWarning = true))
            val movementId = when (result) {
                is RegisterTransactionResult.Success -> result.transaction.id
                is RegisterTransactionResult.ValidationError -> reject(when (result.field) {
                    "category" -> StatementLineFailureReason.CategoryRequired
                    "currency" -> StatementLineFailureReason.CurrencyMismatch
                    "source_account", "destination_account" -> StatementLineFailureReason.CardUnavailable
                    else -> StatementLineFailureReason.RegistrationFailed
                })
                is RegisterTransactionResult.Failure -> {
                    if (result.cause is CancellationException) throw result.cause
                    reject(if (result.message.contains("Insufficient funds", true)) StatementLineFailureReason.InsufficientFunds else StatementLineFailureReason.RegistrationFailed)
                }
                else -> reject(StatementLineFailureReason.RegistrationFailed)
            }
            check(store.markLineRegistered(ownerId, lineId, movementId))
            return line
        }
        val cards = matching.activeCreditCards(ownerId)
        val primary = cards.singleOrNull { it.id == cardId }
            ?: reject(StatementLineFailureReason.CardUnavailable)
        val card = cards.singleOrNull { it.primaryCardId == primary.primaryCardId && it.currency == line.currency } ?: primary
        return confirmCardLine(ownerId, card, snapshot, line, key)
    }

    private suspend fun confirmCardLine(ownerId: String, card: StatementImportCard, snapshot: StatementImportSnapshot,
        line: StatementImportLine, key: String): StatementImportLine {
        val cardId = card.id
        val lineId = line.id
        val historical = card.isHistorical(line.occurredDate)
        if (card.currency != line.currency && !historical) reject(StatementLineFailureReason.CurrencyMismatch)
        if (line.amountMinor <= 0 || line.description.isBlank()) reject(StatementLineFailureReason.InvalidLine)
        val effectiveAt = line.occurredDate.atTime(12, 0).atZone(LIMA).toInstant()
        val money = Money(line.amountMinor, line.currency)
        val bill = if (line.kind == StatementLineKind.INSTALLMENT_PURCHASE && line.installmentNumber != null) {
            try {
                StatementInstallment(line.installmentNumber, requireNotNull(line.installmentCount), snapshot.statement.cycleEnd,
                    snapshot.statement.dueDate, line.installmentPrincipalMinor, line.installmentInterestMinor,
                    line.installmentBilledMinor, line.installmentTeaBps)
            } catch (_: IllegalArgumentException) { reject(StatementLineFailureReason.InvalidInstallments) }
        } else null
        val match = line.matchedMovement
        if (line.duplicateDecision == StatementDuplicateDecision.SKIP ||
            (historical && line.kind == StatementLineKind.CARD_PAYMENT && match == null)) {
            check(store.excludeLine(ownerId, lineId))
            return line.copy(status = StatementImportLineStatus.EXCLUDED)
        }
        val autoLink = match != null && !match.ambiguous && line.canAutoLink()
        if (line.duplicateDecision == StatementDuplicateDecision.LINK ||
            (line.duplicateDecision == null && autoLink)) {
            val linked = match?.takeIf { !it.ambiguous && (line.duplicateTargetId == null || it.id == line.duplicateTargetId) }
                ?: reject(StatementLineFailureReason.DuplicateReviewRequired)
            val marked = if (bill == null) 0 else registerCredit.reconcileStatementInstallment(
                CardId(cardId), linked.id, money, bill, OperationId(key),
            ).getOrElse {
                if (it is CancellationException) throw it
                reject(StatementLineFailureReason.InstallmentMismatch)
            }
            check(store.markLineResolved(ownerId, lineId, linked.id, StatementLineResolution.LINKED, marked))
            return line.copy(resolution = StatementLineResolution.LINKED)
        }
        if (match != null && line.duplicateDecision != StatementDuplicateDecision.IMPORT_ANYWAY) {
            reject(StatementLineFailureReason.DuplicateReviewRequired)
        }

        val purchase = if (historical && line.needsPurchaseCategory()) review.resolveHistoricalPurchase(ownerId, line) else line
        val movementId = when (line.kind) {
            StatementLineKind.PURCHASE, StatementLineKind.INSTALLMENT_PURCHASE,
            StatementLineKind.INTEREST, StatementLineKind.INSURANCE, StatementLineKind.FEE -> {
                val category = review.effectiveCategory(ownerId, purchase) ?: reject(StatementLineFailureReason.CategoryRequired)
                val installments = if (line.kind == StatementLineKind.INSTALLMENT_PURCHASE) {
                    line.installmentCount?.takeIf { it in 2..36 } ?: reject(StatementLineFailureReason.InvalidInstallments)
                } else 1
                if (!access.canImport(ownerId)) reject(StatementLineFailureReason.PremiumRequired)
                if (historical || bill != null) {
                    val statementBill = bill ?: if (installments > 1) StatementInstallment(
                        1, installments, snapshot.statement.cycleEnd, snapshot.statement.dueDate, null, null, null, null,
                    ) else null
                    registerCredit.fromStatement(CardId(cardId), money, line.description, effectiveAt,
                        line.processDate.atTime(12, 0).atZone(LIMA).toInstant(), OperationId(key), category,
                        purchase.merchantId, historical, statementBill, line.originalDescription.takeIf { purchase.merchantId != null }).getOrElse {
                        if (it is CancellationException) throw it
                        reject(if (bill != null) StatementLineFailureReason.InstallmentMismatch else StatementLineFailureReason.RegistrationFailed)
                    }
                } else registerCredit(CardId(cardId), money, line.description, effectiveAt, installments,
                    OperationId(key), category, line.merchantId, null).getOrThrow()
                StatementResolutionKey.transactionId(ownerId, key, "purchase")
            }
            StatementLineKind.CARD_PAYMENT -> {
                if (historical) {
                    check(store.excludeLine(ownerId, lineId))
                    return line.copy(status = StatementImportLineStatus.EXCLUDED)
                }
                val source = (line.sourceAccountId ?: line.suggestedSourceAccountId)?.takeIf(String::isNotBlank)
                    ?: reject(StatementLineFailureReason.SourceAccountRequired)
                if (!access.canImport(ownerId)) reject(StatementLineFailureReason.PremiumRequired)
                val result = payCreditCard(CardId(cardId), AccountId(source), money, effectiveAt, OperationId(key))
                result.exceptionOrNull()?.let {
                    if (it is CancellationException) throw it
                    reject(paymentFailure(it))
                }
                StatementResolutionKey.transactionId(ownerId, key, "payment")
            }
            StatementLineKind.REFUND -> {
                val purchaseId = refundPurchase(ownerId, cardId, line, historical)
                if (!historical && purchaseId == null) reject(StatementLineFailureReason.RefundPurchaseRequired)
                if (!access.canImport(ownerId)) reject(StatementLineFailureReason.PremiumRequired)
                if (historical) {
                    registerCredit.historicalRefund(CardId(cardId), purchaseId, money, effectiveAt, OperationId(key)).getOrThrow()
                    StatementResolutionKey.transactionId(ownerId, key, "refund")
                } else when (val result = registerRefund(RefundTransactionCommand(key, ownerId, requireNotNull(purchaseId),
                    StatementResolutionKey.transactionId(ownerId, key, "refund"), line.amountMinor, line.currency.name, effectiveAt.toEpochMilli()))) {
                    is RefundTransactionResult.Success -> result.transaction.id
                    is RefundTransactionResult.Rejected -> reject(when (result.error) {
                        RefundTransactionError.CURRENCY_MISMATCH -> StatementLineFailureReason.CurrencyMismatch
                        RefundTransactionError.PURCHASE_NOT_FOUND, RefundTransactionError.PURCHASE_NOT_ELIGIBLE,
                        RefundTransactionError.REFUND_EXCEEDS_REMAINDER -> StatementLineFailureReason.RefundPurchaseRequired
                        else -> StatementLineFailureReason.RegistrationFailed
                    })
                    is RefundTransactionResult.Conflict -> reject(StatementLineFailureReason.RegistrationFailed)
                }
            }
            StatementLineKind.UNKNOWN -> reject(StatementLineFailureReason.ClassificationRequired)
            StatementLineKind.ACCOUNT_DEBIT, StatementLineKind.ACCOUNT_CREDIT, StatementLineKind.POINTS_REDEMPTION, StatementLineKind.INSTALLMENT_MONTHLY_CHARGE -> reject(StatementLineFailureReason.NotSupported)
        }
        val resolution = if (historical) StatementLineResolution.HISTORICAL else StatementLineResolution.NEW
        if (historical || bill != null) {
            check(store.markLineResolved(ownerId, lineId, movementId, resolution, bill?.number ?: 0,
                bill?.let { it.count - it.number } ?: 0))
        } else check(store.markLineRegistered(ownerId, lineId, movementId))
        return purchase
    }

    private suspend fun refundPurchase(ownerId: String, cardId: String, line: StatementImportLine, historical: Boolean): String? {
        val earliest = line.occurredDate.minusDays(120)
        val candidates = movements.observeTransactions(ownerId).first().map { it.transaction }.filter {
            val date = java.time.Instant.ofEpochMilli(it.occurredAt).atZone(LIMA).toLocalDate()
            it.userId == ownerId && it.cardId == cardId && it.currency == line.currency.name && it.isRefundEligible() &&
                it.statementHistorical == historical &&
                date >= earliest && date <= line.occurredDate &&
                it.amountMinor - refunds.getRefundedAmount(ownerId, it.id) >= line.amountMinor
        }
        val normalized = MerchantAliasRules.normalize(line.description)
        val matching = candidates.filter {
            val description = it.merchantProvisionalText ?: it.merchantId?.let { merchantId ->
                // Catalog ids are preferable when the user resolved the merchant in review.
                line.description.takeIf { line.merchantId == merchantId }
            }
            description != null && MerchantAliasRules.normalize(description) == normalized
        }
        return matching.singleOrNull()?.id
    }

    private fun paymentFailure(error: Throwable): StatementLineFailureReason = when {
        error.message?.contains("exceeds current card debt", ignoreCase = true) == true -> StatementLineFailureReason.PaymentExceedsDebt
        error.message?.contains("Insufficient funds", ignoreCase = true) == true -> StatementLineFailureReason.InsufficientFunds
        error.message?.contains("currency mismatch", ignoreCase = true) == true -> StatementLineFailureReason.CurrencyMismatch
        error.message?.contains("account", ignoreCase = true) == true -> StatementLineFailureReason.SourceAccountInvalid
        else -> StatementLineFailureReason.RegistrationFailed
    }

    private fun rejected(reason: StatementLineFailureReason) = ConfirmStatementResult(0, emptyList(), false, reason)
    private fun reject(reason: StatementLineFailureReason): Nothing = throw LineRejected(reason)
    private class LineRejected(val reason: StatementLineFailureReason) : RuntimeException()

    /**
     * Recognizes a deposit movement previously registered by an earlier import whose random `importId`
     * (or pre-full-account fingerprint) is no longer present after purge, avoiding duplicate registration
     * while preserving multiple identical lines within the same statement via [claimedIds].
     */
    private suspend fun findExistingDepositMovement(
        ownerId: String,
        snapshot: StatementImportSnapshot,
        accountId: String,
        type: MovementType,
        line: StatementImportLine,
        occurredAt: Long,
    ): Transaction? {
        val claimedIds = snapshot.lines.mapNotNullTo(mutableSetOf()) { it.registeredMovementId }
        val expectedTexts = listOf(line.originalDescription, line.description)
            .map(::normalizedStatementText)
            .filter { it.isNotEmpty() }
            .toSet()
        if (expectedTexts.isEmpty()) return null
        return movements.observeTransactions(ownerId).first().asSequence()
            .map { it.transaction }
            .filter { tx ->
                tx.id !in claimedIds &&
                    tx.userId == ownerId &&
                    tx.cardId == null &&
                    tx.sourceAccountId == accountId &&
                    tx.type == type &&
                    tx.amountMinor == line.amountMinor &&
                    tx.currency == line.currency.name &&
                    tx.occurredAt == occurredAt &&
                    tx.status in ACTIVE_DEPOSIT_STATUSES &&
                    tx.syncStatus != MovementSyncStatus.FAILED_PERMANENT &&
                    tx.syncStatus != MovementSyncStatus.CONFLICT
            }
            .firstOrNull { tx ->
                listOfNotNull(tx.note, tx.merchantProvisionalText)
                    .map(::normalizedStatementText)
                    .any { it in expectedTexts }
            }
    }

    private companion object {
        val LIMA: ZoneId = com.kipu.app.core.di.LIMA_BUSINESS_ZONE
        val ACTIVE_DEPOSIT_STATUSES = setOf(TransactionStatus.ACTIVE, TransactionStatus.CONFIRMED, TransactionStatus.REVISED)
    }
}
