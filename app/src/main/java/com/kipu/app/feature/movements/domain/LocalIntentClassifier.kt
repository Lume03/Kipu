package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules

internal enum class LocalIntent { MOVIMIENTOS, TRANSFERENCIA, META, PRESUPUESTO, DEUDA, SUSCRIPCION, COMPRA_EN_CUOTAS, AMBIGUA }

internal object LocalIntentClassifier {
    private val goal = Regex("""\b(?:ahorrar para|quiero ahorrar|quiero juntar|voy a juntar|estoy juntando para|juntar para|guardar (?:plata|dinero) para|meta(?! ads\b)|plan de ahorro)\b|^(?:un )?fondo de emergencia\b|^(?:(?:quiero(?: (?:crear|hacer))?|crea|crear) (?:un )?|(?:un|mi|nuevo) )?plan(?: para\b|$)""")
    private val budget = Regex("""\b(?:presupuesto|no (?:quiero )?gastar mas de|no pasarme de|tope de|limitar (?:mis )?gastos?|controlar (?:mi |mis )?gastos?|limite de .+? (?:al mes|(?:a la|por) semana|al semana)|maximo .+? al mes en)\b""")
    private val amount = """(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?: soles| dolares)?"""
    internal val payableOpening = Regex("""\b(?:me presto|me prestaron|me (?:dio|dieron|otorgo|aprobo) (?:un )?prestamo|pedi prestado|le debo|debo(?= $amount)|saque (?:un |el |otro )?prestamo)\b""")
    internal val receivableOpening = Regex("""\b(?:le preste|le fie|me deben?)\b""")
    private val loan = Regex("""\bprestamos?\b""")
    private val installment = Regex("""\bcuotas?\b""")
    private val payment = Regex("""\b(?:pague|pago|abono|abone)\b""")
    private val purchase = Regex("""\b(?:compre|gaste)\b""")
    private val priorInstallments = Regex("""^ya (?:pague|abone) \d+ cuotas?\b""")
    internal val cardPayment = Regex("""\b(?:pago de |abono a |(?:pague|abone) (?:(?:$amount |(?:todo )?(?:mi |el )?saldo ))?(?:(?:de|a) )?)(?:(?:mi|la) )?(tarjeta|visa|mastercard|amex|diners)\b""")
    internal val transfer = Regex("""\b(?:pase(?= (?:.+? )?(?:de|desde) .+? a | (?:$amount )?(?:de|desde|a) )|(?:movi|mande)(?= (?:.+? )?(?:de|desde) .+? a )|(?:saque|retire)(?= .+? del cajero\b)|deposite(?= .+? a )|transferi|traspase)\b""")
    private val movement = Regex("""\b(?:gaste|compre|consumi|pague|cobre|recibi|me (?:pagaron|depositaron|abonaron|yapearon|plinearon))\b""")
    private val clause = Regex("""[;!?]|,(?!\d)|\.(?=\s|$)|\b(?:y|ademas|tambien)\b""")
    internal val actionNote = Regex("""\b(?:con\s+)?(?:nota|concepto)(?:\s*:\s*|\s+)(.+)$""", RegexOption.IGNORE_CASE)

    fun classify(phrase: String): LocalIntent {
        val text = intentText(phrase)
        val kinds = match(text)
        return when {
            kinds.size > 1 || isMixed(text) -> LocalIntent.AMBIGUA
            else -> kinds.singleOrNull() ?: LocalIntent.MOVIMIENTOS
        }
    }

    fun hasMixedClauses(phrase: String): Boolean = isMixed(intentText(phrase))

    fun isTransfer(text: String): Boolean = transfer.containsMatchIn(text) ||
        (cardPayment.containsMatchIn(text) && !isInstallmentMovement(text))

    private fun opensDebt(text: String) = payableOpening.containsMatchIn(text) || receivableOpening.containsMatchIn(text)

    private fun isInstallmentMovement(text: String) = !opensDebt(text) && (
        (installment.containsMatchIn(text) && (purchase.containsMatchIn(text) || payment.containsMatchIn(text))) ||
            (loan.containsMatchIn(text) && payment.containsMatchIn(text))
        )

    private fun intentText(phrase: String): String {
        val text = MerchantAliasRules.normalize(phrase)
        val note = actionNote.find(text) ?: return text
        return text.substring(0, note.range.first).takeIf {
            isTransfer(it) || opensDebt(it) || loan.containsMatchIn(it) ||
                LocalPurchaseAndSubscription.isPurchase(it) || LocalPurchaseAndSubscription.isSubscription(it)
        } ?: text
    }

    private fun match(text: String, allowImplicitDebt: Boolean = true): List<LocalIntent> = buildList {
        if (goal.containsMatchIn(text)) add(LocalIntent.META)
        if (budget.containsMatchIn(text)) add(LocalIntent.PRESUPUESTO)
        if (opensDebt(text) || (allowImplicitDebt && loan.containsMatchIn(text) && !isInstallmentMovement(text))) add(LocalIntent.DEUDA)
        if (isTransfer(text)) add(LocalIntent.TRANSFERENCIA)
        if (!opensDebt(text) && !loan.containsMatchIn(text)) {
            if (LocalPurchaseAndSubscription.isPurchase(text)) add(LocalIntent.COMPRA_EN_CUOTAS)
            else if (!isTransfer(text) && !goal.containsMatchIn(text) && !budget.containsMatchIn(text) &&
                LocalPurchaseAndSubscription.isSubscription(text)) add(LocalIntent.SUSCRIPCION)
        }
    }

    private fun isMixed(text: String): Boolean {
        val kinds = mutableSetOf<LocalIntent>()
        val allowImplicitDebt = !isInstallmentMovement(text)
        val clauses = text.split(clause).map(String::trim)
        for ((index, part) in clauses.withIndex()) {
            if (LocalIntent.DEUDA in kinds && priorInstallments.containsMatchIn(part)) continue
            val cadenceContinuation = clauses.getOrNull(index + 1)?.let(LocalPurchaseAndSubscription::isCadenceContinuation) == true
            val withCadence = if (cadenceContinuation) "$part ${clauses[index + 1]}" else part
            kinds += match(withCadence, allowImplicitDebt).ifEmpty {
                listOfNotNull(LocalIntent.MOVIMIENTOS.takeIf {
                    movement.containsMatchIn(part) || isInstallmentMovement(part)
                })
            }
        }
        return kinds.size > 1
    }
}
