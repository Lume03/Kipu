package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.analytics.domain.ExpenseRow
import com.kipu.app.feature.assistant.data.AssistantAction
import com.kipu.app.feature.assistant.data.AssistantAvatar
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.AssistantInsightData
import com.kipu.app.feature.assistant.data.AssistantInsightHistory
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.feature.assistant.data.TREND_INSIGHT
import com.kipu.app.feature.assistant.data.SPENDING_INSIGHT
import com.kipu.app.feature.assistant.data.ToolSnapshot
import com.kipu.app.feature.assistant.data.agentJson
import com.kipu.app.feature.assistant.data.toBlock
import com.kipu.app.feature.assistant.domain.AssistantInsightCalculator
import com.kipu.app.feature.assistant.domain.AssistantInsightCategory
import com.kipu.app.feature.assistant.domain.AssistantInsightRecurring
import com.kipu.app.feature.assistant.domain.recurringInsightName
import com.kipu.app.feature.assistant.domain.proposalBlock
import com.kipu.app.feature.assistant.domain.proposalId
import com.kipu.app.feature.assistant.domain.recurrenceMonthlyAmount
import com.kipu.app.feature.assistant.domain.toDraft
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.movements.domain.DraftCategory
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantInsightCalculatorTest {
    private val lima = ZoneId.of("America/Lima")
    private val today = LocalDate.parse("2026-12-09")
    private val categories = mapOf(
        "food" to AssistantInsightCategory("Comida", "#112233", budgetable = true),
        "coffee" to AssistantInsightCategory("Café", "#445566", parentId = "food", budgetable = true, icon = "coffee"),
        "home" to AssistantInsightCategory("Hogar", "#224466", budgetable = true),
    )

    @Test fun emptyDataReturnsNoEstimatesOrSuggestion() {
        val result = calculator()
        assertTrue(result.distribution().cortes.isEmpty())
        assertTrue(result.savings(emptyList()).oportunidades.isEmpty())
        assertTrue(result.budgets(emptySet()).sugerencias.isEmpty())
        assertTrue(result.pace().meses.isEmpty())
    }

    @Test fun oneMonthReportsSpendWithoutInventingEarlierData() {
        val result = calculator(row("2026-12-01", 3_850), row("2026-12-10", 100), row("2026-12-03", 1_000, refunded = 1_000))
        val pace = result.pace()
        val cut = pace.cortes.single()
        assertEquals(AssistantMoney(3_850), cut.actual)
        assertNull(cut.anterior)
        assertNull(cut.variacion)
        assertEquals(AssistantMoney(13_261), cut.proyeccion)
        assertTrue(pace.meses.isEmpty())
        val trend = result.trend()
        assertTrue(trend.cortes.isEmpty())
        assertEquals(listOf("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12"),
            trend.meses.map { it.mes })
        assertTrue(trend.meses.dropLast(1).all { it.monto == null })
        assertEquals(100, result.distribution().categorias.single().participacion_pct)
        assertEquals(listOf(AssistantInsightHistory("PEN", 0)), result.budgets(emptySet()).meses_con_datos)
        assertTrue(result.budgets(emptySet()).sugerencias.isEmpty())
        assertNull(AssistantInsightCalculator(today.minusDays(3), lima, listOf(row("2026-12-01", 500)))
            .pace().cortes.single().proyeccion)
    }

    @Test fun distributionAndPaceUseSameDayAndKeepCurrenciesSeparate() {
        val result = calculator(
            row("2026-11-09", 5_000, merchant = "cafe", refunded = 2_000),
            row("2026-11-10", 100_000, merchant = "cafe"),
            row("2026-12-08", 4_000, merchant = "cafe"),
            row("2026-12-09", 1_000, category = "home"),
            row("2026-12-09", 800, currency = "USD", merchant = "cafe"),
        )
        val info = result.distribution()
        val pen = info.cortes.first { it.moneda == "PEN" }
        assertEquals(AssistantMoney(5_000), pen.actual)
        assertEquals(AssistantMoney(3_000), pen.anterior)
        assertEquals(AssistantMoney(2_000), pen.variacion)
        assertEquals(AssistantMoney(800), info.cortes.first { it.moneda == "USD" }.actual)
        assertEquals(80, info.categorias.first { it.moneda == "PEN" }.participacion_pct)
        assertEquals("Mi café", info.comercios.first { it.moneda == "PEN" }.nombre)
        assertEquals("Sin comercio", info.comercios.last { it.moneda == "PEN" }.nombre)
        assertEquals(AssistantMoney(103_000), result.trend().meses.first { it.moneda == "PEN" && it.mes == "2026-11" }.monto)
        assertEquals(listOf("USD"), AssistantInsightCalculator(today, lima, listOf(row("2026-12-01", 800), row("2026-12-02", 200, currency = "USD")),
            currency = "USD").pace().cortes.map { it.moneda })
    }

    @Test fun monthCardsIgnoreOlderCurrenciesAndNeverUseAnOlderMonthAsComparison() {
        val result = calculator(
            row("2026-10-02", 1_200, currency = "USD"),
            row("2026-10-03", 2_000),
            row("2026-12-07", 400),
        )
        assertEquals(listOf("PEN"), result.pace().cortes.map { it.moneda })
        assertNull(result.pace().cortes.single().anterior)
        assertNull(result.distribution().categorias.single().variacion)
        assertTrue(result.trend().meses.any { it.moneda == "USD" })

        val withLatePrior = calculator(row("2026-11-10", 1_200), row("2026-12-07", 400))
        assertEquals(AssistantMoney(0), withLatePrior.pace().cortes.single().anterior)
        val withOnlyPrior = calculator(row("2026-11-09", 1_200))
        assertEquals(AssistantMoney(-1_200), withOnlyPrior.pace().cortes.single().variacion)
        assertEquals(AssistantMoney(0), withOnlyPrior.pace().cortes.single().proyeccion)
    }

    @Test fun distributionGroupsProvisionalNamesByCaseAccentsAndSpacesAndKeepsLogosLocal() {
        val result = AssistantInsightCalculator(today, lima, listOf(
            row("2026-11-01", 100, merchantName = "Chífa Central"),
            row("2026-12-01", 300, merchantName = " CHIFA  CENTRAL "),
            row("2026-12-02", 600, merchantName = "Bodega"),
            row("2026-12-02", 800, merchant = "cafe"),
            row("2026-12-02", 50, merchantName = "  "),
        ), categories, mapOf("cafe" to "Mi café"),
            merchantLogos = mapOf("cafe" to AssistantAvatar(merchantId = "cafe", logoKey = "cafe")))
        val data = result.distribution()
        assertEquals(listOf("Mi café", "Bodega", "CHIFA CENTRAL", "Sin comercio"), data.comercios.map { it.nombre })
        assertEquals(AssistantMoney(200), data.comercios[2].variacion)
        assertEquals("cafe", data.logos["cafe"]?.logoKey)
        assertFalse("logos" in ToolSnapshot("distribution", SPENDING_INSIGHT, data).wireResult().datos)
    }

    @Test fun comparisonClampsAThirtyFirstToTheEndOfFebruary() {
        val rows = listOf(row("2026-02-28", 400), row("2026-03-31", 600))
        val cut = AssistantInsightCalculator(LocalDate.parse("2026-03-31"), lima, rows).pace().cortes.single()
        assertEquals("2026-02-28", cut.hasta_anterior)
        assertEquals(AssistantMoney(400), cut.anterior)
        assertEquals(cut.actual, cut.proyeccion)
    }

    @Test fun savingsUsesCompletedMonthsAndAppliesBothGrowthThresholdsAndSmallPurchaseLimit() {
        val result = calculator(
            row("2026-10-17", 5_000, category = "food"),
            row("2026-11-19", 6_000, category = "food"),
            row("2026-10-18", 10_000, category = "home"),
            row("2026-11-18", 11_997, category = "home"),
            row("2026-11-01", 1_500, category = "coffee"),
            row("2026-11-02", 1_500, category = "coffee"),
            row("2026-11-03", 1_500, category = "coffee"),
            row("2026-11-04", 1_500, category = "coffee"),
            row("2026-11-05", 1_501, category = "coffee"),
            row("2026-11-06", 2_500, category = "coffee", refunded = 2_000),
            row("2026-12-01", 999_999, category = "home"),
        ).savings(listOf(
            AssistantInsightRecurring(Currency.USD, "Registra una recurrencia de streaming", null, 1_200, true),
            AssistantInsightRecurring(Currency.USD, "Luz", "home", 5_000, false),
        ))
        val growth = result.oportunidades.single { it.tipo == "aumento_categoria" }
        assertEquals("food", growth.categoria_id)
        assertEquals(AssistantMoney(500), growth.ahorro_estimado)
        val small = result.oportunidades.single { it.tipo == "gastos_hormiga" }
        assertEquals(4, small.cantidad)
        assertEquals(AssistantMoney(6_000), small.monto)
        assertEquals(AssistantMoney(1_500), small.ahorro_estimado)
        assertEquals(AssistantMoney(300), result.oportunidades.single { it.nombre == "Streaming" }.ahorro_estimado)
        assertNull(result.oportunidades.single { it.nombre == "Luz" }.ahorro_estimado)
        assertEquals(4_345L, recurrenceMonthlyAmount(1_000, "WEEKLY", 1, null))
        assertEquals(500L, recurrenceMonthlyAmount(6_000, "ANNUALLY", 1, null))
        assertEquals(333L, recurrenceMonthlyAmount(1_000, "CUSTOM", 3, "MONTH"))
        assertNull(recurrenceMonthlyAmount(1_000, "CUSTOM", 0, "WEEK"))
    }

    @Test fun budgetUsesThreeClosedMonthsIncludingZerosAndExcludesCoveredScopesByCurrency() {
        val result = calculator(
            row("2026-09-15", 2_100, category = "food"),
            row("2026-11-18", 1_500, category = "food"),
            row("2026-11-10", 2_301, category = "coffee"),
            row("2026-12-01", 99_999, category = "food"),
            row("2026-09-15", 1_000, currency = "USD", category = "coffee"),
            row("2026-11-21", 513, currency = "USD", category = "coffee"),
        )
        val data = result.budgets(setOf(Currency.PEN to "food"))
        assertTrue(data.sugerencias.all { it.moneda == "USD" })
        val usd = data.sugerencias.single { it.id == "coffee" }
        assertEquals("USD", usd.moneda)
        assertEquals(AssistantMoney(504), usd.promedio)
        assertEquals(AssistantMoney(1_000), usd.sugerido)
        val pen = result.budgets(emptySet()).sugerencias.single { it.moneda == "PEN" && it.id == "food" }
        assertEquals(AssistantMoney(1_967), pen.promedio)
        assertEquals(AssistantMoney(2_000), pen.sugerido)
    }

    @Test fun snapshotsKeepColorsLocalAndBudgetProposalsPinTheCategoryAndCurrency() {
        val result = calculator(row("2026-09-01", 7_000, category = "coffee", currency = "USD"),
            row("2026-12-01", 100, category = "coffee", currency = "USD"))
        val distribution = ToolSnapshot("call", SPENDING_INSIGHT, result.distribution())
        assertFalse("visuales" in distribution.wireResult().datos)
        val restored = agentJson.decodeFromString<ToolSnapshot>(agentJson.encodeToString(distribution)).data
        assertEquals("#445566", (restored as AssistantInsightData.Distribution).visuales["coffee"]?.color)
        assertEquals("coffee", restored.visuales["coffee"]?.icon)
        val month = ToolSnapshot("trend", TREND_INSIGHT, result.trend())
        assertEquals("2026-07", (month.wireResult().datos["meses"] as JsonArray).first().jsonObject["mes"].toString().trim('"'))

        val entry = result.budgets(emptySet()).sugerencias.single { it.id == "coffee" }
        val proposal = entry.proposalBlock("Revisa tu borrador.").toBlock(emptyMap()) as AssistantBlock.Proposal
        val recovered = (proposal.action as AssistantAction.Creation).preview?.insightBudget
        assertEquals(entry, recovered)
        assertEquals(entry.proposalId("a"), entry.copy(nombre = "Renombrada").proposalId("a"))
        assertNotEquals(entry.proposalId("a"), entry.proposalId("b"))
        val options = listOf(DraftCategory("coffee", "Café actualizado", parentId = "food"))
        val draft = entry.toDraft(options, setOf(Currency.PEN to "food"))
        assertEquals("Café actualizado", draft?.name)
        assertEquals(Currency.USD, draft?.currency)
        assertEquals(entry.sugerido.minorUnits, draft?.amountMinor)
        assertEquals(listOf("coffee"), draft?.categoryIds)
        assertEquals(BudgetPeriodType.MONTHLY, draft?.period)
        assertNull(entry.toDraft(options, setOf(Currency.USD to "food")))
    }

    @Test fun recurringInsightNameStripsCommandPrefixesAndFallsBackWhenEmpty() {
        assertEquals("Qa ia internet", recurringInsightName("Registra una recurrencia qa ia internet"))
        assertEquals("Netflix", recurringInsightName("Registrar un pago recurrente para Netflix"))
        assertEquals("Spotify", recurringInsightName("Crea una recurrencia de Spotify"))
        assertEquals("QA IA Spotify", recurringInsightName("  QA IA Spotify  "))
        assertEquals("", recurringInsightName("Registra una recurrencia"))
        val saved = calculator().savings(listOf(
            AssistantInsightRecurring(Currency.PEN, "Registra una recurrencia", null, 5_000, true),
        ))
        assertEquals("Gasto recurrente", saved.oportunidades.single().nombre)
    }

    private fun calculator(vararg rows: ExpenseRow) =
        AssistantInsightCalculator(today, lima, rows.toList(), categories, mapOf("cafe" to "Mi café"))

    private fun row(
        day: String, amount: Long, category: String = "food", merchant: String? = null,
        currency: String = "PEN", refunded: Long = 0, merchantName: String? = null,
    ) = ExpenseRow(amount, refunded, currency, category, null, null, merchant,
        LocalDate.parse(day).atStartOfDay(lima).toInstant().toEpochMilli(), merchantName)
}
