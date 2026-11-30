package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules

internal enum class LocalIntent { MOVIMIENTOS, TRANSFERENCIA, META, PRESUPUESTO, DEUDA, SUSCRIPCION, COMPRA_EN_CUOTAS, AMBIGUA }

internal object LocalIntentClassifier {
    private val amount = """(?:(?:s/|(?:us)?\$)\s*)?\d+(?:[.,]\d+)*(?: (?:s/|soles?|sol|lucas?|dolares?|dolar|pen|usd))?"""
    private val existingEntityMutation = Regex("""\b(?:(?:sube|baja|edita|cambia|modifica|elimina|borra|cancela|quita)\s+mi\s+(?:meta|presupuesto|suscripcion|deuda)|(?:abono|abone|retire|puse|meti)\s+.+?\s+(?:a|en|de)\s+mi\s+(?:meta|fondo))\b""")
    private val goal = Regex("""\b(?:(?:quiero |voy a |estoy )?(?:ahorrar|ahorrando|juntar|juntando|guardar|separar)(?: (?:plata|dinero))?(?: (?:unos? )?$amount)? para|quiero ahorrar|voy a ahorrar|estoy ahorrando|quiero juntar|voy a juntar|estoy juntando para|juntar para|guardar (?:plata|dinero) para|meta(?! ads\b)|plan de ahorro|objetivo de ahorro|armar un colchon|sueno con (?:comprarme|comprar|tener|ir|viajar|pagar|armar|hacer)|me gustaria (?:tener|comprarme|comprar|ahorrar|juntar|ir|viajar)|ojala (?:junte|juntar|ahorre|ahorrar|pueda (?:comprarme|comprar|tener|ahorrar|juntar|viajar)))\b|^(?:un )?fondo de emergencia\b|^(?:(?:quiero(?: (?:crear|hacer))?|crea|crear) (?:un )?|(?:un|mi|nuevo) )?plan(?: para\b|$)""")
    private val explicitBudget = Regex("""\b(?:presupuesto|no (?:quiero )?gastar mas de|no pasarme de|(?:tope|limite) (?:(?:diario|semanal|quincenal|mensual) )?de|fijar tope|limitar (?:mis )?gastos?|restringir (?:mis )?gastos?|controlar (?:mi |mis )?gastos?|(?:asignar|destinar) $amount (?:al mes|por mes|mensual(?:es)?|a la semana|por semana|semanal(?:es)?|por quincena|quincenal(?:es)?|al dia|diario)|limite de .+? (?:al mes|(?:a la|por) semana|al semana|al dia|por quincena|(?:diari[oa]s?|(?:semanal|quincenal|mensual)(?:es)?)))\b""")
    private val budgetScopeSuffix = """(?:(?:al|por|cada) (?:dia|mes|semana|quincena)|a la semana|al semana|(?:diari[oa]|semanal|quincenal|mensual)(?:es)?|en|para)\b"""
    private val softBudget = Regex("""\b(?:(?:quiero |voy a |pienso |deseo |planeo )?gastar (?:(?:como )?maximo|como mucho|hasta|no mas de) $amount|(?:(?:como )?maximo|como mucho|no mas de|hasta) $amount (?:\S+\s+){0,2}$budgetScopeSuffix)\b""")
    private val pastSpend = Regex("""\b(?:gaste|pague|compre|consumi|costo|salio|fueron|fue|puse|di|deje|ayer|anteayer|anoche)\b""")
    internal val payableOpening = Regex("""\b(?:me presto|me prestaron|me (?:dio|dieron|otorgo|aprobo) (?:un )?prestamo|pedi prestado|quede debiendo|le debo|debo(?= $amount)|saque (?:un |el |otro )?prestamo)\b""")
    internal val receivableOpening = Regex("""\b(?:le preste|le fie|le adelante|me (?:lo |la |los |las )?deben?|me quedo debiendo)\b""")
    private val loan = Regex("""\bprestamos?\b""")
    private val installment = Regex("""\b(?:cuotas?|xuotas?|cuptas?|coutas?|cutoas?|quotas?)\b""")
    private val payment = Regex("""\b(?:pague|pago|abono|abone|amortice|amortizo|cancele|liquide|adelante)\b""")
    private val purchase = Regex("""\b(?:compre|gaste)\b""")
    private val priorInstallments = Regex("""^ya (?:pague|abone|llevo|van) \d+(?: (?:cuotas?|xuotas?|cuptas?|coutas?|cutoas?|quotas?))?\b""")
    internal val cardPayment = Regex("""\b(?:pago de |abono a |(?:pague|abone|cancele|liquide) (?:(?:$amount |(?:todo )?(?:mi |el )?(?:saldo|minimo|estado de cuenta) ))?(?:(?:de|a) )?)(?:(?:(?:mi|la) )?((?:(?!(?:con|desde|en) )[a-z]+ )?(?:tarjeta|visa|mastercard|amex|diners))|(?:mi|la) (\d{4})(?=\s+(?:por|desde|con|en)|$))\b""")
    internal val transfer = Regex("""\b(?:(?:pase(?! por\b)|movi)(?= (?:\S+\s+){0,4}(?:de|desde) (?:\S+\s+){1,4}a | (?:$amount )?(?:de|desde|a) )|mande(?= (?:\S+\s+){0,4}(?:de|desde) (?:\S+\s+){1,4}a )|(?:saque|retire)(?= .+? del cajero\b)|deposite(?= .+? (?:en|a) )|(?:hacer|hice|ise) (?:una )?transferencia|transferi|traspase)\b""")
    private val paidForOtherDebt = Regex("""\bme (?:lo|la|los|las) debe\b""")
    private val goalInitialSavings = Regex("""^(?:ya (?:tengo|junte|llevo|ahorre)|empiezo con|empezando con)\b""")
    private val movement = Regex("""\b(?:gaste|compre|consumi|pague|cobre|recibi|me (?:pagaron|depositaron|abonaron|yapearon|plinearon))\b""")
    private val clause = Regex("""[;!?]|,(?!\d)|\.(?=\s|$)|\b(?:y|ademas|tambien|tmb)\b""")
    internal val actionNote = Regex("""\b(?:con\s+)?(?:nota|concepto)(?:\s*:\s*|\s+)(.+)$""", RegexOption.IGNORE_CASE)

    fun classify(phrase: String, accounts: List<DraftAccount> = emptyList()): LocalIntent {
        val text = intentText(phrase, accounts)
        if (existingEntityMutation.containsMatchIn(text)) return LocalIntent.MOVIMIENTOS
        val kinds = match(text, accounts = accounts)
        return when {
            kinds.size > 1 || isMixed(text, accounts) -> LocalIntent.AMBIGUA
            else -> kinds.singleOrNull() ?: LocalIntent.MOVIMIENTOS
        }
    }

    fun isExistingEntityMutation(phrase: String): Boolean =
        existingEntityMutation.containsMatchIn(intentText(phrase))

    fun hasMixedClauses(phrase: String, accounts: List<DraftAccount> = emptyList()): Boolean =
        isMixed(intentText(phrase, accounts), accounts)

    fun mayNeedActionEndpoint(phrase: String, accounts: List<DraftAccount> = emptyList()): Boolean {
        val text = intentText(phrase, accounts)
        return LocalPurchaseAndSubscription.hasCreditReference(text, accounts) && Regex("""\b\d+\b""").containsMatchIn(text) ||
            (!pastSpend.containsMatchIn(text) && Regex("""\b(?:maximo|como mucho|no mas de|tope|limite)\b""").containsMatchIn(text))
    }

    fun isTransfer(text: String): Boolean = transfer.containsMatchIn(text) ||
        (cardPayment.containsMatchIn(text) && !isInstallmentMovement(text))

    private fun isBudget(text: String): Boolean = explicitBudget.containsMatchIn(text) ||
        (softBudget.containsMatchIn(text) && !pastSpend.containsMatchIn(text))

    private fun opensDebt(text: String) = payableOpening.containsMatchIn(text) || receivableOpening.containsMatchIn(text)

    private fun isInstallmentMovement(text: String) = !opensDebt(text) && (
        (installment.containsMatchIn(text) && (purchase.containsMatchIn(text) || payment.containsMatchIn(text))) ||
            (loan.containsMatchIn(text) && payment.containsMatchIn(text))
        )

    private fun intentText(phrase: String, accounts: List<DraftAccount> = emptyList()): String {
        val text = MerchantAliasRules.normalize(LocalRuleParser.normalizeAttachedUnits(phrase))
        val note = actionNote.find(text) ?: return text
        return text.substring(0, note.range.first).takeIf {
            isTransfer(it) || opensDebt(it) || loan.containsMatchIn(it) ||
                LocalPurchaseAndSubscription.isPurchase(it, accounts) || LocalPurchaseAndSubscription.isSubscription(it)
        } ?: text
    }

    private fun match(
        text: String,
        allowImplicitDebt: Boolean = true,
        accounts: List<DraftAccount> = emptyList(),
    ): List<LocalIntent> = buildList {
        if (goal.containsMatchIn(text)) add(LocalIntent.META)
        if (isBudget(text)) add(LocalIntent.PRESUPUESTO)
        if (opensDebt(text) || (allowImplicitDebt && loan.containsMatchIn(text) && !isInstallmentMovement(text))) add(LocalIntent.DEUDA)
        if (isTransfer(text)) add(LocalIntent.TRANSFERENCIA)
        if (!opensDebt(text) && !loan.containsMatchIn(text)) {
            if (LocalPurchaseAndSubscription.isPurchase(text, accounts)) add(LocalIntent.COMPRA_EN_CUOTAS)
            else if (!isTransfer(text) && !goal.containsMatchIn(text) && !isBudget(text) &&
                LocalPurchaseAndSubscription.isSubscription(text)) add(LocalIntent.SUSCRIPCION)
        }
    }

    private fun isMixed(text: String, accounts: List<DraftAccount> = emptyList()): Boolean {
        val kinds = mutableSetOf<LocalIntent>()
        val allowImplicitDebt = !isInstallmentMovement(text)
        val clauses = text.split(clause).map(String::trim)
        for ((index, part) in clauses.withIndex()) {
            if ((LocalIntent.DEUDA in kinds || LocalIntent.COMPRA_EN_CUOTAS in kinds) &&
                priorInstallments.containsMatchIn(part)
            ) continue
            if (LocalIntent.META in kinds && goalInitialSavings.containsMatchIn(part)) continue
            val cadenceContinuation = clauses.getOrNull(index + 1)?.let(LocalPurchaseAndSubscription::isCadenceContinuation) == true
            val withCadence = if (cadenceContinuation) "$part ${clauses[index + 1]}" else part
            kinds += match(withCadence, allowImplicitDebt, accounts).ifEmpty {
                listOfNotNull(LocalIntent.MOVIMIENTOS.takeIf {
                    movement.containsMatchIn(part) || isInstallmentMovement(part)
                })
            }
        }
        if (kinds == setOf(LocalIntent.MOVIMIENTOS, LocalIntent.DEUDA) && paidForOtherDebt.containsMatchIn(text)) {
            return false
        }
        return kinds.size > 1
    }
}
