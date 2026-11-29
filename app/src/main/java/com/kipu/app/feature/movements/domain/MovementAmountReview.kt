package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType

internal object MovementAmountReview {
    private val compactNumber = Regex("""(?<![\p{L}\d.,+-])[1-9]\d{2,4}(?![\p{L}\d.,%-])""")
    private val splitCents = Regex("""(?<![\d.,])(\d{1,3})\s+(?:con\s+)?(\d{2})(?![\d.,%]|\s+(?:por ciento|de descuento))""")
    private val largePurchase = Regex(
        """\b(?:alquiler|renta|laptop|notebook|televisor|tv|computadora|consola|tarjeta grafica|cuotas?|paquete|grupo|evento|empresa|catering|equipos?)\b""",
    )
    private val coffee = Regex("""\b(?:cafe|cafeteria|capuchino|espresso|latte)\b""")
    private val taxi = Regex("""\b(?:taxi|mototaxi|uber)\b""")
    private val meal = Regex("""\b(?:menu|almuerzo|desayuno|cena|plato)\b""")
    private val gameCategory = Regex("""\bvideojuegos?\b""")
    private val spokenCents = Regex(
        """(?<![\p{L}\d.,])(\d{1,3}|un[oa]?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|dieciseis|diecisiete|dieciocho|diecinueve|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)\s+(?:con\s+)?(diez|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)\b(?!\s*(?:%|por ciento|de descuento))""",
    )

    /** Returns the candidate in minor units when the literal compact amount is very high for the purchase. */
    fun compactAlternative(phrase: String, draft: MovementDraft, context: MovementDraftContext): Long? {
        val amount = draft.amountMinor ?: return null
        if (draft.type != MovementType.EXPENSE || amount % 100 != 0L) return null
        val text = MerchantAliasRules.normalize(phrase)
        val category = context.categories.firstOrNull { it.id == draft.categoryId }?.name.orEmpty()
            .let(MerchantAliasRules::normalize)
        val upperTypical = upperTypical(text, category) ?: return null
        val units = amount / 100
        if (units <= upperTypical * 2) return null
        return units.takeIf { compactNumber.findAll(text).any { it.value.toLong() == units } }
    }

    fun needsAi(phrase: String, draft: MovementDraft, context: MovementDraftContext, parser: LocalRuleParser): Boolean {
        if (compactAlternative(phrase, draft, context) != null) return true
        if (draft.type != MovementType.EXPENSE) return false
        val joined = MerchantAliasRules.normalize(parser.joinSpokenNumbers(phrase))
        return upperTypical(joined, "") != null &&
            (splitCents.containsMatchIn(joined) || spokenCents.containsMatchIn(joined))
    }

    private fun upperTypical(text: String, category: String): Long? {
        if (largePurchase.containsMatchIn(text)) return null
        return when {
            MovementLexicon.videoGameCue.containsMatchIn(text) || MovementLexicon.numberedGameTitle.containsMatchIn(text) ||
                gameCategory.containsMatchIn(category) -> 300L
            coffee.containsMatchIn(text) -> 150L
            meal.containsMatchIn(text) -> 300L
            taxi.containsMatchIn(text) -> 400L
            else -> null
        }
    }

    fun applyVoice(
        phrase: String,
        drafts: List<MovementDraft>,
        alternatives: List<SpeechHypothesis>,
        context: MovementDraftContext,
        parser: LocalRuleParser,
    ): List<MovementDraft> {
        if (drafts.isEmpty()) return drafts
        val hypotheses = alternatives.map { hypothesis ->
            val candidate = splitCents.replace(hypothesis.text) { it.groupValues[1] + "." + it.groupValues[2] }
            parser.parse(candidate, context)
        }.filter { it.size == drafts.size }
        return drafts.mapIndexed { index, draft ->
            val primary = draft.amountMinor ?: return@mapIndexed draft
            val heard = hypotheses.firstNotNullOfOrNull { candidates ->
                val candidate = candidates[index]
                candidate.amountMinor?.takeIf {
                    it != primary && candidate.type == draft.type && candidate.currency == draft.currency &&
                        candidate.date == draft.date &&
                        (drafts.size == 1 || (candidate.categoryId == draft.categoryId &&
                            candidate.accountId == draft.accountId && candidate.note == draft.note))
                }
            }
            val local = if (drafts.size == 1 && primary >= 100_000L) compactAlternative(phrase, draft, context) else null
            draft.copy(amountAlternativeMinor = heard ?: draft.amountAlternativeMinor ?: local)
        }
    }
}
