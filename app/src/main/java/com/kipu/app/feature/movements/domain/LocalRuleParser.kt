package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.core.finance.domain.MoneyInputParser
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

class LocalRuleParser @Inject constructor() : MovementDraftParser {

    override fun parse(input: String, context: MovementDraftContext): List<MovementDraft> {
        val text = joinSpokenNumbers(input)
        val parts = text.trim().split(separator)
        if (!supports(text)) return emptyList()
        val pieces = parts.map { extract(it, context) }
        val fields = if (pieces.size > 1 && pieces.all {
            it.amount != null || it.categoryId != null || it.alternatives.isNotEmpty()
        }) pieces else listOf(extract(text, context))
        return fields.map { it.toDraft(context.today) }
            .filter { it.amountMinor != null || it.categoryId != null || it.categoryAlternatives.isNotEmpty() ||
                it.accountId != null || it.accountAlternatives.isNotEmpty() }
    }

    internal fun supports(text: String): Boolean = !nonStandardOperation.containsMatchIn(normalize(text))

    internal fun explicitCurrency(text: String): Currency? = currencyIn(normalize(text))

    internal fun explicitDate(text: String, today: LocalDate): LocalDate? = dateIn(normalize(text), today)

    internal fun explicitAmount(text: String): Long? =
        amount(normalize(joinSpokenNumbers(text)))?.takeIf { it <= MAX_ACTION_AMOUNT_MINOR }

    private fun dateIn(text: String, today: LocalDate): LocalDate? = when {
        text.has("anteayer") || text.has("antes de ayer") -> today.minusDays(2)
        text.has("ayer") || text.has("anoche") -> today.minusDays(1)
        text.has("hoy") || text.has("esta manana") || text.has("esta noche") -> today
        else -> pastWeekday.find(text)?.let { it.groups[1]?.value ?: it.groups[2]?.value }
            ?.let(weekdays::get)?.let { today.with(TemporalAdjusters.previousOrSame(it)) }
    }

    private fun currencyIn(text: String): Currency? = when {
        dollars.containsMatchIn(text) -> Currency.USD
        soles.containsMatchIn(text) -> Currency.PEN
        else -> null
    }

    /**
     * Dictation writes "treinta y cinco" as "30 y 5"; in Spanish "tens y units" is one number, never two
     * movements, so it is joined before splitting ("taxi 12 y almuerzo 28" is unaffected).
     */
    internal fun joinSpokenNumbers(text: String): String =
        spokenCompound.replace(text) { (it.groupValues[1].toInt() + it.groupValues[2].toInt()).toString() }
            .let { numeric ->
                writtenCompound.replace(numeric) {
                    val tens = spoken.getValue(normalize(it.groupValues[1]))
                    val units = spoken.getValue(normalize(it.groupValues[2]))
                    (tens + units).toString()
                }
            }

    override fun correct(input: String, draft: MovementDraft, context: MovementDraftContext): MovementDraft {
        val text = joinSpokenNumbers(input)
        explicitNote.find(text.trim())?.let { return draft.copy(note = it.groupValues[1].trim()) }
        if (nonStandardOperation.containsMatchIn(normalize(text))) return draft
        val value = extract(text, context, draft.type)
        val type = value.type ?: draft.type
        val categoryCompatible = context.categories.any {
            it.id == draft.categoryId && (it.type == null || it.type == type)
        }
        val compatibleAccount = context.accounts.any {
            it.id == draft.accountId && (!it.isCredit || type == MovementType.EXPENSE) &&
                (value.currency == null || value.currency == it.currency)
        }
        val pendingAccounts = draft.accountAlternatives.filter { id -> context.accounts.any {
            it.id == id && (!it.isCredit || type == MovementType.EXPENSE) &&
                (value.currency == null || value.currency == it.currency)
        } }
        val replacingCategory = value.categoryId != null || value.alternatives.isNotEmpty()
        val replacingAccount = value.account != null || value.accountAlternatives.isNotEmpty()
        val replacingMerchant = value.merchantId != null || value.merchantProvisionalText != null
        return draft.copy(
            type = type,
            typeIdentified = draft.typeIdentified || value.typeIdentified,
            amountMinor = value.amount ?: draft.amountMinor,
            categoryId = if (replacingCategory) value.categoryId else draft.categoryId.takeIf { categoryCompatible },
            categoryAlternatives = if (replacingCategory || type != draft.type) value.alternatives else draft.categoryAlternatives,
            accountId = if (replacingAccount) value.account?.id else draft.accountId.takeIf { compatibleAccount },
            currency = value.account?.currency ?: value.currency ?: draft.currency,
            accountAlternatives = if (replacingAccount) value.accountAlternatives else pendingAccounts,
            date = value.date ?: draft.date,
            note = value.productNote ?: draft.note,
            merchantId = when {
                value.merchantId != null -> value.merchantId
                value.merchantProvisionalText != null -> null
                else -> draft.merchantId
            },
            merchantProvisionalText = if (value.merchantId != null) null
                else value.merchantProvisionalText ?: draft.merchantProvisionalText,
            merchantSuggestion = if (replacingMerchant) value.merchantSuggestion else draft.merchantSuggestion,
            confirmedMerchantAlias = draft.confirmedMerchantAlias.takeUnless { replacingMerchant },
        )
    }

    private fun extract(raw: String, context: MovementDraftContext, defaultType: MovementType? = null): Fields {
        val text = normalize(raw)
        val type = when {
            income.containsMatchIn(text) -> MovementType.INCOME
            expense.containsMatchIn(text) -> MovementType.EXPENSE
            incomeCategory.containsMatchIn(text) -> MovementType.INCOME
            else -> null
        }
        val effectiveType = type ?: defaultType ?: MovementType.EXPENSE
        val currency = currencyIn(text)
        val payment = DraftAccountMatcher.find(text, context.accounts, effectiveType, currency)
        val categories = context.categories.filter { it.type == null || it.type == effectiveType }
        val product = DraftProductPhrase.find(raw).takeIf { effectiveType == MovementType.EXPENSE }
        val merchant = if (product == null) context.resolveMerchant(raw, effectiveType)
            else product.merchant?.let { context.resolveMerchant(it, effectiveType) }
        val matched = categories.filter { text.has(normalize(it.name)) }
        val exact = matched.filter { candidate -> matched.none { it.parentId == candidate.id } }
        val ranked = exact.groupBy { it.name.length + if (text.has(normalize(it.parentName.orEmpty()))) 1000 else 0 }
        val preferred = ranked.maxByOrNull { it.key }?.value.orEmpty()
        val productCategory = product?.let { findCategory(categories, it.categoryNames) }
        val category = preferred.singleOrNull()?.id ?: productCategory.takeIf {
            preferred.isEmpty() && merchant?.categoryPreferred != true
        } ?: merchant?.categoryId?.takeIf { id ->
            categories.any { it.id == id } && (preferred.isEmpty() || preferred.any { it.id == id })
        }
        val ambiguousShop = shopWords.firstOrNull { text.has(it) }
        val rule = dictionary.firstNotNullOfOrNull { (names, keywords) ->
            keywords.find(text)?.value?.let { names to it }
        }
        val namedMerchant = if (product == null) DraftMerchantPhrase.location(raw) else product.merchant
        val literal = if (merchant == null && effectiveType == MovementType.EXPENSE) {
            (namedMerchant ?: DraftMerchantPhrase.payment(raw).takeIf { product == null })?.takeUnless { candidate ->
                val name = normalize(candidate)
                categories.any { normalize(it.name) == name } ||
                    context.accounts.any { account -> (account.aliases + account.name).any { normalize(it) == name } } ||
                    dictionary.any { (_, keywords) -> keywords.matches(name) }
            }
        } else null
        val merchantSuggestion = literal?.let { DraftMerchantPhrase.suggest(it, context.merchantCatalog) }
        val alternatives = when {
            category != null -> emptyList()
            preferred.size > 1 -> preferred.map { it.id }
            ambiguousShop != null && effectiveType == MovementType.EXPENSE ->
                listOfNotNull(findCategory(categories, food), findCategory(categories, home)).distinct()
            rule != null -> listOfNotNull(findCategory(categories, rule.first))
            else -> emptyList()
        }
        val categoryId = category ?: alternatives.singleOrNull()
        val categoryChoices = listOfNotNull(categoryId).ifEmpty { alternatives }
        val creditOnly = payment.options.isNotEmpty() && payment.options.all { it.isCredit }
        return Fields(
            type = type,
            typeIdentified = type != null || product != null || merchant != null || creditOnly ||
                (categoryChoices.isNotEmpty() && categoryChoices.all { id ->
                    categories.any { it.id == id && it.type == effectiveType }
                }),
            amount = amount(payment.amountText),
            categoryId = categoryId,
            alternatives = alternatives.takeIf { it.size > 1 }.orEmpty(),
            account = payment.selected,
            currency = currency,
            accountAlternatives = payment.alternatives,
            date = dateIn(text, context.today),
            note = product?.note ?: merchant?.name ?: ambiguousShop?.replaceFirstChar(Char::uppercaseChar)
                ?: preferred.singleOrNull()?.name ?: rule?.second?.replaceFirstChar(Char::uppercaseChar).orEmpty(),
            merchantId = merchant?.id,
            merchantProvisionalText = literal.takeIf { namedMerchant != null || merchantSuggestion != null },
            merchantSuggestion = merchantSuggestion,
            productNote = product?.note,
        )
    }

    private fun findCategory(options: List<DraftCategory>, names: List<String>): String? =
        names.firstNotNullOfOrNull { name -> options.firstOrNull { normalize(it.name) == name }?.id }

    private data class Fields(
        val type: MovementType?,
        val typeIdentified: Boolean,
        val amount: Long?,
        val categoryId: String?,
        val alternatives: List<String>,
        val account: DraftAccount?,
        val currency: Currency?,
        val accountAlternatives: List<String>,
        val date: LocalDate?,
        val note: String,
        val merchantId: String?,
        val merchantProvisionalText: String?,
        val merchantSuggestion: DraftMerchantSuggestion?,
        val productNote: String?,
    ) {
        fun toDraft(today: LocalDate) = MovementDraft(
            type = type ?: MovementType.EXPENSE,
            typeIdentified = typeIdentified,
            amountMinor = amount,
            categoryId = categoryId,
            accountId = account?.id,
            currency = account?.currency ?: currency,
            date = date ?: today,
            note = note,
            merchantId = merchantId,
            merchantProvisionalText = merchantProvisionalText,
            merchantSuggestion = merchantSuggestion,
            categoryAlternatives = alternatives,
            accountAlternatives = accountAlternatives,
        )
    }

    companion object {
        private val separator = Regex("\\s+y\\s+|;\\s*|,(?=\\s)|\\n+", RegexOption.IGNORE_CASE)
        private val spokenCompound = Regex("""\b([2-9]0)\s+y\s+([1-9])\b""", RegexOption.IGNORE_CASE)
        private val writtenCompound = Regex(
            """\b(treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)\s+y\s+(un[oa]?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val number = Regex("(?<![\\p{L}\\d.,+-])-?\\d+(?:[.,]\\d+)*(?![\\p{L}\\d])")
        private val explicitNote = Regex("^nota\\s*:?\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val income = Regex("\\b(?:me (?:pagaron|depositaron|abonaron|yapearon|plinearon)|cobre|recibi|ingreso)\\b")
        private val incomeCategory = word("sueldo|salario|quincena|freelance|honorarios", false)
        private val nonStandardOperation = word("transferi|traspase|pago de tarjeta|pague mi tarjeta|abono a mi tarjeta", false)
        private val expense = Regex("\\b(?:gaste|gasto|pague|compre|compreme|consumi)\\b")
        private val dollars = Regex("us\\$|\\$|\\b(?:usd|dolares|dolar)\\b")
        private val soles = Regex("s/|\\b(?:pen|soles|sol|lucas|luca)\\b")
        private val weekdays = mapOf("lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY,
            "miercoles" to DayOfWeek.WEDNESDAY, "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY,
            "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY)
        private val pastWeekday = weekdays.keys.joinToString("|").let {
            Regex("""\b(?:el ($it)(?!\s+proximo\b)|($it) pasado)\b""")
        }
        private val shopWords = listOf("tambo", "wong")
        private val food = listOf("comida", "alimentacion", "restaurantes")
        private val home = listOf("hogar", "vivienda", "supermercado", "supermercados", "servicios del hogar")
        private val dictionary = listOf(
            food to word("almuerzo|comida|cena|desayuno|menu|restaurante|cafe|pollo", literal = false),
            listOf("transporte", "movilidad") to word("taxi|bus|uber|pasaje|gasolina|combi|corredor|metropolitano|mototaxi", false),
            home to word("luz|agua|alquiler|renta|internet|supermercado|mercado", false),
            listOf("salud") to word("farmacia|doctor|medicina|consulta", false),
            listOf("ocio", "ocio y entretenimiento", "entretenimiento") to word("cine|netflix|spotify|concierto", false),
            listOf("sueldo", "salario", "ingresos") to word("sueldo|salario|quincena", false),
            listOf("freelance", "honorarios", "ingresos") to word("freelance|proyecto|honorarios", false),
        )
        private val amountPrefix = Regex("(?:s/|(?:us)?\\$|\\bpor)$")
        private val amountSuffix = Regex("^(?:sol(?:es)?|lucas?|dolar(?:es)?|pen|usd)\\b")
        private val spoken = mapOf(
            "un" to 1L, "una" to 1L, "uno" to 1L, "dos" to 2L, "tres" to 3L, "cuatro" to 4L,
            "cinco" to 5L, "seis" to 6L, "siete" to 7L, "ocho" to 8L, "nueve" to 9L,
            "diez" to 10L, "quince" to 15L, "veinte" to 20L,
            "treinta" to 30L, "cuarenta" to 40L, "cincuenta" to 50L, "sesenta" to 60L,
            "setenta" to 70L, "ochenta" to 80L, "noventa" to 90L, "cien" to 100L,
        )

        private fun normalize(text: String) = MerchantAliasRules.normalize(text)
        private fun word(text: String, literal: Boolean = true): Regex =
            Regex("(?<![a-z0-9])(?:${if (literal) Regex.escape(text) else text})(?![a-z0-9])")

        private fun String.has(text: String): Boolean = text.isNotBlank() && word(text).containsMatchIn(this)

        private fun amount(text: String): Long? {
            val values = number.findAll(text).toList()
            val marked = values.filter { match ->
                val before = text.substring(0, match.range.first).trimEnd()
                val after = text.substring(match.range.last + 1).trimStart()
                amountPrefix.containsMatchIn(before) || amountSuffix.containsMatchIn(after)
            }
            val raw = (marked.singleOrNull() ?: values.singleOrNull())?.value
            if (raw == null) {
                return spoken.entries.firstOrNull { (word, _) ->
                    text.has("$word soles") || text.has("$word lucas") || text.has("$word luca")
                }?.value?.times(100)
            }
            return MoneyInputParser.parseMinorUnits(raw)?.takeIf { it > 0 }
        }
    }
}
