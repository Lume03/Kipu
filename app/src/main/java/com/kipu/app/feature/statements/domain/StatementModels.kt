package com.kipu.app.feature.statements.domain

import com.kipu.app.core.finance.domain.model.Currency
import java.time.LocalDate

data class StatementWord(val text: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float)

data class StatementPage(val index: Int, val width: Float, val height: Float, val words: List<StatementWord>)

sealed interface StatementReadResult {
    data object PasswordRequired : StatementReadResult
    data object WrongPassword : StatementReadResult
    data object NoExtractableText : StatementReadResult
    data object Unreadable : StatementReadResult
    data class Opened(val pages: List<StatementPage>) : StatementReadResult
}

@JvmInline
value class DocumentRef(val value: String)

interface StatementDocumentReader {
    suspend fun read(document: DocumentRef, password: CharArray? = null): StatementReadResult
}

enum class StatementSource { CREDIT_CARD, DEPOSIT_ACCOUNT }

enum class StatementLineKind {
    PURCHASE, INSTALLMENT_PURCHASE, CARD_PAYMENT, POINTS_REDEMPTION, REFUND,
    INTEREST, INSURANCE, FEE, INSTALLMENT_MONTHLY_CHARGE, UNKNOWN,
    ACCOUNT_DEBIT, ACCOUNT_CREDIT,
}

data class StatementLine(
    val kind: StatementLineKind,
    val processDate: LocalDate,
    val occurredDate: LocalDate,
    val description: String,
    val amountMinor: Long,
    val currency: Currency,
    val installmentNumber: Int? = null,
    val installmentCount: Int? = null,
    val installmentTotalMinor: Long? = null,
    val defaultSelected: Boolean,
    val fingerprint: String,
    val possibleOwnTransfer: Boolean = false,
    val installmentPrincipalMinor: Long? = null,
    val installmentInterestMinor: Long? = null,
    val installmentBilledMinor: Long? = null,
    val installmentTeaBps: Int? = null,
) {
    init {
        require(amountMinor > 0)
    }
}

data class StatementCurrencyTotals(
    val previousBalanceMinor: Long?,
    val subtotalMinor: Long?,
    val summaryChargesMinor: Long,
    val billedMinor: Long?,
    val accountDebitsMinor: Long? = null,
    val accountCreditsMinor: Long? = null,
    val closingBalanceMinor: Long? = null,
    val bankTotalMinor: Long? = null,
)

data class StatementReconciliation(
    val subtotalDifferenceMinor: Long?,
    val billedDifferenceMinor: Long?,
    val accountCreditsDifferenceMinor: Long? = 0L,
) {
    val matches: Boolean get() = subtotalDifferenceMinor == 0L && billedDifferenceMinor == 0L && accountCreditsDifferenceMinor == 0L
}

data class ParsedStatement(
    val issuer: String,
    val cardLastFour: String,
    val cycleStart: LocalDate,
    val cycleEnd: LocalDate,
    val dueDate: LocalDate?,
    val lines: List<StatementLine>,
    val totals: Map<Currency, StatementCurrencyTotals>,
    val reconciliation: Map<Currency, StatementReconciliation>,
    val fingerprint: String,
    val source: StatementSource = StatementSource.CREDIT_CARD,
    val accountReference: String? = null,
)

sealed interface StatementParseResult {
    data class Parsed(val statement: ParsedStatement) : StatementParseResult
    data object Unsupported : StatementParseResult
    data object InvalidStatement : StatementParseResult
}

interface StatementParser {
    fun canParse(pages: List<StatementPage>): Boolean
    fun parse(pages: List<StatementPage>): StatementParseResult
}
