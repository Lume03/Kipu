package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextBatteryRound2Test {
    private val parser = LocalRuleParser()
    private val today = LocalDate.of(2026, 11, 28)
    private val context = textDraftTestContext.copy(
        today = today,
        accounts = textDraftTestContext.accounts + listOf(
            DraftAccount("yape", "Yape", Currency.PEN, accountType = AccountType.DIGITAL_WALLET),
            DraftAccount("bfree", "Bfree Visa", Currency.PEN, isCredit = true, network = "Visa", lastFour = "4321"),
        ),
    )

    private fun extract(phrase: String): ActionProposal {
        val joined = parser.joinSpokenNumbers(phrase)
        val intent = LocalIntentClassifier.classify(joined)
        return if (intent == LocalIntent.MOVIMIENTOS) {
            ActionProposal.Movements(parser.parse(phrase, context))
        } else {
            LocalActionExtractor.extract(intent, phrase, context, parser, LocalActionExtractor.currency(phrase, context, parser))
        }
    }

    @Test
    fun culinaryAndTimeOfDayPhrasesNeverBecomeFakeMerchants() {
        val brasa = parser.parse("gaste 25 en un cuarto de pollo a la brasa hoy", context).single()
        assertEquals(2500L, brasa.amountMinor)
        assertNull(brasa.merchantProvisionalText)
        assertNull(brasa.merchantSuggestion)

        val domicilio = parser.parse("gaste 42 en pizza a domicilio anoche", context).single()
        assertEquals(4200L, domicilio.amountMinor)
        assertNull(domicilio.merchantProvisionalText)

        val cine = parser.parse("oye ayer en la noche fui al cine y gaste como 45 lucas con mi visa", context).single()
        assertEquals(4500L, cine.amountMinor)
        assertEquals("leisure", cine.categoryId)
        assertNull(cine.merchantProvisionalText)

        val taxi = parser.parse("gaste S/45 en taxi al aeropuerto ayer", context).single()
        assertEquals(4500L, taxi.amountMinor)
        assertEquals("transport", taxi.categoryId)
        assertNull(taxi.merchantProvisionalText)

        val chifa = parser.parse("gaste treinta y ocho en chifa ayer sin recibo", context).single()
        assertEquals(3800L, chifa.amountMinor)
        assertEquals("food", chifa.categoryId)
        assertNull(chifa.merchantProvisionalText)
    }

    @Test
    fun spokenCentsAndHundredsParseAccurately() {
        assertEquals(4590L, parser.parse("pague cuarenta y cinco con noventa en almuerzo", context).single().amountMinor)
        assertEquals(4550L, parser.parse("pague 45 soles con 50 en almuerzo", context).single().amountMinor)
        assertEquals(250L, parser.parse("pague dos lucas cincuenta de pasaje en combi", context).single().amountMinor)
        assertEquals(350L, parser.parse("gaste tres soles cincuenta en desayuno", context).single().amountMinor)
        assertEquals(125000L, parser.parse("pague mil doscientos cincuenta de alquiler desde BCP", context).single().amountMinor)
    }

    @Test
    fun subscriptionsSupportBimonthlyApproximateAndVerbRecibo() {
        val sedapal = extract("recibo de Sedapal cerca de 68 soles mensual") as ActionProposal.Subscription
        assertTrue(sedapal.approximate)
        assertEquals(6800L, sedapal.amountMinor)

        val bimestral = extract("seguro de salud 420 bimestral") as ActionProposal.Subscription
        assertEquals(SubscriptionCadence(SubscriptionFrequency.MONTHS, 2), bimestral.cadence)

        val ingreso = extract("recibo 500 de pension todos los meses en BCP") as ActionProposal.Subscription
        assertTrue(ingreso.income)
        assertEquals("bcp", ingreso.accountId)
        assertEquals("Pension", ingreso.merchant?.name)
    }

    @Test
    fun creditInstallmentsRecognizeSingularSinInteresAndCleanNotes() {
        val singular = extract("saque un celular Motorola de 1400 en 10 cuotas sin interes con tarjeta terminada en 4321") as ActionProposal.CreditInstallmentPurchase
        assertTrue(singular.interestFree)
        assertEquals(140000L, singular.amountMinor)
        assertEquals("bfree", singular.cardId)

        val colchon = extract("compre un colchon en 12 cuotas de 180 con tasa efectiva anual de 32%") as ActionProposal.CreditInstallmentPurchase
        assertEquals("32", colchon.teaPercentText)
        assertEquals("Colchon", colchon.note)
    }

    @Test
    fun cardPaymentsHandleBankNameMinimumAndLastFourWithoutConfusingAmount() {
        val bfree = extract("pague 550 de mi Bfree Visa desde BCP") as ActionProposal.Transfer
        assertEquals(55000L, bfree.amountMinor)
        assertEquals("bcp", bfree.originId)
        assertEquals("bfree", bfree.destinationId)
        assertTrue(bfree.destinationIsCard)

        val minimo = extract("pague el minimo de mi Bfree Visa 120 desde BCP") as ActionProposal.Transfer
        assertEquals(12000L, minimo.amountMinor)
        assertEquals("bfree", minimo.destinationId)

        val estado = extract("pague todo mi estado de cuenta de la 4321 desde BCP") as ActionProposal.Transfer
        assertNull(estado.amountMinor)
        assertEquals("bcp", estado.originId)
        assertEquals("bfree", estado.destinationId)

        val cashCard = extract("pague la tarjeta 4321 por 240 en efectivo") as ActionProposal.Transfer
        assertEquals(24000L, cashCard.amountMinor)
        assertEquals("cash", cashCard.originId)
        assertEquals("bfree", cashCard.destinationId)
    }

    @Test
    fun goalsIgnoreModelVersionNumbersAndCleanTrailingClauses() {
        val ps5 = extract("quiero ahorrar para un playstation 5") as ActionProposal.Goal
        assertNull(ps5.amountMinor)
        assertEquals("Playstation 5", ps5.name)

        val concierto = extract("ahorrar 700 para un concierto en febrero") as ActionProposal.Goal
        assertEquals(70000L, concierto.amountMinor)
        assertEquals(LocalDate.of(2027, 2, 28), concierto.deadline)

        val fondo = extract("fondo de emergencia de 8000 en BCP") as ActionProposal.Goal
        assertEquals("bcp", fondo.accountId)
    }

    @Test
    fun budgetsSupportDailyBiweeklyAndRangeStartDay() {
        val diario = extract("no gastar mas de 40 al dia en comida") as ActionProposal.Budget
        assertEquals(BudgetPeriodType.DAILY, diario.period)
        assertEquals(4000L, diario.amountMinor)

        val quincenal = extract("presupuesto quincenal de 350 para comida") as ActionProposal.Budget
        assertEquals(BudgetPeriodType.BIWEEKLY, quincenal.period)

        val tope = extract("tope mensual de 180 en comida") as ActionProposal.Budget
        assertEquals(BudgetPeriodType.MONTHLY, tope.period)

        val range = extract("presupuesto de 1500 del 1 al 15 de diciembre") as ActionProposal.Budget
        assertEquals(LocalDate.of(2026, 12, 1), range.start)
    }

    @Test
    fun debtsCleanCounterpartyAndRejectAmortizationFalsePositives() {
        val mateo = extract("le debo 350 a Mateo y le pago el 20") as ActionProposal.Debt
        assertEquals("Mateo", mateo.counterparty)
        assertEquals(LocalDate.of(2026, 12, 20), mateo.dueDate)

        val chanchita = extract("me deben 260 de una chanchita del sabado") as ActionProposal.Debt
        assertNull(chanchita.counterparty)
        assertEquals(DebtObligationType.RECEIVABLE, chanchita.direction)

        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("amortice 500 del prestamo del banco desde BCP"))
        val cena = extract("puse 140 por Ricardo en la cena y me lo debe") as ActionProposal.Debt
        assertNull(cena.counterparty)
        assertEquals(DebtObligationType.RECEIVABLE, cena.direction)
    }

    @Test
    fun questionsNegationsAndExistingEntityMutationsAreRejectedLocally() {
        assertTrue(parser.parse("cuando vence mi tarjeta Bfree Visa", context).isEmpty())
        assertTrue(parser.parse("cual es mi saldo en efectivo", context).isEmpty())
        assertTrue(parser.parse("no pague ni un sol hoy", context).isEmpty())
        assertTrue(LocalIntentClassifier.isExistingEntityMutation("sube mi presupuesto de comida a 800"))
        assertTrue(LocalIntentClassifier.isExistingEntityMutation("elimina mi suscripcion de Netflix"))
        assertTrue(LocalIntentClassifier.isExistingEntityMutation("puse 200 en mi fondo de emergencia"))
    }
}
