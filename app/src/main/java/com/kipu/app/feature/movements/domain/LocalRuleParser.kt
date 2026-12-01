package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.core.finance.domain.MoneyInputParser
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

class LocalRuleParser @Inject constructor() : MovementDraftParser {

    override fun parse(input: String, context: MovementDraftContext): List<MovementDraft> {
        val trimmed = input.trim()
        val normalized = normalize(trimmed)
        if (trimmed.isEmpty() || trimmed.contains('¿') || trimmed.endsWith('?') ||
            questionWord.containsMatchIn(normalized) || negatedSpend.containsMatchIn(normalized) ||
            LocalActionExtractor.hasOtherCurrency(normalized)
        ) return emptyList()
        val corrected = MovementSpelling.normalize(input, context, spellingNumberWords)
        val text = resolveSharedExpense(
            resolveDiscountAmount(
                resolveTaxAmount(
                    combineTipAmount(
                        resolveCurrencyConversion(
                            resolveSelfCorrections(joinSpokenNumbers(collapseWordStutters(corrected))),
                        ),
                    ),
                ),
            ),
        )
        val parts = text.trim().split(separator)
        val pieces = parts.map { extract(it, context) }
        val fields = if (pieces.size > 1 && pieces.all { it.amount != null && !it.futureDate }) {
            propagateTrailingModifiers(pieces)
        } else {
            listOf(extract(text, context))
        }
        if (fields.any { it.futureDate }) return emptyList()
        return fields.map { it.toDraft(context.today) }
            .filter { it.amountMinor != null || it.categoryId != null || it.categoryAlternatives.isNotEmpty() ||
                it.accountId != null || it.accountAlternatives.isNotEmpty() }
    }

    internal fun collapseWordStutters(text: String): String =
        stutteredWord.replace(text) { it.groupValues[1] }

    internal fun resolveSelfCorrections(text: String): String =
        numberCorrection.replace(text) { it.groupValues[2] }
            .let { dateCorrection.replace(it) { m -> m.groupValues[2] } }
            .let { accountCorrection.replace(it) { m -> m.groupValues[2] } }
            .let { itemCorrection.replace(it) { m -> m.groupValues[2] } }

    internal fun resolveCurrencyConversion(text: String): String =
        usdToPenConversion.replace(text) { "${it.groupValues[1]} ${it.groupValues[2]}" }

    internal fun combineTipAmount(text: String): String =
        deliveryAndTipAddition.replace(text) { match ->
            val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
            val unit = match.groupValues[2].trim()
            val fee1 = MoneyInputParser.parseMinorUnits(match.groupValues[3]) ?: return@replace match.value
            val fee2 = match.groupValues[4].takeIf(String::isNotBlank)?.let(MoneyInputParser::parseMinorUnits) ?: 0L
            val explicit = match.groupValues[5].takeIf(String::isNotBlank)?.let(MoneyInputParser::parseMinorUnits)
            val total = explicit ?: (base + fee1 + fee2)
            formatResolvedAmount(total, unit) ?: match.value
        }.let { combined ->
            tipAddition.replace(combined) { match ->
                val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
                val unit = match.groupValues[2].trim()
                val tip = MoneyInputParser.parseMinorUnits(match.groupValues[3]) ?: return@replace match.value
                val explicit = match.groupValues[4].takeIf(String::isNotBlank)?.let(MoneyInputParser::parseMinorUnits)
                val total = explicit ?: (base + tip)
                formatResolvedAmount(total, unit) ?: match.value
            }
        }

    internal fun resolveTaxAmount(text: String): String =
        explicitIgvAddition.replace(text) { match ->
            val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
            val unit = match.groupValues[2].trim()
            val tax = MoneyInputParser.parseMinorUnits(match.groupValues[3]) ?: return@replace match.value
            val explicit = match.groupValues[4].takeIf(String::isNotBlank)?.let(MoneyInputParser::parseMinorUnits)
            formatResolvedAmount(explicit ?: (base + tax), unit) ?: match.value
        }.let { afterExplicit ->
            plusIgvPercent.replace(afterExplicit) { match ->
                val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
                val unit = match.groupValues[2].trim()
                val pct = match.groupValues[3].takeIf(String::isNotBlank)?.toLongOrNull() ?: 18L
                if (pct !in 1L..50L) return@replace match.value
                val total = (base * (100L + pct) + 50L) / 100L
                formatResolvedAmount(total, unit) ?: match.value
            }
        }

    internal fun resolveDiscountAmount(text: String): String =
        couponOrderDiscount.replace(text) { match ->
            val disc = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
            val unit = match.groupValues[2].trim().ifEmpty { match.groupValues[4].trim() }
            val base = MoneyInputParser.parseMinorUnits(match.groupValues[3]) ?: return@replace match.value
            val total = base - disc
            formatResolvedAmount(total, unit) ?: match.value
        }.let { afterCoupon ->
            fixedAmountDiscount.replace(afterCoupon) { match ->
                val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
                val unit = match.groupValues[2].trim().ifEmpty { match.groupValues[4].trim() }
                val disc = MoneyInputParser.parseMinorUnits(match.groupValues[3]) ?: return@replace match.value
                val explicit = match.groupValues[5].takeIf(String::isNotBlank)?.let(MoneyInputParser::parseMinorUnits)
                val total = explicit ?: (base - disc)
                formatResolvedAmount(total, unit) ?: match.value
            }
        }.let { afterFixed ->
            percentDiscount.replace(afterFixed) { match ->
                val base = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
                val unit = match.groupValues[2].trim()
                val pct = match.groupValues[3].toLongOrNull() ?: return@replace match.value
                if (pct !in 1L..99L) return@replace match.value
                val total = (base * (100L - pct) + 50L) / 100L
                formatResolvedAmount(total, unit) ?: match.value
            }
        }

    internal fun resolveSharedExpense(text: String): String =
        sharedExplicitShare.replace(text) { match ->
            val middle = match.groupValues[1].trim()
            val share = match.groupValues[2].trim()
            val unit = match.groupValues[3].trim()
            val amountText = if (unit.isEmpty()) share else "$share $unit"
            if (middle.isEmpty()) amountText else "$amountText $middle"
        }.let { afterShare ->
            sharedOutOfTotal.replace(afterShare) { match ->
                val verb = match.groupValues[1]
                val share = match.groupValues[2]
                val unit = match.groupValues[3].trim()
                val tail = match.groupValues[4].trim()
                val amountText = if (unit.isEmpty()) share else "$share $unit"
                "$verb $amountText $tail".trim()
            }
        }.let { afterOutOf ->
            sharedHalfHalf.replace(afterOutOf) { match ->
                val total = MoneyInputParser.parseMinorUnits(match.groupValues[1]) ?: return@replace match.value
                val unit = match.groupValues[2].trim()
                formatResolvedAmount((total + 1L) / 2L, unit) ?: match.value
            }
        }.let { afterHalf ->
            sharedDivideByN.replace(afterHalf) { match ->
                val lead = match.groupValues[1]
                val total = MoneyInputParser.parseMinorUnits(match.groupValues[2]) ?: return@replace match.value
                val unit = match.groupValues[3].trim()
                val mid = match.groupValues[4].trim()
                val count = match.groupValues[5].toLongOrNull() ?: return@replace match.value
                if (count !in 2L..50L) return@replace match.value
                val share = (total + count / 2L) / count
                val formatted = formatResolvedAmount(share, unit) ?: return@replace match.value
                listOf(lead, formatted, mid).filter { it.isNotBlank() }.joinToString(" ")
            }
        }

    private fun formatResolvedAmount(minor: Long, unit: String): String? {
        if (minor <= 0L || minor > MAX_ACTION_AMOUNT_MINOR) return null
        val formatted = if (minor % 100L == 0L) (minor / 100L).toString()
        else "${minor / 100L}.${(minor % 100L).toString().padStart(2, '0')}"
        return if (unit.isEmpty()) formatted else "$formatted $unit"
    }

    internal fun hasFutureDate(input: String, today: LocalDate): Boolean =
        movementDateIn(normalize(joinSpokenNumbers(input)), today).future

    internal fun hasMovementSignal(input: String): Boolean {
        val text = normalize(joinSpokenNumbers(input))
        if (negatedSpend.containsMatchIn(text)) return false
        return expense.containsMatchIn(text) || income.containsMatchIn(text) ||
            amount(movementDateIn(text, LocalDate.of(2026, 1, 1)).cleanedText) != null
    }

    private fun propagateTrailingModifiers(pieces: List<Fields>): List<Fields> {
        val last = pieces.last()
        val earlier = pieces.dropLast(1)
        val sharedDate = last.date.takeIf { it != null && earlier.all { p -> p.date == null } }
        val sharedAccount = last.account.takeIf {
            it != null && earlier.all { p -> p.account == null && p.accountAlternatives.isEmpty() }
        }
        if (sharedDate == null && sharedAccount == null) return pieces
        return earlier.map { piece ->
            val effectiveType = piece.type ?: MovementType.EXPENSE
            val inheritedAccount = sharedAccount?.takeIf {
                it.accepts(effectiveType) && (piece.currency == null || piece.currency == it.currency)
            }
            piece.copy(
                date = piece.date ?: sharedDate,
                account = piece.account ?: inheritedAccount,
            )
        } + last
    }

    internal fun explicitCurrency(text: String, context: MovementDraftContext? = null): Currency? =
        currencyIn(normalize(if (context == null) text else MovementSpelling.normalize(text, context, spellingNumberWords)))

    internal fun explicitDate(text: String, today: LocalDate): LocalDate? = dateIn(normalize(text), today)

    internal fun explicitAmount(text: String): Long? =
        amount(normalize(joinSpokenNumbers(text)))?.takeIf { it <= MAX_ACTION_AMOUNT_MINOR }

    private fun dateIn(text: String, today: LocalDate): LocalDate? = when {
        text.has("anteayer") || text.has("antes de ayer") -> today.minusDays(2)
        text.has("ayer") || text.has("anoche") -> today.minusDays(1)
        text.has("hoy") || text.has("esta manana") || text.has("esta noche") -> today
        else -> pastWeekday.find(text)?.let { match ->
            val past = match.groups[1]?.value?.let(weekdays::get)
            val recent = match.groups[2]?.value?.let(weekdays::get)
            when {
                past != null -> today.with(TemporalAdjusters.previous(past))
                recent != null -> today.with(TemporalAdjusters.previousOrSame(recent))
                else -> null
            }
        }
    }

    internal data class MovementDate(val date: LocalDate? = null, val future: Boolean = false, val cleanedText: String)

    internal fun movementDateIn(text: String, today: LocalDate): MovementDate {
        if (futureRelative.containsMatchIn(text)) return MovementDate(future = true, cleanedText = text)
        isoDate.find(text)?.let { match ->
            val parsed = runCatching { LocalDate.parse(match.value) }.getOrNull()
            if (parsed != null) {
                return MovementDate(
                    date = parsed.takeUnless { it.isAfter(today) },
                    future = parsed.isAfter(today),
                    cleanedText = text.replaceRange(match.range, " "),
                )
            }
        }
        daysAgo.find(text)?.let { match ->
            val days = if (match.groupValues[1] == "un") 1L else match.groupValues[1].toLongOrNull()
            if (days != null && days in 1L..365L) {
                return MovementDate(date = today.minusDays(days), cleanedText = text.replaceRange(match.range, " "))
            }
        }
        dayOfMonthName.find(text)?.let { match ->
            val day = match.groupValues[1].toInt()
            val month = months.indexOf(match.groupValues[2]) + 1
            val year = match.groupValues[3].toIntOrNull()
            val parsed = runCatching { LocalDate.of(year ?: today.year, month, day) }.getOrNull()
            if (parsed != null) {
                return MovementDate(
                    date = parsed.takeUnless { it.isAfter(today) },
                    future = parsed.isAfter(today),
                    cleanedText = text.replaceRange(match.range, " "),
                )
            }
        }
        dateIn(text, today)?.let { return MovementDate(date = it, cleanedText = text) }
        dayOfMonthOnly.find(text)?.let { match ->
            val day = match.groupValues[1].toInt()
            val resolved = (0L..2L).firstNotNullOfOrNull { offset ->
                val month = YearMonth.from(today).minusMonths(offset)
                day.takeIf { it <= month.lengthOfMonth() }?.let(month::atDay)?.takeIf { !it.isAfter(today) }
            }
            if (resolved != null) {
                return MovementDate(date = resolved, cleanedText = text.replaceRange(match.range, " "))
            }
        }
        return MovementDate(cleanedText = text)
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
        normalizeAttachedUnits(text)
            .let { normalized ->
                spokenCompound.replace(normalized) { (it.groupValues[1].toInt() + it.groupValues[2].toInt()).toString() }
            }
            .let { numeric ->
                writtenCompound.replace(numeric) {
                    val tens = spoken.getValue(normalize(it.groupValues[1]))
                    val units = spoken.getValue(normalize(it.groupValues[2]))
                    (tens + units).toString()
                }
            }
            .let { joined ->
                spokenThousands.replace(joined) { match ->
                    val leadRaw = match.groupValues[1].trim()
                    val tailRaw = (match.groupValues[2].ifEmpty { match.groupValues[4] }).trim()
                    val extraRaw = (match.groupValues[3].ifEmpty { match.groupValues[5] }).trim()
                    val lead = if (leadRaw.isEmpty()) 1L else leadRaw.toLongOrNull()
                        ?: spoken[normalize(leadRaw)] ?: return@replace match.value
                    val tail = if (tailRaw.isEmpty()) 0L else tailRaw.toLongOrNull()
                        ?: hundreds[normalize(tailRaw)] ?: return@replace match.value
                    val extra = if (extraRaw.isEmpty()) 0L else extraRaw.toLongOrNull()
                        ?: spoken[normalize(extraRaw)] ?: return@replace match.value
                    (lead * 1000L + tail + extra).toString()
                }
            }
            .let { withThousands ->
                spokenHundreds.replace(withThousands) { match ->
                    val hWord = normalize(match.groupValues[1])
                    val h = hundreds[hWord] ?: return@replace match.value
                    val tRaw = match.groupValues[2].trim()
                    if (hWord == "ciento" && tRaw.isEmpty()) return@replace match.value
                    val t = if (tRaw.isEmpty()) 0L else tRaw.toLongOrNull()
                        ?: spoken[normalize(tRaw)] ?: return@replace match.value
                    (h + t).toString()
                }
            }
            .let { withHundreds ->
                spokenDecimalCurrency.replace(withHundreds) { match ->
                    val wholeRaw = match.groupValues[1].trim()
                    val unit = match.groupValues[2]
                    val centsRaw = match.groupValues[3].trim()
                    val whole = wholeRaw.toLongOrNull() ?: spoken[normalize(wholeRaw)] ?: return@replace match.value
                    val cents = centsRaw.toLongOrNull() ?: spoken[normalize(centsRaw)] ?: return@replace match.value
                    if (cents !in 1L..99L) return@replace match.value
                    "$whole.${cents.toString().padStart(2, '0')} $unit"
                }
            }
            .let { withCurrencyDecimals ->
                spokenDecimalCon.replace(withCurrencyDecimals) { match ->
                    val wholeRaw = match.groupValues[1].trim()
                    val centsRaw = match.groupValues[2].trim()
                    val whole = wholeRaw.toLongOrNull() ?: spoken[normalize(wholeRaw)] ?: return@replace match.value
                    val cents = centsRaw.toLongOrNull() ?: spoken[normalize(centsRaw)] ?: return@replace match.value
                    if (cents !in 1L..99L) return@replace match.value
                    "$whole.${cents.toString().padStart(2, '0')}"
                }
            }
            .let { withAllDecimals ->
                spokenBeforeUnit.replace(withAllDecimals) { match ->
                    val value = spoken[normalize(match.groupValues[1])] ?: return@replace match.value
                    "$value ${match.groupValues[2]}"
                }
            }

    override fun correct(input: String, draft: MovementDraft, context: MovementDraftContext): MovementDraft {
        val text = joinSpokenNumbers(MovementSpelling.normalize(input, context, spellingNumberWords))
        explicitNote.find(text.trim())?.let { return draft.copy(note = it.groupValues[1].trim()) }
        if (LocalIntentClassifier.isTransfer(normalize(text))) return draft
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
        val deliveryBrand = MovementLexicon.uberFoodBrand.find(text)?.value
            ?.takeIf { MovementLexicon.foodDeliveryCue.containsMatchIn(text) }
        val transitMetroPhrase = transitMetro.containsMatchIn(text)
        val merchantSource = if (transitMetroPhrase) transitMetro.replace(raw, "transporte publico") else raw
        val merchant = (if (product == null) context.resolveMerchant(merchantSource, effectiveType)
            else product.merchant?.let { context.resolveMerchant(it, effectiveType) })
            ?.takeUnless { deliveryBrand != null && normalize(it.name) == "uber" }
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
        val isPetPhrase = MovementLexicon.petCue.containsMatchIn(text)
        val isIncome = effectiveType == MovementType.INCOME
        val rule = if (deliveryBrand != null && !isIncome) MovementLexicon.foodCategories to "delivery"
        else MovementLexicon.categoryRules.mapNotNull { entry ->
            when {
                entry.isIncome != isIncome -> null
                isPetPhrase && entry.isFood -> null
                else -> entry.keywords.find(text)?.let { m -> Triple(entry.categoryNames, m.value, m.range.first) }
            }
        }.minByOrNull { (_, _, pos) -> pos }?.let { (names, value, _) -> names to value }
            ?: if (transitMetroPhrase && !isIncome) listOf("transporte", "movilidad") to "metro" else null
        val namedMerchant = deliveryBrand ?: if (product == null) DraftMerchantPhrase.location(raw) else product.merchant
        val literal = if (merchant == null && effectiveType == MovementType.EXPENSE) {
            (namedMerchant ?: DraftMerchantPhrase.payment(raw).takeIf { product == null })?.takeUnless { candidate ->
                val name = normalize(candidate)
                val itemParts = name.split(Regex("\\s+y\\s+"))
                categories.any { normalize(it.name) == name } ||
                    context.accounts.any { account -> (account.aliases + account.name).any { normalize(it) == name } } ||
                    MovementLexicon.isNonMerchantCandidate(name) ||
                    (itemParts.size > 1 && itemParts.all { part ->
                        MovementLexicon.isNonMerchantCandidate(part) ||
                            categories.any { normalize(it.name) == part }
                    }) ||
                    (isPetPhrase && name.contains("comida"))
            }
        } else null
        val merchantSuggestion = literal?.let { DraftMerchantPhrase.suggest(it, context.merchantCatalog) }
            ?.takeUnless { deliveryBrand != null && normalize(it.name) == "uber" }
        val alternatives = when {
            category != null -> emptyList()
            preferred.size > 1 -> preferred.map { it.id }
            ambiguousShop != null && effectiveType == MovementType.EXPENSE ->
                listOfNotNull(
                    findCategory(categories, MovementLexicon.foodCategories),
                    findCategory(categories, MovementLexicon.homeCategories),
                ).distinct()
            rule != null -> listOfNotNull(findCategory(categories, rule.first))
            else -> emptyList()
        }
        val categoryId = category ?: alternatives.singleOrNull()
        val categoryChoices = listOfNotNull(categoryId).ifEmpty { alternatives }
        val creditOnly = payment.options.isNotEmpty() && payment.options.all { it.isCredit }
        val movementDate = movementDateIn(text, context.today)
        val merchantCleaned = merchant?.name?.takeIf { it.any(Char::isDigit) }?.let {
            word(normalize(it)).replace(payment.amountText, " ")
        } ?: payment.amountText
        val amountSource = clockTime.replace(movementDateIn(merchantCleaned, context.today).cleanedText, " ")
        return Fields(
            type = type,
            typeIdentified = type != null || product != null || merchant != null || creditOnly ||
                (categoryChoices.isNotEmpty() && categoryChoices.all { id ->
                    categories.any { it.id == id && it.type == effectiveType }
                }),
            amount = amount(amountSource),
            categoryId = categoryId,
            alternatives = alternatives.takeIf { it.size > 1 }.orEmpty(),
            account = payment.selected,
            currency = currency,
            accountAlternatives = payment.alternatives,
            date = movementDate.date,
            futureDate = movementDate.future,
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
        val futureDate: Boolean,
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
        private val hundreds = mapOf(
            "cien" to 100L, "ciento" to 100L, "doscientos" to 200L, "trescientos" to 300L,
            "cuatrocientos" to 400L, "quinientos" to 500L, "seiscientos" to 600L,
            "setecientos" to 700L, "ochocientos" to 800L, "novecientos" to 900L,
        )
        private val spokenThousands = Regex(
            """(?:(?<![\p{L}\d])(\d{1,3}|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|quince|veinte|treinta|cuarenta|cincuenta)\s+mil(?:\s+(cien|ciento|doscientos|trescientos|cuatrocientos|quinientos|seiscientos|setecientos|ochocientos|novecientos|\d{3}))?(?:\s+(diez|quince|veinte|veinticinco|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|\d{1,2}))?|\bmil\s+(cien|ciento|doscientos|trescientos|cuatrocientos|quinientos|seiscientos|setecientos|ochocientos|novecientos|\d{3})(?:\s+(diez|quince|veinte|veinticinco|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|\d{1,2}))?)(?![\p{L}\d])""",
            RegexOption.IGNORE_CASE,
        )
        private val spokenHundreds = Regex(
            """\b(ciento|doscientos|trescientos|cuatrocientos|quinientos|seiscientos|setecientos|ochocientos|novecientos)(?:\s+(once|doce|trece|catorce|quince|diecis[eé]is|diecisiete|dieciocho|diecinueve|veinti[uú]n[oa]?|veintid[oó]s|veintitr[eé]s|veinticuatro|veinticinco|veintis[eé]is|veintisiete|veintiocho|veintinueve|diez|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|\d{1,2}))?(?=\s+(?:soles?|lucas?|en|de|para|al|por|a|con|desde)|$)""",
            RegexOption.IGNORE_CASE,
        )
        private val spokenDecimalCurrency = Regex(
            """\b(\d+|un|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|diecis[eé]is|diecisiete|dieciocho|diecinueve|veinte|veinti[uú]n[oa]?|veintid[oó]s|veintitr[eé]s|veinticuatro|veinticinco|veintis[eé]is|veintisiete|veintiocho|veintinueve|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)\s+(soles?|lucas?)\s+(?:con\s+)?(diez|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|\d{2})\b(?!\s*(?:%|(?:por ciento|de descuento|off|cuotas?|xuotas?|cuptas?|coutas?|cutoas?|quotas?|pagos|partes|meses)\b))""",
            RegexOption.IGNORE_CASE,
        )
        private val spokenDecimalCon = Regex(
            """\b(\d+)\s+con\s+(diez|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)\b(?!\s*(?:%|(?:por ciento|de descuento|off)\b))""",
            RegexOption.IGNORE_CASE,
        )
        private val attachedUnitAfterNumber = Regex(
            """(?<![\p{L}\d])(\d+(?:[.,]\d+)*)(?:[.,])?\s*(s/|soles?|lucas?|d[oó]lares?|pen|usd)(?![\p{L}\d])""",
            RegexOption.IGNORE_CASE,
        )
        private val attachedSolesPrefix = Regex("""(?<![\p{L}\d])s/\.\s*(\d)""", RegexOption.IGNORE_CASE)
        private val spokenBeforeUnit = Regex(
            """\b(dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|diecis[eé]is|diecisiete|dieciocho|diecinueve|veinte|veinti[uú]n[oa]?|veintid[oó]s|veintitr[eé]s|veinticuatro|veinticinco|veintis[eé]is|veintisiete|veintiocho|veintinueve|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|cien)\s+(soles?|lucas?|d[oó]lares?|de\s+propina|cuotas?|xuotas?|cuptas?|coutas?|cutoas?|quotas?|partes|pagos|meses)\b""",
            RegexOption.IGNORE_CASE,
        )

        internal fun normalizeAttachedUnits(text: String): String =
            attachedSolesPrefix.replace(text) { "s/ ${it.groupValues[1]}" }
                .let { attachedUnitAfterNumber.replace(it) { m -> "${m.groupValues[1]} ${m.groupValues[2]}" } }
        private val numberCorrection = Regex(
            """\b(\d+(?:[.,]\d+)?)\s*,?\s*(?:no(?:\s+mejor)?|digo|perd[oó]n)\s+(\d+(?:[.,]\d+)?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val dateCorrection = Regex(
            """\b(hoy|ayer|anteayer|anoche|(?:el\s+)?(?:lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo)(?:\s+pasado)?)\s*,?\s*(?:no(?:\s+mejor)?|digo|perd[oó]n)\s+(hoy|ayer|anteayer|anoche|(?:el\s+)?(?:lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo)(?:\s+pasado)?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val accountCorrection = Regex(
            """\b((?:con|desde|en)\s+[^,;.!?]{2,28}?)\s*,?\s*(?:no(?:\s+mejor)?|digo|perd[oó]n)\s+((?:con|desde|en)\s+(?:mi\s+|la\s+|el\s+)?(?:yape|plin|efectivo|cash|sencillo|visa|mastercard|tarjeta|cuenta|bcp|bbva|interbank|scotiabank|bfree))""",
            RegexOption.IGNORE_CASE,
        )
        private val itemCorrection = Regex(
            """\b(en\s+[a-záéíóúñ]{2,20})\s*,?\s*(?:no(?:\s+mejor)?|digo|perd[oó]n)\s+(en\s+[a-záéíóúñ]{2,20})\b""",
            RegexOption.IGNORE_CASE,
        )
        private val usdToPenConversion = Regex(
            """(?:(?:us)?\$\s*)?\d+(?:[.,]\d+)?\s*(?:d[oó]lares?|usd)\s+(?:que\s+(?:son|salieron|equivalen\s+a)(?:\s+como)?|al\s+cambio(?:\s+de)?|equivalente\s+a)\s+(?:s/\s*)?(\d+(?:[.,]\d+)?)\s*(soles?|pen)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val clockTime = Regex(
            """\ba\s+las?\s+\d{1,2}(?::\d{2}|\s+y\s+(?:media|cuarto))?(?:\s+de\s+la\s+(?:manana|tarde|noche|madrugada))?\b""",
        )
        private val deliveryAndTipAddition = Regex(
            """(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:m[aá]s|\+)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s+de\s+(?:env[ií]o|delivery|despacho)(?:\s*(?:y|m[aá]s|\+)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s+de\s+propina)?(?:\s*,?\s*(?:en\s+)?total\s+(?:de\s+)?(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?)?""",
            RegexOption.IGNORE_CASE,
        )
        private val tipAddition = Regex(
            """(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:m[aá]s|\+|y|con)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s+de\s+propina(?:\s*,?\s*(?:en\s+)?total\s+(?:de\s+)?(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?)?""",
            RegexOption.IGNORE_CASE,
        )
        private val explicitIgvAddition = Regex(
            """(?:subtotal\s+)?(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:m[aá]s|\+)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s+de\s+igv(?:\s*,?\s*(?:en\s+)?total\s+(?:de\s+)?(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?)?""",
            RegexOption.IGNORE_CASE,
        )
        private val plusIgvPercent = Regex(
            """(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:m[aá]s|\+)\s+(?:(\d{1,2})\s*(?:%|por\s+ciento)\s*(?:de\s+)?)?igv\b""",
            RegexOption.IGNORE_CASE,
        )
        private val couponOrderDiscount = Regex(
            """(?:us[eé]\s+)?cup[oó]n\s+de\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s+en\s+(?:un\s+)?pedido\s+de\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?""",
            RegexOption.IGNORE_CASE,
        )
        private val fixedAmountDiscount = Regex(
            """(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:menos|con)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s+de\s+(?:descuento|cup[oó]n)(?:\s*,?\s*(?:total|final)\s+(?:de\s+)?(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(?:soles?|lucas?|d[oó]lares?))?)?""",
            RegexOption.IGNORE_CASE,
        )
        private val percentDiscount = Regex(
            """(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*(?:con|menos)\s+(\d{1,2})\s*(?:%|por\s+ciento)\s*(?:de\s+descuento|off)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val sharedExplicitShare = Regex(
            """(?<![\p{L}\d.,+-])(?:(?:s/|(?:us)?\$)\s*+)?\d++(?:[.,]\d++)?+(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s*+([^.;!?\n]{0,55}?)\s*+(?:,|y|pero)?\s*+(?:mi\s+parte(?:\s+fue|\s+de)?|me\s+toc[oó](?:\s+pagar)?|solo\s+pagu[eé]|pagu[eé]\s+(?:solo\s+mi\s+consumo\s+de|mi\s+parte\s+de)|puse(?:\s+mis)?|aport[eé])\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?""",
            RegexOption.IGNORE_CASE,
        )
        private val sharedOutOfTotal = Regex(
            """\b(puse|pagu[eé]|me\s+toc[oó]|aport[eé])\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s+de\s+los\s+(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)?(?:\s+(?:soles?|lucas?|d[oó]lares?))?\s*(.*)""",
            RegexOption.IGNORE_CASE,
        )
        private val sharedHalfHalf = Regex(
            """\bmitad\s+y\s+mitad\s+de\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?""",
            RegexOption.IGNORE_CASE,
        )
        private val sharedDivideByN = Regex(
            """\b(dividimos[^.;!?\n]{0,30}?)\s+(?:(?:s/|(?:us)?\$)\s*)?(\d+(?:[.,]\d+)?)(?:\s+(soles?|lucas?|d[oó]lares?))?\s*([^.;!?\n]{0,25}?)\s+entre\s+(\d{1,2})\b(?!\s+(?:amigos|personas)\s+pagu)""",
            RegexOption.IGNORE_CASE,
        )
        private val stutteredWord = Regex("""\b([\p{L}]{2,})\s+\1\b""", RegexOption.IGNORE_CASE)
        private val transitMetro = Regex("""\b(?:linea\s+\d+\s+del|estacion(?:es)?\s+del|tren\s+del|pasaje(?:s)?\s+del)\s+metro\b""", RegexOption.IGNORE_CASE)
        private val questionWord = Regex("""\bcuant[oa]s?\b|^(?:cuando|cual(?:es)?|donde|como|que (?:gastos?|movimientos?|saldo|deudas?|metas?))\b""")
        private val negatedSpend = Regex("""\bno (?:gaste|pague|compre)\b.*\b(?:nada|ni un|cero)\b|^\s*cero gastos\b""")
        private val number = Regex("(?<![\\p{L}\\d.,+-])-?\\d+(?:[.,]\\d+)*(?![\\p{L}\\d]|-[\\p{L}])")
        private val explicitNote = Regex("^nota\\s*:?\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val income = Regex("\\b(?:me (?:pagaron|pago|depositaron|deposito|abonaron|abono|yapearon|yapeo|plinearon|plineo|transfirieron|transfirio|devolvieron|devolvio|dieron|reembolsaron|hicieron una devolucion)|cobre|recibi|vendi|ingreso)\\b")
        private val incomeCategory = MovementLexicon.incomeCategoryCue
        private val expense = Regex("\\b(?:gaste|gasto|pague|compre|compreme|consumi|devolvi)\\b")
        private val dollars = Regex("us\\$|\\$|\\b(?:usd|dolares|dolar)\\b")
        private val soles = Regex("s/|\\b(?:pen|soles|sol|lucas|luca)\\b")
        private val weekdays = MovementLexicon.weekdays
        private val weekdayNames = MovementLexicon.weekdayNames
        private val pastWeekday = Regex("""\b(?:(?:el )?($weekdayNames) pasado|el ($weekdayNames)(?!\s+(?:proximo|pasado)\b))\b""")
        private val futureRelative = Regex("""(?<!(?:esta|la) )\bmanana\b|\b(?:el proximo ($weekdayNames)|($weekdayNames) proximo)\b""")
        private val isoDate = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
        private val daysAgo = Regex("""\bhace (\d+|un) dias?\b""")
        private val months = MovementLexicon.months
        private val monthNames = MovementLexicon.monthNames
        private val dayOfMonthName = Regex("""\b(?:el )?([1-9]|[12]\d|3[01]) de ($monthNames)(?: de (\d{4}))?\b""")
        private val dayOfMonthOnly = Regex("""\bel ([1-9]|[12]\d|3[01])\b(?!\s*(?:de\s+(?:$monthNames)|sol(?:es)?|lucas?|dolar(?:es)?|%|por ciento))""")
        private val shopWords = listOf("tambo", "wong")
        private val amountPrefix = Regex("(?:s/|(?:us)?\\$|\\bpor)$")
        private val amountSuffix = Regex("^(?:s/|sol(?:es)?|lucas?|dolar(?:es)?|pen|usd)(?![a-z0-9])")
        private val spoken = mapOf(
            "un" to 1L, "una" to 1L, "uno" to 1L, "dos" to 2L, "tres" to 3L, "cuatro" to 4L,
            "cinco" to 5L, "seis" to 6L, "siete" to 7L, "ocho" to 8L, "nueve" to 9L,
            "diez" to 10L, "once" to 11L, "doce" to 12L, "trece" to 13L, "catorce" to 14L,
            "quince" to 15L, "dieciseis" to 16L, "diecisiete" to 17L, "dieciocho" to 18L,
            "diecinueve" to 19L, "veinte" to 20L, "veintiuno" to 21L, "veintiun" to 21L, "veintiuna" to 21L,
            "veintidos" to 22L, "veintitres" to 23L, "veinticuatro" to 24L, "veinticinco" to 25L,
            "veintiseis" to 26L, "veintisiete" to 27L, "veintiocho" to 28L, "veintinueve" to 29L,
            "treinta" to 30L, "cuarenta" to 40L, "cincuenta" to 50L, "sesenta" to 60L,
            "setenta" to 70L, "ochenta" to 80L, "noventa" to 90L, "cien" to 100L, "mil" to 1000L,
        )

        private val spellingNumberWords = spoken.keys + hundreds.keys

        private fun normalize(text: String) = MerchantAliasRules.normalize(text)
        private fun word(text: String, literal: Boolean = true): Regex =
            Regex("(?<![a-z0-9])(?:${if (literal) Regex.escape(text) else text})(?![a-z0-9])")

        private fun String.has(text: String): Boolean = text.isNotBlank() && word(text).containsMatchIn(this)

        private fun amount(text: String): Long? {
            val cleaned = MovementLexicon.numberedGameTitle.replace(MovementLexicon.promoRatio.replace(text, " "), " ")
            val values = number.findAll(cleaned).filterNot { match ->
                val before = cleaned.substring(0, match.range.first).trimEnd()
                val after = cleaned.substring(match.range.last + 1).trimStart()
                MovementLexicon.nonMoneyNumberPrefix.containsMatchIn(before) ||
                    MovementLexicon.nonMoneyQuantitySuffix.containsMatchIn(after)
            }.toList()
            val marked = values.filter { match ->
                val before = cleaned.substring(0, match.range.first).trimEnd()
                val after = cleaned.substring(match.range.last + 1).trimStart()
                amountPrefix.containsMatchIn(before) || amountSuffix.containsMatchIn(after)
            }
            val raw = (marked.singleOrNull() ?: values.singleOrNull())?.value
            if (raw == null) {
                if (cleaned.has("medio sol")) return 50L
                return spoken.entries.firstOrNull { (word, _) ->
                    cleaned.has("$word soles") || cleaned.has("$word sol") || cleaned.has("$word lucas") || cleaned.has("$word luca")
                }?.value?.times(100)
            }
            return MoneyInputParser.parseMinorUnits(raw)?.takeIf { it > 0 }
        }
    }
}
