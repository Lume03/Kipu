package com.kipu.app.feature.statements.domain

import com.kipu.app.core.finance.domain.model.Currency
import java.time.LocalDate

data class StatementImportCard(
    val id: String, val issuer: String, val lastFour: String, val currency: Currency,
    val openedAt: LocalDate? = null,
    val primaryCardId: String = id,
    val companionCurrency: Currency? = null,
) {
    val supportedCurrencies: Set<Currency> get() = setOfNotNull(currency, companionCurrency)
}

data class StatementMovementMatch(
    val id: String,
    val description: String,
    val occurredDate: LocalDate,
    val amountMinor: Long,
    val currency: Currency,
    val sourceAccountId: String? = null,
    val ambiguous: Boolean = false,
)

enum class StatementDuplicateDecision { LINK, IMPORT_ANYWAY, SKIP }
enum class StatementLineResolution { NEW, HISTORICAL, LINKED }

internal val STATEMENT_ZONE: java.time.ZoneId = com.kipu.app.core.di.LIMA_BUSINESS_ZONE

internal fun StatementImportCard.isHistorical(date: LocalDate): Boolean = openedAt?.let { date < it } == true

internal fun StatementImportLine.canAutoLink(): Boolean =
    kind == StatementLineKind.CARD_PAYMENT || (installmentNumber ?: 1) > 1 || duplicateCandidates.size > 1

data class StatementImportDebitCard(val id: String, val issuer: String, val alias: String?, val lastFour: String,
    val currency: Currency, val linkedAccountId: String)

interface StatementImportMatching {
    suspend fun activeDebitCards(ownerId: String): List<StatementImportDebitCard>
    suspend fun hasAccountDuplicate(ownerId: String, accountId: String, amountMinor: Long, currency: Currency, date: LocalDate, kind: StatementLineKind): Boolean
    suspend fun activeCreditCards(ownerId: String): List<StatementImportCard>
    suspend fun findCardMatch(ownerId: String, cardId: String, line: StatementImportLine): StatementMovementMatch?
    suspend fun findCardMatches(ownerId: String, cardId: String, line: StatementImportLine): List<StatementMovementMatch> =
        listOfNotNull(findCardMatch(ownerId, cardId, line))
    suspend fun preferredPaymentAccount(ownerId: String, cardId: String, currency: Currency): String?
    suspend fun cardDebt(ownerId: String, cardId: String): Long?
    suspend fun adjustOpeningDebt(ownerId: String, targets: Map<StatementImportCard, Long>): Result<Unit> =
        Result.failure(UnsupportedOperationException())
}
