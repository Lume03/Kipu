package com.kipu.app.feature.assistant.notices

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.analytics.domain.ExpenseRow
import com.kipu.app.feature.budgets.domain.BudgetConsumption
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CamayocNoticesTest {
    private val zone = ZoneId.of("America/Lima")
    private val monday = LocalDate.parse("2026-11-30")

    @Test
    fun mondayMorningHasItsOwnWindow() {
        assertTrue(waitingForWeeklyWindow(monday.atTime(7, 59)))
        assertTrue(weeklyWindow(monday.atTime(8, 0)))
        assertTrue(weeklyWindow(monday.atTime(11, 59)))
        assertFalse(weeklyWindow(monday.atTime(12, 0)))
        assertFalse(weeklyWindow(monday.plusDays(1).atTime(8, 0)))
    }

    @Test
    fun comparesCompletedWeeksUsingNetAmountsAndSeparateCurrencies() {
        val notice = spending(monday, listOf(
            expense("2026-11-16", 1000),
            expense("2026-11-22", 2000, "travel"),
            expense("2026-11-23", 3500, refunded = 1000),
            expense("2026-11-29", 2500, "travel"),
            expense("2026-11-29", 300, currency = "USD"),
            expense("2026-11-30", 90000),
        )).weekly()!!

        assertEquals("week/2026-11-23", notice.key)
        assertTrue(notice.detail.contains("S/ 50.00 la semana pasada frente a S/ 30.00"))
        assertTrue(notice.detail.contains("Comida (+S/ 15.00)"))
        assertTrue(notice.detail.contains("\$ 3.00 la semana pasada frente a \$ 0.00"))
        assertTrue(notice.question.contains("2026-11-23"))
        assertFalse(notice.detail.contains("900.00"))
    }

    @Test
    fun weeklySummaryIsEmptyWhenThereIsNoNetSpendingInEitherWeek() {
        assertNull(spending(monday, listOf(expense("2026-11-29", 3000, refunded = 3000))).weekly())
    }

    @Test
    fun paceThresholdUsesSameDayAndMonthlyMeanWithoutRounding() {
        val today = LocalDate.parse("2026-11-10")
        val history = listOf(
            expense("2026-08-10", 10000),
            expense("2026-09-10", 10000),
            expense("2026-10-10", 10000),
            expense("2026-10-11", 50000),
            expense("2026-10-10", 30000, currency = "USD"),
        )
        assertTrue(spending(today, history + expense("2026-11-10", 12999)).pace().isEmpty())
        val alerts = spending(today, history + listOf(
            expense("2026-11-10", 15000, refunded = 2000),
            expense("2026-11-10", 60000, "travel"),
            expense("2026-11-11", 60000, currency = "USD"),
        )).pace()
        assertEquals(listOf("pace/PEN/food"), alerts.map { it.key })
    }

    @Test
    fun budgetThresholdAndPrivacyApplyAtEightyPercent() {
        assertNull(budgetNotice("b", "Comida", Currency.PEN, BudgetConsumption(10000, 7999)))
        val notice = budgetNotice("b", "Comida", Currency.PEN, BudgetConsumption(10000, 8000))
        assertNotNull(notice)
        assertTrue(notice!!.body(masked = false).contains("S/ 80.00 de S/ 100.00 (80 %)"))
        assertFalse(notice.body(masked = true).contains("80"))
        assertFalse(notice.title.contains("80"))
        assertFalse(notice.body(masked = true).contains("Comida"))
    }

    @Test
    fun historyAllowsOneNoticePerDayAndEachAlertOncePerMonth() {
        val empty = NoticeHistory(null, emptySet())
        val sent = empty.after(monday.minusDays(1), "budget/b")
        assertFalse(sent.eligible(monday.minusDays(1), "pace/PEN/food"))
        assertFalse(sent.eligible(monday, "budget/b"))
        assertTrue(sent.eligible(monday, "week/2026-11-23"))
        val weekly = sent.after(monday, "week/2026-11-23")
        assertFalse(weekly.eligible(monday, "pace/PEN/food"))
        assertTrue(weekly.eligible(monday.plusDays(1), "budget/b"))
        assertEquals(setOf("budget/b"), weekly.after(monday.plusDays(1), "budget/b").keys)
    }

    private fun spending(today: LocalDate, rows: List<ExpenseRow>) =
        NoticeSpending(today, zone, rows, mapOf("food" to "Comida", "travel" to "Viajes"))

    private fun expense(
        date: String,
        amount: Long,
        category: String = "food",
        refunded: Long = 0,
        currency: String = "PEN",
    ) = ExpenseRow(amount, refunded, currency, category, null, null, null,
        LocalDate.parse(date).atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
}
