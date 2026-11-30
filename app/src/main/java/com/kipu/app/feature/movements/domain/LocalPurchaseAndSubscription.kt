package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import java.time.YearMonth

internal object LocalPurchaseAndSubscription {
    private val amountToken = """(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?:\s+(?:s/|sol(?:es)?|lucas?|dolar(?:es)?|pen|usd))?"""
    private val amountSpan = Regex(amountToken)
    private val cuotaWord = """(?:cuotas?|xuotas?|cuptas?|coutas?|cutoas?|quotas?)"""
    private val installments = Regex("""\b(?:(?:en|a) )?(\d+) $cuotaWord\b(?: de ($amountToken))?|\b(?:en|a) (\d+) (?:partes|pagos(?=\s+(?:de\s+$amountToken|sin\s+interes))|meses(?=\s+sin\s+intereses?))\b(?: de ($amountToken))?""")
    private val creditInstallments = Regex("""\b(?:(?:en|a) )?(\d+) $cuotaWord\b(?: de ($amountToken))?|\b(?:en|a) (\d+) (?:partes|pagos|meses)\b(?: de ($amountToken))?""")
    private val creditCue = Regex("""\b(?:(?:tarjeta(?:s)?\s+(?:de\s+)?)?credito|tarjeta(?!\s+(?:de\s+)?debito)\b|visa|mastercard|amex|american express|diners|tc|terminad[ao]\s+en\s+\d{4})\b""")
    private val purchase = Regex("""\b(?:compre|compra|gaste|pague|adquiri|saque)\b""")
    private val debtPayment = Regex("""\b(?:abono|abone|prestamo|deuda)\b""")
    private val nonCreditInstrument = Regex("""\b(?:debito|efectivo|yape|plin)\b""")
    private val noInterest = Regex("""\b(?:sin interes(?:es)?|(?:tea )?0 ?%)""")
    private val tea = Regex("""\b(?:con )?(?:tea|tasa efectiva anual|interes anual)(?: de)?\s*:?\s*(\d+(?:[.,]\d+)?)\s*(?:%|por ciento)?""")
    private val interest = Regex("""\bcon interes(?:es)?\b""")
    private val approximate = Regex("""\b(?:aproximadamente|aproximad[oa]s?|unos|unas|mas o menos|alrededor de|cerca de)\b""")
    private val interval = Regex("""\bcada (\d+) (dias?|semanas?|mes(?:es)?|anos?)\b""")
    private val monthlyDay = Regex("""\b(?:(?:todos\s+)?(cada|los)|el)(?: dia)? ([1-9]|[12]\d|3[01])\b(?: de cada mes|(?! de \p{L}))""")
    private val weekly = Regex("""\b(?:semanal(?:es|mente)?|(?:cada|por) semana|a la semana|todas las semanas|todos los (?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)s?)\b""")
    private val monthly = Regex("""\b(?:mensual(?:es|mente)?|(?:cada|al|por) mes|todos los meses)\b""")
    private val bimonthly = Regex("""\bbimestral(?:es|mente)?\b""")
    private val quarterly = Regex("""\btrimestral(?:es|mente)?\b""")
    private val semiannual = Regex("""\bsemestral(?:es|mente)?\b""")
    private val annual = Regex("""\b(?:anual(?:es|mente)?|(?:cada|al|por) ano|todos los anos)\b""")
    private val fortnightly = Regex("""\b(?:quincenal(?:es|mente)?|cada quincena)\b""")
    private val subscription = Regex("""\b(?:suscripcion|suscribeme|suscribirme|suscribete|pago recurrente|membresia|recurrencia)\b""")
    private val ongoing = Regex("""\b(?:(?<!le )pago|abono|renuevo|doy|me (?:cobran|descuentan|pagan|depositan|abonan)|(?:recibo|cobro)(?=\s+(?:unos?\s+|unas?\s+)?(?:(?:s/|(?:us)?\$)\s*)?\d))\b""")
    private val income = Regex("""\b(?:me (?:pagan|depositan|abonan)|(?:recibo|cobro)(?=\s+(?:unos?\s+|unas?\s+)?(?:(?:s/|(?:us)?\$)\s*)?\d))\b""")
    private val paid = Regex("""\b(?:pague|abone|gaste)\b""")
    private val hasAmount = Regex("""\d""")
    private val accountCue = Regex("""\b(?:(?:con|desde|(?:en|a) (?:mi |la )?cuenta(?: de)?) |a (?=credito\b)|en (?=(?:efectivo|cash|sencillo)\b))(.+?)(?=\s+(?:(?:por|de|a) $amountToken|(?:en|a) \d+ (?:$cuotaWord|partes|pagos|meses)\b|en (?!(?:efectivo|cash|sencillo)\b)[a-z]|hoy\b|ayer\b|anteayer\b|desde el\b|sin interes|con interes|tea\b|tasa efectiva anual)|$)""")
    private val trailingInAccount = Regex("""\s+en (.+)$""")
    private val months = MovementLexicon.months
    private val monthNames = MovementLexicon.monthNames
    private val dayMonth = Regex("""\b(?:el )?([1-9]|[12]\d|3[01]) de ($monthNames)(?: de (\d{4}))?\b""")
    private val dateCue = Regex("""\b(?:\d{4}-\d{2}-\d{2}|hoy|ayer|anteayer|anoche|manana)\b""")
    private val isoDate = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val pastDay = Regex("""\bel (?:dia )?([1-9]|[12]\d|3[01])\b(?! de \p{L})""")
    private val ownService = Regex("""^tengo (.+?)\s+y\s+(?:pago|me cobran)\b""")
    private val namePrefix = Regex("""^(?:(?:(?:quiero (?:registrar|crear|programar)|registra|crea|programa) )?(?:mi |la |una )?(?:suscripcion|membresia|recurrencia)(?: (?:a|de))?|suscribeme a|pago recurrente|pago|pague|abone|gaste|doy|recibo(?=\s)|cobro(?=\s)|renuevo(?: (?:mi|el|la))?|me (?:cobran|descuentan|pagan|depositan|abonan))\b\s*""")
    private val extraCadence = Regex("""\b(?:mensual(?:es|mente)?|anual(?:es|mente)?|semanal(?:es|mente)?|quincenal(?:es|mente)?|cada (?:mes|semana|quincena|ano)|al (?:mes|ano)|por (?:mes|semana|ano))\b""")
    private val filler = Regex("""^(?:(?:de|del|por|para|el|la|los|las|es|debo|y|seria)\s+)+|\s+(?:(?:y )?(?:se repite|es|son|seria|sera|cuesta|vale|sale|de|por|el|con|total|dividido)\s*)+$""")
    private val cadenceContinuation = Regex("""^(?:(?:es|seria|sera|se repite) )?(?:mensual|semanal|anual|quincenal|cada\b)""")

    internal fun hasCreditReference(text: String, accounts: List<DraftAccount> = emptyList()): Boolean {
        if (creditCue.containsMatchIn(text)) return true
        if (accounts.none { it.isCredit }) return false
        return DraftAccountMatcher.find(text, accounts, MovementType.EXPENSE, null).options.any { it.isCredit }
    }

    private fun MatchResult.installmentCount(): Int? =
        (groups[1] ?: groups[3])?.value?.toIntOrNull()?.takeIf { it in 2..120 }

    private fun MatchResult.installmentAmount(): String? = (groups[2] ?: groups[4])?.value

    private fun findInstallmentTerms(text: String, accounts: List<DraftAccount>): MatchResult? {
        val pattern = if (hasCreditReference(text, accounts)) creditInstallments else installments
        return pattern.findAll(text).firstOrNull { it.installmentCount() != null }
    }

    fun isPurchase(text: String, accounts: List<DraftAccount> = emptyList()): Boolean {
        if (debtPayment.containsMatchIn(text) || LocalIntentClassifier.cardPayment.containsMatchIn(text)) return false
        val hasCredit = hasCreditReference(text, accounts)
        if (hasCredit) return creditInstallments.findAll(text).any { it.installmentCount() != null }
        return purchase.containsMatchIn(text) && installments.findAll(text).any { it.installmentCount() != null }
    }

    fun isCadenceContinuation(text: String): Boolean =
        cadenceContinuation.containsMatchIn(text) && !ongoing.containsMatchIn(text) && !paid.containsMatchIn(text)

    private val paidRecurrence = Regex(
        """\b(?:(?:y\s+)?(?:es|seria|sera|se repite)\s+(?:mensual|semanal|quincenal|anual|bimestral|trimestral|semestral|cada)|cada\s+(?:\d+|mes|semana|quincena|ano)|todos\s+los\s+|al\s+(?:mes|ano)|por\s+(?:mes|semana|quincena|ano)|(?:mensual|semanal|quincenal|anual|bimestral|trimestral|semestral)mente|de\s+cada\s+mes)\b""",
    )

    fun isSubscription(text: String): Boolean {
        val schedule = cadenceMatch(text)
        val explicitCadence = schedule != null && (schedule.first != monthlyDay || schedule.second.isExplicitMonthlyDay())
        if (paid.containsMatchIn(text)) {
            return schedule != null && (subscription.containsMatchIn(text) || paidRecurrence.containsMatchIn(text))
        }
        return subscription.containsMatchIn(text) ||
            (schedule != null && (ongoing.containsMatchIn(text) || explicitCadence && hasAmount.containsMatchIn(text)))
    }

    private fun cadenceMatch(text: String): Pair<Regex, MatchResult>? {
        val previouslyPaid = paid.containsMatchIn(text)
        return sequenceOf(interval, monthlyDay, fortnightly, bimonthly, quarterly, semiannual, weekly, monthly, annual)
            .firstNotNullOfOrNull { pattern ->
                pattern.findAll(text).firstOrNull {
                    pattern != monthlyDay || !previouslyPaid || it.isExplicitMonthlyDay()
                }?.let { pattern to it }
            }
    }

    private fun MatchResult.isExplicitMonthlyDay() = groups[1] != null || value.endsWith("de cada mes")

    private fun cadence(match: Pair<Regex, MatchResult>?): SubscriptionCadence? {
        val (pattern, value) = match ?: return null
        return when (pattern) {
            interval -> {
                val count = value.groupValues[1].toIntOrNull()?.takeIf { it in 1..365 } ?: return null
                when (value.groupValues[2]) {
                    "dia", "dias" -> SubscriptionCadence(SubscriptionFrequency.DAYS, count)
                    "semana", "semanas" -> SubscriptionCadence(
                        if (count == 1) SubscriptionFrequency.WEEKLY else SubscriptionFrequency.WEEKS, count,
                    )
                    "mes", "meses" -> SubscriptionCadence(
                        if (count == 1) SubscriptionFrequency.MONTHLY else SubscriptionFrequency.MONTHS, count,
                    )
                    else -> if (count == 1) SubscriptionCadence(SubscriptionFrequency.ANNUALLY) else null
                }
            }
            monthlyDay -> SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = value.groupValues[2].toInt())
            fortnightly -> SubscriptionCadence(SubscriptionFrequency.DAYS, 15)
            bimonthly -> SubscriptionCadence(SubscriptionFrequency.MONTHS, 2)
            quarterly -> SubscriptionCadence(SubscriptionFrequency.MONTHS, 3)
            semiannual -> SubscriptionCadence(SubscriptionFrequency.MONTHS, 6)
            weekly -> SubscriptionCadence(SubscriptionFrequency.WEEKLY)
            monthly -> SubscriptionCadence(SubscriptionFrequency.MONTHLY)
            else -> SubscriptionCadence(SubscriptionFrequency.ANNUALLY)
        }
    }

    fun subscription(
        text: String, context: MovementDraftContext, parser: LocalRuleParser, fallbackCurrency: Currency,
        original: String = text,
    ): ActionProposal {
        val schedule = cadenceMatch(text)
        val cadence = cadence(schedule)
        val withoutCadence = schedule?.let { text.replaceRange(it.second.range, " ") } ?: text
        val previouslyPaid = paid.containsMatchIn(text)
        if (previouslyPaid && parser.hasFutureDate(withoutCadence, context.today)) {
            return ActionProposal.Unsupported(UnsupportedActionReason.FUTURE_DATE)
        }
        val isIncome = income.containsMatchIn(text)
        val type = if (isIncome) MovementType.INCOME else MovementType.EXPENSE
        val currency = parser.explicitCurrency(text)
        val paidDay = pastDay.find(withoutCadence).takeIf { previouslyPaid }
        val withoutPaidDay = paidDay?.let { withoutCadence.replaceRange(it.range, " ") } ?: withoutCadence
        val amountBody = dateCue.replace(dayMonth.replace(withoutPaidDay, " "), " ").replace(approximate, " ").trim()
        val instrument = accountCue.find(amountBody)
        val directAccount = instrument?.value?.let {
            DraftAccountMatcher.find(it, context.accounts, type, currency).selected
        }
        val inAccountMatch = if (directAccount == null) trailingInAccount.find(amountBody) else null
        val inAccount = inAccountMatch?.groupValues?.get(1)?.let {
            DraftAccountMatcher.find(it, context.accounts, type, currency).selected
        }
        val account = directAccount ?: inAccount
        val accountSpan = instrument ?: inAccountMatch.takeIf { inAccount != null }
        val amountText = accountSpan?.let { amountBody.replaceRange(it.range, " ") } ?: amountBody
        val amount = parser.explicitAmount(amountText)
        val literal = ownService.find(amountText)?.groupValues?.get(1)
            ?: amountSpan.replace(amountText, " ")
                .replace(extraCadence, " ")
                .replace(Regex("\\s+"), " ").trim()
                .replace(namePrefix, "").trim()
                .replace(filler, "").replace(filler, "")
                .replace(Regex("""^(?:llamada|llamado|de nombre)\s+"""), "")
                .replace(Regex("\\s+"), " ").trim(' ', ',', '.', ';', '?', '!', '"', '«', '»')
        val (merchant, suggestion) = merchant(literal, context, type)
        val concept = literal.takeIf { subscription.containsMatchIn(text) && it.length in 2..60 && it.any(Char::isLetter) }
            ?.let { name ->
                original.split(Regex("\\s+")).windowed(name.split(' ').size)
                    .map { it.joinToString(" ").trim(' ', ',', '.', ';', '?', '!', '"', '«', '»') }
                    .firstOrNull { MerchantAliasRules.normalize(it) == name } ?: name.replaceFirstChar(Char::uppercaseChar)
            }
        val date = explicitDate(withoutCadence, context.today, parser, preferFuture = !previouslyPaid) ?: paidDay?.groupValues?.get(1)?.toInt()?.let { day ->
            (0L..2L).firstNotNullOfOrNull { offset ->
                val month = YearMonth.from(context.today).minusMonths(offset)
                day.takeIf { it <= month.lengthOfMonth() }?.let(month::atDay)?.takeIf { it <= context.today }
            }
        }
        val draftDate = cadence?.dayOfMonth?.let { nextMonthlyDate(context.today, it) }
        val category = if (isIncome) null else merchant?.categoryId ?:
            parser.parse(amountText, context).singleOrNull()?.categoryId
        return ActionProposal.Subscription(
            currency = currency ?: account?.currency ?: fallbackCurrency,
            amountMinor = amount, merchant = merchant, merchantSuggestion = suggestion,
            approximate = approximate.containsMatchIn(text), accountId = account?.id, accountIsCredit = account?.isCredit == true,
            categoryId = category, concept = concept, cadence = cadence,
            nextDueDate = date?.takeIf { !previouslyPaid && it >= context.today } ?: draftDate,
            income = isIncome, paidOn = if (previouslyPaid) date?.takeIf { it <= context.today } ?: context.today else null,
        )
    }

    fun purchase(
        text: String, note: String?, context: MovementDraftContext, parser: LocalRuleParser, fallbackCurrency: Currency,
    ): ActionProposal {
        val terms = findInstallmentTerms(text, context.accounts)
        val count = terms?.installmentCount()
        val perInstallment = terms?.installmentAmount()?.let(parser::explicitAmount)
        val explicitTea = tea.find(text)
        val rate = explicitTea?.groupValues?.get(1)?.replace(',', '.')
        val isInterestFree = noInterest.containsMatchIn(text) || rate?.toBigDecimalOrNull()?.signum() == 0
        val withoutTerms = terms?.let { text.replaceRange(it.range, " ") } ?: text
        val currency = parser.explicitCurrency(text)
        val date = parser.movementDateIn(withoutTerms, context.today)
        if (date.future) return ActionProposal.Unsupported(UnsupportedActionReason.FUTURE_DATE)
        val scope = dateCue.replace(date.cleanedText, " ").replace(tea, " ").replace(noInterest, " ").replace(interest, " ")
            .replace(Regex(" +"), " ").trim()
        val instrument = accountCue.find(scope)
        val match = instrument?.value?.let {
            DraftAccountMatcher.find(it, context.accounts, MovementType.EXPENSE, currency)
        }
        val card = match?.selected?.takeIf { it.isCredit }
        val nonCredit = match?.selected?.takeUnless { it.isCredit || it.accountType == AccountType.CREDIT_LIABILITY }?.name
            ?: instrument?.groups?.get(1)?.value?.takeIf { nonCreditInstrument.containsMatchIn(it) }?.replaceFirstChar(Char::uppercaseChar)
        val purchaseText = instrument?.let { scope.replaceRange(it.range, " ") } ?: scope
        val total = parser.explicitAmount(purchaseText) ?: perInstallment?.let { payment ->
            // A priced installment can include interest. The existing form needs the original principal.
            if (count == null || count <= 0 || (!isInterestFree && (explicitTea != null || interest.containsMatchIn(text)))) null
            else (payment * count.toLong()).takeIf { it in 1..MAX_ACTION_AMOUNT_MINOR }
        }
        val movement = parser.parse(purchaseText, context).singleOrNull()
        val catalogMerchant = movement?.merchantId?.let { id -> context.merchantCatalog.firstOrNull { it.id.value == id } }
        val product = DraftProductPhrase.find(purchaseText)
        return ActionProposal.CreditInstallmentPurchase(
            currency = currency ?: card?.currency ?: fallbackCurrency, amountMinor = total,
            installments = count, interestFree = isInterestFree, teaPercentText = rate.takeUnless { isInterestFree },
            cardId = card?.id, nonCreditAccount = nonCredit,
            merchant = when {
                movement?.merchantId != null -> DraftMerchant(movement.merchantId,
                    catalogMerchant?.name ?: movement.note, movement.categoryId)
                movement?.merchantProvisionalText != null -> DraftMerchant(null, movement.merchantProvisionalText, movement.categoryId)
                else -> null
            },
            merchantSuggestion = movement?.merchantSuggestion,
            categoryId = movement?.categoryId,
            date = date.date,
            note = note ?: product?.note ?: amountSpan.replace(purchaseText, " ")
                .replace(Regex("""\b(?:total|dividido)\b"""), " ")
                .replace(Regex("""\s+"""), " ").trim()
                .replace(Regex("""^(?:compre|compra|gaste|pague|adquiri|saque)\s+(?:(?:una?|el|la)\s+)?"""), "")
                .replace(filler, "").replace(Regex("""\s+(?:de|por)(?=\s+en\b|$)|\s+con$"""), "").replace(Regex("""\s+"""), " ")
                .trim().replaceFirstChar(Char::uppercaseChar).take(300).ifBlank { null },
        )
    }

    fun merchant(
        literal: String?, context: MovementDraftContext, type: MovementType,
    ): Pair<DraftMerchant?, DraftMerchantSuggestion?> {
        val spoken = literal?.trim()?.takeIf { it.length in 2..60 && it.any(Char::isLetter) }
            ?.replaceFirstChar(Char::uppercaseChar) ?: return null to null
        if (type == MovementType.INCOME) return DraftMerchant(null, spoken, null) to null
        val resolved = context.resolveMerchant(spoken, type)
        return if (resolved != null) resolved to null
        else DraftMerchant(null, spoken, null) to DraftMerchantPhrase.suggest(spoken, context.merchantCatalog)
    }

    fun nextMonthlyDate(today: LocalDate, day: Int): LocalDate? =
        (0L..2L).firstNotNullOfOrNull { offset ->
            val month = YearMonth.from(today).plusMonths(offset)
            day.takeIf { month.year <= 9999 && it in 1..month.lengthOfMonth() }
                ?.let(month::atDay)?.takeIf { it >= today }
        }

    private fun explicitDate(
        text: String, today: LocalDate, parser: LocalRuleParser, preferFuture: Boolean = false,
    ): LocalDate? =
        isoDate.find(text)?.value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: dayMonth.find(text)?.let { match ->
                val day = match.groupValues[1].toInt()
                val month = months.indexOf(match.groupValues[2]) + 1
                val explicitYear = match.groupValues[3].toIntOrNull()
                if (explicitYear != null) runCatching { LocalDate.of(explicitYear, month, day) }.getOrNull()
                else {
                    val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
                    if (preferFuture && thisYear != null && thisYear.isBefore(today)) {
                        runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull()
                    } else thisYear
                }
            }
            ?: parser.explicitDate(text, today)
            ?: today.plusDays(1).takeIf { Regex("""\bmanana\b""").containsMatchIn(text) }
}
