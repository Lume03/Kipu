package com.kipu.app.feature.categories.domain

import com.kipu.app.core.finance.domain.model.Currency

data class MerchantRankingResult(
    val ranked: List<MerchantSearchCandidate>,
    val autoSelected: MerchantSearchCandidate?,
)

/**
 * Ranks Logo.dev search candidates using general signals (name match, brand domain match,
 * Peruvian/regional TLD preference, category/vertical coherence, AI-suggested domain validated
 * against Logo.dev results, and Logo.dev ordering) and auto-selects only when #1 has a clear
 * lead over #2.
 */
object MerchantCandidateRanker {
    private const val AUTO_SELECT_MIN_SCORE = 75
    private const val AUTO_SELECT_MIN_MARGIN = 18

    private val multiPartTlds = setOf(
        "com.pe", "org.pe", "edu.pe", "gob.pe", "net.pe",
        "com.br", "com.co", "com.mx", "com.ar", "com.ec", "com.bo", "com.py", "com.uy",
        "com.pa", "com.do", "com.gt", "com.sv", "com.hn", "com.ni", "com.ve",
        "com.au", "co.uk", "co.za", "co.kr", "ne.jp", "co.jp", "com.tr", "gov.tr",
        "com.ua", "com.bd", "edu.eg", "com.sg", "com.hk", "com.tw", "co.in", "co.nz",
    )

    private val peruTlds = setOf("pe", "com.pe", "org.pe", "edu.pe", "gob.pe", "net.pe")

    private val latamTlds = setOf(
        "cl", "co", "com.co", "br", "com.br", "mx", "com.mx", "ar", "com.ar",
        "ec", "com.ec", "bo", "com.bo", "py", "com.py", "uy", "com.uy",
        "pa", "com.pa", "do", "com.do", "cr", "gt", "com.gt", "sv", "hn", "ni", "ve",
    )

    private val noveltyTlds = setOf(
        "cool", "online", "biz", "xyz", "top", "cab", "markets", "ventures",
        "gg", "info", "site", "club", "icu", "vip", "pro", "shop", "store",
    )

    private val countryNamesByTld = mapOf(
        "pe" to "Perú",
        "com.pe" to "Perú",
        "org.pe" to "Perú",
        "edu.pe" to "Perú",
        "gob.pe" to "Perú",
        "net.pe" to "Perú",
        "cl" to "Chile",
        "co" to "Colombia",
        "com.co" to "Colombia",
        "mx" to "México",
        "com.mx" to "México",
        "ar" to "Argentina",
        "com.ar" to "Argentina",
        "br" to "Brasil",
        "com.br" to "Brasil",
        "ec" to "Ecuador",
        "com.ec" to "Ecuador",
        "bo" to "Bolivia",
        "com.bo" to "Bolivia",
        "py" to "Paraguay",
        "com.py" to "Paraguay",
        "uy" to "Uruguay",
        "com.uy" to "Uruguay",
        "pa" to "Panamá",
        "com.pa" to "Panamá",
        "do" to "Rep. Dominicana",
        "com.do" to "Rep. Dominicana",
        "cr" to "Costa Rica",
        "es" to "España",
        "us" to "EE. UU.",
        "uk" to "Reino Unido",
        "co.uk" to "Reino Unido",
        "ca" to "Canadá",
        "au" to "Australia",
        "com.au" to "Australia",
        "de" to "Alemania",
        "fr" to "Francia",
        "it" to "Italia",
        "nl" to "Países Bajos",
        "be" to "Bélgica",
        "ch" to "Suiza",
        "no" to "Noruega",
        "dk" to "Dinamarca",
        "fi" to "Finlandia",
        "se" to "Suecia",
        "pt" to "Portugal",
        "eu" to "Unión Europea",
        "si" to "Eslovenia",
        "tr" to "Turquía",
        "com.tr" to "Turquía",
        "gov.tr" to "Turquía",
        "ru" to "Rusia",
        "ua" to "Ucrania",
        "com.ua" to "Ucrania",
        "in" to "India",
        "co.in" to "India",
        "jp" to "Japón",
        "co.jp" to "Japón",
        "ne.jp" to "Japón",
        "kr" to "Corea del Sur",
        "co.kr" to "Corea del Sur",
        "za" to "Sudáfrica",
        "co.za" to "Sudáfrica",
        "eg" to "Egipto",
        "edu.eg" to "Egipto",
        "bd" to "Bangladés",
        "com.bd" to "Bangladés",
        "sg" to "Singapur",
        "com.sg" to "Singapur",
        "nz" to "Nueva Zelanda",
        "co.nz" to "Nueva Zelanda",
        "zm" to "Zambia",
    )

    private val globalTlds = setOf("com", "org", "net", "app", "ai", "io", "dev", "tech")

    private val corporateDescriptors = setOf(
        "sa", "sac", "srl", "eirl", "inc", "llc", "ltd", "corp", "company", "co",
        "electronics", "cafe", "cafeteria", "coffee", "store", "stores", "tiendas",
        "tienda", "official", "bank", "banco", "latam", "international", "global",
        "group", "grupo", "holdings", "brand", "brands", "market", "supermercados",
        "peru", "pe",
    )

    private val satelliteDomainKeywords = listOf(
        "jobs", "careers", "status", "blog", "forum", "certified", "gov",
        "carddelivery", "static", "sign", "docs", "help", "support",
    )

    private val nonFoodDomainKeywords = listOf(
        "security", "law", "electric", "construction", "garage", "protocol",
        "ventures", "edu", "gov", "tax", "knives", "properties", "investment",
    )

    private val nonClothingDomainKeywords = listOf(
        "tours", "knives", "firm", "growthpartners", "investment", "tree",
        "properties", "voice", "markets", "security", "law", "protocol", "ventures",
    )

    private data class DomainParts(val host: String, val sld: String, val sldCompact: String, val tld: String)

    private data class ScoredCandidate(
        val candidate: MerchantSearchCandidate,
        val score: Int,
        val originalIndex: Int,
        val nameMatchStrong: Boolean,
        val exactName: Boolean,
        val domainMatchesBrand: Boolean,
        val parts: DomainParts,
    )

    fun countryLabelForDomain(domain: String): String? {
        val parts = parseDomain(domain) ?: return null
        countryNamesByTld[parts.tld]?.let { return it }
        if (parts.tld in globalTlds) return "Global"
        return null
    }

    fun formatDomainWithCountry(domain: String, alreadyInCatalog: Boolean = false): String {
        val country = countryLabelForDomain(domain)
        val base = if (country != null) "$domain · $country" else domain
        return if (alreadyInCatalog) "$base · Ya está en tu catálogo" else base
    }

    fun rank(
        query: String,
        candidates: List<MerchantSearchCandidate>,
        currency: Currency? = Currency.PEN,
        categoryHint: String? = null,
        suggestedDomain: String? = null,
    ): MerchantRankingResult {
        if (candidates.isEmpty()) return MerchantRankingResult(emptyList(), null)

        val normQuery = CategoryRules.normalizeText(query)
        val compactQuery = normQuery.replace(" ", "")
        val queryTokens = normQuery.split(" ").filter { it.isNotBlank() }
        val preferPeru = currency == null || currency == Currency.PEN
        val normCategory = categoryHint?.let(CategoryRules::normalizeText).orEmpty()
        val normSuggested = suggestedDomain?.trim()?.lowercase()?.removePrefix("www.")?.takeIf { it.contains('.') }
        val suggestedParts = normSuggested?.let(::parseDomain)

        val scored = candidates.mapIndexed { index, candidate ->
            scoreCandidate(
                candidate = candidate,
                index = index,
                normQuery = normQuery,
                compactQuery = compactQuery,
                queryTokens = queryTokens,
                preferPeru = preferPeru,
                normCategory = normCategory,
                normSuggested = normSuggested,
                suggestedParts = suggestedParts,
            )
        }.sortedWith(
            compareByDescending<ScoredCandidate> { it.score }
                .thenBy { it.originalIndex },
        )

        val rankedCandidates = scored.map { it.candidate }
        val top = scored.first()
        val second = scored.getOrNull(1)

        // If AI suggested a domain that Logo.dev did NOT return, guard against auto-selecting an unrelated homonym.
        val suggestedPresent = normSuggested != null && scored.any { it.parts.host == normSuggested }
        val suggestedConflictsWithTop = normSuggested != null && !suggestedPresent && suggestedParts != null && (
            top.parts.sldCompact != suggestedParts.sldCompact ||
                (suggestedParts.tld in peruTlds && top.parts.tld !in peruTlds)
            )

        // Multi-region cluster of the exact same brand (e.g. shell.co.uk / shell.us / shell.nl / shell.ca).
        val sameBrandRegionalCluster = compactQuery.length >= 3 &&
            scored.count { it.exactName && it.parts.sldCompact == compactQuery && it.candidate.logoUrl != null && it.parts.tld in countryNamesByTld } >= 3 &&
            top.exactName && top.parts.sldCompact == compactQuery &&
            (second == null || (second.exactName && second.parts.sldCompact == compactQuery))

        val canAutoSelect = top.candidate.logoUrl != null &&
            top.nameMatchStrong &&
            top.domainMatchesBrand &&
            top.score >= AUTO_SELECT_MIN_SCORE &&
            !suggestedConflictsWithTop &&
            (
                scored.size == 1 ||
                    (second != null && top.score - second.score >= AUTO_SELECT_MIN_MARGIN) ||
                    sameBrandRegionalCluster
                )

        return MerchantRankingResult(
            ranked = rankedCandidates,
            autoSelected = if (canAutoSelect) top.candidate else null,
        )
    }

    private fun scoreCandidate(
        candidate: MerchantSearchCandidate,
        index: Int,
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>,
        preferPeru: Boolean,
        normCategory: String,
        normSuggested: String?,
        suggestedParts: DomainParts?,
    ): ScoredCandidate {
        val normName = CategoryRules.normalizeText(candidate.name)
        val parts = parseDomain(candidate.domain) ?: DomainParts(candidate.domain.lowercase(), "", "", "")

        var score = 0

        // 1. Name match
        val exactName = normName == normQuery && normQuery.isNotBlank()
        val peruSuffixName = preferPeru && (normName == "$normQuery peru" || normName == "$normQuery pe")
        val corporateSuffixName = !exactName && !peruSuffixName && normQuery.isNotBlank() &&
            normName.startsWith("$normQuery ") &&
            normName.removePrefix("$normQuery ").split(" ").filter { it.isNotBlank() }
                .all { it in corporateDescriptors }
        val nameMatchStrong = exactName || peruSuffixName || corporateSuffixName

        val significantTokens = queryTokens.filter { it.length >= 3 }.ifEmpty { queryTokens }
        val nameTokens = normName.split(" ").filter { it.isNotBlank() }.toSet()
        val containsAllTokens = significantTokens.isNotEmpty() && significantTokens.all { it in nameTokens }

        score += when {
            exactName -> 50
            peruSuffixName -> 50
            corporateSuffixName -> 38
            containsAllTokens -> 15
            else -> -30
        }

        // 2. Domain-to-brand match
        val exactBrandDomain = compactQuery.isNotBlank() && parts.sldCompact == compactQuery
        val peruBrandDomain = preferPeru && compactQuery.isNotBlank() &&
            (parts.sldCompact == "${compactQuery}peru" || parts.sldCompact == "${compactQuery}pe")
        val exactSuggestedMatch = normSuggested != null && parts.host == normSuggested
        val domainMatchesBrand = exactBrandDomain || peruBrandDomain || exactSuggestedMatch

        score += when {
            exactBrandDomain -> 40
            peruBrandDomain -> 36
            compactQuery.length >= 3 && parts.sldCompact.contains(compactQuery) -> 8
            else -> -20
        }

        // 3. TLD / Country preference
        val isPeruTld = parts.tld in peruTlds
        val isLatamTld = parts.tld in latamTlds
        val isKnownCountryTld = parts.tld in countryNamesByTld
        score += when {
            preferPeru && isPeruTld -> 36
            parts.tld == "com" -> 16
            parts.tld == "app" || parts.tld == "ai" -> 10
            parts.tld == "org" || parts.tld == "net" -> 6
            parts.tld == "io" || parts.tld == "dev" -> 4
            parts.tld in noveltyTlds -> -15
            preferPeru && isLatamTld -> 0
            preferPeru && isKnownCountryTld -> -12
            else -> 0
        }

        // 4. AI-suggested domain (validated strictly against Logo.dev candidates)
        if (exactSuggestedMatch) {
            score += 45
        } else if (suggestedParts != null && parts.sldCompact == suggestedParts.sldCompact && suggestedParts.sldCompact.isNotBlank()) {
            score += 12
        }

        // 5. Satellite / vertical coherence
        val extraDomainPart = parts.sldCompact.removePrefix(compactQuery)
        if (extraDomainPart.isNotEmpty() && satelliteDomainKeywords.any { extraDomainPart.contains(it) }) {
            score -= 18
        }
        if (isFoodCategory(normCategory) && nonFoodDomainKeywords.any { parts.host.contains(it) }) {
            score -= 25
        }
        if (isClothingOrRetailCategory(normCategory)) {
            if (nonClothingDomainKeywords.any { parts.host.contains(it) }) score -= 25
            if (parts.tld == "org") score -= 10
        }
        if (isTechOrAppCategory(normCategory) && exactBrandDomain && (parts.tld == "app" || parts.tld == "ai" || parts.tld == "dev")) {
            score += 10
        }

        // 6. Logo availability, catalog membership, and Logo.dev ordering tie-break
        if (candidate.logoUrl != null) score += 10
        if (candidate.alreadyInCatalog) score += 5
        score += (6 - index).coerceAtLeast(1)

        return ScoredCandidate(
            candidate = candidate,
            score = score,
            originalIndex = index,
            nameMatchStrong = nameMatchStrong,
            exactName = exactName || peruSuffixName,
            domainMatchesBrand = domainMatchesBrand,
            parts = parts,
        )
    }

    private fun parseDomain(raw: String): DomainParts? {
        val host = raw.trim().lowercase().removePrefix("www.")
        val segments = host.split('.').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        val lastTwo = segments.takeLast(2).joinToString(".")
        val tld = if (segments.size >= 3 && lastTwo in multiPartTlds) lastTwo else segments.last()
        val tldSegmentCount = if (tld.contains('.')) 2 else 1
        val sld = segments[segments.size - 1 - tldSegmentCount]
        val sldCompact = sld.filter { it.isLetterOrDigit() }
        return DomainParts(host, sld, sldCompact, tld)
    }

    private fun isFoodCategory(normCategory: String): Boolean =
        listOf("alimentacion", "comida", "restaurante", "fast food", "cafe", "cafeteria", "delivery", "mercado")
            .any { normCategory.contains(it) }

    private fun isClothingOrRetailCategory(normCategory: String): Boolean =
        listOf("ropa", "moda", "calzado", "compras", "hogar", "belleza", "accesorios")
            .any { normCategory.contains(it) }

    private fun isTechOrAppCategory(normCategory: String): Boolean =
        listOf("suscripcion", "tecnologia", "software", "app", "digital", "educacion", "streaming", "productividad")
            .any { normCategory.contains(it) }
}
