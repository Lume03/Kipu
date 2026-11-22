package com.kipu.app.feature.categories.domain

import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry

/** Conservative suggestions only; callers must ask the user before assigning a match. */
object MerchantTextMatcher {
    private val excluded = Regex("^(yape|plin|transf|transferencia|deposito|pago[0-9]*|mant|mantenimiento)(?:[^a-z]|$)")
    private val processor = Regex("^(?:(?:dlc|yq|yp|izi|payu|merpago|mercadopago|niubiz|culqi|dl|bcp)[ *-]+)+")
    private val wordSeparators = Regex("[^a-z0-9]+")
    fun suggest(rawText: String, catalog: Iterable<MerchantCatalogEntry>): MerchantCatalogEntry? =
        matches(rawText, catalog).take(2).toList().singleOrNull()

    fun suggestForMovement(
        rawText: String,
        namedMerchant: String?,
        catalog: Iterable<MerchantCatalogEntry>,
    ): MerchantCatalogEntry? {
        val candidates = matches(namedMerchant ?: rawText, catalog).toList()
        if (candidates.isNotEmpty()) {
            if (candidates.map { words(it.normalizedName) }.distinct().size != 1) return null
            return preferred(candidates)
        }
        val domainName = words(namedMerchant ?: rawText).replace(" ", "")
        if (domainName.length >= 4) {
            val domains = catalog.filter { entry ->
                entry.isActive && entry.domain?.substringBefore('.')?.replace("-", "") == domainName
            }
            if (domains.isNotEmpty()) return domains.singleOrNull()
        }
        val name = words(namedMerchant.orEmpty())
        if (name.length < 5 || name.any(Char::isDigit) || name in ambiguousTypos) return null
        val byName = catalog.filter {
            it.isActive && it.defaultCategoryId != null &&
                (it.logoKey != null || it.logoUrl != null) && nearMatch(name, words(it.normalizedName))
        }.groupBy { words(it.normalizedName) }
        return byName.values.singleOrNull()?.let(::preferred)
    }

    private fun matches(rawText: String, catalog: Iterable<MerchantCatalogEntry>): Sequence<MerchantCatalogEntry> {
        var text = MerchantAliasRules.normalize(rawText)
        if (excluded.containsMatchIn(text)) return emptySequence()
        text = text.replace(processor, "")
        if (excluded.containsMatchIn(text)) return emptySequence()
        text = text.replace(Regex("\\.com\\b"), "")
            .replace(Regex("\\bsteamgames\\b"), "steam")
            .replace(Regex("\\bt?\\d+\\b"), " ")
        val clean = " ${words(text)} "
        return catalog.asSequence().filter { it.isActive }.filter {
            val name = words(it.normalizedName)
            name.isNotBlank() && clean.contains(" $name ")
        }.distinctBy { it.id }
    }

    private fun preferred(entries: List<MerchantCatalogEntry>): MerchantCatalogEntry? =
        entries.groupBy {
            (if (it.defaultCategoryId != null) 2 else 0) +
                (if (it.logoKey != null || it.logoUrl != null) 1 else 0)
        }.maxByOrNull { it.key }?.value?.singleOrNull()

    private fun nearMatch(left: String, right: String): Boolean {
        if (right.length < 5 || kotlin.math.abs(left.length - right.length) > 1) return false
        val (shorter, longer) = if (left.length <= right.length) left to right else right to left
        val first = shorter.indices.firstOrNull { shorter[it] != longer[it] } ?: shorter.length
        if (shorter.length != longer.length) return shorter.drop(first) == longer.drop(first + 1)
        if (first == shorter.length) return true
        return shorter.drop(first + 1) == longer.drop(first + 1) ||
            (first + 1 < shorter.length && shorter[first] == longer[first + 1] &&
                shorter[first + 1] == longer[first] && shorter.drop(first + 2) == longer.drop(first + 2))
    }

    private val ambiguousTypos = setOf("efectivo", "credito", "debito", "almuerzo", "comida", "taxi")
    private fun words(text: String) = MerchantAliasRules.normalize(text).replace(wordSeparators, " ").trim()
}
