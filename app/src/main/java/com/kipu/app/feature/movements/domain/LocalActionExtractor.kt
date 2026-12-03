package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate

internal object LocalActionExtractor {
    private val transferDirection = Regex("""\b(de|desde|a) """)
    private val cardOrigin = Regex("""\s+(?:(?:con|desde)\s+|en (?=(?:efectivo|cash|sencillo)\b))""")
    private val accountCue = Regex("""\b(?:con|desde) (.+)$""")
    private val trailingIn = Regex("""\s+en (.+)$""")
    private val isoDate = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val dayOfMonth = Regex("""\bel ([1-9]|[12]\d|3[01])\b""")
    private val months = MovementLexicon.months
    private val monthNames = MovementLexicon.monthNames
    private val dayRangeMonth = Regex("""\bdel ([1-9]|[12]\d|3[01]) al ([1-9]|[12]\d|3[01]) de ($monthNames)(?: de (\d{4}))?\b""")
    private val month = Regex("""\b(?:(?:el )?([1-9]|[12]\d|3[01]) de|en|para|hasta) ($monthNames)(?: de (\d{4}))?\b""")
    private val nextDay = Regex("""\b(?:manana|el dia siguiente)\b""")
    private val amountStart = """(?:(?:s/|(?:us)?\$|pen|usd)\s*)?\d"""
    private val goalInitialClause = Regex("""\s+(?:y\s+)?(?:ya\s+(?:tengo|junt[eé]|llevo|ahorr[eé])|empiezo\s+con|empezando\s+con)\b.*$""", RegexOption.IGNORE_CASE)
    private val goalModelDigit = """(?<!\b(?:iphone|galaxy|pixel|playstation|ps|xbox|switch|windows)\s)\d{2,}"""
    private val goalName = Regex("""\bpara\s+(?:un[ao]?\s+|el\s+|la\s+)?(.+?)(?=\s+(?:(?:de|por)\s+$amountStart|fecha\s+l[ií]mite\b|en (?:$monthNames)\b|(?:con|desde|hasta|para el|el \d+|mañana)\b|(?:y\s+)?(?:ya\s+(?:tengo|junt[eé]|llevo|ahorr[eé])|empiezo\s+con|empezando\s+con)\b|(?:(?:s/|(?:us)?\$|pen|usd)\s*\d|$goalModelDigit))|[;!?]|$)""", RegexOption.IGNORE_CASE)
    private val wishGoalName = Regex("""\b(?:sue[nñ]o\s+con|me\s+gustar[ií]a)\s+(?:(?:comprarme|comprar|tener|ir\s+a|viajar\s+a|armar|hacer)\s+)?(?:un[ao]?\s+|el\s+|la\s+)?(.+?)(?=\s+(?:(?:de|por)\s+$amountStart|fecha\s+l[ií]mite\b|en (?:$monthNames)\b|(?:con|desde|hasta|para el|el \d+|mañana)\b|(?:y\s+)?(?:ya\s+(?:tengo|junt[eé]|llevo|ahorr[eé])|empiezo\s+con|empezando\s+con)\b|(?:(?:s/|(?:us)?\$|pen|usd)\s*\d|$goalModelDigit))|[;!?]|$)""", RegexOption.IGNORE_CASE)
    private val emergency = Regex("""\bfondo de emergencia\b""")
    private val trip = Regex("""\b(?:viajes?|vacaciones|escapada)\b""")
    private val tech = Regex("""\b(?:laptop|portatil|computadora|celular|tablet|tecnologia)\b""")
    private val budgetName = Regex("""\bpresupuesto\s+(?:para|de)\s++(?!$amountStart)(.+?)(?=\s+(?:de\s+$amountStart|en\b|(?:al|por|cada) (?:dia|mes|semana|quincena)\b|a la semana\b)|[;!?]|$)""", RegexOption.IGNORE_CASE)
    private val statedBudgetName = Regex("""\b(?:llamad[oa]|de nombre)\s+(.+?)(?=\s+(?:(?:de|por)\s+$amountStart|con\s+(?:un\s+)?l[ií]mite\b|(?:para|en)\s+la\s+categor[ií]a\b|(?:al|por|cada)\s+mes\b)|[,;!?]|$)""", RegexOption.IGNORE_CASE)
    private val budgetCategory = Regex("""\b(?:en|para) (.+?)(?=\s+(?:de $amountStart|(?:al|por|cada) (?:dia|mes|semana|quincena)\b|a la semana\b|(?:diari[oa]|semanal|quincenal|mensual)(?:es)?\b|(?:desde|hasta)\b)|[;!?]|$)""")
    private val counterpartyAfter = Regex("""\b(?:a|al|de|del)\s+(?:(?:el|la|mi)\s+)?+(?!$amountStart|(?:un[ao]?s?\s+|mi cuenta|cuentas?|cuotas?|pr[eé]stamo|pagar|cobrar|devolver|ayer|hoy|anteayer|anoche|ma[nñ]ana|lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo|la semana|el mes|$monthNames)\b)(.+?)(?=[,;!?]|\s+(?:(?:y\s+)?(?:le pago|me paga|me devuelve|se los devuelvo)|vence|porque|xq|el \d+|en|con|desde|para|por|$amountStart\d*)\b|$)""", RegexOption.IGNORE_CASE)
    private val lenderBefore = Regex("""^(?:(?:el|la)\s+)?(.+?)\s+me\s+(?:prest[oó]|prestaron|(?:dio|dieron|otorg[oó]|aprob[oó])\s+(?:un\s+)?pr[eé]stamo)(?![\p{L}\p{M}\p{N}_])""", RegexOption.IGNORE_CASE)
    private val debtorBefore = Regex("""^((?:(?!\b(?:puse|pagu[eé]|gast[eé]|compr[eé]|y)\b)[^,;.!?\d])+?)\s+me\s+(?:qued[oó]\s+debiendo|(?:(?:lo|la|los|las)\s+)?deben?)\b""", RegexOption.IGNORE_CASE)
    private val debtAccountCue = Regex("""\b(?:con|desde|(?:en|a) (?:mi |la )?cuenta(?: de)?) (.+)$""")
    private val count = Regex("""\b(\d+) cuotas\b""")
    private val payment = Regex("""\bcuotas(?: (?:semanales|quincenales|mensuales))? de ($amountStart\d*(?:[.,]\d+)*)""")
    private val installmentCue = Regex("""\bcuotas?\b""")
    private val annualInterest = Regex("""\b(?:tea|tasa efectiva anual|interes anual)(?: de)?\s*:?\s*(\d+(?:[.,]\d+)?)\s*(?:%|por ciento)""")
    private val previouslyPaid = Regex("""\b(?:ya (?:pague|abone) (\d+) cuotas?|(\d+) cuotas? (?:ya )?pagadas)\b""")
    private val daily = Regex("""\b(?:diari[oa]s?|al dia|por dia|cada dia)\b""")
    private val weekly = Regex("""\b(?:semanal(?:es)?|al semana|a la semana|por semana|cada semana)\b""")
    private val monthly = Regex("""\b(?:mensual(?:es)?|al mes|por mes|cada mes)\b""")
    private val fortnightly = Regex("""\b(?:quincenal(?:es)?|por quincena|cada quincena)\b""")
    private val otherCurrency = Regex("""[€£¥]|\b(?:eur|euros?|gbp|libras?(?: esterlinas?)?|mxn|pesos mexicanos|cop|pesos colombianos|clp|pesos chilenos|ars|pesos argentinos|jpy|yenes?|yen|brl|reales(?=\s+(?:en|de|por|con|para|hoy|ayer|anteayer|anoche)\b|$)|bob|bolivianos?|chf|francos? suizos?|cad|aud)\b""")

    internal fun hasOtherCurrency(phrase: String): Boolean =
        otherCurrency.containsMatchIn(MerchantAliasRules.normalize(phrase))

    fun currency(phrase: String, context: MovementDraftContext, parser: LocalRuleParser): Currency =
        parser.explicitCurrency(phrase) ?: context.accounts.map { it.currency }.distinct().singleOrNull() ?: Currency.PEN

    fun extract(
        kind: LocalIntent, phrase: String, context: MovementDraftContext, parser: LocalRuleParser, currency: Currency,
    ): ActionProposal {
        val note = LocalIntentClassifier.actionNote.find(phrase)
            .takeIf { kind in setOf(LocalIntent.TRANSFERENCIA, LocalIntent.DEUDA, LocalIntent.SUSCRIPCION, LocalIntent.COMPRA_EN_CUOTAS) }
        val body = phrase.take(note?.range?.first ?: phrase.length).trim()
        val text = MerchantAliasRules.normalize(parser.joinSpokenNumbers(body))
        if (otherCurrency.containsMatchIn(text)) return ActionProposal.Unsupported(UnsupportedActionReason.OTHER_CURRENCY)
        val withoutDates = dayOfMonth.replace(month.replace(dayRangeMonth.replace(isoDate.replace(text, " "), " "), " "), " ").trim()
        val date = actionDate(text, context.today, parser, monthEnd = kind == LocalIntent.META)
        val accounts = context.accounts.filter { it.currency == currency }
        fun findAccount(query: String, candidates: List<DraftAccount> = accounts) =
            DraftAccountMatcher.find(query, candidates, MovementType.EXPENSE, currency)
        val mentionedAccount = accountCue.find(text)?.groupValues?.get(1)?.let { findAccount(it).selected }
            ?: trailingIn.find(withoutDates)?.groupValues?.get(1)?.let { findAccount(it).selected }
        return when (kind) {
            LocalIntent.TRANSFERENCIA -> extractTransfer(text, note?.groups?.get(1)?.value, context, parser, currency)
            LocalIntent.META -> {
                val joinedBody = goalInitialClause.replace(parser.joinSpokenNumbers(body), "").trim()
                val rawName = (goalName.find(joinedBody) ?: wishGoalName.find(joinedBody))?.groups?.get(1)?.value
                val cleanedName = rawName?.let { n ->
                    if (mentionedAccount != null) {
                        n.replace(Regex("""\s+en\s+${Regex.escape(mentionedAccount.name)}$""", RegexOption.IGNORE_CASE), "")
                    } else n
                }?.shortName()?.takeUnless {
                    MerchantAliasRules.normalize(it) in months || month.matches(MerchantAliasRules.normalize(it))
                } ?: emergency.find(text)?.value
                val goalAmountScope = goalInitialClause.replace(withoutDates, "").trim()
                val idea = when {
                    emergency.containsMatchIn(text) -> "emergency"
                    trip.containsMatchIn(text) -> "trip"
                    tech.containsMatchIn(text) -> "tech"
                    else -> null
                }
                ActionProposal.Goal(
                    currency, parser.explicitAmount(findAccount(goalAmountScope).amountText),
                    cleanedName?.replaceFirstChar(Char::uppercaseChar), date?.takeIf { it.isAfter(context.today) },
                    ideaKey = idea, accountId = mentionedAccount?.id,
                )
            }
            LocalIntent.PRESUPUESTO -> {
                val joinedBody = parser.joinSpokenNumbers(body)
                val explicitName = statedBudgetName.find(joinedBody)
                val scope = explicitName?.let { match -> withoutDates.replace(MerchantAliasRules.normalize(match.value), " ") }
                    ?: withoutDates
                val categoryText = budgetCategory.find(scope)?.groupValues?.get(1)
                    ?.removePrefix("la categoria ")?.removePrefix("categoria ")?.trimEnd('.', ',', ' ')
                val category = resolveBudgetCategory(categoryText, context)
                ActionProposal.Budget(
                    currency, parser.explicitAmount(withoutDates),
                    (explicitName ?: budgetName.find(joinedBody))?.groups?.get(1)?.value?.shortName() ?: category?.name,
                    listOfNotNull(category?.id),
                    when {
                        daily.containsMatchIn(text) -> BudgetPeriodType.DAILY
                        monthly.containsMatchIn(text) -> BudgetPeriodType.MONTHLY
                        fortnightly.containsMatchIn(text) -> BudgetPeriodType.BIWEEKLY
                        weekly.containsMatchIn(text) -> BudgetPeriodType.WEEKLY
                        date != null -> BudgetPeriodType.CUSTOM_RANGE
                        else -> BudgetPeriodType.MONTHLY
                    },
                    date,
                )
            }
            LocalIntent.DEUDA -> {
                val direction = when {
                    LocalIntentClassifier.payableOpening.containsMatchIn(text) -> DebtObligationType.PAYABLE
                    LocalIntentClassifier.receivableOpening.containsMatchIn(text) -> DebtObligationType.RECEIVABLE
                    else -> null
                }
                val loanText = previouslyPaid.replace(annualInterest.replace(withoutDates, " "), " ")
                val countMatch = count.find(loanText)
                val paymentMatch = payment.find(loanText)
                val principalText = loanText.take(listOfNotNull(countMatch?.range?.first, paymentMatch?.range?.first).minOrNull()
                    ?: loanText.length)
                val amount = parser.explicitAmount(findAccount(principalText).amountText)
                val installments = if (installmentCue.containsMatchIn(text)) {
                    val number = countMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..SetDebtSchedule.MAX_INSTALLMENTS }
                    val paid = previouslyPaid.find(text)?.let { (it.groups[1] ?: it.groups[2])?.value?.toIntOrNull() }
                    val interest = annualInterest.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
                        ?.takeIf { it.isFinite() }
                    ActionProposal.Installments(number, paymentMatch?.groupValues?.get(1)?.let(parser::explicitAmount),
                        annualInterestPercent = interest, frequency = when {
                        monthly.containsMatchIn(text) -> LoanFrequency.MONTHLY
                        weekly.containsMatchIn(text) -> LoanFrequency.WEEKLY
                        fortnightly.containsMatchIn(text) -> LoanFrequency.EVERY_TWO_WEEKS
                        else -> LoanFrequency.MONTHLY
                    }, previouslyPaid = paid)
                } else null
                val party = sequenceOf(lenderBefore, debtorBefore, counterpartyAfter).firstNotNullOfOrNull {
                    it.find(body)?.groups?.get(1)?.value?.shortName()?.replaceFirstChar(Char::uppercaseChar)
                }
                val account = debtAccountCue.find(withoutDates)?.groups?.get(1)?.value?.let { scope ->
                    findAccount(scope, accounts.filterNot { it.isCredit || it.accountType == AccountType.CREDIT_LIABILITY })
                        .selected?.id
                }
                ActionProposal.Debt(currency, amount, direction, party, date?.takeIf { !it.isBefore(context.today) }, account, installments,
                    note = note?.groups?.get(1)?.value?.trim()?.take(300))
            }
            LocalIntent.SUSCRIPCION -> LocalPurchaseAndSubscription.subscription(text, context, parser, currency, body)
            LocalIntent.COMPRA_EN_CUOTAS -> LocalPurchaseAndSubscription.purchase(
                text, note?.groups?.get(1)?.value?.trim()?.take(300), context, parser, currency,
            )
            LocalIntent.AMBIGUA -> ActionProposal.Unsupported(UnsupportedActionReason.MIXED)
            LocalIntent.MOVIMIENTOS -> error("This extractor only handles new actions")
        }
    }

    private fun resolveBudgetCategory(text: String?, context: MovementDraftContext): DraftCategory? {
        if (text.isNullOrBlank()) return null
        val expenses = context.categories.filter { it.type == null || it.type == MovementType.EXPENSE }
        val exact = expenses.filter { MerchantAliasRules.normalize(it.name) == text }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        if (text == "taxi") {
            expenses.singleOrNull { MerchantAliasRules.normalize(it.name) == "taxi y movilidad por aplicativo" }
                ?.let { return it }
        }
        val names = when (text) {
            "comida" -> setOf("alimentacion")
            "taxi" -> setOf("transporte")
            "ocio" -> setOf("ocio y entretenimiento", "entretenimiento")
            else -> emptySet()
        }
        if (names.isNotEmpty()) {
            return expenses.singleOrNull { MerchantAliasRules.normalize(it.name) in names }
        }
        context.resolveMerchant(text, MovementType.EXPENSE)?.categoryId?.let { id ->
            expenses.firstOrNull { it.id == id }?.let { return it }
        }
        val ruleMatch = MovementLexicon.categoryRules
            .filterNot { it.isIncome }
            .mapNotNull { entry -> entry.keywords.find(text)?.let { entry.categoryNames to it.range.first } }
            .minByOrNull { it.second }
        if (ruleMatch != null) {
            ruleMatch.first.firstNotNullOfOrNull { name ->
                expenses.firstOrNull { MerchantAliasRules.normalize(it.name) == name }
            }?.let { return it }
        }
        DraftProductPhrase.find(text)?.categoryNames?.firstNotNullOfOrNull { name ->
            expenses.firstOrNull { MerchantAliasRules.normalize(it.name) == name }
        }?.let { return it }
        return null
    }

    private fun extractTransfer(
        text: String, note: String?, context: MovementDraftContext, parser: LocalRuleParser, fallbackCurrency: Currency,
    ): ActionProposal.Transfer {
        val parts = splitTransfer(text)
        val origins = context.accounts.filterNot { it.isCredit || it.accountType == AccountType.CREDIT_LIABILITY }
        val cashAccount = origins.filter { it.accountType == AccountType.CASH }.singleOrNull()
        val isAtm = Regex("""\bdel cajero\b""").containsMatchIn(text)
        val isCashDeposit = Regex("""\bdeposite\b.*\ben efectivo\b""").containsMatchIn(text)
        val originMatch = DraftAccountMatcher.find(parts.origin, origins,
            MovementType.TRANSFER, null)
        val targetMatch = DraftAccountMatcher.find(parts.destination,
            context.accounts.filter { !parts.cardPayment || it.isCredit }, MovementType.EXPENSE, null)
        val origin = originMatch.selected ?: if (isCashDeposit) cashAccount else null
        val target = (targetMatch.selected ?: if (isAtm) cashAccount else null)?.takeUnless { it.id == origin?.id }
        val amount = parser.explicitAmount(listOf(parts.prefix, originMatch.amountText, targetMatch.amountText).joinToString(" "))
        return ActionProposal.Transfer(
            currency = parser.explicitCurrency(text) ?: origin?.currency ?: target?.currency ?: fallbackCurrency,
            amountMinor = amount,
            originId = origin?.id,
            destinationId = target?.id,
            date = actionDate(text, context.today, parser),
            note = note?.trim()?.take(300),
            destinationIsCard = target?.isCredit == true,
        )
    }

    data class TransferParts(val prefix: String, val origin: String, val destination: String, val cardPayment: Boolean)

    fun transferParts(phrase: String): TransferParts {
        val note = LocalIntentClassifier.actionNote.find(phrase)
        val text = MerchantAliasRules.normalize(phrase.take(note?.range?.first ?: phrase.length))
        return splitTransfer(text)
    }

    private fun splitTransfer(text: String): TransferParts {
        val withoutDates = dayOfMonth.replace(month.replace(dayRangeMonth.replace(isoDate.replace(text, " "), " "), " "), " ").trim()
            .replace(Regex(" +"), " ")
        val cardMatch = LocalIntentClassifier.cardPayment.find(withoutDates)
        val cardName = cardMatch?.groups?.get(1) ?: cardMatch?.groups?.get(2)
        if (cardName != null) {
            val tail = withoutDates.substring(cardName.range.first)
            val source = cardOrigin.find(tail)
            val destRaw = tail.take(source?.range?.first ?: tail.length)
            val cleanedDest = if (cardName.value.all(Char::isDigit)) "tarjeta $destRaw"
                else destRaw.replace(Regex("""\s+(?:por\s+)?(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?:\s+(?:soles?|dolares?))?$"""), "")
                    .replace(Regex(" +"), " ").trim()
            val destAmount = if (destRaw != cleanedDest && !cardName.value.all(Char::isDigit)) {
                destRaw.removePrefix(cleanedDest).trim()
            } else ""
            return TransferParts(
                prefix = listOf(withoutDates.take(cardName.range.first), destAmount).filter(String::isNotBlank).joinToString(" "),
                origin = source?.let { tail.substring(it.range.last + 1) }.orEmpty(),
                destination = cleanedDest,
                cardPayment = true,
            )
        }
        val body = withoutDates.substring(LocalIntentClassifier.transfer.find(withoutDates)?.range?.last?.plus(1) ?: 0)
        val cashDeposit = Regex("""^(.*?)\ben efectivo\s+(?:en|a)\s+(.+)$""").find(body)
        if (cashDeposit != null && Regex("""\bdeposite\b""").containsMatchIn(withoutDates)) {
            return TransferParts(
                prefix = cashDeposit.groupValues[1].trim(),
                origin = "efectivo",
                destination = cashDeposit.groupValues[2].trim(),
                cardPayment = false,
            )
        }
        val first = transferDirection.find(body)
        val reverse = first?.groupValues?.get(1) == "a"
        val afterFirst = first?.let { body.substring(it.range.last + 1) }.orEmpty()
        val separator = if (reverse) " desde " else " a "
        val second = afterFirst.substringAfter(separator, "")
        val firstAccount = afterFirst.substringBefore(separator)
        return TransferParts(
            prefix = body.take(first?.range?.first ?: body.length),
            origin = if (reverse) second else firstAccount,
            destination = if (reverse) firstAccount else second,
            cardPayment = false,
        )
    }

    fun isComplete(proposal: ActionProposal, phrase: String): Boolean = when (proposal) {
        is ActionProposal.Transfer -> proposal.amountMinor != null && proposal.originId != null && proposal.destinationId != null
        is ActionProposal.Goal -> proposal.amountMinor != null && proposal.name != null &&
            (proposal.deadline != null || !hasDateCue(phrase))
        is ActionProposal.Budget -> proposal.amountMinor != null && proposal.name != null && proposal.period != null &&
            (proposal.categoryIds.isNotEmpty() || !budgetCategory.containsMatchIn(
                month.replace(MerchantAliasRules.normalize(phrase), " "),
            ))
        is ActionProposal.Debt -> proposal.amountMinor != null && proposal.direction != null && proposal.counterparty != null &&
            (proposal.installments == null ||
                (proposal.installments.count != null && proposal.installments.paymentMinor != null && proposal.dueDate != null))
        is ActionProposal.Subscription -> proposal.amountMinor != null && proposal.merchant != null && proposal.cadence != null
        // The existing credit form asks for missing terms and verifies the user-selected instrument.
        is ActionProposal.CreditInstallmentPurchase -> true
        is ActionProposal.Unsupported -> proposal.reason == UnsupportedActionReason.OTHER_CURRENCY ||
            proposal.reason == UnsupportedActionReason.FUTURE_DATE
        is ActionProposal.Movements -> true
    }

    private fun hasDateCue(phrase: String): Boolean {
        val text = MerchantAliasRules.normalize(phrase)
        return isoDate.containsMatchIn(text) || month.containsMatchIn(text) || nextDay.containsMatchIn(text) ||
            dayOfMonth.containsMatchIn(text) || text.contains(" hasta ") || text.contains(" para el ") ||
            Regex("""\b(?:navidad|fiestas patrias|ano nuevo)\b""").containsMatchIn(text)
    }

    private fun actionDate(
        text: String, today: LocalDate, parser: LocalRuleParser, monthEnd: Boolean = false,
    ): LocalDate? {
        isoDate.find(text)?.value?.let { return runCatching { LocalDate.parse(it) }.getOrNull() }
        parser.explicitDate(text, today)?.let { return it }
        if (nextDay.containsMatchIn(text)) return today.plusDays(1)
        dayRangeMonth.find(text)?.let { match ->
            val startDay = match.groupValues[1].toInt()
            val number = months.indexOf(match.groupValues[3]) + 1
            val year = match.groupValues[4].toIntOrNull()
            return runCatching {
                val candidate = LocalDate.of(year ?: today.year, number, startDay)
                if (year != null || candidate.isAfter(today)) candidate else candidate.plusYears(1)
            }.getOrNull()
        }
        month.find(text)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val number = months.indexOf(match.groupValues[2]) + 1
            val year = match.groupValues[3].toIntOrNull()
            return runCatching {
                val date = LocalDate.of(year ?: today.year, number, day ?: 1)
                val candidate = if (day == null && monthEnd) date.withDayOfMonth(date.lengthOfMonth()) else date
                if (year != null || candidate.isAfter(today)) candidate else candidate.plusYears(1)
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
