package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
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
}
