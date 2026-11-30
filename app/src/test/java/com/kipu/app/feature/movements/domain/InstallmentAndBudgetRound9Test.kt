package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.movements.data.ActionAiCreditInstallmentPurchase
import com.kipu.app.feature.movements.data.ActionAiResponse
import com.kipu.app.feature.movements.data.toProposal
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallmentAndBudgetRound9Test {
    private val parser = LocalRuleParser()

    private val adidas = MerchantCatalogEntry(
        id = MerchantId("m-adidas"),
        name = "Adidas",
        normalizedName = "adidas",
        domain = "adidas.com",
        logoUrl = "https://img.logo.dev/adidas.com",
        defaultCategoryId = CategoryId("cat-moda"),
    )
    private val steam = MerchantCatalogEntry(
        id = MerchantId("m-steam"),
        name = "Steam",
        normalizedName = "steam",
        domain = "steampowered.com",
        logoUrl = "https://img.logo.dev/steampowered.com",
        defaultCategoryId = CategoryId("cat-games"),
    )

    private val context = MovementDraftContext(
        today = LocalDate.of(2026, 11, 29),
        categories = listOf(
            DraftCategory("cat-food", "Alimentación", MovementType.EXPENSE),
            DraftCategory("cat-transport", "Transporte", MovementType.EXPENSE),
            DraftCategory("cat-leisure", "Ocio y entretenimiento", MovementType.EXPENSE),
            DraftCategory("cat-games", "Videojuegos", MovementType.EXPENSE, parentId = "cat-leisure", parentName = "Ocio y entretenimiento"),
            DraftCategory("cat-moda", "Moda y accesorios", MovementType.EXPENSE),
            DraftCategory("cat-tech", "Tecnología", MovementType.EXPENSE),
            DraftCategory("cat-home", "Hogar", MovementType.EXPENSE),
            DraftCategory("cat-compras", "Compras", MovementType.EXPENSE),
        ),
        accounts = listOf(
            DraftAccount("bcp", "Cuenta BCP", Currency.PEN, listOf("BCP"), accountType = AccountType.BANK),
            DraftAccount("yape", "Yape", Currency.PEN, accountType = AccountType.DIGITAL_WALLET),
            DraftAccount("cash", "Efectivo", Currency.PEN, listOf("cash"), accountType = AccountType.CASH),
            DraftAccount(
                id = "visa-qore",
                name = "Visa Clásica Qore",
                currency = Currency.PEN,
                aliases = listOf("Qore", "Visa Qore", "Clásica Qore"),
                isCredit = true,
                issuer = "BCP",
                network = "Visa",
                lastFour = "4321",
            ),
        ),
        merchantCatalog = listOf(adidas, steam),
        resolveMerchant = { text, type ->
            if (type != MovementType.EXPENSE) null
            else listOf(adidas, steam).firstOrNull {
                text.contains(it.name, ignoreCase = true)
            }?.let { DraftMerchant(it.id.value, it.name, it.defaultCategoryId?.value) }
        },
    )

    private fun classify(phrase: String): LocalIntent =
        LocalIntentClassifier.classify(parser.joinSpokenNumbers(phrase), context.accounts)

    private fun extract(phrase: String): ActionProposal =
        LocalActionExtractor.extract(
            classify(phrase), phrase, context, parser, LocalActionExtractor.currency(phrase, context, parser),
        )

    @Test fun `owner S24 regressions are all recognized accurately`() {
        val voiceMonths = extract("compré un polo de la marca Adidas a 400 soles con mi tarjeta de crédito a 12 meses")
            as ActionProposal.CreditInstallmentPurchase
        assertEquals(40_000L, voiceMonths.amountMinor)
        assertEquals(12, voiceMonths.installments)
        assertEquals("visa-qore", voiceMonths.cardId)
        assertEquals("m-adidas", voiceMonths.merchant?.id)
        assertEquals("Adidas", voiceMonths.merchant?.name)

        val verbless = extract("polo Adidas 400 soles a 12 cuotas con crédito")
            as ActionProposal.CreditInstallmentPurchase
        assertEquals(40_000L, verbless.amountMinor)
        assertEquals(12, verbless.installments)
        assertEquals("visa-qore", verbless.cardId)
        assertEquals("m-adidas", verbless.merchant?.id)

        val typoAndDot = extract("gaste 400.soles en un polo Adidas con tarjeta de crédito a 12 xuotas")
            as ActionProposal.CreditInstallmentPurchase
        assertEquals(40_000L, typoAndDot.amountMinor)
        assertEquals(12, typoAndDot.installments)
        assertEquals("visa-qore", typoAndDot.cardId)
        assertEquals("m-adidas", typoAndDot.merchant?.id)

        val steamBudget = extract("quiero gastar como máximo 300 soles en juegos de steam")
            as ActionProposal.Budget
        assertEquals(30_000L, steamBudget.amountMinor)
        assertEquals(BudgetPeriodType.MONTHLY, steamBudget.period)
        assertEquals(listOf("cat-games"), steamBudget.categoryIds)
    }

    @Test fun `installment variants typos spoken numbers and card aliases all resolve`() {
        val cases = listOf(
            "compré zapatillas Nike a 500 soles con mi Visa a 6 meses sin intereses" to 6,
            "compré zapatillas Nike a 500 soles con mi Visa en 6 meses" to 6,
            "polo Adidas 400 soles 12 cuotas con mi Qore" to 12,
            "polo Adidas 400 soles a 12 cuptas con tarjeta de crédito" to 12,
            "polo Adidas 400 soles a 12 coutas con crédito" to 12,
            "polo Adidas 400 soles a 12 cutoas con mi Visa" to 12,
            "polo Adidas 400 soles a 12 quotas con la terminada en 4321" to 12,
            "compré un polo Adidas 400 soles en doce cuotas con mi tarjeta de crédito" to 12,
            "compré un polo Adidas 400 soles en seis pagos con crédito" to 6,
            "compré un polo Adidas 400 soles en tres partes con mi Visa" to 3,
            "polo Adidas 400 soles a 12 cuotas a crédito" to 12,
        )
        for ((phrase, expectedCount) in cases) {
            assertEquals(phrase, LocalIntent.COMPRA_EN_CUOTAS, classify(phrase))
            val purchase = extract(phrase) as ActionProposal.CreditInstallmentPurchase
            assertEquals(phrase, expectedCount, purchase.installments)
            assertEquals(phrase, "visa-qore", purchase.cardId)
            assertNotNull(phrase, purchase.amountMinor)
        }
    }

    @Test fun `non credit month terms and loan payments are never installment purchases`() {
        val negatives = listOf(
            "alquiler a 12 meses de 1500 soles",
            "contrato a 12 meses de internet 120 soles",
            "pagué el alquiler a 12 meses con Yape",
            "pagué 400 a 12 meses con tarjeta de débito",
            "pagué la cuota del préstamo 480 soles",
            "pagué la cuota 3 de 12 del préstamo BCP",
            "pagué mi Visa en 3 cuotas",
        )
        for (phrase in negatives) {
            assertNotEquals(phrase, LocalIntent.COMPRA_EN_CUOTAS, classify(phrase))
        }
    }

    @Test fun `attached currency unit dots are not treated as decimal separators`() {
        val cases = listOf(
            "gasté 400.soles en polo Adidas" to 40_000L,
            "gasté 400.s/ en polo Adidas" to 40_000L,
            "gasté 35.90soles en café" to 3_590L,
            "gasté 35,90soles en café" to 3_590L,
            "gasté 400soles en ropa" to 40_000L,
            "gasté S/.400 en ropa" to 40_000L,
            "gasté 1500.soles en laptop" to 150_000L,
            "gasté 1,500.00soles en laptop" to 150_000L,
        )
        for ((phrase, expectedMinor) in cases) {
            val draft = parser.parse(phrase, context).singleOrNull()
            assertNotNull(phrase, draft)
            assertEquals(phrase, expectedMinor, draft!!.amountMinor)
        }
    }

    @Test fun `budget cap expressions default to monthly and resolve merchant categories`() {
        val cases = listOf(
            "quiero gastar como máximo 300 soles en juegos de steam" to Triple(30_000L, BudgetPeriodType.MONTHLY, "cat-games"),
            "gastar máximo 500 en comida" to Triple(50_000L, BudgetPeriodType.MONTHLY, "cat-food"),
            "no más de 200 en transporte" to Triple(20_000L, BudgetPeriodType.MONTHLY, "cat-transport"),
            "máximo 400 al mes en ropa" to Triple(40_000L, BudgetPeriodType.MONTHLY, "cat-compras"),
            "como mucho 150 a la semana en café" to Triple(15_000L, BudgetPeriodType.WEEKLY, "cat-food"),
            "hasta 300 soles en videojuegos" to Triple(30_000L, BudgetPeriodType.MONTHLY, "cat-games"),
            "quiero gastar hasta 250 en ropa" to Triple(25_000L, BudgetPeriodType.MONTHLY, "cat-compras"),
        )
        for ((phrase, expected) in cases) {
            assertEquals(phrase, LocalIntent.PRESUPUESTO, classify(phrase))
            val budget = extract(phrase) as ActionProposal.Budget
            assertEquals(phrase, expected.first, budget.amountMinor)
            assertEquals(phrase, expected.second, budget.period)
            assertEquals(phrase, listOf(expected.third), budget.categoryIds)
        }
    }

    @Test fun `past tense cap phrases are never classified as budgets`() {
        val pastNegatives = listOf(
            "gasté como máximo 300",
            "gasté como máximo 300 soles en ropa",
            "gasté máximo 200 en comida",
            "gasté como mucho 150 en taxi",
            "gasté hasta 80 soles en café",
            "pagué como máximo 100 en farmacia",
            "pagué hasta 50 en almuerzo",
            "pagué no más de 40 en taxi",
            "compré por como mucho 250 en zapatillas",
            "compré hasta 180 en ropa",
            "consumí como máximo 60 en café",
            "ayer gasté como mucho 90 en cena",
            "me costó como máximo 75 soles",
            "salió como mucho 120 en comida",
            "fueron hasta 60 soles en taxi",
        )
        for (phrase in pastNegatives) {
            assertNotEquals(phrase, LocalIntent.PRESUPUESTO, classify(phrase))
        }
    }

    @Test fun `ai interpret-action compra_en_cuotas maps cleanly to CreditInstallmentPurchase`() {
        val response = ActionAiResponse(
            accion = "compra_en_cuotas",
            compra_en_cuotas = ActionAiCreditInstallmentPurchase(
                monto = 400.0,
                cuotas = 12,
                sin_intereses = false,
                tea = null,
                cuenta = "Visa Clásica Qore",
                categoria = "Moda y accesorios",
                comercio = "Adidas",
                comercio_dicho = "Adidas",
                dominio_sugerido = "adidas.com",
                producto = "Polo",
                confianza = 0.92,
            ),
        )
        val proposal = response.toProposal(
            local = ActionProposal.Movements(emptyList()),
            context = context,
            accounts = context.accounts,
            currency = Currency.PEN,
            phrase = "gaste 400.soles en un polo Adidas con tarjeta de crédito a 12 xuotas",
        ) as ActionProposal.CreditInstallmentPurchase
        assertEquals(40_000L, proposal.amountMinor)
        assertEquals(12, proposal.installments)
        assertEquals("visa-qore", proposal.cardId)
        assertEquals("m-adidas", proposal.merchant?.id)
        assertEquals("Adidas", proposal.merchant?.name)
        assertEquals("cat-moda", proposal.categoryId)
        assertEquals("Polo", proposal.note)
        assertNull(proposal.merchantSuggestedDomain) // resolved from catalog
    }
}
