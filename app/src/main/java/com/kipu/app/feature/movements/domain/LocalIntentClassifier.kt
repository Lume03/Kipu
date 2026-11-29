package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules

internal enum class LocalIntent { MOVIMIENTOS, TRANSFERENCIA, META, PRESUPUESTO, DEUDA, SUSCRIPCION, COMPRA_EN_CUOTAS, AMBIGUA }

internal object LocalIntentClassifier {
    private val amount = """(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?: soles| dolares)?"""
    private val existingEntityMutation = Regex("""\b(?:(?:sube|baja|edita|cambia|modifica|elimina|borra|cancela|quita)\s+mi\s+(?:meta|presupuesto|suscripcion|deuda)|(?:abono|abone|retire|puse|meti)\s+.+?\s+(?:a|en|de)\s+mi\s+(?:meta|fondo))\b""")
    private val goal = Regex("""\b(?:(?:quiero |voy a |estoy )?(?:ahorrar|ahorrando|juntar|juntando|guardar|separar)(?: (?:plata|dinero))?(?: (?:unos? )?$amount)? para|quiero ahorrar|voy a ahorrar|estoy ahorrando|quiero juntar|voy a juntar|estoy juntando para|juntar para|guardar (?:plata|dinero) para|meta(?! ads\b)|plan de ahorro|objetivo de ahorro|armar un colchon)\b|^(?:un )?fondo de emergencia\b|^(?:(?:quiero(?: (?:crear|hacer))?|crea|crear) (?:un )?|(?:un|mi|nuevo) )?plan(?: para\b|$)""")
    private val budget = Regex("""\b(?:presupuesto|no (?:quiero )?gastar mas de|no pasarme de|tope (?:(?:diario|semanal|quincenal|mensual) )?de|fijar tope|limitar (?:mis )?gastos?|restringir (?:mis )?gastos?|controlar (?:mi |mis )?gastos?|(?:asignar|destinar) $amount (?:al mes|por mes|mensual(?:es)?|a la semana|por semana|semanal(?:es)?|por quincena|quincenal(?:es)?|al dia|diario)|limite de .+? (?:al mes|(?:a la|por) semana|al semana|al dia|por quincena)|maximo .+? (?:al mes|mensual(?:es)?) (?:en|para))\b""")
    internal val payableOpening = Regex("""\b(?:me presto|me prestaron|me (?:dio|dieron|otorgo|aprobo) (?:un )?prestamo|pedi prestado|quede debiendo|le debo|debo(?= $amount)|saque (?:un |el |otro )?prestamo)\b""")
    internal val receivableOpening = Regex("""\b(?:le preste|le fie|le adelante|me (?:lo |la |los |las )?deben?|me quedo debiendo)\b""")
    private val loan = Regex("""\bprestamos?\b""")
    private val installment = Regex("""\bcuotas?\b""")
    private val payment = Regex("""\b(?:pague|pago|abono|abone|amortice|amortizo|cancele|liquide|adelante)\b""")
    private val purchase = Regex("""\b(?:compre|gaste)\b""")
    private val priorInstallments = Regex("""^ya (?:pague|abone) \d+ cuotas?\b""")
    internal val cardPayment = Regex("""\b(?:pago de |abono a |(?:pague|abone|cancele|liquide) (?:(?:$amount |(?:todo )?(?:mi |el )?(?:saldo|minimo|estado de cuenta) ))?(?:(?:de|a) )?)(?:(?:(?:mi|la) )?((?:[a-z]+ )?(?:tarjeta|visa|mastercard|amex|diners))|(?:mi|la) (\d{4})(?=\s+(?:por|desde|con|en)|$))\b""")
    internal val transfer = Regex("""\b(?:(?:pase|movi)(?= (?:.+? )?(?:de|desde) .+? a | (?:$amount )?(?:de|desde|a) )|mande(?= (?:.+? )?(?:de|desde) .+? a )|(?:saque|retire)(?= .+? del cajero\b)|deposite(?= .+? (?:en|a) )|transferi|traspase)\b""")
    private val movement = Regex("""\b(?:gaste|compre|consumi|pague|cobre|recibi|me (?:pagaron|depositaron|abonaron|yapearon|plinearon))\b""")
    private val clause = Regex("""[;!?]|,(?!\d)|\.(?=\s|$)|\b(?:y|ademas|tambien)\b""")
    internal val actionNote = Regex("""\b(?:con\s+)?(?:nota|concepto)(?:\s*:\s*|\s+)(.+)$""", RegexOption.IGNORE_CASE)

    fun classify(phrase: String): LocalIntent {
        val text = intentText(phrase)
        if (existingEntityMutation.containsMatchIn(text)) return LocalIntent.MOVIMIENTOS
        val kinds = match(text)
        return when {
            kinds.size > 1 || isMixed(text) -> LocalIntent.AMBIGUA
            else -> kinds.singleOrNull() ?: LocalIntent.MOVIMIENTOS
        }
    }

    fun isExistingEntityMutation(phrase: String): Boolean =
        existingEntityMutation.containsMatchIn(intentText(phrase))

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
