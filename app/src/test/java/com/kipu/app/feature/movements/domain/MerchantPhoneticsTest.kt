package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.MerchantTextMatcher
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class MerchantPhoneticsTest(
    private val spoken: String,
    private val canonical: String,
    private val plausible: Boolean,
) {
    @Test fun matchesTheTypeScriptPhoneticCases() {
        assertEquals(plausible, MerchantPhonetics.plausible(spoken, canonical))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} / {1}")
        fun cases() = listOf(
            arrayOf<Any>("JSB", "JVC", true),
            arrayOf<Any>("samsun", "Samsung", true),
            arrayOf<Any>("xiomi", "Xiaomi", true),
            arrayOf<Any>("filips", "Philips", true),
            arrayOf<Any>("cineplaneta", "Cineplanet", true),
            arrayOf<Any>("starbuks", "Starbucks", true),
            arrayOf<Any>("jota ese be", "JVC", true),
            arrayOf<Any>("Cretiere", "Crepier", true),
            arrayOf<Any>("tambo", "Tottus", false),
            arrayOf<Any>("wong", "Oechsle", false),
            arrayOf<Any>("yopo", "Bembos", false),
            arrayOf<Any>("bcp", "Interbank", false),
        )
    }
}

class DraftMerchantPhraseTest {
    private val privateMerchant = MerchantCatalogEntry(MerchantId.generate(), "JVC", "jvc")
    private val alternative = MerchantCatalogEntry(MerchantId.generate(), "JBL", "jbl")

    @Test fun `unique private catalog match suggests the canonical name and keeps the literal`() {
        val context = textDraftTestContext.copy(merchantCatalog = listOf(privateMerchant))
        val expected = DraftMerchantSuggestion("JSB", "JVC", catalogEntry = privateMerchant)
        assertEquals(expected, DraftMerchantPhrase.suggest("JSB", context.merchantCatalog))
        val draft = LocalRuleParser().parse("Gasté 80 en JSB desde Efectivo", context).single()
        assertEquals(expected, draft.merchantSuggestion)
        assertEquals("JSB", draft.merchantProvisionalText)
        assertNull(draft.merchantId)
    }

    @Test fun `two active phonetic matches are ambiguous`() {
        val context = textDraftTestContext.copy(merchantCatalog = listOf(privateMerchant, alternative))
        assertNull(DraftMerchantPhrase.suggest("JSB", context.merchantCatalog))
        val draft = LocalRuleParser().parse("Gasté 80 en JSB", context).single()
        assertNull(draft.merchantSuggestion)
        assertEquals("JSB", draft.merchantProvisionalText)
    }

    @Test fun `existing exact and one-edit resolutions stay direct`() {
        val starbucks = MerchantCatalogEntry(MerchantId.generate(), "Starbucks", "starbucks",
            defaultCategoryId = CategoryId("food"), logoKey = "starbucks")
        val catalog = listOf(starbucks)
        val context = textDraftTestContext.copy(
            merchantCatalog = catalog,
            resolveMerchant = { text, _ ->
                MerchantTextMatcher.suggestForMovement(text, DraftMerchantPhrase.location(text), catalog)?.let {
                    DraftMerchant(it.id.value, it.name, it.defaultCategoryId?.value)
                }
            },
        )
        assertNull(DraftMerchantPhrase.suggest("Starbucks", catalog))
        for (name in listOf("Starbucks", "starbuks")) {
            val draft = LocalRuleParser().parse("Gasté 80 en $name", context).single()
            assertEquals(starbucks.id.value, draft.merchantId)
            assertNull(draft.merchantSuggestion)
        }
    }
}
