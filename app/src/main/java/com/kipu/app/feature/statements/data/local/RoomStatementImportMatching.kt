package com.kipu.app.feature.statements.data.local

import com.kipu.app.feature.statements.domain.StatementImportDebitCard
import com.kipu.app.feature.statements.domain.StatementLineKind
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.model.DebitCard

import com.kipu.app.core.finance.domain.model.Currency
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
        val zone = ZoneId.of("America/Lima")
        return dao.hasAccountDuplicate(ownerId, accountId, amountMinor, currency.name, type,
            date.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }

    override suspend fun activeCreditCards(ownerId: String) = cards.getActive(ownerId)
        .filter { it.type == "CREDIT" && !it.isArchived && it.deletedAt == null && it.userId == ownerId }
        .map { StatementImportCard(it.id, it.issuer, it.lastFourDigits, Currency.valueOf(it.currency), it.openingDateInLima()) }

    override suspend fun findCardMatch(ownerId: String, cardId: String, line: StatementImportLine): StatementMovementMatch? {
        if (line.kind !in setOf(StatementLineKind.PURCHASE, StatementLineKind.INSTALLMENT_PURCHASE, StatementLineKind.CARD_PAYMENT)) return null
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
            val lastFour = cards.getById(ownerId, cardId)?.lastFourDigits ?: return null
            val cardNumber = Regex("(?<![0-9])${Regex.escape(lastFour)}(?![0-9])")
            dao.paymentDebits(ownerId, line.amountMinor, line.currency.name, from, until, line.importId)
                .filter { candidate -> listOfNotNull(candidate.merchantText, candidate.note).any {
                    val normalized = MerchantAliasRules.normalize(it)
                    cardNumber.containsMatchIn(normalized) && savingsPaymentLabel.containsMatchIn(normalized)
                } }
        }
        val exact = matches.filter { Instant.ofEpochMilli(it.occurredAt).atZone(STATEMENT_ZONE).toLocalDate() == date }
        val best = exact.ifEmpty { matches }
        val match = best.firstOrNull() ?: return null
        return StatementMovementMatch(match.id, match.merchantName ?: match.merchantText ?: match.note ?: "Pago de tarjeta",
            Instant.ofEpochMilli(match.occurredAt).atZone(STATEMENT_ZONE).toLocalDate(), match.amountMinor, line.currency,
            match.sourceAccountId, ambiguous = best.size > 1)
    }

    override suspend fun preferredPaymentAccount(ownerId: String, cardId: String, currency: Currency) =
        dao.preferredPaymentAccount(ownerId, cardId, currency.name)

    override suspend fun cardDebt(ownerId: String, cardId: String) = credit?.getOutstandingBalanceForCard(ownerId, cardId)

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
