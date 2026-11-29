package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceTextBatteryRound5Test {
    private val parser = LocalRuleParser()
    private val today = LocalDate.of(2026, 11, 29)
    private val context = MovementDraftContext(
        today = today,
        categories = listOf(
            DraftCategory("food", "Alimentación", MovementType.EXPENSE),
            DraftCategory("transport", "Transporte", MovementType.EXPENSE),
            DraftCategory("health", "Salud", MovementType.EXPENSE),
            DraftCategory("pets", "Mascotas", MovementType.EXPENSE),
            DraftCategory("education", "Educación", MovementType.EXPENSE),
            DraftCategory("supermarket", "Supermercados", MovementType.EXPENSE),
            DraftCategory("home", "Hogar", MovementType.EXPENSE),
            DraftCategory("shopping", "Compras", MovementType.EXPENSE),
            DraftCategory("leisure", "Ocio y entretenimiento", MovementType.EXPENSE),
            DraftCategory("taxes", "Impuestos y tasas", MovementType.EXPENSE),
            DraftCategory("donations", "Donaciones", MovementType.EXPENSE),
            DraftCategory("finance", "Finanzas y seguros", MovementType.EXPENSE),
            DraftCategory("salary", "Sueldo", MovementType.INCOME),
            DraftCategory("freelance", "Freelance", MovementType.INCOME),
            DraftCategory("other_income", "Otros ingresos", MovementType.INCOME),
        ),
        accounts = listOf(
            DraftAccount("bcp1", "Cuenta BCP", Currency.PEN, listOf("bcp"), accountType = AccountType.SAVINGS),
            DraftAccount("yape", "Yape QA Ajuste", Currency.PEN, listOf("yape"), accountType = AccountType.DIGITAL_WALLET),
            DraftAccount("cash", "Efectivo", Currency.PEN, listOf("efectivo", "cash", "sencillo"), accountType = AccountType.CASH),
            DraftAccount(
                "bfree",
                "Bfree Visa",
                Currency.PEN,
                listOf("bfree", "visa", "bfree visa"),
                isCredit = true,
                issuer = "BBVA",
                network = "Visa",
                lastFour = "4321",
                accountType = AccountType.CREDIT_LIABILITY,
            ),
        ),
        merchantCatalog = emptyList(),
    )

    @Test
    fun consolidatedLexiconRejectsCommonNounsAsMerchantsEvenInLowercaseVoice() {
        for (phrase in listOf(
            "gaste 45 en ropa con yape",
            "pague 30 en chifa en efectivo",
            "gaste 25 en turron ayer",
            "pague 80 en paseo con efectivo",
            "gaste 120 en viaje con mi visa",
            "pague 15 en la nube con mi visa",
            "pague 40 en regalos en efectivo",
        )) {
            val draft = parser.parse(phrase, context).single()
            assertNull("Unexpected provisional merchant for '$phrase'", draft.merchantProvisionalText)
        }

        val pizzaShare = parser.parse("la pizza costo 96 entre 4 amigos pague mi parte de 24 con Yape", context).single()
        assertEquals(2400L, pizzaShare.amountMinor)
        assertNull(pizzaShare.merchantProvisionalText)

        val giftShare = parser.parse("el regalo salio 160 entre dos puse 80 con Yape hoy", context).single()
        assertEquals(8000L, giftShare.amountMinor)
        assertNull(giftShare.merchantProvisionalText)
    }

    @Test
    fun ambiguousNumbersAndQuantitiesDoNotOverrideMoneyAmount() {
        assertEquals(1800L, parser.parse("compre 2x1 de helado por 18 soles en efectivo", context).single().amountMinor)
        assertEquals(1000L, parser.parse("compre 3 por 10 soles en empanadas en efectivo", context).single().amountMinor)
        assertEquals(2500L, parser.parse("pague 25 en el combo 2 con Yape", context).single().amountMinor)
        assertEquals(4200L, parser.parse("pague 42 soles en la mesa 5 en efectivo", context).single().amountMinor)
        assertEquals(150L, parser.parse("pague 1.50 en la linea 1 del metro en efectivo", context).single().amountMinor)
        assertEquals(250L, parser.parse("pague 2.50 en la ruta 73 en efectivo", context).single().amountMinor)
        assertEquals(6400L, parser.parse("eche 4 galones de gasolina por 64 soles con mi Visa", context).single().amountMinor)
        assertEquals(3000L, parser.parse("pague 30 soles en el piso 3 del estacionamiento con Yape", context).single().amountMinor)
    }

    @Test
    fun stuttersAndMixedIncomeExpensePhrasesResolveCleanly() {
        val stutter1 = parser.parse("taxi taxi 12 en efectivo", context).single()
        assertEquals(1200L, stutter1.amountMinor)
        assertEquals("transport", stutter1.categoryId)

        val stutter2 = parser.parse("gaste gaste 20 en almuerzo con Yape", context).single()
        assertEquals(2000L, stutter2.amountMinor)
        assertEquals("food", stutter2.categoryId)

        val mixed = parser.parse("me pagaron 500 en Cuenta BCP y gaste 50 en el taxi en efectivo", context)
        assertEquals(2, mixed.size)
        assertEquals(MovementType.INCOME, mixed[0].type)
        assertEquals(50000L, mixed[0].amountMinor)
        assertEquals(MovementType.EXPENSE, mixed[1].type)
        assertEquals(5000L, mixed[1].amountMinor)
        assertEquals("transport", mixed[1].categoryId)
    }

    @Test
    fun nicheCategoriesResolveFromConsolidatedLexicon() {
        assertEquals("pets", parser.parse("pague 95 en la veterinaria para mi perro con Yape", context).single().categoryId)
        assertEquals("health", parser.parse("pague 180 en el dentista por limpieza dental con mi Visa", context).single().categoryId)
        assertEquals("education", parser.parse("pague 350 de pension escolar del colegio con Cuenta BCP", context).single().categoryId)
        assertEquals("taxes", parser.parse("pague 140 de impuesto predial con Cuenta BCP", context).single().categoryId)
        assertEquals("taxes", parser.parse("pague 35 en reniec por tramite de dni con Yape", context).single().categoryId)
        assertEquals("donations", parser.parse("hice una donacion de 50 soles con Yape", context).single().categoryId)
        assertEquals("transport", parser.parse("pague 14 de peaje con efectivo hoy", context).single().categoryId)
        assertEquals("transport", parser.parse("pague 12 de estacionamiento en efectivo hoy", context).single().categoryId)
    }

    @Test
    fun round5RealWorldFindingsRemainFixed() {
        // Past-tense payments with attributive cadence adjectives remain movements, not subscriptions
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("gaste 78 en el mercado semanal en efectivo hoy"))
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("pague 165 de arbitrios trimestrales con Cuenta BCP"))
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("pague 410 de declaracion mensual SUNAT con Cuenta BCP"))
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("pague 180 de movilidad escolar mensual con Yape hoy"))
        assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify("pague 64 de licencia mensual de Adobe con mi Visa ayer"))

        // Explicit past-tense recurrence remains SUSCRIPCION
        assertEquals(LocalIntent.SUSCRIPCION, LocalIntentClassifier.classify("pague 80 de Claude hoy y es mensual"))

        // "linea 1 del metro" maps to transport, not supermarket Metro
        val metroTransit = parser.parse("pague 1.50 en la linea 1 del metro en efectivo hoy", context).single()
        assertEquals(150L, metroTransit.amountMinor)
        assertEquals("transport", metroTransit.categoryId)
        assertNull(metroTransit.merchantId)

        // Product descriptors, gerunds, destinations, and texting clauses never leak as merchants
        for (phrase in listOf(
            "compre un cuaderno cuadriculado por 8.50 en efectivo hoy",
            "gaste 16 soles en cafe americano a media tarde con mi Visa",
            "gaste 115 en polos y buzo escolar para los chicos con mi Visa",
            "gaste 23 en cafe trabajando fuera con mi laptop con Yape",
            "compre un regalo de cumpleanos por 85 con mi Visa hoy",
            "pague 3.50 de corredor azul de regreso a casa en efectivo",
            "pague 160 en el dentista por limpieza dental con mi Visa hoy",
            "gaste 64 en flores para aniversario con Yape hoy",
            "pague 38 en polleria q estaba cerca con Yape",
        )) {
            val draft = parser.parse(phrase, context).single()
            assertNull("Unexpected provisional merchant for '$phrase'", draft.merchantProvisionalText)
        }

        // Earliest category cue: "taxi al seguro medico" is transport, not health
        assertEquals("transport", parser.parse("pague 16 de taxi al seguro medico en efectivo hoy", context).single().categoryId)

        // Spelling & texting abbreviations in actions
        assertEquals(LocalIntent.TRANSFERENCIA, LocalIntentClassifier.classify("ise una transferencia de 140 de Cuenta BCP a Yape"))
        val debt = LocalActionExtractor.extract(
            LocalIntent.DEUDA,
            "le preste 110 a Mario xq no tenia efectivo",
            context,
            parser,
            Currency.PEN,
        ) as ActionProposal.Debt
        assertEquals("Mario", debt.counterparty)
    }
}
