package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry

internal object DraftMerchantPhrase {
    private val location = Regex("""\ben (?![\d$])(.+)""", RegexOption.IGNORE_CASE)
    private val payment = Regex("""\b(?:a|por) (?![\d$])(.+)""", RegexOption.IGNORE_CASE)
    private val article = Regex("""^(?:el|la|los|las|un|una) """, RegexOption.IGNORE_CASE)
    private val aliasStop = Regex("""\s+(?:con|desde|hoy|ayer|anteayer|anoche)\b""", RegexOption.IGNORE_CASE)
    private val stop = Regex(
        """\s+(?:con|desde|hoy|ayer|anteayer|anoche|antes de ayer|efectivo|cash|sencillo|el (?:lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo))\b[\s\S]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingAmount = Regex("""\s+(?:[sS]/\s*|\$\s*)?\d+(?:[.,]\d+)*(?:\s+(?:soles?|lucas?|d[oó]lares?))?$""", RegexOption.IGNORE_CASE)
    private val notMerchant = setOf("efectivo", "sencillo", "cash", "credito", "debito", "cuotas", "yape", "plin")

    fun location(text: String): String? = extract(text, location)

    fun payment(text: String): String? = extract(text, payment)

    fun suggest(spoken: String, catalog: List<MerchantCatalogEntry>): DraftMerchantSuggestion? {
        val normalized = CategoryRules.normalizeText(spoken)
        if (catalog.any { it.isActive && CategoryRules.normalizeText(it.name) == normalized }) return null
        return catalog.asSequence()
            .filter { it.isActive && MerchantPhonetics.plausible(spoken, it.name) }
            .take(2).toList().singleOrNull()
            ?.let { DraftMerchantSuggestion(spoken, it.name, catalogEntry = it) }
    }

    fun aliasCandidates(text: String): Sequence<String> {
        val named = (location.find(text) ?: payment.find(text))?.groupValues?.get(1)
            ?.let { aliasStop.split(it, limit = 2).first().trim() }
        return sequenceOf(named, named?.replace(article, ""), location(text), payment(text), text)
            .filterNotNull().distinct()
    }

    private fun extract(text: String, pattern: Regex): String? =
        pattern.find(text)?.groupValues?.get(1)
            ?.replace(stop, "")
            ?.trimEnd(' ', '.', ',', '!', '?', ':')
            ?.replace(trailingAmount, "")
            ?.replace(article, "")
            ?.trim()
            ?.takeIf { it.length in 2..60 && it.any(Char::isLetter) && MerchantAliasRules.normalize(it) !in notMerchant }
            ?.replaceFirstChar(Char::uppercaseChar)
}
