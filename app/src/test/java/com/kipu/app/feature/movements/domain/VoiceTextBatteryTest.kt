package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class VoiceTextBatteryTest(private val case: VoiceTextCase) {
    @Test
    fun checksLocalInterpretation() {
        val parser = LocalRuleParser()
        val intent = LocalIntentClassifier.classify(parser.joinSpokenNumbers(case.phrase))
        assertEquals(case.phrase, case.intent, intent)
        val proposal = if (intent == LocalIntent.MOVIMIENTOS) {
            ActionProposal.Movements(parser.parse(case.phrase, catalog))
        } else {
            LocalActionExtractor.extract(intent, case.phrase, catalog, parser,
                LocalActionExtractor.currency(case.phrase, catalog, parser))
        }
        assertEquals(case.phrase, case.expected, proposal.fields().take(case.expected.size))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{index} {0}")
        fun phrases() = cases().map { arrayOf(it) }
    }
}

class VoiceTextCase internal constructor(
    val group: String,
    val phrase: String,
    internal val intent: LocalIntent,
    internal val expected: List<Any?>,
    val known: String? = null,
) {
    override fun toString() = "[$group] $phrase" + (known?.let { " [conocida: $it]" } ?: "")
}

private val today = LocalDate.of(2026, 11, 28)
private val merchants = listOf(
    Triple("starbucks", "Starbucks", "food"), Triple("tambo", "Tambo 24h", "home"),
    Triple("plazavea", "Plaza Vea", "home"), Triple("seven", "7-Eleven", "home"),
    Triple("ripley", "Ripley", "shopping"), Triple("samsung", "Samsung", "shopping"),
    Triple("netflix", "Netflix", "leisure"), Triple("spotify", "Spotify", "leisure"),
    Triple("claude", "Claude", "home"), Triple("nike", "Nike", "shopping"),
    Triple("metaads", "Meta Ads", "shopping"),
)
private val catalog = textDraftTestContext.copy(
    today = today,
    categories = textDraftTestContext.categories + DraftCategory("shopping", "Compras", MovementType.EXPENSE),
    accounts = textDraftTestContext.accounts + listOf(
        DraftAccount("yape", "Yape", Currency.PEN, accountType = AccountType.DIGITAL_WALLET),
        DraftAccount("plin", "Plin", Currency.PEN, accountType = AccountType.DIGITAL_WALLET),
    ),
    merchantCatalog = merchants.map { (id, name, category) ->
        MerchantCatalogEntry(id = MerchantId(id), name = name, normalizedName = MerchantAliasRules.normalize(name),
            defaultCategoryId = CategoryId(category))
    },
    resolveMerchant = { phrase, _ ->
        val text = MerchantAliasRules.normalize(phrase)
        merchants.filter { (_, name, _) ->
            Regex("""\b${Regex.escape(MerchantAliasRules.normalize(name))}\b""").containsMatchIn(text)
        }.singleOrNull()?.let { (id, name, category) -> DraftMerchant(id, name, category) }
    },
)

private fun ActionProposal.fields(): List<Any?> = when (this) {
    is ActionProposal.Movements -> listOf(
        drafts.map { it.amountMinor }, drafts.map { it.type }, drafts.map { it.categoryId },
        drafts.map { it.accountId }, drafts.map { it.date }, drafts.map { it.currency },
        drafts.map { it.merchantId }, drafts.map { it.merchantSuggestion?.name },
    )
    is ActionProposal.Transfer -> listOf(amountMinor, originId, destinationId, currency, date, destinationIsCard)
    is ActionProposal.Goal -> listOf(amountMinor, name, deadline, ideaKey, accountId)
    is ActionProposal.Budget -> listOf(amountMinor, period, categoryIds, start, name)
    is ActionProposal.Debt -> listOf(amountMinor, direction, counterparty, dueDate, accountId, installments)
    is ActionProposal.Subscription ->
        listOf(amountMinor, cadence, merchant?.name?.lowercase(), approximate, income, accountId, nextDueDate, paidOn)
    is ActionProposal.CreditInstallmentPurchase -> listOf(amountMinor, installments, cardId, interestFree,
        teaPercentText, nonCreditAccount)
    is ActionProposal.Unsupported -> listOf(reason)
}

private fun cases() = buildList {
    fun action(group: String, phrase: String, intent: LocalIntent, vararg expected: Any?, known: String? = null) {
        add(VoiceTextCase(group, phrase, intent, expected.toList(), known))
    }

    fun movement(
        group: String, phrase: String, amount: Long?, category: String?, account: String? = null,
        date: LocalDate = today, type: MovementType = MovementType.EXPENSE, currency: Currency? = null,
        merchant: String? = null, suggestion: String? = null, known: String? = null,
    ) = action(group, phrase, LocalIntent.MOVIMIENTOS, listOf(amount), listOf(type), listOf(category),
        listOf(account), listOf(date), listOf(currency), listOf(merchant), listOf(suggestion), known = known)

    val amounts = listOf(
        "35" to 3500L, "35.50" to 3550L, "35,50" to 3550L, "S/ 35" to 3500L, "35 soles" to 3500L,
        "35 lucas" to 3500L, "treinta y cinco" to 3500L, "30 y 5" to 3500L, "mil quinientos" to 150000L,
        "1,500.50" to 150050L, "un sol" to 100L, "medio sol" to 50L, "2 mil" to 200000L,
        "quince soles" to 1500L, "s/2,50" to 250L, "1.234,56 soles" to 123456L, "0.99 soles" to 99L,
    )
    for ((amount, minor) in amounts) {
        val currency = Currency.PEN.takeIf {
            amount.startsWith("s/", true) || "sol" in amount || "lucas" in amount
        }
        movement("montos", "Gasté $amount en taxi", minor, "transport", currency = currency)
        movement("montos", "Almuerzo por $amount", minor, "food", currency = currency)
        movement("montos", "Para el mercado, pagué $amount", minor, "home", currency = currency)
    }
    for ((phrase, category) in listOf(
        "Gasté 1.500 en taxi" to "transport",
        "Almuerzo por 1.500" to "food",
        "Para el mercado, pagué 1.500" to "home",
    )) {
        movement("montos", phrase, null, category,
            known = "Separador único con tres cifras es ambiguo en MoneyInputParser; pasa a IA o confirmación.")
    }
    for (amount in listOf("\$20", "20 dólares", "USD 20", "US\$ 20")) {
        movement("montos", "Gasté $amount en un taxi", 2000, "transport", currency = Currency.USD)
    }

    for ((label, days) in listOf(
        "hoy" to 0L, "ayer" to 1L, "anteayer" to 2L, "anoche" to 1L, "el lunes" to 5L,
        "el lunes pasado" to 5L, "el sábado pasado" to 7L, "el 5" to 23L,
        "el 5 de noviembre" to 23L, "hace 3 días" to 3L, "el jueves" to 2L,
        "2026-11-18" to 10L, "antes de ayer" to 2L,
    )) {
        movement("fechas", "Gasté 38 en almuerzo $label", 3800, "food", date = today.minusDays(days))
        movement("fechas", "Taxi de 11 $label con efectivo", 1100, "transport", "cash", today.minusDays(days),
            currency = Currency.PEN)
        movement("fechas", "Cobré 140 de freelance $label", 14000, "freelance", date = today.minusDays(days),
            type = MovementType.INCOME)
    }
    for (label in listOf("mañana", "el próximo lunes", "el 30 de noviembre", "2026-12-07")) {
        action("fechas", "Gasté 43 en taxi $label", LocalIntent.MOVIMIENTOS, emptyList<Long>())
    }
    movement("fechas", "Gasté 43 en taxi la semana pasada", 4300, "transport",
        known = "La semana pasada no identifica un día. La fecha queda editable.")

    for ((verb, account) in listOf("Me yapearon" to "yape", "Me plinearon" to "plin",
        "Me depositaron" to null, "Cobré" to null, "Recibí" to null, "Me abonaron" to null)) {
        for ((amount, minor) in listOf("23" to 2300L, "120,80" to 12080L, "treinta y cinco" to 3500L)) {
            movement("ingresos", "$verb $amount de freelance", minor, "freelance", account,
                type = MovementType.INCOME, currency = Currency.PEN.takeIf { account != null })
        }
    }
    movement("ingresos", "Me pagaron el sueldo de 1800", 180000, "salary", type = MovementType.INCOME)
    movement("ingresos", "Pagué 42 en almuerzo aunque espero un reembolso", 4200, "food")
    for (phrase in listOf("Recibí un reembolso de 45", "Me depositaron el reembolso de 45 en BCP")) {
        val account = "bcp".takeIf { phrase.endsWith("BCP") }
        movement("ingresos", phrase, 4500, null, account, type = MovementType.INCOME,
            currency = Currency.PEN.takeIf { account != null })
    }

    for ((payment, account) in listOf("con Yape" to "yape", "con mi Visa" to "visa", "en efectivo" to "cash",
        "con débito BCP" to "bcp", "con tarjeta 1234" to "visa", "con Plin" to "plin")) {
        movement("pagos", "Gasté 26 en almuerzo $payment", 2600, "food", account, currency = Currency.PEN)
        movement("pagos", "Taxi 12 $payment", 1200, "transport", account, currency = Currency.PEN)
        movement("pagos", "Compré cena por 59,50 $payment", 5950, "food", account, currency = Currency.PEN)
    }
    for ((amount, minor) in listOf("14" to 1400L, "17,50" to 1750L, "29.90" to 2990L)) {
        movement("comercios", "Gasté $amount en Starbucks", minor, "food", merchant = "starbucks")
        movement("comercios", "Gasté $amount en 7-Eleven", minor, "home", merchant = "seven")
        movement("comercios", "Gasté $amount en Tambo 24h", minor, "home", merchant = "tambo")
        movement("comercios", "Gasté $amount en starbuks", minor, "food", merchant = "starbucks")
        movement("comercios", "Gasté $amount en plaza bea", minor, null, suggestion = "Plaza Vea")
        movement("comercios", "Gasté $amount en tamvo", minor, null, suggestion = "Tambo 24h")
    }
    movement("comercios", "Compré un celular Samsung por 1200 en Ripley", 120000, "shopping", merchant = "ripley")
    movement("comercios", "Compré unas zapatillas Nike por 180", 18000, "shopping", merchant = "nike")
    movement("comercios", "Gasté 120 en Meta Ads", 12000, "shopping", merchant = "metaads")

    for (separator in listOf(" y ", "; ", ", ", "\n")) {
        action("múltiples", "Taxi 12${separator}almuerzo 20", LocalIntent.MOVIMIENTOS,
            listOf(1200L, 2000L), List(2) { MovementType.EXPENSE }, listOf("transport", "food"))
        action("múltiples", "Taxi 12${separator}almuerzo 20${separator}cine 30", LocalIntent.MOVIMIENTOS,
            listOf(1200L, 2000L, 3000L), List(3) { MovementType.EXPENSE }, listOf("transport", "food", "leisure"))
        action("múltiples", listOf("Taxi 12", "almuerzo 20", "cine 30", "luz 73", "farmacia 18").joinToString(separator),
            LocalIntent.MOVIMIENTOS, listOf(1200L, 2000L, 3000L, 7300L, 1800L), List(5) { MovementType.EXPENSE },
            listOf("transport", "food", "leisure", "home", "health"))
    }

    for (verb in listOf("Pasé", "Transferí", "Moví", "Mandé", "Traspasé")) {
        for ((origin, destination, ids) in listOf(
            Triple("BCP", "Yape", "bcp" to "yape"), Triple("Yape", "Plin", "yape" to "plin"),
            Triple("Efectivo", "BCP", "cash" to "bcp"), Triple("Plin", "Efectivo", "plin" to "cash"),
        )) {
            action("transferencias", "$verb 46,50 de $origin a $destination", LocalIntent.TRANSFERENCIA,
                4650L, ids.first, ids.second, Currency.PEN, null, false)
        }
    }
    for (verb in listOf("Pagué 800 de mi Visa", "Pagué mi Visa por 800", "Aboné 800 a mi Visa")) {
        action("transferencias", "$verb desde BCP", LocalIntent.TRANSFERENCIA, 80000L, "bcp", "visa",
            Currency.PEN, null, true)
    }
    action("transferencias", "Pagué todo mi saldo de la Visa desde BCP", LocalIntent.TRANSFERENCIA,
        null, "bcp", "visa", Currency.PEN, null, true)
    action("transferencias", "Pasé 30 de BCP a BCP", LocalIntent.TRANSFERENCIA, 3000L, "bcp", null)

    for (phrase in subscriptionPhraseCases) {
        action("suscripciones", phrase.phrase, LocalIntent.SUSCRIPCION, phrase.amount, phrase.cadence,
            phrase.service, phrase.approximate, phrase.income, phrase.accountId, phrase.nextDueDate)
    }
    for ((service, amount) in listOf("YouTube Premium" to 2500L, "luz" to 8500L, "agua" to 5500L,
        "internet" to 9900L, "celular" to 3900L, "gimnasio" to 14000L, "alquiler" to 145000L)) {
        for ((label, cadence) in listOf("mensual" to SubscriptionFrequency.MONTHLY, "anual" to SubscriptionFrequency.ANNUALLY)) {
            action("suscripciones", "Pago unos ${amount / 100} por $service $label con Yape",
                LocalIntent.SUSCRIPCION, amount, SubscriptionCadence(cadence), service.lowercase(), true, false, "yape", null)
        }
    }
    action("suscripciones", "Pago Netflix 45 cada 2 años", LocalIntent.SUSCRIPCION, 4500L, null, "netflix",
        known = "La frecuencia personalizada por años superiores a uno queda por completar.")

    for ((purpose, idea) in listOf("viaje a Cusco" to "trip", "laptop" to "tech", "moto" to null)) {
        for (verb in listOf("Quiero ahorrar 2400 para", "Quiero juntar 2400 para", "Plan para")) {
            val label = if (verb == "Plan para") "$verb $purpose de 2400" else "$verb $purpose"
            action("metas", label, LocalIntent.META, 240000L, purpose.replaceFirstChar(Char::uppercaseChar), null, idea)
            action("metas", "$label en julio con Yape", LocalIntent.META, 240000L,
                purpose.replaceFirstChar(Char::uppercaseChar), LocalDate.of(2027, 7, 31), idea, "yape")
        }
    }
    action("metas", "Fondo de emergencia de 3200", LocalIntent.META, 320000L, "Fondo de emergencia", null, "emergency")
    action("metas", "Juntar para una tablet", LocalIntent.META, null, "Tablet", null, "tech")

    for ((category, id) in listOf("comida" to "food", "taxi" to "transport", "ocio" to "leisure", "Compras" to "shopping")) {
        action("presupuestos", "Presupuesto de 480 al mes en $category", LocalIntent.PRESUPUESTO,
            48000L, BudgetPeriodType.MONTHLY, listOf(id))
        action("presupuestos", "No quiero gastar más de 99 por semana en $category", LocalIntent.PRESUPUESTO,
            9900L, BudgetPeriodType.WEEKLY, listOf(id))
        action("presupuestos", "Presupuesto de 244 para $category en diciembre", LocalIntent.PRESUPUESTO,
            24400L, BudgetPeriodType.CUSTOM_RANGE, listOf(id), LocalDate.of(2026, 12, 1))
    }
    action("presupuestos", "No quiero gastar más de 2000 al mes", LocalIntent.PRESUPUESTO,
        200000L, BudgetPeriodType.MONTHLY, emptyList<String>(), null)
    action("presupuestos", "Presupuesto semanal", LocalIntent.PRESUPUESTO, null, BudgetPeriodType.WEEKLY)
    action("presupuestos", "Límite de 99 por semana en taxi", LocalIntent.PRESUPUESTO,
        9900L, BudgetPeriodType.WEEKLY, listOf("transport"))

    val payable = DebtObligationType.PAYABLE
    val receivable = DebtObligationType.RECEIVABLE
    for ((name, amount) in listOf("Ana" to 49L, "Lucía" to 275L, "Pablo" to 750L)) {
        action("deudas", "Le debo $amount a $name", LocalIntent.DEUDA, amount * 100, payable, name, null)
        action("deudas", "$name me debe $amount", LocalIntent.DEUDA, amount * 100, receivable, name, null)
        action("deudas", "Le presté $amount a $name desde Yape", LocalIntent.DEUDA, amount * 100,
            receivable, name, null, "yape")
        action("deudas", "Me prestaron $amount de $name", LocalIntent.DEUDA, amount * 100, payable, name)
        action("deudas", "Le debo $amount a $name, le pago el 15", LocalIntent.DEUDA, amount * 100,
            payable, name, LocalDate.of(2026, 12, 15))
    }
    for ((term, frequency) in listOf("mensuales" to LoanFrequency.MONTHLY, "semanales" to LoanFrequency.WEEKLY,
        "quincenales" to LoanFrequency.EVERY_TWO_WEEKS)) {
        for (lender in listOf("El Banco me prestó", "La Caja me prestó")) {
            val name = lender.split(' ')[1]
            action("deudas", "$lender 5000 en 12 cuotas $term de 480", LocalIntent.DEUDA, 500000L, payable,
                name, null, null, ActionProposal.Installments(12, 48000, frequency = frequency))
        }
    }
    action("deudas", "Saqué un préstamo de 450 de Martín", LocalIntent.DEUDA, 45000L, payable, "Martín")
    movement("deudas", "Pagué la cuota del préstamo, 480", 48000, null)
    movement("deudas", "Le pagué 48 a Juan", 4800, null)

    for (case in creditPhraseCases) {
        action("cuotas", case.phrase, LocalIntent.COMPRA_EN_CUOTAS, case.total, case.count, case.cardId, case.interestFree)
    }
    for ((product, count, payment) in listOf(Triple("tele", 12, 100L), Triple("laptop", 6, 290L),
        Triple("refri", 8, 160L), Triple("lavadora", 10, 124L))) {
        for ((account, card, debit) in listOf(Triple("con mi Visa", "visa", null),
            Triple("con débito BCP", null, "Ahorros BCP"), Triple("en efectivo", null, "Efectivo"))) {
            action("cuotas", "Compré una $product en $count cuotas de $payment $account", LocalIntent.COMPRA_EN_CUOTAS,
                count * payment * 100, count, card, false, null, debit)
        }
        action("cuotas", "Compré una $product en $count cuotas de $payment con mi Visa TEA 22,5%", LocalIntent.COMPRA_EN_CUOTAS,
            null, count, "visa", false, "22.5")
        action("cuotas", "Compré una $product en $count cuotas de $payment, total 900 con mi Visa sin intereses",
            LocalIntent.COMPRA_EN_CUOTAS, 90000L, count, "visa", true, null)
        action("cuotas", "Compré una $product en $count cuotas de $payment con intereses",
            LocalIntent.COMPRA_EN_CUOTAS, null, count, null, false, null)
    }

    for (phrase in listOf("hola", "qué tal", "cuánto gasté este mes", "¿CUÁNTO GASTÉ EN TAXI?",
        "me gustan los taxis", "😊", "!", "x".repeat(301))) {
        action("negativos", phrase, LocalIntent.MOVIMIENTOS, emptyList<Long>())
    }
    for (phrase in listOf("Gasté 40 en cine y le presté 100 a Eva", "Transferí 50 a Yape y quiero ahorrar para una bici",
        "Le debo 300 a José y armé un presupuesto de 500", "Quiero juntar para una laptop y compré una tele en 3 cuotas")) {
        action("negativos", phrase, LocalIntent.AMBIGUA, UnsupportedActionReason.MIXED)
    }
    action("negativos", "Quiero ahorrar 300 euros para un viaje", LocalIntent.META, UnsupportedActionReason.OTHER_CURRENCY)
    action("negativos", "Gasté 300 euros en taxi", LocalIntent.MOVIMIENTOS, emptyList<Long>())
    movement("negativos", "¡¡GASTE 45 EN ALMUERZO!! 🍲", 4500, "food")
    movement("negativos", "gaste 15 en taxi... ayer", 1500, "transport", date = today.minusDays(1))
    // Regressions from A16 live battery
    movement("ingresos", "Mi hermano me yapeó 60 de su parte del almuerzo", 6000, null, "yape",
        type = MovementType.INCOME, currency = Currency.PEN)
    action("transferencias", "Saqué 100 del cajero de BCP", LocalIntent.TRANSFERENCIA, 10000L, "bcp", "cash", Currency.PEN, null, false)
    action("transferencias", "Deposité 200 en efectivo a BCP", LocalIntent.TRANSFERENCIA, 20000L, "cash", "bcp", Currency.PEN, null, false)
    action("suscripciones", "Pago 45 por Netflix todos los meses", LocalIntent.SUSCRIPCION, 4500L,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY), "netflix")
    action("suscripciones", "Pagué 35 de HBO hoy y se repite cada mes", LocalIntent.SUSCRIPCION, 3500L,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY), "hbo", false, false, null, null, today)
    action("suscripciones", "Todos los viernes pago 40 de cancha", LocalIntent.SUSCRIPCION, 4000L,
        SubscriptionCadence(SubscriptionFrequency.WEEKLY), "cancha")
    action("cuotas", "Compré una lavadora a 10 meses sin intereses por 1800", LocalIntent.COMPRA_EN_CUOTAS,
        180000L, 10, null, true)
    action("metas", "Quiero guardar plata para comprarme una moto", LocalIntent.META, null, "Comprarme una moto")
    action("presupuestos", "Tope de 200 a la semana en taxi", LocalIntent.PRESUPUESTO,
        20000L, BudgetPeriodType.WEEKLY, listOf("transport"))
    action("deudas", "Interbank me dio un préstamo de 8000 a pagar en 24 cuotas de 420", LocalIntent.DEUDA,
        800000L, payable, "Interbank", null, null, ActionProposal.Installments(24, 42000, frequency = LoanFrequency.MONTHLY))
    action("deudas", "Me deben 75 por la cena de ayer", LocalIntent.DEUDA, 7500L, receivable, null, null)
    action("múltiples", "Taxi 15, café 12 y farmacia 28 ayer con efectivo", LocalIntent.MOVIMIENTOS,
        listOf(1500L, 1200L, 2800L), List(3) { MovementType.EXPENSE }, listOf("transport", "food", "health"),
        listOf("cash", "cash", "cash"), List(3) { today.minusDays(1) })
}

