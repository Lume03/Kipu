package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import kotlin.math.abs

internal object MerchantPhonetics {
    private val words = Regex("""[\p{L}\p{N}]+""")
    private val doubleV = Regex("""(^| )(?:uve doble|doble uve|doble ve)(?= |$)""")
    private val softC = Regex("c(?=[ei])")
    private val initialX = Regex("^x")
    private val repeated = Regex("""(.)\1+""")
    private val letterNames = mapOf(
        "a" to "a", "be" to "b", "ce" to "c", "de" to "d", "e" to "e", "efe" to "f",
        "ge" to "g", "hache" to "h", "i" to "i", "jota" to "j", "ka" to "k", "ele" to "l",
        "eme" to "m", "ene" to "n", "o" to "o", "pe" to "p", "cu" to "q", "erre" to "r",
        "ese" to "s", "te" to "t", "u" to "u", "ve" to "v", "uve" to "v", "uve_doble" to "w",
        "equis" to "x", "ye" to "y", "zeta" to "z",
    )

    fun key(value: String): String {
        val tokens = words.findAll(MerchantAliasRules.normalize(value)).joinToString(" ") { it.value }
            .replace(doubleV, "$1uve_doble").split(" ")
        val spelled = tokens.size > 1 || tokens.first() == "uve_doble"
        val letters = if (spelled && tokens.all(letterNames::containsKey)) {
            tokens.joinToString("") { letterNames.getValue(it) }
        } else tokens.joinToString("").replace("_", "")
        return letters.replace("ph", "f").replace("v", "b")
            .replace("z", "s").replace(softC, "s")
            .replace("c", "k").replace("qu", "k").replace("ll", "y")
            .replace("h", "").replace(initialX, "s").replace(repeated, "$1")
    }

    fun plausible(spoken: String, canonical: String): Boolean {
        val a = key(spoken)
        val b = key(canonical)
        if (a.isEmpty() || b.isEmpty() || a[0] != b[0] || abs(a.length - b.length) > 2) return false
        val length = maxOf(a.length, b.length)
        return editDistance(a, b) <= maxOf(2, (length + 2) / 3)
    }

    private fun editDistance(a: String, b: String): Int {
        val distance = Array(a.length + 1) { i ->
            IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 }
        }
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                distance[i][j] = minOf(distance[i - 1][j] + 1, distance[i][j - 1] + 1, distance[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    distance[i][j] = minOf(distance[i][j], distance[i - 2][j - 2] + 1)
                }
            }
        }
        return distance[a.length][b.length]
    }
}
