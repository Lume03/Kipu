package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules

internal enum class LocalIntent { MOVIMIENTOS, TRANSFERENCIA, META, PRESUPUESTO, DEUDA, AMBIGUA }

internal object LocalIntentClassifier {
    private val goal = Regex("""\b(?:ahorrar para|quiero ahorrar|quiero juntar|juntar para|meta|plan de ahorro)\b|^(?:(?:quiero(?: (?:crear|hacer))?|crea|crear) (?:un )?|(?:un|mi|nuevo) )?plan(?: para\b|$)""")
    private val budget = Regex("""\b(?:presupuesto|no (?:quiero )?gastar mas de|limite de .+? (?:al mes|(?:a la|por) semana|al semana)|maximo .+? al mes en)\b""")
    private val debt = Regex("""\b(?:me prest[oó]|me prestaron|le preste|le debo|debo (?=\d)|me debe(?:n)?|prestamo|cuotas de|en \d+ cuotas)\b""")
    internal val cardPayment = Regex("""\b(?:pago de (?:mi )?tarjeta|abono a mi tarjeta|pague (?:(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?: soles| dolares)? )?(?:(?:de|a) )?(?:mi )?(?:tarjeta|visa|mastercard|amex|diners))\b""")
    private val transfer = Regex("""\b(?:pase (?:.+? )?(?:de|desde) .+? a .+|transferi|traspase)\b""")
    private val movement = Regex("""\b(?:gaste|compre|consumi|pague|cobre|recibi|me (?:pagaron|depositaron|abonaron|yapearon|plinearon))\b""")
    private val clause = Regex("""[;!?]|,(?!\d)|\.(?=\s|$)|\b(?:y|ademas|tambien)\b""")

    fun classify(phrase: String): LocalIntent {
        val text = MerchantAliasRules.normalize(phrase)
        val kinds = match(text)
        return when {
            kinds.size > 1 || isMixed(text) -> LocalIntent.AMBIGUA
            else -> kinds.singleOrNull() ?: LocalIntent.MOVIMIENTOS
        }
    }

    fun hasMixedClauses(phrase: String): Boolean = isMixed(MerchantAliasRules.normalize(phrase))

    private fun match(text: String): List<LocalIntent> = buildList {
        if (goal.containsMatchIn(text)) add(LocalIntent.META)
        if (budget.containsMatchIn(text)) add(LocalIntent.PRESUPUESTO)
        if (debt.containsMatchIn(text)) add(LocalIntent.DEUDA)
        if (transfer.containsMatchIn(text) || cardPayment.containsMatchIn(text)) add(LocalIntent.TRANSFERENCIA)
    }

    private fun isMixed(text: String): Boolean = text.split(clause).flatMap { part ->
        match(part.trim()).ifEmpty {
            listOfNotNull(LocalIntent.MOVIMIENTOS.takeIf { movement.containsMatchIn(part) })
        }
    }.distinct().size > 1
}
