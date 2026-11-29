package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import kotlin.math.abs

internal object MerchantPhonetics {
    private val words = Regex("""[\p{L}\p{N}]+""")
    private val doubleV = Regex("""(^| )(?:uve doble|doble uve|doble ve|double u|doble u)(?= |$)""")
    private val yLetter = Regex("""(^| )i griega(?= |$)""")
    private val initialW = Regex("""^(?:gu|hu)(?=[aeiou])""")
    private val initialEs = Regex("""^e(?=s[^aeiou])""")
    private val initialEx = Regex("""^e(?=ks|x[^aeiou])""")
    private val internalGu = Regex("""gu(?=[ao]|ei)""")
    private val inlineSpelledSuffix = Regex("""((?:be|ce|de|ge|je|ye|ka|pe|te|ve){3,})$""")
    private val englishLongI = Regex("""i([bcdfghjklmnpqrstvwxyz])e$""")
    private val softC = Regex("c(?=[ei])")
    private val diphthongAi = Regex("""(?:ei|ey|ai|ay)""")
    private val initialX = Regex("""^x(?=[aeiou])""")
    private val internalX = Regex("""(?<!^)x""")
    private val silentH = Regex("""h(?=[aeiou])|h$""")
    private val repeated = Regex("""(.)\1+""")
    private val corporatePrefix = Regex("""^(?:grupo|tiendas)\s+""")
    private val corporateSuffix = Regex("""\s+(?:sa|sac|srl|eirl|inc|llc|ltd|corp|co|peru|pe)$""")

    private val letterNames = mapOf(
        "a" to "a", "b" to "b", "c" to "c", "d" to "d", "e" to "e", "f" to "f",
        "g" to "g", "h" to "h", "i" to "i", "j" to "j", "k" to "k", "l" to "l",
        "m" to "m", "n" to "n", "o" to "o", "p" to "p", "q" to "q", "r" to "r",
        "s" to "s", "t" to "t", "u" to "u", "v" to "v", "w" to "w", "x" to "x",
        "y" to "y", "z" to "z",
        // Spanish spelled letter names
        "be" to "b", "ce" to "c", "de" to "d", "efe" to "f", "ge" to "g", "je" to "g",
        "hache" to "h", "ache" to "h", "jota" to "j", "ka" to "k", "ele" to "l",
        "eme" to "m", "ene" to "n", "pe" to "p", "cu" to "q", "ku" to "q",
        "erre" to "r", "ere" to "r", "ese" to "s", "te" to "t", "ve" to "v",
        "uve" to "v", "uve_doble" to "w", "equis" to "x", "ekis" to "x",
        "ye" to "y", "i_griega" to "y", "zeta" to "z", "seta" to "z",
        // English dictated letter names
        "ei" to "a", "bi" to "b", "si" to "c", "di" to "d", "ef" to "f",
        "yi" to "g", "eich" to "h", "eish" to "h", "ai" to "i", "yei" to "j",
        "jei" to "j", "kei" to "k", "el" to "l", "em" to "m", "en" to "n",
        "ou" to "o", "pi" to "p", "kiu" to "q", "ar" to "r", "es" to "s",
        "ti" to "t", "iu" to "u", "vi" to "v", "dobliu" to "w", "daboliu" to "w",
        "eks" to "x", "guai" to "y", "wai" to "y", "zi" to "z",
    )

    private val genericBrandWords = setOf(
        "banco", "tienda", "tiendas", "grupo", "pollo", "pizza", "burger", "chicken",
        "coffee", "cafe", "store", "shop", "express", "market", "super", "supermercado",
        "centro", "hotel", "club", "casa", "peru", "lima", "america", "digital", "studio",
        "solutions", "services", "mobile", "movil", "credit", "finance", "airlines",
        "energy", "energia", "agua", "gas", "salud", "seguro", "seguros", "online",
        "global", "pro", "plus", "max", "prime", "video", "music", "hogar", "plaza",
        "real", "mega", "mall", "open", "san", "santa", "don", "dona", "paseo", "parque",
        "norte", "sur", "este", "oeste", "central", "nacional", "internacional",
        "peruana", "peruanas", "industrial", "comercial",
        "ropa", "digo", "nube", "todos", "comida", "vida", "gato", "perro", "almuerzo",
        "cena", "desayuno", "pasajes", "para", "por", "con",
        "del", "de", "la", "las", "los", "el", "y", "sa", "sac", "srl", "eirl",
        "inc", "llc", "ltd", "corp", "co", "pe",
    )

    private fun normalizedWords(value: String): List<String> =
        words.findAll(MerchantAliasRules.normalize(value)).map { it.value }.toList()

    private fun tokenize(value: String): List<String> {
        val joined = normalizedWords(value).joinToString(" ")
        if (joined.isEmpty()) return emptyList()
        return joined.replace(doubleV, "$1uve_doble")
            .replace(yLetter, "$1i_griega")
            .split(" ")
            .filter(String::isNotEmpty)
    }

    private fun spelledLetters(tokens: List<String>): String? {
        if (tokens.isEmpty()) return null
        val filtered = if (tokens.size >= 3) {
            tokens.filterIndexed { i, token -> i == 0 || i == tokens.lastIndex || (token != "y" && token != "and") }
        } else tokens
        val isSpelled = (filtered.size > 1 || filtered[0] == "uve_doble" || filtered[0] == "i_griega") &&
            filtered.all(letterNames::containsKey)
        return if (isSpelled) filtered.joinToString("") { letterNames.getValue(it) } else null
    }

    private fun normalizeWord(word: String): String =
        word.replace(initialW, "w")
            .replace(initialEs, "")
            .replace(initialEx, "")
            .let { w ->
                if (w.length >= 6) {
                    inlineSpelledSuffix.replace(w) { match ->
                        match.groupValues[1].chunked(2).joinToString("") { it.first().toString() }
                    }
                } else w
            }
            .let { if (it.startsWith("ks") && it.length > 2) "x" + it.drop(2) else it }
            .let { if (it.length > 1 && it.endsWith('y')) it.dropLast(1) + "i" else it }

    private fun phoneticCore(letters: String): String =
        letters.replace(internalGu, "w")
            .replace(englishLongI, "ai$1")
            .replace("ph", "f")
            .replace("th", "t")
            .replace("sh", "s")
            .replace("ch", "s")
            .replace("qu", "k")
            .replace(softC, "s")
            .replace("ck", "k")
            .replace("c", "k")
            .replace("v", "b")
            .replace("z", "s")
            .replace(diphthongAi, "ai")
            .replace("ll", "y")
            .replace("ou", "o")
            .replace("oy", "oi")
            .replace(initialX, "s")
            .replace(internalX, "ks")
            .replace(silentH, "")
            .replace(repeated, "$1")

    fun key(value: String): String {
        val tokens = tokenize(value)
        if (tokens.isEmpty()) return ""
        val spelled = spelledLetters(tokens)
        if (spelled != null) return phoneticCore(spelled)
        val joined = tokens.joinToString("", transform = ::normalizeWord).replace("_", "")
        return phoneticCore(joined)
    }

    private fun stripCorporate(value: String): String =
        normalizedWords(value).joinToString(" ")
            .replace(corporatePrefix, "")
            .replace(corporateSuffix, "")
            .trim()

    private fun firstRawChar(value: String): Char? =
        normalizedWords(value).firstOrNull()?.firstOrNull()

    private fun similarKeys(
        a: String,
        b: String,
        rawA: Char?,
        rawB: Char?,
        tight: Boolean = false,
    ): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        val sameFirst = a[0] == b[0] || (rawA != null && rawA == rawB) ||
            (a[0] == 'y' && b[0] == 'j') || (a[0] == 'j' && b[0] == 'y')
        if (!sameFirst) return false
        val minLen = minOf(a.length, b.length)
        val maxLen = maxOf(a.length, b.length)
        val maxDist = when {
            minLen <= 2 -> 0
            minLen == 3 -> if (maxLen == 3) 2 else 1
            maxLen == 4 -> 1
            tight -> 1
            else -> maxOf(2, (maxLen + 2) / 3)
        }
        if (abs(a.length - b.length) > maxDist) return false
        return editDistance(a, b) <= maxDist
    }

    fun plausible(spoken: String, canonical: String): Boolean {
        if (similarKeys(key(spoken), key(canonical), firstRawChar(spoken), firstRawChar(canonical))) {
            return true
        }
        val cleanSpoken = stripCorporate(spoken)
        val cleanCanonical = stripCorporate(canonical)
        if (cleanSpoken.isEmpty() || cleanCanonical.isEmpty()) return false
        if (similarKeys(key(cleanSpoken), key(cleanCanonical), firstRawChar(cleanSpoken), firstRawChar(cleanCanonical))) {
            return true
        }
        if (spelledLetters(tokenize(spoken)) != null || spelledLetters(tokenize(canonical)) != null) {
            return false
        }
        val spokenWords = cleanSpoken.split(" ").filter(String::isNotEmpty)
        val canonicalWords = cleanCanonical.split(" ").filter(String::isNotEmpty)
        if (spokenWords.size == 1 && canonicalWords.size > 1) {
            val sKey = key(spokenWords[0])
            if (sKey.length < 5 || spokenWords[0] in genericBrandWords) return false
            return canonicalWords.any { word ->
                word !in genericBrandWords && key(word).length >= 5 &&
                    similarKeys(sKey, key(word), spokenWords[0].firstOrNull(), word.firstOrNull(), tight = true)
            }
        }
        if (canonicalWords.size == 1 && spokenWords.size == 2) {
            val cKey = key(canonicalWords[0])
            if (cKey.length < 5 || canonicalWords[0] in genericBrandWords) return false
            return spokenWords.any { word ->
                word !in genericBrandWords && key(word).length >= 5 &&
                    similarKeys(key(word), cKey, word.firstOrNull(), canonicalWords[0].firstOrNull(), tight = true)
            }
        }
        return false
    }

    /**
     * Checks whether a catalog or Logo.dev candidate name represents the same brand as a
     * canonical suggestion (e.g., "Tai Loy" ↔ "Tai Loy SA", "Saga Falabella" ↔ "Falabella",
     * "Roky's" ↔ "Grupo Roky's").
     */
    fun matchesVerifiedBrand(suggested: String, candidate: String): Boolean {
        val cleanA = stripCorporate(suggested)
        val cleanB = stripCorporate(candidate)
        if (cleanA.isEmpty() || cleanB.isEmpty()) return false
        if (cleanA == cleanB || key(cleanA) == key(cleanB)) return true
        val wordsA = cleanA.split(" ").filter(String::isNotEmpty)
        val wordsB = cleanB.split(" ").filter(String::isNotEmpty)
        if (wordsA.size == 1 && wordsB.size > 1) {
            return wordsA[0] !in genericBrandWords && wordsA[0].length >= 5 &&
                wordsB.any { it !in genericBrandWords && (it == wordsA[0] || key(it) == key(wordsA[0])) }
        }
        if (wordsB.size == 1 && wordsA.size > 1) {
            return wordsB[0] !in genericBrandWords && wordsB[0].length >= 5 &&
                wordsA.any { it !in genericBrandWords && (it == wordsB[0] || key(it) == key(wordsB[0])) }
        }
        return false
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
