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
            // Positives — original + 12 R2 Spanish-dictated brands + general phonetic rules (38)
            arrayOf<Any>("JSB", "JVC", true),
            arrayOf<Any>("samsun", "Samsung", true),
            arrayOf<Any>("xiomi", "Xiaomi", true),
            arrayOf<Any>("filips", "Philips", true),
            arrayOf<Any>("cineplaneta", "Cineplanet", true),
            arrayOf<Any>("starbuks", "Starbucks", true),
            arrayOf<Any>("jota ese be", "JVC", true),
            arrayOf<Any>("Cretiere", "Crepier", true),
            arrayOf<Any>("guong", "Wong", true),
            arrayOf<Any>("guaguei", "Huawei", true),
            arrayOf<Any>("espotifai", "Spotify", true),
            arrayOf<Any>("eirbienbi", "Airbnb", true),
            arrayOf<Any>("ache y eme", "H&M", true),
            arrayOf<Any>("pleisteishon", "PlayStation", true),
            arrayOf<Any>("apel", "Apple", true),
            arrayOf<Any>("saga falavela", "Saga Falabella", true),
            arrayOf<Any>("falavela", "Saga Falabella", true),
            arrayOf<Any>("saga falavela", "Falabella", true),
            arrayOf<Any>("tailoi", "Tai Loy", true),
            arrayOf<Any>("tailoi", "Tai Loy SA", true),
            arrayOf<Any>("rokis", "Roky's", true),
            arrayOf<Any>("rokis", "Grupo Roky's", true),
            arrayOf<Any>("oesle", "Oechsle", true),
            arrayOf<Any>("pardo chiken", "Pardos Chicken", true),
            arrayOf<Any>("estarbucks", "Starbucks", true),
            arrayOf<Any>("estanbuks", "Starbucks", true),
            arrayOf<Any>("el yi", "LG", true),
            arrayOf<Any>("ele ge", "LG", true),
            arrayOf<Any>("ka efe ce", "KFC", true),
            arrayOf<Any>("ache pe", "HP", true),
            arrayOf<Any>("be ce pe", "BCP", true),
            arrayOf<Any>("decatlon", "Decathlon", true),
            arrayOf<Any>("culbox", "Coolbox", true),
            arrayOf<Any>("culboks", "Coolbox", true),
            arrayOf<Any>("okso", "Oxxo", true),
            arrayOf<Any>("guendis", "Wendy's", true),
            arrayOf<Any>("eksboks", "Xbox", true),
            arrayOf<Any>("netflis", "Netflix", true),
            arrayOf<Any>("yoinus", "Joinnus", true),
            arrayOf<Any>("chatyepete", "ChatGPT", true),
            arrayOf<Any>("cranchirol", "Crunchyroll", true),
            // Negatives — anti-hallucination traps (32)
            arrayOf<Any>("tambo", "Tottus", false),
            arrayOf<Any>("ropa", "Rappi", false),
            arrayOf<Any>("digo", "DiDi", false),
            arrayOf<Any>("nube", "Nike", false),
            arrayOf<Any>("Coolbox", "Xbox", false),
            arrayOf<Any>("Seguro de vida todos", "Tottus", false),
            arrayOf<Any>("Comida para gato", "Cálidda", false),
            arrayOf<Any>("wong", "Oechsle", false),
            arrayOf<Any>("yopo", "Bembos", false),
            arrayOf<Any>("bcp", "Interbank", false),
            arrayOf<Any>("bcp", "BBVA", false),
            arrayOf<Any>("wong", "Win", false),
            arrayOf<Any>("claro", "Coolbox", false),
            arrayOf<Any>("entel", "Epson", false),
            arrayOf<Any>("metro", "Mifarma", false),
            arrayOf<Any>("rappi", "Ripley", false),
            arrayOf<Any>("bata", "Bembos", false),
            arrayOf<Any>("bata", "BBVA", false),
            arrayOf<Any>("hm", "HP", false),
            arrayOf<Any>("ache y eme", "HP", false),
            arrayOf<Any>("el yi", "LATAM", false),
            arrayOf<Any>("sony", "Samsung", false),
            arrayOf<Any>("nike", "Nintendo", false),
            arrayOf<Any>("apple", "Amazon", false),
            arrayOf<Any>("uber", "Uniqlo", false),
            arrayOf<Any>("plaza vea", "Plaza Norte", false),
            arrayOf<Any>("banco bcp", "Banco Interbank", false),
            arrayOf<Any>("cafe", "Starbucks Coffee", false),
            arrayOf<Any>("chicken", "Pardos Chicken", false),
            arrayOf<Any>("pollo", "Popeyes", false),
            arrayOf<Any>("saga", "Samsung", false),
            arrayOf<Any>("chifa", "KFC", false),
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
