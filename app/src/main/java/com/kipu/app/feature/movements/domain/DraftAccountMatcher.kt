package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType

internal object DraftAccountMatcher {
    private val payment = Regex("""\b(?:con|desde) (.+?)(?=\s+(?:gaste|pague|compre|recibi|cobre)\b|$)""")
    private val credit = word("credito", "crediticia")
    private val card = word("tarjeta", "card")
    private val savings = word("ahorro", "ahorros", "cuenta de ahorros", "la de ahorros")
    private val bank = word("debito", "cuenta bancaria", "cuenta sueldo", "cuenta principal", "cuenta corriente", "cuenta de ahorros", "ahorros", "la de ahorros")
    private val wallet = word("billetera", "billetera digital", "wallet")
    private val cash = word("efectivo", "cash", "sencillo")
    private val foreignNetworks = setOf("visa", "mastercard", "amex", "diners", "discover")
    private val foreignInstitutions = setOf("bcp", "bbva", "interbank", "scotiabank", "banbif", "pichincha", "falabella", "ripley", "bfree")
    private val yape = word("yape", "yapee", "yapeo", "yapeado", "yapeando", "yapear", "yapearon")
    private val plin = word("plin", "plinee", "plineo", "plineado", "plinearon")
    private val weekday = "lunes|martes|miercoles|jueves|viernes|sabado|domingo"
    private val relativeDate = Regex("""\s+(?:hoy|anteayer|ayer|anoche|esta manana|esta noche|el (?:$weekday)|(?:$weekday) pasado)$""")
    private val article = Regex("""^(?:la|el|mi|una|un) """)
    private val digitCue = Regex("""(?:\b(?:tarjeta|visa|mastercard|amex|diners|terminad[ao] en)(?: de credito)?\s+|[•*]+)(\d{4})(?![a-z0-9]|[.,]\d)""")
    private val digitAtStart = Regex("""^(?:(la|el|mi) )?(\d{4})(?![a-z0-9]|[.,]\d)""")

    data class Match(val options: List<DraftAccount>, val amountText: String) {
        val selected get() = options.singleOrNull()
        val alternatives get() = if (options.size > 1) options.map { it.id } else emptyList()
    }

    fun find(text: String, accounts: List<DraftAccount>, type: MovementType, currency: Currency?): Match {
        val segment = payment.findAll(text).lastOrNull()?.groups?.get(1)
        val scope = segment?.value ?: text
        val query = scope.trimEnd { it in ".,!?;:" }.replace(relativeDate, "").replace(article, "").trim()
        val registered = accounts.mapNotNull { it.lastFour }.toSet()
        val leadingDigits = segment?.let { digitAtStart.find(scope) }?.let { match ->
            match.groups[2]?.takeIf { match.groups[1] != null || it.value in registered }
        }
        val identifiers = digitCue.findAll(scope).mapNotNull { it.groups[1]?.range }.toList() +
            listOfNotNull(leadingDigits?.range)
        val digits = identifiers.map { scope.substring(it) }.toSet()
        val options = accounts.filter { it.accepts(type) && (currency == null || currency == it.currency) }
        val cards = options.filter { it.isCredit }
        val cashOptions = options.filter { it.accountType == AccountType.CASH }
        val wallets = options.filter { it.accountType == AccountType.DIGITAL_WALLET }
        val savingsAccounts = options.filter { it.accountType == AccountType.SAVINGS }
        val banks = options.filter { it.accountType == AccountType.BANK || it.accountType == AccountType.SAVINGS }
        val byName = options.mapNotNull { option -> nameScore(query, option)?.let { option to it } }
        val named = best(byName)
        val creditOnly = credit.containsMatchIn(query)
        val debitOnly = bank.containsMatchIn(query) || query == "cuenta"
        val savingsOnly = savings.containsMatchIn(query)
        val genericCard = query in setOf("tarjeta", "tarjeta de credito", "tarjeta credito", "credito")
        val ownedNetworks = cards.mapNotNull { it.network?.let(::normalize) }.toSet()
        val ownedInstitutions = options.flatMap { listOfNotNull(it.name, it.issuer) + it.aliases }
            .map(::normalize).toSet()
        val foreignCardMention = foreignNetworks.any { has(query, it) && it !in ownedNetworks } ||
            foreignInstitutions.any { inst -> has(query, inst) && cards.none { has(normalize(it.name), inst) || normalize(it.issuer.orEmpty()) == inst } }
        val foreignBankMention = foreignInstitutions.any { inst ->
            has(query, inst) && ownedInstitutions.none { has(it, inst) }
        }
        val chosen = when {
            digits.isNotEmpty() -> selectCards(query, cards.filter { it.lastFour in digits })
            creditOnly || genericCard -> selectCards(query, cards).ifEmpty {
                cards.takeIf { (genericCard || !foreignCardMention) }.orEmpty()
            }
            card.containsMatchIn(query) && !debitOnly -> selectCards(query, cards).ifEmpty {
                named.filterNot { it.isCredit }.ifEmpty {
                    cards.takeIf { !foreignCardMention }.orEmpty()
                }
            }
            debitOnly -> best(byName.filter { (account, _) -> account in banks }).ifEmpty {
                when {
                    foreignBankMention -> emptyList()
                    savingsOnly -> savingsAccounts.ifEmpty { banks }
                    else -> banks
                }
            }
            yape.containsMatchIn(query) -> namedWallets(options, "yape")
            plin.containsMatchIn(query) -> namedWallets(options, "plin")
            wallet.containsMatchIn(query) -> best(byName.filter { (account, _) -> account in wallets }).ifEmpty { wallets }
            cash.containsMatchIn(query) -> best(byName.filter { (account, _) -> account in cashOptions })
                .ifEmpty { cashOptions }
            else -> {
                val bankMatches = byName.filter { (account, _) -> account in banks }
                val issuerOnly = cards.any { normalize(it.issuer.orEmpty()) == query }
                if (issuerOnly && bankMatches.isNotEmpty()) best(bankMatches)
                else if (issuerOnly) named.filterNot { it.isCredit }
                else {
                    val networkMention = cards.any { has(query, normalize(it.network.orEmpty())) }
                    if (networkMention) selectCards(query, cards).ifEmpty { named }
                    else named.ifEmpty {
                        val byProduct = cards.filter { option -> productWords(option).any { has(query, it) } }
                        selectCards(query, byProduct)
                    }
                }
            }
        }
        val explicitCashInText = Regex("""\ben\s+(?:efectivo|cash|sencillo)\b""")
        val chosenFinal = chosen.ifEmpty {
            if (segment != null && explicitCashInText.containsMatchIn(text)) {
                cashOptions
            } else {
                emptyList()
            }
        }
        val numericNames = chosenFinal.flatMap { listOf(it.name) + it.aliases }.map(::normalize)
            .filter { it.any(Char::isDigit) }.distinct()
        val offset = segment?.range?.first ?: 0
        val amountText = identifiers.distinct().fold(text) { remaining, range ->
            remaining.replaceRange((range.first + offset)..(range.last + offset), "    ")
        }
        val withoutNames = numericNames.fold(amountText) { remaining, name -> word(name).replace(remaining, " ") }
        return Match(chosenFinal.distinctBy { it.id }, withoutNames)
    }

    private fun selectCards(query: String, cards: List<DraftAccount>): List<DraftAccount> {
        val networks = cards.map { normalize(it.network.orEmpty()) }.filter { has(query, it) }.toSet()
        val issuers = cards.map { normalize(it.issuer.orEmpty()) }.filter { has(query, it) }.toSet()
        val eligible = cards.filter {
            (networks.isEmpty() || normalize(it.network.orEmpty()) in networks) &&
                (issuers.isEmpty() || normalize(it.issuer.orEmpty()) in issuers)
        }
        val sorted = eligible.mapNotNull { option ->
            val named = nameScore(query, option)
            val issuer = has(query, normalize(option.issuer.orEmpty()))
            val network = has(query, normalize(option.network.orEmpty()))
            val productMatches = productWords(option).count { has(query, it) }
            val lastFour = option.lastFour?.let { has(query, it) } == true
            val score = (named ?: 0) + (if (issuer) 40 else 0) + (if (network) 20 else 0) +
                productMatches * 30 + (if (lastFour) 200 else 0)
            score.takeIf { it > 0 }?.let { option to it }
        }
        return best(sorted)
    }

    private val genericProductWords = setOf("visa", "mastercard", "amex", "diners", "tarjeta", "credito", "debito")

    private fun productWords(option: DraftAccount): List<String> =
        option.aliases.flatMap { normalize(it).split(" ") }
            .filterNot { it.length < 3 || it in genericProductWords ||
                it == normalize(option.issuer.orEmpty()) || it == normalize(option.network.orEmpty()) }
            .distinct()

    private fun namedWallets(options: List<DraftAccount>, brand: String) =
        options.filter { it.accountType == AccountType.DIGITAL_WALLET &&
            (listOf(it.name) + it.aliases).any { name -> has(normalize(name), brand) } }

    private fun nameScore(query: String, option: DraftAccount): Int? =
        (listOf(option.name) + option.aliases).map(::normalize)
            .filter { it !in genericProductWords && has(query, it) }
            .maxOfOrNull { it.length + if (it == query) 100 else 0 }

    private fun best(scores: List<Pair<DraftAccount, Int>>): List<DraftAccount> {
        val high = scores.maxOfOrNull { it.second }
        return scores.filter { it.second == high }.map { it.first }
    }

    private fun normalize(text: String) = MerchantAliasRules.normalize(text)

    private fun has(text: String, part: String) = part.isNotBlank() && word(part).containsMatchIn(text)

    private fun word(vararg choices: String) =
        Regex("""(?<![a-z0-9])(?:${choices.joinToString("|") { Regex.escape(it) }})(?![a-z0-9])""")
}
