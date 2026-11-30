package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules

internal data class DraftProductPhrase(
    val note: String,
    val merchant: String?,
    val categoryNames: List<String>,
) {
    companion object {
        private val clothes = listOf("moda y accesorios", "ropa y accesorios", "moda", "ropa", "compras")
        private val rules = mapOf(
            "mochilas?|poleras?|casacas?|carteras?|polos?" to clothes,
            "zapatillas?|zapatos?" to listOf("calzado") + clothes,
            "perfumes?" to listOf("perfumeria", "belleza", "compras"),
            "aud[ií]fonos?|celular(?:es)?" to listOf("electronica", "tecnologia", "compras"),
            "teles?|televisor(?:es)?" to emptyList(),
            "cuadernos?" to listOf("utiles escolares", "papeleria", "educacion", "compras"),
            "pizzas?" to listOf("pizzerias", "fast food", "alimentacion"),
            "caf[eé]s?" to listOf("cafeterias", "alimentacion"),
            "bebidas?|smoothies?" to listOf("cafeterias", "alimentacion"),
            "gasolina" to listOf("combustibles y grifos", "transporte"),
            "corte de pelo" to listOf("peluqueria", "belleza", "cuidado personal", "servicios"),
            "recarga" to listOf("telecomunicaciones e internet", "servicios"),
            "pasajes?" to listOf("transporte interprovincial", "transporte"),
            "entradas?" to listOf("eventos y entradas", "ocio y entretenimiento"),
            "medicinas?" to listOf("farmacias y boticas", "salud"),
            "regalos?" to listOf("regalos", "compras"),
            "tazas?" to listOf("menaje", "hogar", "compras"),
        ).mapKeys { (words, _) -> Regex("\\b(?:$words)\\b", RegexOption.IGNORE_CASE) }

        private val intro = Regex("(?:^|\\b(?:compre|pague|gaste|consumi|en|por)\\s*)(?:un|una|el|la|unos|unas)?$")
        private val end = Regex(
            """\b(?:en|con|desde|para|por|y|e|o|a domicilio|a media|trabajando|saliendo|yendo|de cumplea[nñ]os|de aniversario|hoy|ayer|anteayer|anoche)\b|\b(?:de|a) (?=(?:[sS]/\s*|\$\s*)?\d)|\bel (?:${MovementLexicon.weekdayNames})\b|(?:[sS]/\s*|\$\s*)?\b\d+(?:[.,]\d+)*(?![\p{L}\d])""",
            RegexOption.IGNORE_CASE,
        )
        private val detail = Regex(
            """^(?:de (?:algod[oó]n|cer[aá]mica|cuero|tela|mango|fresa|vainilla)|familiar(?:es)?|escolar(?:es)?|cuadriculad[oa]s?|rayad[oa]s?|american[oa]s?|expres[oa]s?|helad[oa]s?|caliente(?:s)?|cortad[oa]s?|pequeñ[oa]s?|grandes?|median[oa]s?|negr[oa]s?|blanc[oa]s?|a[eé]re[oa]s?|interprovincial(?:es)?|internacional(?:es)?|nacional(?:es)?|deportiv[oa]s?|urban[oa]s?|ejecutiv[oa]s?|gamer|inal[aá]mbric[oa]s?|bluetooth|el[eé]ctric[oa]s?|port[aá]til(?:es)?|inteligentes?|infantil(?:es)?|juvenil(?:es)?|profesional(?:es)?|nuev[oa]s?|usad[oa]s?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val brandPrefix = Regex("""^(?:de (?:la marca )?|marca |a |al )""", RegexOption.IGNORE_CASE)
        private val gerund = Regex("""\b\p{L}{3,}(?:ando|iendo)\b""", RegexOption.IGNORE_CASE)

        fun find(text: String): DraftProductPhrase? {
            val (product, categories) = rules.mapNotNull { (pattern, categories) ->
                pattern.findAll(text).firstOrNull { match ->
                    intro.containsMatchIn(MerchantAliasRules.normalize(text.take(match.range.first)))
                }?.let { it to categories }
            }.minByOrNull { it.first.range.first } ?: return null
            val rest = text.substring(product.range.last + 1)
            val store = DraftMerchantPhrase.location(rest)
            val suffix = rest.take(end.find(rest)?.range?.first ?: rest.length).trim(' ', '.', ',', '!', '?')
            val description = detail.find(suffix)?.value.orEmpty()
            val brand = suffix.drop(description.length).trim().replace(brandPrefix, "")
                .takeIf {
                    it.length in 2..60 && it.any(Char::isLetter) &&
                        !gerund.containsMatchIn(it) &&
                        !MovementLexicon.isNonMerchantCandidate(it)
                }
                ?.replaceFirstChar(Char::uppercaseChar)
            val note = listOf(product.value, description).filter(String::isNotEmpty).joinToString(" ")
                .replaceFirstChar(Char::uppercaseChar)
            val categoryNames = if (product.value.equals("entrada", ignoreCase = true) &&
                store.orEmpty().ifBlank { brand.orEmpty() }.contains("cine", ignoreCase = true)
            ) listOf("cine") + categories else categories
            return DraftProductPhrase(note, store ?: brand, categoryNames)
        }
    }
}
