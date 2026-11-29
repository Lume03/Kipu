package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextBatteryRound3Test {
    private val parser = LocalRuleParser()
    private val today = LocalDate.of(2026, 11, 28)
    private val context = MovementDraftContext(
        today = today,
        categories = listOf(
            DraftCategory("food", "Alimentación"),
            DraftCategory("transport", "Transporte"),
            DraftCategory("shopping", "Compras"),
        ),
        accounts = listOf(
            DraftAccount("bcp", "Cuenta BCP", Currency.PEN, listOf("bcp"), accountType = AccountType.BANK),
            DraftAccount("cash", "Efectivo", Currency.PEN, listOf("efectivo", "cash", "sencillo"), accountType = AccountType.CASH),
            DraftAccount(
                "bfree",
                "Bfree Visa",
                Currency.PEN,
                listOf("bfree", "visa", "bfree visa"),
                isCredit = true,
                issuer = "Bfree",
                network = "Visa",
                lastFour = "4321",
                accountType = AccountType.CREDIT_LIABILITY,
            ),
        ),
        merchantCatalog = listOf(
            MerchantCatalogEntry(MerchantId.generate(), "Starbucks", "starbucks", defaultCategoryId = CategoryId("food"), logoKey = "starbucks"),
            MerchantCatalogEntry(MerchantId.generate(), "Starbucks Coffee", "starbucks coffee"),
            MerchantCatalogEntry(MerchantId.generate(), "Tai Loy SA", "tai loy sa", defaultCategoryId = CategoryId("shopping"), logoKey = "tailoy"),
            MerchantCatalogEntry(MerchantId.generate(), "Wong", "wong", defaultCategoryId = CategoryId("food"), logoKey = "wong"),
            MerchantCatalogEntry(MerchantId.generate(), "Spotify", "spotify", defaultCategoryId = CategoryId("shopping"), logoKey = "spotify"),
            MerchantCatalogEntry(MerchantId.generate(), "PlayStation", "playstation", defaultCategoryId = CategoryId("shopping"), logoKey = "playstation"),
        ),
    )

    private fun extract(phrase: String): ActionProposal {
        val joined = parser.joinSpokenNumbers(phrase)
        val kind = LocalIntentClassifier.classify(joined)
        return LocalActionExtractor.extract(kind, phrase, context, parser, LocalActionExtractor.currency(phrase, context, parser))
    }

    @Test
    fun q23PartsCountAsCreditInstallments() {
        val proposal = extract("compre un par de lentes en 3 partes de 140 con mi tarjeta") as ActionProposal.CreditInstallmentPurchase
        assertEquals(3, proposal.installments)
        assertEquals(42000L, proposal.amountMinor)
        assertEquals("bfree", proposal.cardId)
    }

    @Test
    fun l19AndL20TipPhrasesProduceSingleCombinedMovement() {
        val l19 = parser.parse("pague 80 soles mas 10 de propina en restaurante", context)
        assertEquals(1, l19.size)
        assertEquals(9000L, l19.single().amountMinor)

        val l20 = parser.parse("cena de 90 y 10 de propina con mi Visa", context)
        assertEquals(1, l20.size)
        assertEquals(10000L, l20.single().amountMinor)
        assertEquals("bfree", l20.single().accountId)

        val explicitTotal = parser.parse("pague 80 soles mas 10 de propina total 95 en restaurante", context)
        assertEquals(1, explicitTotal.size)
        assertEquals(9500L, explicitTotal.single().amountMinor)
    }

    @Test
    fun q14ProductAdjectivesAreNotFakeMerchants() {
        val q14 = extract("compre pasajes aereos de 1600 en 6 cuotas con credito") as ActionProposal.CreditInstallmentPurchase
        assertNull(q14.merchant)
        assertEquals("Pasajes aereos", q14.note)

        val bt = parser.parse("compre unos audifonos bluetooth por 120", context).single()
        assertNull(bt.merchantProvisionalText)
        assertEquals("Audifonos bluetooth", bt.note)
    }

    @Test
    fun m25WishPhrasesClassifyAndExtractAsGoals() {
        val dream = extract("sueno con comprarme una camara profesional de 4200") as ActionProposal.Goal
        assertEquals(420000L, dream.amountMinor)
        assertEquals("Camara profesional", dream.name)

        val wish = extract("me gustaria tener una moto de 6500") as ActionProposal.Goal
        assertEquals(650000L, wish.amountMinor)
        assertEquals("Moto", wish.name)

        val hope = extract("ojala junte 3000 para un viaje a Cusco") as ActionProposal.Goal
        assertEquals(300000L, hope.amountMinor)
        assertEquals("Viaje a Cusco", hope.name)
    }

    @Test
    fun dictatedCatalogBrandsResolveAndDeduplicateVariants() {
        assertEquals("Starbucks", DraftMerchantPhrase.suggest("estanbuks", context.merchantCatalog)?.name)
        assertEquals("Wong", DraftMerchantPhrase.suggest("guong", context.merchantCatalog)?.name)
        assertEquals("Spotify", DraftMerchantPhrase.suggest("espotifai", context.merchantCatalog)?.name)
        assertEquals("Tai Loy SA", DraftMerchantPhrase.suggest("tailoi", context.merchantCatalog)?.name)
        assertEquals("PlayStation", DraftMerchantPhrase.suggest("pleisteishon", context.merchantCatalog)?.name)

        assertTrue(MerchantPhonetics.matchesVerifiedBrand("Tai Loy", "Tai Loy SA"))
        assertTrue(MerchantPhonetics.matchesVerifiedBrand("Saga Falabella", "Falabella"))
        assertTrue(MerchantPhonetics.matchesVerifiedBrand("Roky's", "Grupo Roky's"))
        assertFalse(MerchantPhonetics.matchesVerifiedBrand("Pardo's Chicken", "Pardo's Shop"))
    }

    @Test
    fun morningClockTimesAreNotFutureDatesAndDoNotCollideWithAmount() {
        assertFalse(parser.hasFutureDate("pague 14 en desayuno hoy a las 7 y media de la manana", today))
        assertFalse(parser.hasFutureDate("gaste 25 en estacionamiento hoy a las 9 de la manana", today))
        assertFalse(parser.hasFutureDate("hoy por la manana compre cafe por 12 con efectivo", today))
        assertTrue(parser.hasFutureDate("gaste 25 en almuerzo manana", today))

        val v27 = parser.parse("pague 14 en desayuno hoy a las 7 y media de la manana", context).single()
        assertEquals(1400L, v27.amountMinor)
        assertEquals(today, v27.date)
    }

    @Test
    fun spokenCientoTeensCentsAndSpokenTipsParseAccurately() {
        assertEquals(12000L, parser.parse("eh pague ciento veinte soles de consulta medica en efectivo", context).single().amountMinor)
        assertEquals(1850L, parser.parse("eh compre pan y leche por dieciocho soles con cincuenta en efectivo", context).single().amountMinor)
        assertEquals(1250L, parser.parse("pues hoy me compre un cafe de doce soles cincuenta con efectivo", context).single().amountMinor)
        assertEquals(9200L, parser.parse("mira pague ochenta soles mas doce de propina en restaurante", context).single().amountMinor)
        val t25 = extract("pase ciento cincuenta soles de Cuenta BCP a Efectivo") as ActionProposal.Transfer
        assertEquals(15000L, t25.amountMinor)
    }

    @Test
    fun selfCorrectionsAndUsdToPenConversionsResolveCleanly() {
        val v16 = parser.parse("gaste 30 no 35 en taxi con efectivo", context).single()
        assertEquals(3500L, v16.amountMinor)

        val v20 = parser.parse("con mi visa digo con cuenta bcp pague 65 en supermercado", context).single()
        assertEquals("bcp", v20.accountId)

        val v23 = parser.parse("el lunes no el martes pague 22 en pasajes", context).single()
        assertEquals(LocalDate.of(2026, 11, 24), v23.date)

        val v24 = parser.parse("pague 15 en cafe digo en desayuno con efectivo", context).single()
        assertNull(v24.merchantProvisionalText)
        assertNull(v24.merchantSuggestion)

        val v61 = parser.parse("pague 20 dolares que son como 75 soles en hosting", context).single()
        assertEquals(7500L, v61.amountMinor)
        assertEquals(Currency.PEN, v61.currency)
    }

    @Test
    fun longStoryWithPasePorIsNotTransferAndCashDepositResolvesDestination() {
        val story = "oye hoy fue un dia super largo porque sali temprano de la oficina para ir a una reunion en San Isidro y despues pase por la farmacia de la esquina donde gaste 47 soles con 50 en pastillas y vitaminas pagando en efectivo antes de regresar a mi casa tranquilo"
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify(parser.joinSpokenNumbers(story)))
        val draft = parser.parse(story, context).single()
        assertEquals(4750L, draft.amountMinor)
        assertEquals("cash", draft.accountId)

        val deposit = extract("deposite 450 en efectivo en Cuenta BCP") as ActionProposal.Transfer
        assertEquals("cash", deposit.originId)
        assertEquals("bcp", deposit.destinationId)
    }

    @Test
    fun goalsInitialSavingsModelNumbersBudgetsAndDebtsRound3Regressions() {
        val g01 = extract("quiero ahorrar 2000 para Cusco y ya tengo 300") as ActionProposal.Goal
        assertEquals(200000L, g01.amountMinor)
        assertEquals("Cusco", g01.name)

        val g02 = extract("meta de 5000 para mi laptop ya junte 1200 en Cuenta BCP") as ActionProposal.Goal
        assertEquals(500000L, g02.amountMinor)
        assertEquals("Mi laptop", g02.name)
        assertEquals("bcp", g02.accountId)

        val g14 = extract("quiero ahorrar para un iPhone 16") as ActionProposal.Goal
        assertNull(g14.amountMinor)
        assertEquals("IPhone 16", g14.name)

        val g18 = extract("juntar 4200 para una operacion dental en Cuenta BCP") as ActionProposal.Goal
        assertEquals("Operacion dental", g18.name)
        assertEquals("bcp", g18.accountId)

        val p06 = extract("limite de 30 diarios en comida") as ActionProposal.Budget
        assertEquals(com.kipu.app.feature.budgets.domain.BudgetPeriodType.DAILY, p06.period)
        assertEquals(3000L, p06.amountMinor)

        val s04 = extract("mi membresia de Bodytech cuesta 149 cada mes") as ActionProposal.Subscription
        assertEquals("Bodytech", s04.merchant?.name)

        val s07 = extract("pago 79 de seguro de vida todos los 25 desde Cuenta BCP") as ActionProposal.Subscription
        assertEquals("Seguro de vida", s07.merchant?.name)
        assertNull(s07.merchantSuggestion)

        val d08 = extract("Bruno me quedo debiendo 90 de las entradas") as ActionProposal.Debt
        assertEquals("Bruno", d08.counterparty)

        val d20 = extract("debo 310 al odontologo vence el 18 de diciembre") as ActionProposal.Debt
        assertEquals("Odontologo", d20.counterparty)

        assertEquals(LocalIntent.DEUDA, LocalIntentClassifier.classify("pague 160 por Daniela en el almuerzo y me lo debe"))
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("le devolvi 150 a Diego con efectivo"))
    }

    @Test
    fun emojisDoNotBreakMovementsTransfersOrGoals() {
        val burger = parser.parse("🍔 gaste 28 en almuerzo hoy en efectivo", context).single()
        assertEquals(2800L, burger.amountMinor)
        assertEquals("cash", burger.accountId)

        val transfer = extract("💸 pase 150 de Cuenta BCP a Efectivo") as ActionProposal.Transfer
        assertEquals(15000L, transfer.amountMinor)
        assertEquals("bcp", transfer.originId)
        assertEquals("cash", transfer.destinationId)

        val goal = extract("🎯 quiero ahorrar 2500 para un viaje a Cusco ✈️") as ActionProposal.Goal
        assertEquals(250000L, goal.amountMinor)
    }
}
