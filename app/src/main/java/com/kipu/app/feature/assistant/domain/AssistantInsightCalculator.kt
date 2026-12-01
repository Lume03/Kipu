package com.kipu.app.feature.assistant.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.analytics.domain.ExpenseRow
import com.kipu.app.feature.analytics.domain.freeMerchantNames
import com.kipu.app.feature.assistant.data.AssistantAvatar
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantInsightComparison
import com.kipu.app.feature.assistant.data.AssistantInsightData
import com.kipu.app.feature.assistant.data.AssistantInsightHistory
import com.kipu.app.feature.assistant.data.AssistantInsightMonth
import com.kipu.app.feature.assistant.data.AssistantInsightOpportunity
import com.kipu.app.feature.assistant.data.AssistantInsightPace
import com.kipu.app.feature.assistant.data.AssistantInsightVisual
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.feature.assistant.data.safeAgentLabel
import com.kipu.app.feature.assistant.data.validAgentId
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal data class AssistantInsightCategory(
    val name: String,
    val color: String?,
    val parentId: String? = null,
    val budgetable: Boolean = false,
    val icon: String? = null,
)

internal data class AssistantInsightRecurring(
    val currency: Currency,
    val name: String,
    val categoryId: String?,
    val monthlyMinor: Long,
    val fixed: Boolean,
)

/** Calculates only from operating expenses projected by the Analytics repository and local Planning data. */
internal class AssistantInsightCalculator(
    private val today: LocalDate,
    zone: ZoneId,
    rows: List<ExpenseRow>,
    private val categories: Map<String, AssistantInsightCategory> = emptyMap(),
    private val merchants: Map<String, String> = emptyMap(),
    currency: String? = null,
    private val merchantLogos: Map<String, AssistantAvatar> = emptyMap(),
) {
    private val month = YearMonth.from(today)
    private val previousMonth = month.minusMonths(1)
    private val previousDay = previousMonth.atDay(minOf(today.dayOfMonth, previousMonth.lengthOfMonth()))
    private val start = month.minusMonths(5).atDay(1)
    private val requested = currency
    private val expenses = rows.mapNotNull { row ->
        val coin = Currency.entries.find { it.name == row.currency && (requested == null || requested == it.name) }
            ?: return@mapNotNull null
        val date = Instant.ofEpochMilli(row.occurredAtMillis).atZone(zone).toLocalDate()
        val net = (row.amountMinor - row.refundedMinor.coerceAtMost(row.amountMinor)).coerceAtLeast(0)
        if (date !in start..today || net == 0L) null else Expense(
            coin, date, net, row.amountMinor, row.categoryId, row.merchantGroupId(merchants.keys),
        )
    }.groupBy { it.currency }.toSortedMap()
    private val visuals = categories.filterValues { it.color != null || it.icon != null }
        .mapValues { AssistantInsightVisual(it.value.color, it.value.icon) }
    private val freeMerchants = freeMerchantNames(rows, merchants.keys)

    fun distribution(): AssistantInsightData.Distribution {
        val cuts = cuts()
        val displayedCurrencies = cuts.map { it.moneda }.toSet()
        val categoryRows = distribution(displayedCurrencies, { it.categoryId }) { categories[it]?.name ?: "Sin categoría" }
        val merchantRows = distribution(displayedCurrencies, { it.merchantId }) {
            merchants[it] ?: freeMerchants[it] ?: "Sin comercio"
        }
        return AssistantInsightData.Distribution(
            cuts.map { it.copy(proyeccion = null) }, categoryRows, merchantRows, visuals,
            merchantLogos.filterKeys { id -> merchantRows.any { it.id == id } },
        )
    }

    fun pace(): AssistantInsightData.Pace = AssistantInsightData.Pace(cuts(), emptyList())

    fun trend(): AssistantInsightData.Pace = AssistantInsightData.Pace(
        emptyList(),
        expenses.flatMap { (coin, rows) ->
            val expensesByMonth = rows.groupBy { YearMonth.from(it.day) }
            val firstMonth = expensesByMonth.keys.min()
            (5 downTo 0).map { offset ->
                val period = month.minusMonths(offset.toLong())
                val total = expensesByMonth[period].orEmpty().sumOf(Expense::net)
                AssistantInsightMonth(period.toString(), coin.name, total.money().takeIf { period >= firstMonth })
            }
        },
    )

    private fun cuts() = expenses.mapNotNull { (coin, rows) ->
        val current = rows.filter { it.day >= month.atDay(1) }.sumOf(Expense::net)
        val previous = rows.filter { it.day in previousMonth.atDay(1)..previousDay }.sumOf(Expense::net)
            .takeIf { rows.any { YearMonth.from(it.day) == previousMonth } }
        if (current == 0L && (previous ?: 0L) == 0L) return@mapNotNull null
        // Linear daily run rate after a week of history this month, rounded to the cent.
        val projection = if (today.dayOfMonth >= 7) {
            ratio(current, month.lengthOfMonth().toLong(), today.dayOfMonth.toLong())
        } else null
        AssistantInsightPace(
            coin.name, today.toString(), previousDay.toString(), current.money(), previous?.money(),
            previous?.let { (current - it).money() }, projection?.money(),
        )
    }

    private fun distribution(
        displayedCurrencies: Set<String>,
        group: (Expense) -> String?,
        label: (String?) -> String,
    ): List<AssistantInsightComparison> = expenses.flatMap { (coin, rows) ->
        if (coin.name !in displayedCurrencies) return@flatMap emptyList()
        val hasPrevious = rows.any { YearMonth.from(it.day) == previousMonth }
        val current = rows.filter { it.day >= month.atDay(1) }.groupBy(group)
            .mapValues { (_, entries) -> entries.sumOf(Expense::net) }
        val previous = rows.filter { it.day in previousMonth.atDay(1)..previousDay }.groupBy(group)
            .mapValues { (_, entries) -> entries.sumOf(Expense::net) }
        val total = current.values.sum()
        (current.keys + previous.keys).map { key ->
            val amount = current[key] ?: 0L
            val prior = (previous[key] ?: 0L).takeIf { hasPrevious }
            AssistantInsightComparison(
                key?.takeIf(::validAgentId) ?: "sin_asignar", safeAgentLabel(label(key), "Sin asignar"),
                coin.name, amount.money(), prior?.money(), prior?.let { (amount - it).money() },
                ratio(amount, 100, total.coerceAtLeast(1)).toInt().takeIf { total > 0 },
            )
        }.sortedWith(compareByDescending<AssistantInsightComparison> { it.actual.minorUnits }
            .thenByDescending { it.anterior?.minorUnits }.thenBy { it.id }).take(6)
    }

    fun budgets(existing: Set<Pair<Currency, String>>): AssistantInsightData.Budgets {
        val first = month.minusMonths(3)
        val history = expenses.map { (coin, rows) ->
            AssistantInsightHistory(coin.name, (1..3).count { offset ->
                val sample = month.minusMonths(offset.toLong())
                rows.any { it.day <= sample.atEndOfMonth() }
            })
        }
        val suggestions = history.filter { it.meses == 3 }.flatMap { availability ->
            val coin = Currency.valueOf(availability.moneda)
            // Three completed calendar months. A month after the first recorded expense may legitimately be zero.
            val totals = mutableMapOf<String, Long>()
            val dates = first.atDay(1)..previousMonth.atEndOfMonth()
            for (expense in expenses.getValue(coin)) {
                val id = expense.categoryId ?: continue
                if (expense.day !in dates) continue
                totals.merge(id, expense.net, Long::plus)
                // Planning includes subcategory expenses in the parent budget. Categories have at most two levels.
                categories[id]?.parentId?.let { parent -> totals.merge(parent, expense.net, Long::plus) }
            }
            totals.mapNotNull { (id, total) ->
                if (!validAgentId(id)) return@mapNotNull null
                val category = categories[id]?.takeIf { it.budgetable } ?: return@mapNotNull null
                if ((coin to id) in existing || (coin to category.parentId) in existing) return@mapNotNull null
                val average = ratio(total, 1, 3)
                if (average == 0L) return@mapNotNull null
                // Round up to the next S/ 5 or US$ 5, without rounding the average twice.
                val suggested = (total + 1_499) / 1_500 * 500
                AssistantInsightBudget(id, safeAgentLabel(category.name, "Categoría"), coin.name, average.money(), suggested.money())
            }.sortedWith(compareByDescending<AssistantInsightBudget> { it.promedio.minorUnits }.thenBy { it.id }).take(5)
        }
        return AssistantInsightData.Budgets(suggestions, history, visuals)
    }

    fun savings(recurring: List<AssistantInsightRecurring>): AssistantInsightData.Savings {
        val recurringRows = recurring.filter { requested == null || requested == it.currency.name }.map {
            AssistantInsightOpportunity(
                "recurrente", safeAgentLabel(recurringInsightName(it.name), "Gasto recurrente"), it.currency.name, it.monthlyMinor.money(),
                if (it.fixed) ratio(it.monthlyMinor, 1, 4).money() else null,
                null, it.categoryId?.takeIf(::validAgentId),
            )
        }
        val observed = expenses.flatMap { (coin, rows) ->
            val last = rows.filter { it.day in previousMonth.atDay(1)..previousMonth.atEndOfMonth() }
            val earlier = rows.filter { it.day in month.minusMonths(2).atDay(1)..previousMonth.atDay(1).minusDays(1) }
            growth(coin, last, earlier) + smallExpenses(coin, last)
        }
        // Estimates are per opportunity. Methods can cover the same expenses, so they are never added.
        val opportunities = (recurringRows + observed).groupBy { it.moneda to it.tipo }.values.flatMap { rows ->
            rows.sortedWith(compareByDescending<AssistantInsightOpportunity> { it.ahorro_estimado?.minorUnits }
                .thenByDescending { it.monto.minorUnits }.thenBy { it.nombre }).take(2)
        }.sortedWith(compareBy<AssistantInsightOpportunity> { it.moneda }.thenByDescending { it.ahorro_estimado?.minorUnits })
        return AssistantInsightData.Savings(opportunities, visuals)
    }

    private fun growth(coin: Currency, last: List<Expense>, earlier: List<Expense>): List<AssistantInsightOpportunity> {
        val base = earlier.groupBy { it.categoryId }.mapValues { (_, entries) -> entries.sumOf(Expense::net) }
        // Two completed months, positive category baseline, at least +20% and +S/ 10 or +US$ 3.
        val minimum = if (coin == Currency.PEN) 1_000 else 300
        return last.groupBy { it.categoryId }.mapNotNull { (id, rows) ->
            val previous = base[id] ?: return@mapNotNull null
            val increase = rows.sumOf(Expense::net) - previous
            if (id == null || increase < minimum || increase < (previous + 4) / 5) return@mapNotNull null
            opportunity("aumento_categoria", id, coin, increase, ratio(increase, 1, 2), null)
        }
    }

    private fun smallExpenses(coin: Currency, last: List<Expense>): List<AssistantInsightOpportunity> {
        // Four or more purchases per known category in the latest completed month, each originally
        // no greater than S/ 15 or US$ 5. Estimate the net effect of cutting a quarter of that spending.
        val maximum = if (coin == Currency.PEN) 1_500 else 500
        return last.filter { it.categoryId != null && it.original <= maximum }.groupBy { it.categoryId }
            .mapNotNull { (id, rows) ->
                if (id == null || rows.size < 4) return@mapNotNull null
                val total = rows.sumOf(Expense::net)
                opportunity("gastos_hormiga", id, coin, total, ratio(total, 1, 4), rows.size)
            }
    }

    private fun opportunity(type: String, id: String, coin: Currency, amount: Long, estimate: Long, count: Int?) =
        AssistantInsightOpportunity(type, safeAgentLabel(categories[id]?.name, "Categoría"), coin.name, amount.money(),
            estimate.money(), count, id.takeIf(::validAgentId))

    private data class Expense(
        val currency: Currency,
        val day: LocalDate,
        val net: Long,
        val original: Long,
        val categoryId: String?,
        val merchantId: String?,
    )
}

internal fun ratio(amount: Long, numerator: Long, denominator: Long): Long =
    BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(numerator))
        .divide(BigDecimal.valueOf(denominator), 0, RoundingMode.HALF_UP).longValueExact()

private fun Long.money() = AssistantMoney(this)

private val recurrenceCommand = Regex(
    "^\\s*(?:registra(?:r)?|crea(?:r)?|agrega(?:r)?|anota(?:r)?)\\s+(?:una?\\s+)?(?:pago\\s+recurrente|recurrencia)\\b[\\s:,-]*(?:para\\s+|de\\s+|por\\s+)?",
    RegexOption.IGNORE_CASE,
)

internal fun recurringInsightName(name: String): String {
    val trimmed = name.trim()
    val prefix = recurrenceCommand.find(trimmed) ?: return trimmed
    return trimmed.substring(prefix.range.last + 1).trim()
        .replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("es-PE")) }
}
