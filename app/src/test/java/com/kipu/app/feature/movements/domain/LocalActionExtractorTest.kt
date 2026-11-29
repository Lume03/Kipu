package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalActionExtractorTest {
    private val context = textDraftTestContext.copy(
        today = LocalDate.of(2026, 11, 28),
        accounts = textDraftTestContext.accounts + DraftAccount(
            "yape", "Yape", Currency.PEN, accountType = AccountType.DIGITAL_WALLET,
        ),
    )
    private val parser = LocalRuleParser()

    private fun extract(phrase: String, context: MovementDraftContext = this.context): ActionProposal =
        LocalActionExtractor.extract(
            LocalIntentClassifier.classify(phrase),
            phrase, context, parser, LocalActionExtractor.currency(phrase, context, parser),
        )

    @Test fun `three orders resolve the same transfer`() {
        for (phrase in listOf("Pasé 200 de BCP a Yape", "Pasé de BCP a Yape 200", "Pasé 200 a Yape desde BCP")) {
            assertEquals(phrase, ActionProposal.Transfer(Currency.PEN, 20_000, "bcp", "yape"), extract(phrase))
        }
    }

    @Test fun `installment purchase excludes the calendar day from the principal`() {
        val purchase = extract("Compré una tele en 12 cuotas de 100 el 5 de noviembre con mi Visa")
            as ActionProposal.CreditInstallmentPurchase
        assertEquals(120_000L, purchase.amountMinor)
        assertEquals(LocalDate.of(2026, 11, 5), purchase.date)
    }

    @Test fun `future installment purchases and paid subscriptions cannot become today's expenses`() {
        val expected = ActionProposal.Unsupported(UnsupportedActionReason.FUTURE_DATE)
        assertEquals(expected, extract("Compré una tele en 12 cuotas de 100 el 3 de diciembre con mi Visa"))
        assertEquals(expected, extract("Pagué 80 de Claude el 3 de diciembre y es mensual"))
    }

    @Test fun `missing or repeated accounts leave incomplete transfers`() {
        for ((phrase, origin, destination) in listOf(
            Triple("Transferí 200 a Yape", null, "yape"),
            Triple("Transferí 200 desde BCP", "bcp", null),
            Triple("Pasé 200 de BCP a BCP", "bcp", null),
        )) {
            val transfer = extract(phrase) as ActionProposal.Transfer
            assertEquals(phrase, origin, transfer.originId)
            assertEquals(phrase, destination, transfer.destinationId)
            assertFalse(LocalActionExtractor.isComplete(transfer, phrase))
        }
    }

    @Test fun `a card is selected only when it is unique`() {
        val phrase = "Pagué 800 de mi Visa"
        val transfer = extract(phrase) as ActionProposal.Transfer
        assertEquals(80_000L, transfer.amountMinor)
        assertEquals("visa", transfer.destinationId)
        assertTrue(transfer.destinationIsCard)
        assertNull(transfer.originId)

        val visa2 = DraftAccount("visa2", "Visa BCP", Currency.PEN, isCredit = true, network = "Visa")
        val ambiguous = extract(phrase, context.copy(accounts = context.accounts + visa2)) as ActionProposal.Transfer
        assertNull(ambiguous.destinationId)
    }

    @Test fun `different account currencies keep the origin currency unless a currency is explicit`() {
        val pen = extract("Transferí 200 de BCP a Interbank") as ActionProposal.Transfer
        assertEquals(ActionProposal.Transfer(Currency.PEN, 20_000, "bcp", "usd"), pen)
        val usd = extract("Transferí 200 dólares de BCP a Interbank") as ActionProposal.Transfer
        assertEquals(pen.copy(currency = Currency.USD), usd)
    }

    @Test fun `goal includes literal name amount idea and the end of next July`() {
        assertEquals(
            ActionProposal.Goal(Currency.PEN, 300_000, "Viaje a Cusco", LocalDate.of(2027, 7, 31), "trip"),
            extract("Quiero ahorrar 3000 para un viaje a Cusco en julio"),
        )
    }

    @Test fun `budget recognizes recurring periods and starts December custom range on day one`() {
        val monthly = extract("No quiero gastar más de 600 al mes en comida") as ActionProposal.Budget
        assertEquals(ActionProposal.Budget(Currency.PEN, 60_000, "Alimentación", listOf("food"), BudgetPeriodType.MONTHLY), monthly)
        val weekly = extract("Presupuesto de 150 a la semana para taxi") as ActionProposal.Budget
        assertEquals(ActionProposal.Budget(Currency.PEN, 15_000, "Transporte", listOf("transport"), BudgetPeriodType.WEEKLY), weekly)
        val custom = extract("Presupuesto de 800 para ocio en diciembre") as ActionProposal.Budget
        assertEquals(
            ActionProposal.Budget(Currency.PEN, 80_000, "Ocio y entretenimiento", listOf("leisure"),
                BudgetPeriodType.CUSTOM_RANGE, LocalDate.of(2026, 12, 1)),
            custom,
        )
    }

    @Test fun `the next day 15 is strictly future and the named party stays literal`() {
        val phrase = "Le debo 500 a Juan, le pago el 15"
        for ((day, expected) in listOf(14 to "2026-11-15", 15 to "2026-12-15", 16 to "2026-12-15")) {
            assertEquals(
                ActionProposal.Debt(Currency.PEN, 50_000, DebtObligationType.PAYABLE, "Juan", LocalDate.parse(expected)),
                extract(phrase, context.copy(today = context.today.withDayOfMonth(day))),
            )
        }
        assertEquals(
            ActionProposal.Debt(Currency.PEN, 4500, DebtObligationType.RECEIVABLE, "Ana"),
            extract("Ana me debe 45"),
        )
    }

    @Test fun `loan separates principal installment amount count and frequency`() {
        for ((label, frequency) in listOf(
            "" to LoanFrequency.MONTHLY, " quincenales" to LoanFrequency.EVERY_TWO_WEEKS, " semanales" to LoanFrequency.WEEKLY,
        )) {
            val loan = extract("El banco me prestó 5000 en 12 cuotas${label} de 480") as ActionProposal.Debt
            assertEquals(
                ActionProposal.Debt(Currency.PEN, 500_000, DebtObligationType.PAYABLE, "Banco",
                    installments = ActionProposal.Installments(12, 48_000, frequency = frequency)),
                loan,
            )
        }
    }

    @Test fun `subscriptions separate the service amount and cadence without treating the day as money`() {
        for (case in subscriptionPhraseCases) {
            val proposal = extract(case.phrase) as ActionProposal.Subscription
            assertEquals(case.phrase, case.service, proposal.merchant?.name?.lowercase())
            assertEquals(case.phrase, case.amount, proposal.amountMinor)
            assertEquals(case.phrase, case.cadence, proposal.cadence)
            assertEquals(case.phrase, case.nextDueDate, proposal.nextDueDate)
            assertEquals(case.phrase, case.approximate, proposal.approximate)
            assertEquals(case.phrase, case.income, proposal.income)
            assertEquals(case.phrase, case.accountId, proposal.accountId)
        }
    }

    @Test fun `a paid subscription preserves the expense date and never treats a one-off as a recurring draft`() {
        val phrase = "Pagué 80 de Claude ayer y es mensual con mi BCP"
        val result = extract(phrase) as ActionProposal.Subscription
        assertEquals(LocalDate.of(2026, 11, 27), result.paidOn)
        assertEquals(8_000L, result.amountMinor)
        assertEquals("Claude", result.merchant?.name)
        assertEquals("bcp", result.accountId)
        assertEquals(SubscriptionFrequency.MONTHLY, result.cadence?.frequency)
        val dated = extract("Pagué 80 de Claude el 15 y es mensual") as ActionProposal.Subscription
        assertEquals(LocalDate.of(2026, 11, 15), dated.paidOn)
        assertEquals(8_000L, dated.amountMinor)
        assertEquals("Claude", dated.merchant?.name)
        for (oneOff in listOf("Gasté 45 en Netflix", "Pagué 80 de Claude hoy")) {
            assertEquals(LocalIntent.MOVIMIENTOS, LocalIntentClassifier.classify(oneOff))
            assertEquals(MovementType.EXPENSE, parser.parse(oneOff, context).single().type)
        }
    }

    @Test fun `subscription uses the merchant catalog or asks about a unique phonetic match`() {
        val netflix = com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry(
            id = com.kipu.app.feature.categories.domain.model.MerchantId("netflix"),
            name = "Netflix", normalizedName = "netflix", domain = "netflix.com",
            defaultCategoryId = com.kipu.app.feature.categories.domain.model.CategoryId("leisure"),
        )
        val catalog = context.copy(merchantCatalog = listOf(netflix), resolveMerchant = { text, _ ->
            DraftMerchant("netflix", "Netflix", "leisure").takeIf { text.equals("Netflix", ignoreCase = true) }
        })
        val exact = extract("Pago Netflix 45 cada mes", catalog) as ActionProposal.Subscription
        assertEquals("netflix", exact.merchant?.id)
        assertEquals("leisure", exact.categoryId)
        val approximate = extract("Pago Netfliz 45 cada mes", catalog) as ActionProposal.Subscription
        assertNull(approximate.merchant?.id)
        assertEquals("Netflix", approximate.merchantSuggestion?.name)
    }

    @Test fun `credit installments use the explicit total or multiply a stated price per installment`() {
        for (case in creditPhraseCases) {
            val purchase = extract(case.phrase) as ActionProposal.CreditInstallmentPurchase
            assertEquals(case.phrase, case.total, purchase.amountMinor)
            assertEquals(case.phrase, case.count, purchase.installments)
            assertEquals(case.phrase, case.cardId, purchase.cardId)
            assertEquals(case.phrase, case.interestFree, purchase.interestFree)
        }
        val debit = extract("Compré una tele de 1200 en 12 cuotas con mi BCP") as ActionProposal.CreditInstallmentPurchase
        assertEquals("Ahorros BCP", debit.nonCreditAccount)
        assertNull(debit.cardId)
        val rate = extract("Compré una tele en 12 cuotas de 100 con mi Visa TEA 22,5% ayer") as ActionProposal.CreditInstallmentPurchase
        assertEquals("22.5", rate.teaPercentText)
        assertEquals(context.today.minusDays(1), rate.date)
        assertNull(rate.amountMinor)
        assertEquals("visa", rate.cardId)
    }
}

internal data class SubscriptionPhraseCase(
    val phrase: String,
    val service: String,
    val amount: Long,
    val cadence: SubscriptionCadence,
    val nextDueDate: LocalDate? = null,
    val approximate: Boolean = false,
    val income: Boolean = false,
    val accountId: String? = null,
)

internal val subscriptionPhraseCases = listOf(
    SubscriptionPhraseCase("Tengo Claude y pago 80 soles aproximadamente, sería cada 28", "claude", 8_000,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 28), LocalDate.of(2026, 11, 28), approximate = true),
    SubscriptionPhraseCase("Tengo Claude y pago 80 soles cada 28", "claude", 8_000,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 28), LocalDate.of(2026, 11, 28)),
    SubscriptionPhraseCase("Pago Netflix 45 cada mes", "netflix", 4_500, SubscriptionCadence(SubscriptionFrequency.MONTHLY)),
    SubscriptionPhraseCase("Pago Netflix 45 cada mes con mi Visa", "netflix", 4_500,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY), accountId = "visa"),
    SubscriptionPhraseCase("Mi suscripción de Spotify es 22 al mes", "spotify", 2_200, SubscriptionCadence(SubscriptionFrequency.MONTHLY)),
    SubscriptionPhraseCase("Me cobran 80 de ChatGPT cada 28 días", "chatgpt", 8_000, SubscriptionCadence(SubscriptionFrequency.DAYS, 28)),
    SubscriptionPhraseCase("El gimnasio 120 mensual", "gimnasio", 12_000, SubscriptionCadence(SubscriptionFrequency.MONTHLY)),
    SubscriptionPhraseCase("Pago el alquiler 1500 el 5 de cada mes", "alquiler", 150_000,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 5), LocalDate.of(2026, 12, 5)),
    SubscriptionPhraseCase("Cada semana pago 30 de limpieza", "limpieza", 3_000, SubscriptionCadence(SubscriptionFrequency.WEEKLY)),
    SubscriptionPhraseCase("Pago anual de Amazon Prime 150", "amazon prime", 15_000, SubscriptionCadence(SubscriptionFrequency.ANNUALLY)),
    SubscriptionPhraseCase("Me pagan 3000 de sueldo cada 30", "sueldo", 300_000,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 30), LocalDate.of(2026, 11, 30), income = true),
    SubscriptionPhraseCase("Me pagan 3000 de sueldo cada 30 en mi cuenta BCP", "sueldo", 300_000,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 30), LocalDate.of(2026, 11, 30), income = true, accountId = "bcp"),
    SubscriptionPhraseCase("Pago Netflix 45 cada 15 días", "netflix", 4_500, SubscriptionCadence(SubscriptionFrequency.DAYS, 15)),
    SubscriptionPhraseCase("Pago Netflix 45 quincenal", "netflix", 4_500, SubscriptionCadence(SubscriptionFrequency.DAYS, 15)),
    SubscriptionPhraseCase("Pago Netflix 45 cada 2 meses", "netflix", 4_500, SubscriptionCadence(SubscriptionFrequency.MONTHS, 2)),
    SubscriptionPhraseCase("Pago Netflix 45 el 28", "netflix", 4_500,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 28), LocalDate.of(2026, 11, 28)),
    SubscriptionPhraseCase("Pago Netflix 45 los 28", "netflix", 4_500,
        SubscriptionCadence(SubscriptionFrequency.MONTHLY, dayOfMonth = 28), LocalDate.of(2026, 11, 28)),
)

internal data class CreditPhraseCase(
    val phrase: String, val total: Long?, val count: Int, val cardId: String?, val interestFree: Boolean = false,
)

internal val creditPhraseCases = listOf(
    CreditPhraseCase("Compré una tele en 12 cuotas de 100 con mi Visa", 120_000, 12, "visa"),
    CreditPhraseCase("Compré una laptop de 3600 en 6 cuotas sin intereses", 360_000, 6, null, interestFree = true),
    CreditPhraseCase("Compré zapatillas en 3 cuotas con mi Visa por 300", 30_000, 3, "visa"),
    CreditPhraseCase("Compré zapatillas en 3 cuotas", null, 3, null),
)
