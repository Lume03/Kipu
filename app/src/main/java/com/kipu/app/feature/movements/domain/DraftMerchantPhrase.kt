package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry

internal object DraftMerchantPhrase {
    private val location = Regex("""\ben (?![\d$])(.+)""", RegexOption.IGNORE_CASE)
    private val payment = Regex("""\b(?:a|por) (?![\d$])(.+)""", RegexOption.IGNORE_CASE)
    private val article = Regex("""^(?:el(?!\s+yi\b)|la|los|las|un|una|unos|unas) """, RegexOption.IGNORE_CASE)
    private val indefiniteItem = Regex("""^(?:un|una|unos|unas) (?!tienda\b|local\b|restaurante\b|caf[eé]\b|cafeter[ií]a\b|bar\b|hotel\b|botica\b|farmacia\b|ferreter[ií]a\b|bodega\b|puesto\b)""", RegexOption.IGNORE_CASE)
    private val timeOfDay = Regex("""^(?:la\s+)?(?:ma[nñ]ana|tarde|noche|madrugada)\b""", RegexOption.IGNORE_CASE)
    private val clauseVerbOrTransport = Regex("""\b(?:gast[eé]|pagu[eé]|compr[eé]|fui|tom[eé]|fueron|fue|era|eran|son|es|sali[oó]|cost[oó])\b|^(?:taxi|bus|combi|almuerzo|cena|desayuno|men[uú]|paseo|viaje|turr[oó]n)\s+(?:al?|el|en|con|para|por|de|y)\b""", RegexOption.IGNORE_CASE)
    private val culinaryOrAdverbial = Regex(
        """^(?:(?:la|lo)\s+(?:brasa|plancha|parrilla|carta|pobre|huanca[ií]na|chalaca|norte[nñ]a|criolla|italiana|diabla|le[nñ]a|piedra|vista)|domicilio|cuotas?|plazos?|cr[eé]dito|realidad|verdad|total|resumen|cambio|general|principio|serio|efecto|promedio|fin)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val aliasStop = Regex("""\s+(?:con|desde|hoy|ayer|anteayer|anoche)\b""", RegexOption.IGNORE_CASE)
    private val stop = Regex(
        """\s+(?:con|desde|hoy|ayer|anteayer|anoche|antes de ayer|antes de|despu[eé]s de|porque|para no|para tener|cuando|donde|mientras|y adem[aá]s|pagando|usando|cancelando|(?:en\s+)?(?:efectivo|cash|sencillo)|el (?:lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo|fin de semana|d[ií]a de))\b[\s\S]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingAmount = Regex("""\s+(?:(?:de|por)\s+)?(?:[sS]/\s*|\$\s*)?\d+(?:[.,]\d+)*(?:\s+(?:soles?|lucas?|d[oó]lares?))?$""", RegexOption.IGNORE_CASE)
    private val notMerchant = setOf("efectivo", "sencillo", "cash", "credito", "debito", "cuotas", "yape", "plin", "billetera", "domicilio", "chifa", "ropa", "digo", "nube", "todos", "paseo", "viaje", "turron")

    private val narrativeTail = Regex("""\s+(?:porque|antes de|despu[eé]s de|cuando|mientras|y adem[aá]s)\b[\s\S]*$""", RegexOption.IGNORE_CASE)

    fun location(text: String): String? {
        val mainClause = text.replace(narrativeTail, "")
        val last = Regex("""\ben (?![\d$])""", RegexOption.IGNORE_CASE).findAll(mainClause).toList().asReversed()
        return last.firstNotNullOfOrNull { match ->
            val tail = mainClause.substring(match.range.last + 1)
            if (indefiniteItem.containsMatchIn(tail) || timeOfDay.containsMatchIn(tail) ||
                culinaryOrAdverbial.containsMatchIn(tail) || clauseVerbOrTransport.containsMatchIn(tail)
            ) return@firstNotNullOfOrNull null
            clean(tail)
        }
    }

    fun payment(text: String): String? = extract(text, payment)

    fun suggest(spoken: String, catalog: List<MerchantCatalogEntry>): DraftMerchantSuggestion? {
        val normalized = CategoryRules.normalizeText(spoken)
        if (catalog.any { it.isActive && CategoryRules.normalizeText(it.name) == normalized }) return null
        val matches = catalog.filter { it.isActive && MerchantPhonetics.plausible(spoken, it.name) }
        if (matches.isEmpty()) return null
        val best = matches.sortedWith(
            compareByDescending<MerchantCatalogEntry> { it.logoKey != null || it.logoUrl != null }
                .thenByDescending { it.defaultCategoryId != null }
                .thenBy { it.name.length },
        ).first()
        val distinct = matches.all { MerchantPhonetics.matchesVerifiedBrand(best.name, it.name) }
        return best.takeIf { distinct }?.let { DraftMerchantSuggestion(spoken, it.name, catalogEntry = it) }
    }

    fun aliasCandidates(text: String): Sequence<String> {
        val named = (location.find(text) ?: payment.find(text))?.groupValues?.get(1)
            ?.let { aliasStop.split(it, limit = 2).first().trim() }
        return sequenceOf(named, named?.replace(article, ""), location(text), payment(text), text)
            .filterNotNull().distinct()
    }

    private fun extract(text: String, pattern: Regex): String? {
        val raw = pattern.find(text)?.groupValues?.get(1) ?: return null
        if (indefiniteItem.containsMatchIn(raw) || culinaryOrAdverbial.containsMatchIn(raw) ||
            clauseVerbOrTransport.containsMatchIn(raw)
        ) return null
        return clean(raw)
    }

    private fun clean(raw: String): String? =
        raw.replace(stop, "")
            .trimEnd(' ', '.', ',', '!', '?', ':')
            .replace(trailingAmount, "")
            .replace(article, "")
            .trim()
            .takeIf { candidate ->
                candidate.length in 2..60 && candidate.any(Char::isLetter) &&
                    candidate.split(Regex("\\s+")).size <= 4 &&
                    MerchantAliasRules.normalize(candidate) !in notMerchant
            }
            ?.replaceFirstChar(Char::uppercaseChar)
}
