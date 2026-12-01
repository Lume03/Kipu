package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import kotlin.math.abs

internal object MovementSpelling {
    private val verbs = listOf("gasté", "pagué", "compré", "cobré", "recibí")
    private val currencies = listOf("soles", "sol", "dólares")
    private val word = Regex("""(?<![\p{L}\p{M}\p{N}])[\p{L}\p{M}]+(?![\p{L}\p{M}\p{N}])""")
    private val attachedCurrency =
        Regex("""(?<![\p{L}\p{M}\p{N}])(\d+(?:[.,]\d+)*)([\p{L}\p{M}]+)(?![\p{L}\p{M}\p{N}])""")

    fun normalize(phrase: String, context: MovementDraftContext, numberWords: Set<String>): String {
        val note = LocalIntentClassifier.actionNote.find(phrase)?.range?.first ?: phrase.length
        val accounts = sequence {
            yield("efectivo")
            context.accounts.forEach { account ->
                yield(account.name)
                yieldAll(account.aliases)
                account.issuer?.let { yield(it) }
                account.network?.let { yield(it) }
            }
        }.let(::wordsByKey)
        val merchants = wordsByKey(
            context.merchantCatalog.asSequence().filter { it.isActive }.map { it.name } +
                context.merchantAliases.asSequence(),
        )
        val verbWords = verbs.associateBy(MerchantAliasRules::normalize)
        val categoryWords = context.categories.asSequence()
            .flatMap { category -> word.findAll(category.name).map { MerchantAliasRules.normalize(it.value) } }
            .toSet()
        val currencyWords = currencies.associateBy(MerchantAliasRules::normalize)
        val input = phrase.substring(0, note)
        val prefix = attachedCurrency.replace(input) { match ->
            val (amount, unit) = match.destructured
            val key = MerchantAliasRules.normalize(unit)
            val corrected = currencyWords[key] ?: closest(key, currencyWords)
            if (corrected == null) match.value else "$amount $corrected"
        }.replace(Regex("""\bcom(?=\s+\p{L}+)""", RegexOption.IGNORE_CASE), "con")
        return word.replace(prefix) { match ->
            val key = MerchantAliasRules.normalize(match.value)
            val before = prefix.substring(0, match.range.first).trimEnd()
            val after = prefix.substring(match.range.last + 1).trimStart()
            val vocabulary = when {
                before.isBlank() && after.firstOrNull()?.isDigit() == true -> verbWords
                before.endsWith(" con", ignoreCase = true) -> accounts
                before.endsWith(" en", ignoreCase = true) && key.length >= 6 -> merchants
                before.lastOrNull()?.isDigit() == true && after.startsWith("en ", ignoreCase = true) -> currencyWords
                else -> emptyMap()
            }
            when {
                vocabulary === verbWords && key == "fastd" -> "gasté"
                key in numberWords || key in categoryWords || key in vocabulary -> match.value
                else -> closest(key, vocabulary) ?: match.value
            }
        } + phrase.substring(note)
    }

    private fun wordsByKey(labels: Sequence<String>) =
        labels.flatMap { label -> word.findAll(label).map { it.value } }
            .distinctBy(MerchantAliasRules::normalize)
            .associateBy(MerchantAliasRules::normalize)

    private fun closest(word: String, vocabulary: Map<String, String>): String? {
        if (word.length < 4) return null
        var bestDistance = if (word.length < 6) 2 else 3
        var best: String? = null
        for ((key, value) in vocabulary) {
            if (abs(key.length - word.length) > bestDistance) continue
            val distance = editDistance(word, key)
            if (distance < bestDistance) {
                bestDistance = distance
                best = value
            } else if (distance == bestDistance) {
                best = null
            }
        }
        return best
    }

    private fun editDistance(source: String, target: String): Int {
        val ceiling = source.length + target.length
        val distances = Array(source.length + 2) { IntArray(target.length + 2) }
        distances[0][0] = ceiling
        for (i in 0..source.length) {
            distances[i + 1][0] = ceiling
            distances[i + 1][1] = i
        }
        for (j in 0..target.length) {
            distances[0][j + 1] = ceiling
            distances[1][j + 1] = j
        }
        val lastSource = mutableMapOf<Char, Int>()
        for (i in 1..source.length) {
            var lastTarget = 0
            for (j in 1..target.length) {
                val previousSource = lastSource[target[j - 1]] ?: 0
                val previousTarget = lastTarget
                val matches = source[i - 1] == target[j - 1]
                if (matches) lastTarget = j
                distances[i + 1][j + 1] = minOf(
                    distances[i][j] + if (matches) 0 else 1,
                    distances[i + 1][j] + 1,
                    distances[i][j + 1] + 1,
                    distances[previousSource][previousTarget] + (i - previousSource) + (j - previousTarget) - 1,
                )
            }
            lastSource[source[i - 1]] = i
        }
        return distances[source.length + 1][target.length + 1]
    }
}
