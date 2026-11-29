package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextBatteryRound4Test {
    private val parser = LocalRuleParser()
    private val today = LocalDate.of(2026, 11, 29)
    private val context = MovementDraftContext(
        today = today,
        categories = listOf(
            DraftCategory("food", "Alimentación", MovementType.EXPENSE),
            DraftCategory("transport", "Transporte", MovementType.EXPENSE),
            DraftCategory("health", "Salud", MovementType.EXPENSE),
            DraftCategory("supermarket", "Supermercados", MovementType.EXPENSE),
            DraftCategory("home", "Hogar", MovementType.EXPENSE),
            DraftCategory("shopping", "Compras", MovementType.EXPENSE),
            DraftCategory("finance", "Finanzas y seguros", MovementType.EXPENSE),
            DraftCategory("salary", "Sueldo", MovementType.INCOME),
            DraftCategory("freelance", "Freelance", MovementType.INCOME),
            DraftCategory("other_income", "Otros ingresos", MovementType.INCOME),
        ),
        accounts = listOf(
            DraftAccount("bcp1", "Cuenta BCP", Currency.PEN, listOf("bcp"), accountType = AccountType.SAVINGS),
            DraftAccount("bcp2", "BCP QA Ajuste", Currency.PEN, listOf("bcp"), accountType = AccountType.SAVINGS),
            DraftAccount("yape", "Yape QA Ajuste", Currency.PEN, listOf("yape"), accountType = AccountType.DIGITAL_WALLET),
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
        merchantCatalog = emptyList(),
    )

    @Test(timeout = 5_000)
    fun longWhitespaceInAnOrdinaryExpenseDoesNotStallSharedExpenseDetection() {
        val phrase = "gaste 25" + " ".repeat(284) + " en taxi"
        assertEquals(300, phrase.length)
        val draft = parser.parse(phrase, context).single()
        assertEquals(2500L, draft.amountMinor)
        assertEquals("transport", draft.categoryId)
    }

    @Test
    fun accountAliasesResolveSingleCandidateOrOfferAlternativesNeverGuessingBlindly() {
        // Unique digital wallet -> selected directly
        val wallet = parser.parse("gaste 18 en taxi con mi billetera digital", context).single()
        assertEquals("yape", wallet.accountId)
        assertTrue(wallet.accountAlternatives.isEmpty())

        // Unique credit card with descriptive color ("mi tarjeta negra") -> selected directly
        val blackCard = parser.parse("compre ropa por 155 con mi tarjeta negra", context).single()
        assertEquals("bfree", blackCard.accountId)

        // Foreign card network ("mi Mastercard") -> NOT guessed to Visa
        val foreign = parser.parse("compre ropa por 155 con mi Mastercard", context).single()
        assertNull(foreign.accountId)
        assertTrue(foreign.accountAlternatives.isEmpty())

        // Multiple savings accounts ("la de ahorros", "mi cuenta sueldo", "mi cuenta principal") -> offered as alternatives
        val savings = parser.parse("pague 42 de luz desde la de ahorros", context).single()
        assertNull(savings.accountId)
        assertEquals(listOf("bcp1", "bcp2"), savings.accountAlternatives)

        val salaryAcc = parser.parse("gaste 68 en supermercado con mi cuenta sueldo", context).single()
        assertNull(salaryAcc.accountId)
        assertEquals(listOf("bcp1", "bcp2"), salaryAcc.accountAlternatives)

        // Single savings account -> selected directly
        val singleBankContext = context.copy(accounts = context.accounts.filterNot { it.id == "bcp2" })
        val singleSavings = parser.parse("pague 42 de luz desde la de ahorros", singleBankContext).single()
        assertEquals("bcp1", singleSavings.accountId)
    }

    @Test
    fun debtPaymentsUseFinanceCategoryAndGeneralIncomesUseAvailableGeneralIncomeCategory() {
        val loanInstallment = parser.parse("pague la cuota 5 del prestamo de 530 con Cuenta BCP", context).single()
        assertEquals("finance", loanInstallment.categoryId)

        val debtCancel = parser.parse("cancele mi deuda con Martin de 200 en efectivo", context).single()
        assertEquals("finance", debtCancel.categoryId)

        val cashback = parser.parse("recibi 24 de cashback hoy en Cuenta BCP", context).single()
        assertEquals(MovementType.INCOME, cashback.type)
        assertEquals("other_income", cashback.categoryId)

        val tipIncome = parser.parse("me dieron 45 de propina hoy en efectivo", context).single()
        assertEquals(MovementType.INCOME, tipIncome.type)
        assertEquals("other_income", tipIncome.categoryId)

        val debtCollected = parser.parse("Sofia me pago 100 de lo que me debia con Yape", context).single()
        assertEquals(MovementType.INCOME, debtCollected.type)
        assertEquals("other_income", debtCollected.categoryId)
    }

    @Test
    fun longNarrativeTailsAreRejectedAsProvisionalMerchants() {
        val story1 = "oye hoy fue un dia super largo porque sali temprano de la oficina para ir a una reunion en San Isidro y despues pase por la farmacia de la esquina donde gaste 47 soles con 50 en pastillas y vitaminas pagando en efectivo antes de regresar a mi casa tranquilo"
        val draft1 = parser.parse(story1, context).single()
        assertEquals(4750L, draft1.amountMinor)
        assertNull(draft1.merchantProvisionalText)

        val story2 = "hoy por la manana antes de entrar a clases pase rapido por una cafeteria del paradero y compre un sandwich con cafe por 21 soles con 50 pagando con Yape QA Ajuste porque no tenia monedas en la billetera y ademas estaba apurado porque ya llegaba tarde!!"
        val draft2 = parser.parse(story2, context).single()
        assertEquals(2150L, draft2.amountMinor)
        assertNull(draft2.merchantProvisionalText)

        val story3 = "ayer por la noche despues de salir del gimnasio camine con unos amigos y compre cena por 34 soles en efectivo porque ya cerraban todo en la avenida"
        val draft3 = parser.parse(story3, context).single()
        assertEquals(3400L, draft3.amountMinor)
        assertEquals("cash", draft3.accountId)
        assertNull(draft3.merchantProvisionalText)
    }

    @Test
    fun draftCorrectionsRejectAdverbialMerchantAndHandleSupermarketAndSaleType() {
        val base = parser.parse("pague 90 en farmacia con mi Visa ayer", context).single()
        val correctedAmt = parser.correct("en realidad fueron 112", base, context)
        assertEquals(11200L, correctedAmt.amountMinor)
        assertNull(correctedAmt.merchantProvisionalText)

        val noCat = parser.parse("pague 118 con Cuenta BCP ayer", context).single()
        val correctedCat = parser.correct("en supermercado", noCat, context)
        assertEquals("supermarket", correctedCat.categoryId)

        val expenseDraft = parser.parse("pague 120 hoy en Cuenta BCP", context).single()
        val correctedType = parser.correct("fue una venta", expenseDraft, context)
        assertEquals(MovementType.INCOME, correctedType.type)
        assertEquals("other_income", correctedType.categoryId)
    }

    @Test
    fun deliveryShippingAndTipCollapseIntoSingleMovement() {
        val withBoth = parser.parse("pedi pizza por 45 soles mas 6 de envio y 4 de propina con mi Visa hoy", context).single()
        assertEquals(5500L, withBoth.amountMinor)
        assertEquals("bfree", withBoth.accountId)

        val withExplicitTotal = parser.parse("pedi pollo a la brasa por 64 mas 8 de delivery y 5 de propina total 77 con Yape", context).single()
        assertEquals(7700L, withExplicitTotal.amountMinor)

        val withDecimals = parser.parse("pedi helado por 33 mas 5.50 de envio y 2.50 de propina con mi Visa", context).single()
        assertEquals(4100L, withDecimals.amountMinor)

        val shippingOnly = parser.parse("pedi hamburguesas por 42 soles mas 6 de envio con mi tarjeta hoy", context).single()
        assertEquals(4800L, shippingOnly.amountMinor)
    }

    @Test
    fun igvDiscountsAndSharedExpensesComputeUserAmount() {
        assertEquals(11800L, parser.parse("pague 100 soles mas IGV en ferreteria con Cuenta BCP hoy", context).single().amountMinor)
        assertEquals(47200L, parser.parse("compre impresora por 400 mas 18% de IGV con mi Visa ayer", context).single().amountMinor)
        assertEquals(8500L, parser.parse("pague 85 soles incluido IGV en restaurante con Yape hoy", context).single().amountMinor)
        assertEquals(35400L, parser.parse("pague 300 soles mas 54 de IGV total 354 en repuestos con Cuenta BCP", context).single().amountMinor)

        assertEquals(8000L, parser.parse("me costo 100 con 20% de descuento en ropa con mi Visa hoy", context).single().amountMinor)
        assertEquals(7200L, parser.parse("pague 80 soles con 10% de descuento en farmacia con Yape hoy", context).single().amountMinor)
        assertEquals(5000L, parser.parse("use cupon de 15 soles en un pedido de 65 en Rappi con mi Visa", context).single().amountMinor)
        assertEquals(12000L, parser.parse("me salio 150 menos 30 soles de descuento en Ripley con mi Visa", context).single().amountMinor)
        assertEquals(7500L, parser.parse("pague 90 con 15 soles de descuento final 75 en supermercado con Yape", context).single().amountMinor)

        assertEquals(4000L, parser.parse("pague 120 de la cena, mi parte fue 40 en efectivo hoy", context).single().amountMinor)
        assertEquals(6000L, parser.parse("dividimos la cuenta de 180 entre 3 en restaurante con Yape hoy", context).single().amountMinor)
        assertEquals(5000L, parser.parse("puse 50 de los 150 del regalo para Juan con Yape hoy", context).single().amountMinor)
        assertEquals(4500L, parser.parse("pagamos mitad y mitad de 90 soles en polleria en efectivo hoy", context).single().amountMinor)
        assertEquals(6000L, parser.parse("el almuerzo grupal fue 300 soles pero solo pague 60 con Yape", context).single().amountMinor)
        assertEquals(5500L, parser.parse("la cena costo 150 y pague solo mi consumo de 55 con Yape", context).single().amountMinor)
    }

    @Test
    fun actionClassificationPrefillAndForeignCurrencyFixes() {
        assertEquals(LocalIntent.COMPRA_EN_CUOTAS, LocalIntentClassifier.classify("saque una bicicleta de 1200 en 12 cuotas con la 4321 y ya pague 2"))
        assertEquals(LocalIntent.PRESUPUESTO, LocalIntentClassifier.classify("limite quincenal de 350 para supermercado"))
        assertEquals(LocalIntent.AMBIGUA, LocalIntentClassifier.classify("compre una tele de 1500 en 6 cuotas y suscribeme a Netflix 35 mensuales"))
        assertEquals(LocalIntent.AMBIGUA, LocalIntentClassifier.classify("pago 45 mensuales de gimnasio y transferi 300 de Cuenta BCP a Efectivo"))

        assertTrue(LocalActionExtractor.hasOtherCurrency("gaste 18000 pesos chilenos en almuerzo en Santiago"))
        assertTrue(LocalActionExtractor.hasOtherCurrency("gaste 3500 yenes en ramen en Tokio ayer"))
        assertTrue(LocalActionExtractor.hasOtherCurrency("pague 140 reales en cena en Sao Paulo"))

        val subAnnual = LocalActionExtractor.extract(
            LocalIntent.SUSCRIPCION,
            "suscripcion anual de Amazon Prime por 189 el 15 de enero con mi Visa",
            context,
            parser,
            Currency.PEN,
        ) as ActionProposal.Subscription
        assertEquals("Amazon prime", subAnnual.merchant?.name)
        assertEquals(LocalDate.of(2027, 1, 15), subAnnual.nextDueDate)

        val subRent = LocalActionExtractor.extract(
            LocalIntent.SUSCRIPCION,
            "cobro 950 cada mes de alquiler el dia 5 en Cuenta BCP",
            context,
            parser,
            Currency.PEN,
        ) as ActionProposal.Subscription
        assertEquals("Alquiler", subRent.merchant?.name)

        val subGym = LocalActionExtractor.extract(
            LocalIntent.SUSCRIPCION,
            "pago 49 mensuales de gimnasio Smart Fit el dia 1 con mi Visa",
            context,
            parser,
            Currency.PEN,
        ) as ActionProposal.Subscription
        assertEquals("Gimnasio smart fit", subGym.merchant?.name)

        val botica = parser.parse("pague 23 en la botica del mercado con Yape hoy", context).single()
        assertEquals("health", botica.categoryId)

        val spanglishCard = parser.parse("compre un hoodie en Zara por 130 con mi card ayer", context).single()
        assertEquals("bfree", spanglishCard.accountId)
    }
}
