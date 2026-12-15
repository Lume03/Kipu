package com.kipu.app.feature.statements.data.local

import com.kipu.app.feature.statements.domain.StatementImportDebitCard
import com.kipu.app.feature.statements.domain.StatementLineKind
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.model.DebitCard

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.data.local.CardDao
import com.kipu.app.feature.accounts.data.local.CreditDao
import com.kipu.app.feature.accounts.data.local.openingDateInLima
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.statements.domain.STATEMENT_ZONE
import com.kipu.app.feature.statements.domain.StatementImportLine
import com.kipu.app.feature.statements.domain.StatementMovementMatch
import com.kipu.app.feature.statements.domain.StatementImportCard
import com.kipu.app.feature.statements.domain.StatementImportMatching
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomStatementImportMatching @Inject constructor(
    private val cards: CardDao,
    private val dao: StatementImportMatchingDao,
    private val instruments: ObserveInstruments,
    private val credit: CreditDao? = null,
    private val repository: FinancialInstrumentsRepository? = null,
) : StatementImportMatching {
    override suspend fun activeDebitCards(ownerId: String): List<StatementImportDebitCard> {
        val accounts = instruments.observeAccounts(true).first().filter { it.userId.value == ownerId && !it.isArchived && !it.isPlanLocked }.associateBy { it.id.value }
        return instruments.observeCards(true).first().filterIsInstance<DebitCard>()
            .filter { it.userId.value == ownerId && !it.isArchived && !it.isPlanLocked && accounts[it.linkedAccountId.value]?.currency == it.currency }
            .map { StatementImportDebitCard(it.id.value, it.issuer, it.alias, it.lastFourDigits, it.currency, it.linkedAccountId.value) }
    }

    override suspend fun hasAccountDuplicate(ownerId: String, accountId: String, amountMinor: Long, currency: Currency, date: LocalDate, kind: StatementLineKind): Boolean {
        val type = when (kind) {
            StatementLineKind.ACCOUNT_DEBIT -> "EXPENSE"
            StatementLineKind.ACCOUNT_CREDIT -> "INCOME"
            else -> return false
        }
        val zone = com.kipu.app.core.di.LIMA_BUSINESS_ZONE
        return dao.hasAccountDuplicate(ownerId, accountId, amountMinor, currency.name, type,
            date.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }

    override suspend fun activeCreditCards(ownerId: String): List<StatementImportCard> {
        val active = cards.getActive(ownerId).filter { it.type == "CREDIT" && !it.isArchived && it.deletedAt == null }
        val usdById = active.filter { it.currency == "USD" }.associateBy { it.id }
        val primaryByCompanion = active.filter { it.currency == "PEN" }.mapNotNull { pen ->
            val id = com.kipu.app.feature.accounts.domain.model.CreditLiabilityAccountIds.usdCompanionCardId(ownerId, pen.id)
            usdById[id]?.let { it.id to pen.id }
        }.toMap()
        return active.map {
            val currency = Currency.valueOf(it.currency)
            val primary = primaryByCompanion[it.id] ?: it.id
            val companionCurrency = if (primary in primaryByCompanion.values) {
                if (currency == Currency.PEN) Currency.USD else Currency.PEN
            } else null
            StatementImportCard(it.id, it.issuer, it.lastFourDigits, currency, it.openingDateInLima(), primary, companionCurrency)
        }
    }

    override suspend fun findCardMatch(ownerId: String, cardId: String, line: StatementImportLine): StatementMovementMatch? {
        val matches = findCardMatches(ownerId, cardId, line)
        return matches.firstOrNull()?.copy(ambiguous = matches.size > 1)
    }

    override suspend fun findCardMatches(ownerId: String, cardId: String, line: StatementImportLine): List<StatementMovementMatch> {
        if (line.kind !in setOf(StatementLineKind.PURCHASE, StatementLineKind.INSTALLMENT_PURCHASE, StatementLineKind.CARD_PAYMENT)) return emptyList()
        val isPayment = line.kind == StatementLineKind.CARD_PAYMENT
        val count = line.installmentCount ?: 1
        val date = line.occurredDate
        val window = if (count > 1) 0L else 2L
        val from = date.minusDays(window).atStartOfDay(STATEMENT_ZONE).toInstant().toEpochMilli()
        val until = date.plusDays(if (count > 1) 1 else 4).atStartOfDay(STATEMENT_ZONE).toInstant().toEpochMilli()
        val candidates = dao.cardCandidates(ownerId, cardId, line.amountMinor, line.currency.name,
            if (isPayment) "CARD_PAYMENT" else "CARD_PURCHASE", count,
            from, until, line.importId,
        ).filter { candidate ->
            val merchantId = line.merchantId ?: line.suggestedMerchantId
            when {
                isPayment -> true
                merchantId != null && candidate.merchantId != null -> merchantId == candidate.merchantId
                else -> listOfNotNull(candidate.merchantText, candidate.merchantName, candidate.note).any {
                    merchantsMatch(line.description, it) || (count > 1 && merchantsMatch(line.originalDescription, it))
                }
            }
        }
        val matches = if (!isPayment || candidates.isNotEmpty()) candidates else {
            val lastFour = cards.getById(ownerId, cardId)?.lastFourDigits ?: return emptyList()
            val cardNumber = Regex("(?<![0-9])${Regex.escape(lastFour)}(?![0-9])")
            dao.paymentDebits(ownerId, line.amountMinor, line.currency.name, from, until, line.importId)
                .filter { candidate -> listOfNotNull(candidate.merchantText, candidate.note).any {
                    val normalized = MerchantAliasRules.normalize(it)
                    cardNumber.containsMatchIn(normalized) && savingsPaymentLabel.containsMatchIn(normalized)
                } }
        }
        val exact = matches.filter { Instant.ofEpochMilli(it.occurredAt).atZone(STATEMENT_ZONE).toLocalDate() == date }
        val best = exact.ifEmpty { matches }
        return best.map { match ->
            StatementMovementMatch(match.id, match.merchantName ?: match.merchantText ?: match.note ?: "Pago de tarjeta",
                Instant.ofEpochMilli(match.occurredAt).atZone(STATEMENT_ZONE).toLocalDate(), match.amountMinor, line.currency,
                match.sourceAccountId)
        }
    }

    override suspend fun preferredPaymentAccount(ownerId: String, cardId: String, currency: Currency) =
        dao.preferredPaymentAccount(ownerId, cardId, currency.name)

    override suspend fun cardDebt(ownerId: String, cardId: String) = credit?.getSignedDebtForCard(ownerId, cardId)

    override suspend fun adjustOpeningDebt(ownerId: String, targets: Map<StatementImportCard, Long>): Result<Unit> =
        requireNotNull(repository).adjustCreditOpeningDebt(ownerId, targets.entries.associate {
            CardId(it.key.id) to Money(it.value, it.key.currency)
        })

}

private val merchantWordSeparator = Regex("[^a-z0-9]+")
private val savingsPaymentLabel = Regex("\\bpago\\s+(?:de\\s+)?(?:tc\\b|tarjeta(?:\\s+de)?\\s+credito\\b)")
private val paymentProcessor = Regex("^(?:(?:dlc|yape|plin|dl|izi|payu|merpago|niubiz|culqi|bcp) )+")
private val genericMerchantWords = setOf("cafe", "tienda", "compra", "pago", "mercado", "supermercado")

internal fun merchantsMatch(left: String, right: String): Boolean {
    fun normalize(text: String) = MerchantAliasRules.normalize(text).replace(merchantWordSeparator, " ").trim()
        .replace(paymentProcessor, "").split(' ').filter { it.isNotEmpty() && !it.all(Char::isDigit) }.joinToString(" ")
    val first = normalize(left)
    val second = normalize(right)
    if (first.isEmpty() || second.isEmpty()) return false
    val (shorter, longer) = if (first.length <= second.length) first to second else second to first
    return first == second || (shorter.length >= 3 && shorter !in genericMerchantWords && longer.startsWith("$shorter "))
}
