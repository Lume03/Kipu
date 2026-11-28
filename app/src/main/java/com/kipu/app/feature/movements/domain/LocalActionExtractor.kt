package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate

internal object LocalActionExtractor {
    private val source = Regex("""\b(?:de|desde) (.+?)(?= a |$)""")
    private val destination = Regex("""\ba (.+)$""")
    private val accountCue = Regex("""\b(?:con|desde) (.+)$""")
    private val isoDate = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val dayOfMonth = Regex("""\bel ([1-9]|[12]\d|3[01])\b""")
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val monthNames = months.joinToString("|")
    private val month = Regex("""\b(?:(?:el )?([1-9]|[12]\d|3[01]) de|en|para|hasta) ($monthNames)(?: de (\d{4}))?\b""")
    private val nextDay = Regex("""\b(?:manana|el dia siguiente)\b""")
    private val goalName = Regex("""\bpara\s+(?:un[ao]?\s+|el\s+|la\s+)?(.+?)(?=\s+(?:en (?:$monthNames)|con|desde|hasta|para el|el \d+|mañana)\b|[;!?]|$)""", RegexOption.IGNORE_CASE)
    private val budgetName = Regex("""\bpresupuesto\s+(?:para|de)\s+(.+?)(?=\s+(?:de\s+\d|en|al|por)\b|[;!?]|$)""", RegexOption.IGNORE_CASE)
    private val budgetCategory = Regex("""\b(?:en|para) (.+?)(?= (?:al mes|a la semana|por semana|desde|hasta)\b|[;!?]|$)""")
    private val payable = Regex("""\b(?:debo|me presto|me prestaron)\b""")
    private val receivable = Regex("""\b(?:le preste|me debe(?:n)?)\b""")
    private val counterpartyAfter = Regex("""\b(?:a|de|del)\s+(?:(?:el|la)\s+)?(.+?)(?=[,;!?]|\s+(?:le pago|me paga|vence|el \d+|en \d+|con|desde|para|por|\d+)\b|$)""", RegexOption.IGNORE_CASE)
    private val lenderBefore = Regex("""^(?:(?:el|la)\s+)?(.+?)\s+me\s+prest[oó]\b""", RegexOption.IGNORE_CASE)
    private val debtorBefore = Regex("""^(.+?)\s+me\s+debe\b""", RegexOption.IGNORE_CASE)
    private val count = Regex("""\b(\d+) cuotas\b""")
    private val payment = Regex("""\bcuotas de (.+)$""")
    private val installmentCue = Regex("""\bcuotas\b""")
    private val weekly = Regex("""\b(?:semanal(?:es)?|al semana|a la semana|por semana|cada semana)\b""")
    private val monthly = Regex("""\b(?:mensual(?:es)?|al mes|por mes|cada mes)\b""")
    private val fortnightly = Regex("""\b(?:quincenal(?:es)?|cada quincena)\b""")
    private val otherCurrency = Regex("""[€£]|\b(?:eur|euros?|gbp|libras esterlinas|mxn|pesos mexicanos|cop|pesos colombianos)\b""")

    fun currency(phrase: String, context: MovementDraftContext, parser: LocalRuleParser): Currency =
        parser.explicitCurrency(phrase) ?: context.accounts.map { it.currency }.distinct().singleOrNull() ?: Currency.PEN

    fun extract(
        kind: LocalIntent, phrase: String, context: MovementDraftContext, parser: LocalRuleParser, currency: Currency,
    ): ActionProposal {
        val text = MerchantAliasRules.normalize(parser.joinSpokenNumbers(phrase))
        if (otherCurrency.containsMatchIn(text)) return ActionProposal.Unsupported(UnsupportedActionReason.OTHER_CURRENCY)
        val withoutDates = dayOfMonth.replace(month.replace(isoDate.replace(text, " "), " "), " ").trim()
        val date = actionDate(text, context.today, parser)
        val accounts = context.accounts.filter { it.currency == currency }
        fun findAccount(query: String, candidates: List<DraftAccount> = accounts) =
            DraftAccountMatcher.find(query, candidates, MovementType.EXPENSE, currency)
        val mentionedAccount = accountCue.find(text)?.groupValues?.get(1)?.let { findAccount(it).selected }
        return when (kind) {
            LocalIntent.TRANSFERENCIA -> {
                val card = LocalIntentClassifier.cardPayment.find(withoutDates)
                val from = source.find(withoutDates).takeIf { card == null }
                val origin = if (card != null) mentionedAccount else from?.groupValues?.get(1)?.let { findAccount(it).selected }
                val target = if (card == null) {
                    destination.find(withoutDates, from?.range?.last?.plus(1) ?: 0)?.groupValues?.get(1)
                        ?.let { findAccount(it).selected }
                } else {
                    val tail = withoutDates.substring(card.range.first).substringBefore(" con ").substringBefore(" desde ")
                    findAccount(tail.substring(card.value.lastIndexOf(' ') + 1), accounts.filter {
                        it.isCredit || it.accountType == AccountType.CREDIT_LIABILITY
                    }).selected
                }
                val amount = card?.value?.let(parser::explicitAmount)
                    ?: parser.explicitAmount(findAccount(withoutDates).amountText)
                ActionProposal.Transfer(currency, amount, origin?.id,
                    target?.id?.takeUnless { it == origin?.id }, date)
            }
            LocalIntent.META -> ActionProposal.Goal(
                currency, parser.explicitAmount(findAccount(withoutDates).amountText),
                goalName.find(phrase)?.groups?.get(1)?.value?.shortName()?.takeUnless {
                    MerchantAliasRules.normalize(it) in months || month.matches(MerchantAliasRules.normalize(it))
                },
                date?.takeIf { it.isAfter(context.today) }, accountId = mentionedAccount?.id,
            )
            LocalIntent.PRESUPUESTO -> {
                val categoryText = budgetCategory.find(text)?.groupValues?.get(1)?.trimEnd('.', ' ')
                val category = context.categories.singleOrNull {
                    (it.type == null || it.type == MovementType.EXPENSE) && MerchantAliasRules.normalize(it.name) == categoryText
                }
                ActionProposal.Budget(
                    currency, parser.explicitAmount(withoutDates),
                    budgetName.find(phrase)?.groups?.get(1)?.value?.shortName() ?: category?.name,
                    listOfNotNull(category?.id),
                    when {
                        monthly.containsMatchIn(text) -> BudgetPeriodType.MONTHLY
                        weekly.containsMatchIn(text) -> BudgetPeriodType.WEEKLY
                        else -> null
                    },
                    date,
                )
            }
            LocalIntent.DEUDA -> {
                val direction = when {
                    payable.containsMatchIn(text) -> DebtObligationType.PAYABLE
                    receivable.containsMatchIn(text) -> DebtObligationType.RECEIVABLE
                    else -> null
                }
                val countMatch = count.find(withoutDates)
                val quantities = listOfNotNull(countMatch?.range?.first, payment.find(withoutDates)?.range?.first)
                val principalText = withoutDates.take(quantities.minOrNull() ?: withoutDates.length)
                val amount = parser.explicitAmount(findAccount(principalText).amountText)
                val installments = if (installmentCue.containsMatchIn(text)) {
                    val number = countMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..SetDebtSchedule.MAX_INSTALLMENTS }
                    val paymentMinor = payment.find(withoutDates)?.groups?.get(1)?.value?.let(parser::explicitAmount)
                        ?.takeUnless { amount != null && number != null && it * number < amount }
                    ActionProposal.Installments(number, paymentMinor, frequency = when {
                        monthly.containsMatchIn(text) -> LoanFrequency.MONTHLY
                        weekly.containsMatchIn(text) -> LoanFrequency.WEEKLY
                        fortnightly.containsMatchIn(text) -> LoanFrequency.EVERY_TWO_WEEKS
                        else -> null
                    })
                } else null
                val party = sequenceOf(lenderBefore, debtorBefore, counterpartyAfter).firstNotNullOfOrNull {
                    it.find(phrase)?.groups?.get(1)?.value?.shortName()
                }
                ActionProposal.Debt(currency, amount, direction, party, date, mentionedAccount?.id, installments)
            }
            LocalIntent.AMBIGUA -> ActionProposal.Unsupported(UnsupportedActionReason.MIXED)
            LocalIntent.MOVIMIENTOS -> error("This extractor only handles new actions")
        }
    }

    fun isComplete(proposal: ActionProposal, phrase: String): Boolean = when (proposal) {
        is ActionProposal.Transfer -> proposal.amountMinor != null && proposal.originId != null && proposal.destinationId != null
        is ActionProposal.Goal -> proposal.amountMinor != null && proposal.name != null &&
            (proposal.deadline != null || !hasDateCue(phrase))
        is ActionProposal.Budget -> proposal.amountMinor != null && proposal.name != null && proposal.period != null &&
            (proposal.categoryIds.isNotEmpty() || !budgetCategory.containsMatchIn(MerchantAliasRules.normalize(phrase)))
        is ActionProposal.Debt -> proposal.amountMinor != null && proposal.direction != null && proposal.counterparty != null &&
            (proposal.installments == null ||
                (proposal.installments.count != null && proposal.installments.paymentMinor != null && proposal.dueDate != null))
        is ActionProposal.Unsupported -> proposal.reason == UnsupportedActionReason.OTHER_CURRENCY
        is ActionProposal.Movements -> true
    }

    private fun hasDateCue(phrase: String): Boolean {
        val text = MerchantAliasRules.normalize(phrase)
        return isoDate.containsMatchIn(text) || month.containsMatchIn(text) || nextDay.containsMatchIn(text) ||
            dayOfMonth.containsMatchIn(text) || text.contains(" hasta ") || text.contains(" para el ")
    }

    private fun actionDate(text: String, today: LocalDate, parser: LocalRuleParser): LocalDate? {
        isoDate.find(text)?.value?.let { return runCatching { LocalDate.parse(it) }.getOrNull() }
        parser.explicitDate(text, today)?.let { return it }
        if (nextDay.containsMatchIn(text)) return today.plusDays(1)
        month.find(text)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: 1
            val number = months.indexOf(match.groupValues[2]) + 1
            val year = match.groupValues[3].toIntOrNull()
            return runCatching {
                val date = LocalDate.of(year ?: today.year, number, day)
                if (year != null || date.isAfter(today)) date else date.plusYears(1)
            }.getOrNull()
        }
        val day = dayOfMonth.find(text)?.groupValues?.get(1)?.toInt() ?: return null
        return (0L..2L).firstNotNullOfOrNull { offset ->
            val candidate = today.withDayOfMonth(1).plusMonths(offset)
            candidate.withDayOfMonth(day.coerceAtMost(candidate.lengthOfMonth()))
                .takeIf { day <= candidate.lengthOfMonth() && it.isAfter(today) }
        }
    }

    private fun String.shortName(): String? =
        trim().trimEnd('.', ',', ';').takeIf { it.any(Char::isLetter) && it.codePointCount(0, it.length) <= 60 }
}
