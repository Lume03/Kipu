package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private val today = LocalDate.of(2026, 11, 20)
private val parser = LocalRuleParser()

internal val textDraftTestContext = MovementDraftContext(
    today = today,
    categories = listOf(
        DraftCategory("food", "Alimentación", MovementType.EXPENSE),
        DraftCategory("transport", "Transporte", MovementType.EXPENSE),
        DraftCategory("home", "Hogar", MovementType.EXPENSE),
        DraftCategory("health", "Salud", MovementType.EXPENSE),
        DraftCategory("leisure", "Ocio y entretenimiento", MovementType.EXPENSE),
        DraftCategory("salary", "Sueldo", MovementType.INCOME),
        DraftCategory("freelance", "Freelance", MovementType.INCOME),
        DraftCategory("classes", "Clases de cajón", MovementType.EXPENSE),
    ),
    accounts = listOf(
        DraftAccount("cash", "Efectivo", Currency.PEN, listOf("cash")),
        DraftAccount("bcp", "Ahorros BCP", Currency.PEN, listOf("BCP")),
        DraftAccount("visa", "Visa BBVA", Currency.PEN, listOf("Visa", "tarjeta 1234"), isCredit = true),
        DraftAccount("usd", "Dólares Interbank", Currency.USD, listOf("Interbank")),
    ),
    resolveMerchant = { text, _ ->
        if (text.contains("Pollito Azul")) DraftMerchant("merchant", "Pollito Azul", "food") else null
    },
)

@RunWith(Parameterized::class)
class LocalRuleParserTest(private val phrase: String, private val expected: Expected) {
    data class Expected(
        val amount: Long?,
        val category: String?,
        val account: String? = null,
        val daysAgo: Long = 0,
        val type: MovementType = MovementType.EXPENSE,
    )

    @Test
    fun recognizesPhrase() {
        val draft = parser.parse(phrase, textDraftTestContext).single()
        assertEquals(expected.amount, draft.amountMinor)
        assertEquals(expected.category, draft.categoryId)
        assertEquals(expected.account, draft.accountId)
        assertEquals(today.minusDays(expected.daysAgo), draft.date)
        assertEquals(expected.type, draft.type)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{index}: {0}")
        fun phrases() = listOf(
            case("Gasté 35 soles en almuerzo con la tarjeta BCP ayer", 3500, "food", "bcp", 1),
            case("Pagué el taxi", null, "transport"),
            case("50 en Tambo", 5000, null),
            case("Me pagaron 1200 de freelance en BCP", 120000, "freelance", "bcp", type = MovementType.INCOME),
            case("Me depositaron 1.200,50 de sueldo en BCP", 120050, "salary", "bcp", type = MovementType.INCOME),
            case("Me abonaron 1,200.50 de salario en BCP", 120050, "salary", "bcp", type = MovementType.INCOME),
            case("Recibí mi quincena de 1000 en BCP anteayer", 100000, "salary", "bcp", 2, MovementType.INCOME),
            case("Cobré 300 por proyecto con efectivo", 30000, "freelance", "cash", type = MovementType.INCOME),
            case("Recibí 450,25 de honorarios en BCP anoche", 45025, "freelance", "bcp", 1, MovementType.INCOME),
            case("Gasté 10 lucas en taxi", 1000, "transport"),
            case("Taxi 8,50 anoche con efectivo", 850, "transport", "cash", 1),
            case("Bus S/2.50 hoy", 250, "transport"),
            case("La combi me costó S/ 1,50", 150, "transport"),
            case("Corredor 4 soles", 400, "transport"),
            case("Pasaje 3.5 en efectivo", 350, "transport", "cash"),
            case("Uber 20 con Visa", 2000, "transport", "visa"),
            case("Mototaxi dos soles", 200, "transport"),
            case("Pagué veinte lucas de gasolina", 2000, "transport"),
            case("Café 12,50 con Visa ayer", 1250, "food", "visa", 1),
            case("Menú de 15 soles", 1500, "food"),
            case("Cené, gasté 18 en comida", 1800, "food"),
            case("Pagué 19.90 de pollo", 1990, "food"),
            case("Desayuno 7 soles esta mañana", 700, "food"),
            case("Restaurante 56 con la tarjeta 1234", 5600, "food", "visa"),
            case("Con la tarjeta 1234 gasté 56 en restaurante", 5600, "food", "visa"),
            case("Almuerzo antes de ayer por 14 en efectivo", 1400, "food", "cash", 2),
            case("Compré en el supermercado por 86.40 hoy", 8640, "home"),
            case("Mercado quince soles", 1500, "home"),
            case("Pagué 55 de luz con BCP", 5500, "home", "bcp"),
            case("El agua salió 32.60", 3260, "home"),
            case("Alquiler 900,00 desde BCP", 90000, "home", "bcp"),
            case("Internet 79,9 y nada más", 7990, "home"),
            case("Renta 1,000.00", 100000, "home"),
            case("Farmacia 23,90 con Visa", 2390, "health", "visa"),
            case("Consulta 60 con Ahorros BCP", 6000, "health", "bcp"),
            case("Compré medicina por 9 soles", 900, "health"),
            case("Doctor 100 ayer", 10000, "health", daysAgo = 1),
            case("Cine 24,50 con Visa", 2450, "leisure", "visa"),
            case("Netflix 25 con BCP", 2500, "leisure", "bcp"),
            case("Spotify 7 dólares desde Interbank", 700, "leisure", "usd"),
            case("Concierto 100 soles con Interbank", 10000, "leisure"),
            case("Clases de cajon 35 cash", 3500, "classes", "cash"),
            case("28 en Pollito Azul", 2800, "food"),
            case("Compré el almuerzo", null, "food"),
            case("Farmacia 1,234", null, "health"),
            case("Taxi -12", null, "transport"),
        )

        private fun case(
            text: String, amount: Long?, category: String?, account: String? = null, daysAgo: Long = 0,
            type: MovementType = MovementType.EXPENSE,
        ) = arrayOf(text, Expected(amount, category, account, daysAgo, type))
    }
}

class LocalRuleParserDraftTest {
    @Test
    fun separatesTwoMovementsWithoutSplittingDecimalCommas() {
        val drafts = parser.parse("Taxi 12,50 y almuerzo 28", textDraftTestContext)
        assertEquals(listOf(1250L, 2800L), drafts.map { it.amountMinor })
        assertEquals(listOf("transport", "food"), drafts.map { it.categoryId })
    }

    @Test
    fun onlyChangesWhatWasCorrected() {
        val draft = parser.parse("Gasté 35 en almuerzo con BCP ayer", textDraftTestContext).single()
        assertEquals(draft.copy(amountMinor = 4500), parser.correct("fueron 45", draft, textDraftTestContext))
        assertEquals(draft.copy(accountId = "visa"), parser.correct("con Visa", draft, textDraftTestContext))
        assertEquals(draft.copy(note = "Almuerzo del 24"), parser.correct("nota Almuerzo del 24", draft, textDraftTestContext))
        assertEquals(draft.copy(date = today.minusDays(2)), parser.correct("anteayer", draft, textDraftTestContext))
    }

    @Test
    fun alternativesNeverUseAnUnavailableCategory() {
        val context = textDraftTestContext
        val draft = parser.parse("50 en Tambo", context).single()
        assertEquals(listOf("food", "home"), draft.categoryAlternatives)
        assertEquals(DraftStatus.REVIEW, draft.status(DraftField.CATEGORY))
        val missing = parser.parse("50 en Tambo", context.copy(categories = emptyList())).single()
        assertNull(missing.categoryId)
        assertEquals(DraftStatus.MISSING, missing.status(DraftField.CATEGORY))
    }

    @Test
    fun reusedMerchantSuggestionKeepsCatalogId() {
        val draft = parser.parse("28 en Pollito Azul", textDraftTestContext).single()
        assertEquals("merchant", draft.merchantId)
        assertEquals("Pollito Azul", draft.note)
    }
}
