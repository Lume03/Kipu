package com.kipu.app.feature.categories.domain

import com.kipu.app.feature.categories.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class MerchantTextMatcherTest {
    private val catalog = listOf("Tambo", "Rappi", "Steam", "Betano", "Conamu", "Royal", "Yape", "Nacion", "Pago", "Cuenta").map {
        MerchantCatalogEntry(MerchantId(it.lowercase()), it, it.lowercase())
    }
    @Test fun `bank descriptions produce only unambiguous merchant suggestions`() {
        val cases = mapOf("DLC*RAPPI PERU" to "rappi", "YQ-TAMBO BARRERA-R" to "tambo",
            "YQ-T7185 ROYAL PLA" to "royal", "YP APUESTAS-BETANO" to "betano",
            "STEAMGAMES.COM 425" to "steam", "YQ-BCP*CONAMU" to "conamu",
            "PAGO000402141223" to null, "Yape Doris Luq" to null, "PLIN-OSCAR ALEXIS" to null,
            "TRANSF.BCO.NACION" to null, "DEPOSITO AG 980456" to null, "MANT. CUENTA AGO26" to null,
            "IZI*TAMBO 1234" to "tambo", "RAPPITAMBO" to null, "Tambo Rappi" to null,
            "PAYU*RAPPI*123" to "rappi", "Sin comercio" to null)
        cases.forEach { (raw, expected) -> assertEquals(raw, expected, MerchantTextMatcher.suggest(raw, catalog)?.id?.value) }
        assertNull(MerchantTextMatcher.suggest("Tambo", catalog.map { it.copy(isActive = false) }))
    }

    @Test fun movementPrefersClassifiedBrandedEntryOverUnclassifiedDuplicate() {
        val blank = MerchantCatalogEntry(MerchantId("blank"), "Plaza Vea", "plaza vea")
        val branded = blank.copy(id = MerchantId("plaza"), defaultCategoryId = CategoryId("supermarkets"), logoKey = "logo")
        val equal = branded.copy(id = MerchantId("another"))
        assertEquals(branded, MerchantTextMatcher.suggestForMovement("16 en Plaza Vea", "Plaza Vea", listOf(blank, branded)))
        assertNull(MerchantTextMatcher.suggestForMovement("16 en Plaza Vea", "Plaza Vea", listOf(branded, equal)))
        assertNull(MerchantTextMatcher.suggest("16 en Plaza Vea", listOf(blank, branded)))
    }

    @Test fun movementCorrectsUniqueSmallTypoOnlyInNamedMerchant() {
        val classified = listOf("Starbucks", "Cineplanet").map {
            MerchantCatalogEntry(MerchantId(it), it, it.lowercase(), defaultCategoryId = CategoryId("category"), logoKey = "logo")
        }
        for ((typed, expected) in mapOf("Starbuks" to "Starbucks", "Cineplanett" to "Cineplanet", "Satrbucks" to "Starbucks")) {
            assertEquals(expected, MerchantTextMatcher.suggestForMovement("25 en $typed", typed, classified)?.name)
        }
        assertNull(MerchantTextMatcher.suggestForMovement("Yopo 25", "Yopo", classified))
        assertNull(MerchantTextMatcher.suggestForMovement("Starbuks 25", null, classified))
        val another = classified.first().copy(id = MerchantId("other"), name = "Starbuxs", normalizedName = "starbuxs")
        assertNull(MerchantTextMatcher.suggestForMovement("25 en Starbuks", "Starbuks", classified + another))
    }

    @Test fun movementMatchesTheNameToAUniqueConfirmedDomain() {
        val merchant = MerchantCatalogEntry(MerchantId("tai-loy"), "Tai Loy SA", "tai loy sa", domain = "tailoy.com.pe")
        assertEquals(merchant, MerchantTextMatcher.suggestForMovement("123 en Tai Loy", "Tai Loy", listOf(merchant)))
        assertEquals(merchant, MerchantTextMatcher.suggestForMovement("Tai Loy", null, listOf(merchant)))
        val other = merchant.copy(id = MerchantId("other"), domain = "tai-loy.test")
        assertNull(MerchantTextMatcher.suggestForMovement("Tai Loy", null, listOf(merchant, other)))
    }
}
