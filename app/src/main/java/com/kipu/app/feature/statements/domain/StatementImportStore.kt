package com.kipu.app.feature.statements.domain

import com.kipu.app.core.finance.domain.model.Currency
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

enum class StatementImportStatus { PENDING, COMPLETED, DISCARDED }
enum class StatementImportLineStatus { PENDING, REGISTERED, EXCLUDED }

data class StatementAccountTotals(
    val previousBalanceMinor: Long?,
    val debitsMinor: Long?,
    val creditsMinor: Long?,
    val closingBalanceMinor: Long?,
)

data class StatementImport(
    val id: String,
    val ownerId: String,
    val statementFingerprint: String,
    val issuer: String,
    val cardLastFour: String,
    val cycleStart: LocalDate,
    val cycleEnd: LocalDate,
    val dueDate: LocalDate?,
    val reconciledPen: Boolean?,
    val reconciledUsd: Boolean?,
    val cardId: String?,
    val status: StatementImportStatus,
    val createdAt: Long,
    val expiresAt: Long,
    val source: StatementSource = StatementSource.CREDIT_CARD,
    val accountReference: String? = null,
    val accountTotals: Map<Currency, StatementAccountTotals> = emptyMap(),
    val bankTotals: Map<Currency, Long> = emptyMap(),
)

data class StatementImportLine(
    val id: String,
    val importId: String,
    val ownerId: String,
    val lineFingerprint: String,
    val position: Int,
    val kind: StatementLineKind,
    val processDate: LocalDate,
    val occurredDate: LocalDate,
    val description: String,
    val amountMinor: Long,
    val currency: Currency,
    val installmentCount: Int?,
    val selected: Boolean,
    val categoryId: String? = null,
    val merchantId: String? = null,
    val sourceAccountId: String? = null,
    val possibleDuplicate: Boolean = false,
    val status: StatementImportLineStatus = StatementImportLineStatus.PENDING,
    val registeredMovementId: String? = null,
    val possibleOwnTransfer: Boolean = false,
    val suggestedMerchantId: String? = null,
    val rememberMerchantAlias: Boolean = true,
    val rememberMerchantCategory: Boolean = true,
    val originalDescription: String = description,
    /** Also records explicit rejection/removal, preventing suggestions on reopening. */
    val merchantReviewed: Boolean = false,
    val installmentNumber: Int? = null,
    val installmentPrincipalMinor: Long? = null,
    val installmentInterestMinor: Long? = null,
    val installmentBilledMinor: Long? = null,
    val installmentTeaBps: Int? = null,
    val duplicateDecision: StatementDuplicateDecision? = null,
    val duplicateTargetId: String? = null,
    val matchedMovement: StatementMovementMatch? = null,
    val suggestedSourceAccountId: String? = null,
    val historical: Boolean = false,
    val resolution: StatementLineResolution? = null,
    val installmentsMarked: Int = 0,
    val installmentsScheduled: Int = 0,
    val duplicateCandidates: List<StatementMovementMatch> = emptyList(),
)

data class StatementImportSnapshot(val statement: StatementImport, val lines: List<StatementImportLine>)
data class StatementImportSummary(
    val newCount: Int,
    val historicalCount: Int,
    val linkedCount: Int,
    val installmentsMarked: Int,
    val installmentsScheduled: Int,
    val skippedCount: Int,
    val bankTotals: Map<Currency, Long>,
    val kipuDebt: Map<Currency, Long>,
    val canAdjustOpeningDebt: Boolean = false,
)
data class StatementImportCandidate(val line: StatementLine, val selected: Boolean, val possibleDuplicate: Boolean)
data class StatementImportCreation(val statement: StatementImport, val created: Boolean)
data class StatementImportLineEdit(
    val description: String,
    val amountMinor: Long,
    val occurredDate: LocalDate,
    val categoryId: String?,
    val kind: StatementLineKind,
    val merchantId: String? = null,
    val sourceAccountId: String? = null,
) {
    init {
        require(description.isNotBlank() && description.length <= 120)
        require(amountMinor > 0)
        require(kind != StatementLineKind.INSTALLMENT_MONTHLY_CHARGE)
    }
}

interface StatementImportStore {
    suspend fun create(ownerId: String, parsed: ParsedStatement, matchedCardId: String?, lines: List<StatementImportCandidate>): StatementImportCreation
    suspend fun findByFingerprint(ownerId: String, fingerprint: String): StatementImport?
    fun observe(ownerId: String, importId: String): Flow<StatementImportSnapshot?>
    suspend fun readForConfirmation(ownerId: String, importId: String, lineId: String): StatementImportSnapshot?
    fun observePending(ownerId: String): Flow<List<StatementImport>>
    suspend fun setCard(ownerId: String, importId: String, cardId: String?): Boolean
    suspend fun setLineSelected(ownerId: String, lineId: String, selected: Boolean): Boolean
    suspend fun editLine(ownerId: String, lineId: String, edit: StatementImportLineEdit): Boolean
    suspend fun setMerchantSuggestion(ownerId: String, lineId: String, merchantId: String?): Boolean
    suspend fun chooseMerchant(ownerId: String, lineId: String, merchantId: String?, categoryId: String?): Boolean
    suspend fun setRememberMerchantAlias(ownerId: String, lineId: String, remember: Boolean): Boolean
    suspend fun setRememberMerchantCategory(ownerId: String, lineId: String, remember: Boolean): Boolean
    suspend fun setAllSelected(ownerId: String, importId: String, selected: Boolean)
    suspend fun discard(ownerId: String, importId: String): Boolean
    suspend fun markLineRegistered(ownerId: String, lineId: String, movementId: String): Boolean
    suspend fun markLineResolved(ownerId: String, lineId: String, movementId: String, resolution: StatementLineResolution,
        installmentsMarked: Int = 0, installmentsScheduled: Int = 0): Boolean = markLineRegistered(ownerId, lineId, movementId)
    suspend fun setDuplicateDecision(ownerId: String, lineId: String, decision: StatementDuplicateDecision): Boolean = false
    suspend fun setDuplicateTarget(ownerId: String, lineId: String, targetId: String): Boolean = false
    suspend fun excludeLine(ownerId: String, lineId: String): Boolean = setLineSelected(ownerId, lineId, false)
    suspend fun complete(ownerId: String, importId: String): Boolean
    suspend fun isLatestCompletedCreditStatement(statement: StatementImport): Boolean = false
    suspend fun purgeExpired(ownerId: String, now: Long): Int
}
