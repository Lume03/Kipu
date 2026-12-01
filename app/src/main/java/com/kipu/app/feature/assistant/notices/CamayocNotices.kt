package com.kipu.app.feature.assistant.notices

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.analytics.domain.ExpenseRow
import com.kipu.app.feature.budgets.domain.BudgetConsumption
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.symbol
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class CamayocNotice(
    val key: String,
    val title: String,
    val detail: String,
    val question: String,
) {
    fun body(masked: Boolean): String =
        if (masked) "Abre Camayoc para revisar el detalle en privado." else detail
}

/** Only the date and the current month's opaque alert keys need to survive process death. */
internal data class NoticeHistory(val lastDay: LocalDate?, val keys: Set<String>) {
    fun eligible(today: LocalDate, key: String): Boolean {
        if (lastDay == null) return true
        return today > lastDay && (YearMonth.from(today) != YearMonth.from(lastDay) || key !in keys)
    }

    fun after(today: LocalDate, key: String): NoticeHistory {
        val sameMonth = lastDay != null && YearMonth.from(today) == YearMonth.from(lastDay)
        return NoticeHistory(today, if (sameMonth) keys + key else setOf(key))
    }
}

internal fun weeklyWindow(now: LocalDateTime) = now.dayOfWeek == DayOfWeek.MONDAY && now.hour in 8..11

internal fun waitingForWeeklyWindow(now: LocalDateTime) = now.dayOfWeek == DayOfWeek.MONDAY && now.hour < 8

internal fun budgetNotice(id: String, name: String, coin: Currency, consumption: BudgetConsumption): CamayocNotice? {
    if (consumption.percentBps < 8000) return null
    return CamayocNotice(
        "budget/$id", "Aviso de presupuesto",
        "En $name llevas ${coin.amount(consumption.consumedMinor)} de ${coin.amount(consumption.limitMinor)} "
            + "(${consumption.percentWhole} %).",
        "¿Cómo va mi presupuesto «$name» en ${coin.name}?",
    )
}

internal class NoticeSpending(
    private val today: LocalDate,
    zone: ZoneId,
    rows: List<ExpenseRow>,
    private val categoryNames: Map<String, String>,
) {
    private data class Expense(val date: LocalDate, val category: String?, val amount: Long)
    private val month = YearMonth.from(today)
    private val byCurrency = Currency.entries.associateWith { coin ->
        rows.filter { it.currency == coin.name }.mapNotNull { row ->
            val date = Instant.ofEpochMilli(row.occurredAtMillis).atZone(zone).toLocalDate()
            if (date !in historyStart(today)..today) return@mapNotNull null
            val net = (row.amountMinor - row.refundedMinor.coerceAtLeast(0L)).coerceAtLeast(0L)
            if (net == 0L) return@mapNotNull null
            Expense(date, row.categoryId, net)
        }
    }

    /** Called on Monday: compare the two completed Monday–Sunday periods, per currency. */
    fun weekly(): CamayocNotice? {
        val lastWeek = today.minusWeeks(1)
        val weekBefore = today.minusWeeks(2)
        val lines = byCurrency.mapNotNull { (coin, rows) ->
            val recent = rows.filter { it.date >= lastWeek && it.date < today }
            val previous = rows.filter { it.date >= weekBefore && it.date < lastWeek }
            if (recent.isEmpty() && previous.isEmpty()) return@mapNotNull null
            val priorCategories = previous.groupBy { it.category }.mapValues { it.value.sumOf(Expense::amount) }
            val rise = recent.filter { it.category != null }.groupBy { it.category }.mapValues { (id, expenses) ->
                expenses.sumOf(Expense::amount) - (priorCategories[id] ?: 0L)
            }.entries.filter { it.value > 0 }.sortedWith(compareByDescending<Map.Entry<String?, Long>> { it.value }
                .thenBy { it.key }).firstOrNull()
            val change = rise?.let { "El mayor aumento fue en ${categoryNames[it.key] ?: "otra categoría"} (+${coin.amount(it.value)})." }
                ?: "Ninguna categoría aumentó."
            "${coin.amount(recent.sumOf(Expense::amount))} la semana pasada frente a ${coin.amount(previous.sumOf(Expense::amount))} la anterior. $change"
        }
        if (lines.isEmpty()) return null
        return CamayocNotice(
            "week/$lastWeek", "Tu resumen semanal", lines.joinToString("\n"),
            "¿Cómo cambió mi gasto del $lastWeek al ${today.minusDays(1)} frente a la semana anterior y qué categoría subió más?",
        )
    }

    fun pace(): List<CamayocNotice> = byCurrency.flatMap { (coin, rows) ->
        val prior = rows.filter { it.date < month.atDay(1) }
        val first = prior.minOfOrNull { it.date } ?: return@flatMap emptyList()
        // Start with the first observed month. Later missing months count as zero.
        val months = ChronoUnit.MONTHS.between(YearMonth.from(first), month)
        val history = prior.filter { it.date.dayOfMonth <= today.dayOfMonth }.groupBy { it.category }
        rows.filter { it.date >= month.atDay(1) && it.category != null }.groupBy { it.category }.mapNotNull { (id, expenses) ->
            val base = history[id]?.sumOf(Expense::amount) ?: return@mapNotNull null
            val spent = expenses.sumOf(Expense::amount)
            // Cross-multiply before rounding the historical mean to avoid false threshold crossings.
            if (base <= 0 || spent.toBigInteger() * (months * 100).toBigInteger() < base.toBigInteger() * 130.toBigInteger())
                return@mapNotNull null
            val name = categoryNames[id] ?: "Categoría sin nombre"
            CamayocNotice(
                "pace/${coin.name}/$id", "Aumentó tu ritmo de gasto",
                "En $name llevas ${coin.amount(spent)}, al menos un 30 % más que tu promedio a esta fecha.",
                "¿Cómo va mi gasto en «$name» en ${coin.name} este mes frente a los meses anteriores?",
            )
        }.sortedBy { it.key }
    }

    companion object {
        fun historyStart(today: LocalDate): LocalDate = today.withDayOfMonth(1).minusMonths(3)
    }
}

private fun Currency.amount(minor: Long): String = "${symbol()} ${formatMinorUnits(minor)}"
