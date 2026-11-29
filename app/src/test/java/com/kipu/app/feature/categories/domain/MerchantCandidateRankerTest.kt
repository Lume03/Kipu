package com.kipu.app.feature.categories.domain

import com.kipu.app.core.finance.domain.model.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MerchantCandidateRankerTest {

    private fun cand(name: String, domain: String, logo: Boolean = true, inCatalog: Boolean = false) =
        MerchantSearchCandidate(
            name = name,
            domain = domain,
            logoUrl = if (logo) "https://img.logo.dev/$domain?fallback=404" else null,
            alreadyInCatalog = inCatalog,
            query = name.lowercase(),
        )

    @Test
    fun prefersPeruvianDomainOverForeignHomonymsWhenCurrencyIsPen() {
        val result = MerchantCandidateRanker.rank(
            query = "Aruma",
            candidates = listOf(
                cand("Aruma", "aruma.com.au"),
                cand("Aruma", "aruma.pe"),
                cand("Aruma Ventures", "aruma.ventures"),
                cand("aruma®", "aruma.de"),
            ),
            currency = Currency.PEN,
            categoryHint = "Belleza",
        )
        assertEquals("aruma.pe", result.autoSelected?.domain)
        assertEquals("aruma.pe", result.ranked.first().domain)
    }

    @Test
    fun promotesPeruSuffixedNameAndDomainForFootlooseAndCasaideas() {
        val footloose = MerchantCandidateRanker.rank(
            query = "Footloose",
            candidates = listOf(
                cand("Footloose", "footlooseandfancy.com"),
                cand("Footloose", "gofootloose.com"),
                cand("Footloose Perú", "footloose.pe"),
                cand("Footloose Sports", "footloosesports.com"),
            ),
            currency = Currency.PEN,
        )
        assertEquals("footloose.pe", footloose.autoSelected?.domain)

        val casaideas = MerchantCandidateRanker.rank(
            query = "Casaideas",
            candidates = listOf(
                cand("Casaideas", "casaideas-mexico.mx"),
                cand("Casaideas", "casaideas.com"),
                cand("Casaideas", "casaideas.cl"),
                cand("Casaideas Perú", "casaideas.com.pe"),
            ),
            currency = Currency.PEN,
        )
        assertEquals("casaideas.com.pe", casaideas.autoSelected?.domain)
    }

    @Test
    fun autoSelectsCanonicalGlobalDomainOverSatelliteAndNoveltyDomains() {
        val figma = MerchantCandidateRanker.rank(
            query = "Figma",
            candidates = listOf(
                cand("Figma", "figma.com"),
                cand("Figma", "figma.cool"),
                cand("Figma", "norlabs.org"),
                cand("Figma", "figma-gov.com"),
            ),
            currency = Currency.PEN,
            categoryHint = "Suscripciones",
        )
        assertEquals("figma.com", figma.autoSelected?.domain)

        val samsung = MerchantCandidateRanker.rank(
            query = "Samsung",
            candidates = listOf(
                cand("Samsung Electronics", "samsung.com"),
                cand("Samsung", "samsungscjobs.com"),
                cand("samsung", "samsung-electronics.com"),
                cand("Samsung", "livetvable.com"),
            ),
            currency = Currency.PEN,
            categoryHint = "Tecnología",
        )
        assertEquals("samsung.com", samsung.autoSelected?.domain)
    }

    @Test
    fun autoSelectsMultiRegionClusterForSameMultinationalBrand() {
        val shell = MerchantCandidateRanker.rank(
            query = "Shell",
            candidates = listOf(
                cand("Shell", "shell.co.uk"),
                cand("Shell", "shell.us"),
                cand("Shell", "shell.com.br"),
                cand("Shell", "shell.nl"),
                cand("Shell", "shell.ca"),
            ),
            currency = Currency.PEN,
            categoryHint = "Transporte",
        )
        assertEquals("shell.com.br", shell.autoSelected?.domain)
    }

    @Test
    fun neverAutoSelectsPartialMismatchOrAmbiguousHomonyms() {
        val ibero = MerchantCandidateRanker.rank(
            query = "Ibero",
            candidates = listOf(
                cand("IBERO", "iberopuebla.mx"),
                cand("Ibero", "ibero.biz"),
                cand("Ibero", "iberocaribe.com"),
                cand("IBERO", "iberoceramics.com"),
            ),
            currency = Currency.PEN,
            categoryHint = "Educación",
            suggestedDomain = "iberolibrerias.com",
        )
        assertNull(ibero.autoSelected)

        val donBelisario = MerchantCandidateRanker.rank(
            query = "Don Belisario",
            candidates = listOf(
                cand("Belisario", "belisario.it"),
                cand("Belisario SAS", "belisario.com.co"),
            ),
            currency = Currency.PEN,
            categoryHint = "Alimentación",
        )
        assertNull(donBelisario.autoSelected)

        val laLucha = MerchantCandidateRanker.rank(
            query = "La Lucha",
            candidates = listOf(
                cand("La Lucha", "laluchatx.com"),
                cand("LUCHA", "luchala.org"),
            ),
            currency = Currency.PEN,
            categoryHint = "Fast food",
        )
        assertNull(laLucha.autoSelected)

        val panchita = MerchantCandidateRanker.rank(
            query = "Panchita",
            candidates = listOf(cand("Grupo Líneas Panchita G", "lpg.com.py")),
            currency = Currency.PEN,
            categoryHint = "Alimentación",
        )
        assertNull(panchita.autoSelected)
    }

    @Test
    fun suggestedDomainBoostsMatchingCandidateAndBlocksWrongHomonymWhenMissing() {
        val verified = MerchantCandidateRanker.rank(
            query = "Tanta",
            candidates = listOf(
                cand("TANTA", "tantaa.org"),
                cand("TANTA", "tanta.com"),
                cand("Tanta Perú", "tantaperu.com"),
            ),
            currency = Currency.PEN,
            categoryHint = "Alimentación",
            suggestedDomain = "tantaperu.com",
        )
        assertEquals("tantaperu.com", verified.autoSelected?.domain)

        val missingSuggested = MerchantCandidateRanker.rank(
            query = "Tanta",
            candidates = listOf(
                cand("TANTA", "tantaa.org"),
                cand("TANTA", "tanta.com"),
            ),
            currency = Currency.PEN,
            categoryHint = "Alimentación",
            suggestedDomain = "tantaperu.com",
        )
        assertNull(missingSuggested.autoSelected)
    }

    @Test
    fun formatsDomainWithCountryClearlyForManualChoice() {
        assertEquals("crisol.com.pe · Perú", MerchantCandidateRanker.formatDomainWithCountry("crisol.com.pe"))
        assertEquals("iberopuebla.mx · México", MerchantCandidateRanker.formatDomainWithCountry("iberopuebla.mx"))
        assertEquals("aruma.com.au · Australia", MerchantCandidateRanker.formatDomainWithCountry("aruma.com.au"))
        assertEquals("figma.com · Global", MerchantCandidateRanker.formatDomainWithCountry("figma.com"))
        assertEquals(
            "tambo.pe · Perú · Ya está en tu catálogo",
            MerchantCandidateRanker.formatDomainWithCountry("tambo.pe", alreadyInCatalog = true),
        )
    }
}
