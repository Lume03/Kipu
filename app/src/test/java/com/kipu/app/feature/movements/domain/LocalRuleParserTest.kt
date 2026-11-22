package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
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
        DraftAccount("cash", "Efectivo", Currency.PEN, accountType = AccountType.CASH),
        DraftAccount("bcp", "Ahorros BCP", Currency.PEN, listOf("BCP"), accountType = AccountType.SAVINGS),
        DraftAccount("visa", "Visa BBVA", Currency.PEN, isCredit = true, issuer = "BBVA", network = "Visa", lastFour = "1234"),
        DraftAccount("usd", "Dólares Interbank", Currency.USD, listOf("Interbank"), accountType = AccountType.BANK),
    ),
    resolveMerchant = { text, _ ->
        if (text.contains("Pollito Azul")) DraftMerchant("merchant", "Pollito Azul", "food") else null
    },
)

private val qore = DraftAccount(
    "qore", "Tarjeta viajera", Currency.PEN, listOf("Visa Qore", "Visa Oro Qore"), isCredit = true,
    issuer = "BCP", network = "Visa", lastFour = "0771",
)
private val yape = DraftAccount("yape", "Mi Yape BCP", Currency.PEN, listOf("Yape"), accountType = AccountType.DIGITAL_WALLET)
private val plin = DraftAccount("plin", "Billetera familiar", Currency.PEN, listOf("Plin"), accountType = AccountType.DIGITAL_WALLET)
private val multipleAccounts = textDraftTestContext.accounts + listOf(qore, yape, plin)

@RunWith(Parameterized::class)
class LocalRuleParserTest(private val phrase: String, private val expected: Expected) {
    data class Expected(
        val amount: Long?,
        val category: String?,
        val account: String? = null,
        val daysAgo: Long = 0,
        val type: MovementType = MovementType.EXPENSE,
        val accounts: List<DraftAccount>? = null,
        val alternatives: List<String> = emptyList(),
    )

    @Test
    fun recognizesPhrase() {
        val context = expected.accounts?.let { textDraftTestContext.copy(accounts = it) } ?: textDraftTestContext
        val draft = parser.parse(phrase, context).single()
        assertEquals(expected.amount, draft.amountMinor)
        assertEquals(expected.category, draft.categoryId)
        assertEquals(expected.account, draft.accountId)
        assertEquals(expected.alternatives, draft.accountAlternatives)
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
            // Dictation writes "treinta y cinco" as "30 y 5": one amount, not two movements.
            case("gasté 30 y 5 soles en almuerzo con efectivo", 3500, "food", "cash"),
            case("Taxi 20 y 5 ayer", 2500, "transport", daysAgo = 1),
            case("fueron 90 y 9 en el mercado", 9900, "home"),
            case("Taxi 12 con tarjeta de crédito", 1200, "transport", "visa"),
            case("Taxi 12 con la tarjeta", 1200, "transport", "visa"),
            case("Con la tarjeta pagué 12 en taxi", 1200, "transport", "visa"),
            case("Taxi 12 con crédito ayer.", 1200, "transport", "visa", 1),
            case("Taxi 12 con crédito ayer", 1200, "transport", "visa", 1),
            accountCase("Taxi 12 con crédito", alternatives = listOf("visa", "qore")),
            accountCase("Taxi 12 con la tarjeta", alternatives = listOf("visa", "qore")),
            accountCase("Taxi 12 con Visa", alternatives = listOf("visa", "qore")),
            accountCase("Taxi 12 con tarjeta de crédito BCP", "qore"),
            accountCase("Taxi 12 con mi Visa BCP", "qore"),
            accountCase("Taxi 12 con la Qore", "qore"),
            accountCase("Taxi 12 con Visa Oro Qore", "qore"),
            accountCase("Taxi 12 con mi tarjeta viajera", "qore"),
            accountCase("Taxi 12 con la 0771", "qore"),
            accountCase("Taxi 12 con la 0771.", "qore"),
            case("Taxi con la 9999", null, "transport", accounts = multipleAccounts),
            accountCase("Taxi 12 con tarjeta terminada en 0771", "qore"),
            case("Taxi por 771 soles con la 0771", 77100, "transport", "qore", accounts = multipleAccounts),
            case("Taxi 0771", 77100, "transport", accounts = multipleAccounts),
            accountCase("Taxi 12 con BCP", "bcp"),
            accountCase("Taxi 12 con Ahorros BCP", "bcp"),
            accountCase("Taxi 12 con Yape", "yape"),
            accountCase("Yapeé 12 para taxi", "yape"),
            accountCase("Taxi 12 con mi billetera familiar", "plin"),
            accountCase("Taxi 12 con Plin", "plin"),
            accountCase("Taxi 12 con sencillo", "cash"),
            accountCase("Taxi 12 con cash", "cash"),
            case("Taxi 12 soles con débito", 1200, "transport", "bcp", accounts = multipleAccounts),
            case("Taxi 12 soles con mi cuenta", 1200, "transport", "bcp", accounts = multipleAccounts),
            accountCase("Taxi 12 con débito", alternatives = listOf("bcp", "usd")),
            accountCase("Taxi 12 con Interbank", "usd"),
            accountCase("Taxi 12 con BCP", alternatives = listOf("bcp", "bcp-extra"),
                accounts = multipleAccounts + DraftAccount("bcp-extra", "Cuenta de viajes", Currency.PEN,
                    listOf("BCP"), accountType = AccountType.BANK)),
            case("Taxi 12 con tarjeta de crédito Interbank", 1200, "transport", accounts = multipleAccounts),
            case("Me pagaron 120 de freelance con crédito", 12000, "freelance", type = MovementType.INCOME,
                accounts = multipleAccounts),
            case("Taxi 12 con Presupuesto 2", 1200, "transport", "custom", accounts = multipleAccounts +
                DraftAccount("custom", "Presupuesto 2", Currency.PEN, accountType = AccountType.SAVINGS)),
            case("gaste treinta y cinco soles en almuerzo con efectivo", 3500, "food", "cash"),
            case("gaste NOVENTA Y OCHO lucas en almuerzo con efectivo", 9800, "food", "cash"),
            case("Taxi 36 el lunes con BCP", 3600, "transport", "bcp", 4),
            case("Taxi 36 con la tarjeta el miércoles", 3600, "transport", "visa", 2),
            case("Taxi 36 martes pasado con la tarjeta", 3600, "transport", "visa", 3),
            case("Me yapearon 44 de freelance", 4400, "freelance", "yape", type = MovementType.INCOME,
                accounts = multipleAccounts),
            case("Me plinearon 44 de freelance", 4400, "freelance", "plin", type = MovementType.INCOME,
                accounts = multipleAccounts),
        )

        private fun case(
            text: String, amount: Long?, category: String?, account: String? = null, daysAgo: Long = 0,
            type: MovementType = MovementType.EXPENSE,
            accounts: List<DraftAccount>? = null,
            alternatives: List<String> = emptyList(),
        ) = arrayOf(text, Expected(amount, category, account, daysAgo, type, accounts, alternatives))

        private fun accountCase(
            text: String,
            account: String? = null,
            alternatives: List<String> = emptyList(),
            accounts: List<DraftAccount> = multipleAccounts,
        ) = case(text, 1200, "transport", account, accounts = accounts, alternatives = alternatives)
    }
}

class LocalRuleParserDraftTest {
    @Test
    fun respectsPersonalSubcategoriesAndOffersAmbiguousLabels() {
        val context = textDraftTestContext.copy(categories = textDraftTestContext.categories + listOf(
            DraftCategory("food-coffee", "Cafeterías", MovementType.EXPENSE, parentId = "food", parentName = "Alimentación"),
            DraftCategory("leisure-coffee", "Cafeterías", MovementType.EXPENSE, parentId = "leisure", parentName = "Ocio y entretenimiento"),
        ))
        assertEquals("food-coffee", parser.parse("Alimentación 17 en cafeterías con efectivo", context).single().categoryId)
        assertEquals(listOf("food-coffee", "leisure-coffee"),
            parser.parse("Cafeterías 17 con efectivo", context).single().categoryAlternatives)
    }

    @Test
    fun accountCorrectionReplacesAlternativesAndPreservesAmount() {
        val context = textDraftTestContext.copy(accounts = multipleAccounts)
        val original = parser.parse("Taxi 12 con crédito", context).single()
        assertEquals(DraftStatus.REVIEW, original.status(DraftField.ACCOUNT))
        val corrected = parser.correct("con la 0771", original, context)
        assertEquals(original.copy(accountId = "qore", currency = Currency.PEN, accountAlternatives = emptyList()), corrected)
    }

    @Test
    fun separatesTwoMovementsWithoutSplittingDecimalCommas() {
        val drafts = parser.parse("Taxi 12,50 y almuerzo 28", textDraftTestContext)
        assertEquals(listOf(1250L, 2800L), drafts.map { it.amountMinor })
        assertEquals(listOf("transport", "food"), drafts.map { it.categoryId })
    }

    @Test
    fun spokenTensAndUnitsDoNotSplitButRealPairsStillDo() {
        assertEquals(listOf(1200L, 2800L), parser.parse("taxi 12 y almuerzo 28", textDraftTestContext).map { it.amountMinor })
        val corrected = parser.correct("fueron 40 y 5", parser.parse("Gasté 35 en almuerzo", textDraftTestContext).single(), textDraftTestContext)
        assertEquals(4500L, corrected.amountMinor)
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

    @Test
    fun unknownMerchantKeepsTheOriginalNameApartFromTheCategoryAndNote() {
        val draft = parser.parse("Gasté 25 en Yopo anteayer con efectivo", textDraftTestContext).single()
        assertEquals("Yopo", draft.merchantProvisionalText)
        assertNull(draft.merchantId)
        assertNull(draft.categoryId)
        assertEquals("cash", draft.accountId)
        assertEquals(today.minusDays(2), draft.date)
        assertEquals("", draft.note)
        assertEquals("Ferretería Tornillo Nube",
            parser.parse("Compré en la Ferretería Tornillo Nube 27 con BCP", textDraftTestContext)
                .single().merchantProvisionalText)
        for (phrase in listOf("Gasté 25 en efectivo", "Gasté 25 en almuerzo", "Me pagaron 250 por freelance en BCP")) {
            assertNull(phrase, parser.parse(phrase, textDraftTestContext).single().merchantProvisionalText)
        }
        assertNull(parser.correct("en Pollito Azul", draft, textDraftTestContext).merchantProvisionalText)
    }

    @Test
    fun merchantAliasKeepsTheOriginalArticleAndPunctuation() {
        val text = "Gasté 25 en la Tiendita, con efectivo"
        assertEquals(listOf("la Tiendita,", "Tiendita,", "Tiendita", text),
            DraftMerchantPhrase.aliasCandidates(text).toList())
    }

    @Test
    fun productIsTheNoteAndTheExplicitStoreTakesPrecedenceOverTheBrand() {
        val context = textDraftTestContext.copy(
            categories = textDraftTestContext.categories + listOf(
                DraftCategory("shopping", "Compras"), DraftCategory("department", "Tiendas por departamento"),
            ),
            resolveMerchant = { text, _ ->
                when {
                    text.contains("Nike", ignoreCase = true) -> DraftMerchant("nike", "Nike", "department")
                    text.contains("Saga", ignoreCase = true) -> DraftMerchant("saga", "Saga", "department")
                    else -> null
                }
            },
        )
        val crepier = parser.parse("gasté 189 en una mochila crepier", context).single()
        assertEquals("Crepier", crepier.merchantProvisionalText)
        assertEquals("Mochila", crepier.note)
        assertEquals("shopping", crepier.categoryId)

        val saga = parser.parse("compré zapatillas Nike 350 en Saga", context).single()
        assertEquals("saga", saga.merchantId)
        assertEquals("Zapatillas", saga.note)
        assertEquals("shopping", saga.categoryId)

        val polo = parser.parse("gasté 72 en un polo de algodón", context).single()
        assertNull(polo.merchantProvisionalText)
        assertEquals("Polo de algodón", polo.note)

        val phone = parser.parse("compré un celular Samsung 1200 en Ripley", context).single()
        assertEquals("Ripley", phone.merchantProvisionalText)
        assertEquals("Celular", phone.note)
        assertEquals("shopping", phone.categoryId)
    }
}
