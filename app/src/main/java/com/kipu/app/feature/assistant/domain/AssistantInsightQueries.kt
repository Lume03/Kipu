package com.kipu.app.feature.assistant.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.analytics.data.AnalyticsRepository
import com.kipu.app.feature.analytics.domain.AnalyticsFilterOptions
import com.kipu.app.feature.analytics.domain.AnalyticsPeriod
import com.kipu.app.feature.assistant.data.AssistantToolData
import com.kipu.app.feature.assistant.data.BUDGET_INSIGHT
import com.kipu.app.feature.assistant.data.PACE_INSIGHT
import com.kipu.app.feature.assistant.data.SAVINGS_INSIGHT
import com.kipu.app.feature.assistant.data.SPENDING_INSIGHT
import com.kipu.app.feature.assistant.data.TREND_INSIGHT
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.BudgetStatus
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.model.InitialCategoryCatalog
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first

private val insightSystemCategories = InitialCategoryCatalog.allEntries.associateBy { it.id }

internal class AssistantInsightQueries(
    private val analytics: AnalyticsRepository,
    private val categories: CategoriesRepository,
    private val budgets: BudgetRepository,
    private val recurrences: RecurrenceRepository,
) {
    suspend fun execute(owner: String, tool: String, currency: String?, today: LocalDate, zone: ZoneId): AssistantToolData {
        val monthsBack = if (tool == PACE_INSIGHT || tool == SPENDING_INSIGHT) 1L else 5L
        val period = AnalyticsPeriod(today.withDayOfMonth(1).minusMonths(monthsBack), today, zone)
        val rows = analytics.observe(owner, period).first()
        val options = if (tool == PACE_INSIGHT || tool == TREND_INSIGHT) AnalyticsFilterOptions()
            else analytics.observeFilterOptions(owner).first()
        val available = if (tool == BUDGET_INSIGHT) categories.observeCategories(UserId(owner)).first().associateBy { it.id.value }
            else emptyMap()
        val labels = options.categories.associateBy { it.id }
        val categoryInfo = (labels.keys + available.keys + insightSystemCategories.keys).associateWith { id ->
            val entry = labels[id]
            val system = insightSystemCategories[id]
            val budgetCategory = available[id]
            AssistantInsightCategory(
                name = entry?.name ?: system?.name ?: "Categoría",
                color = entry?.color ?: system?.color,
                icon = entry?.icon?.takeIf(String::isNotBlank) ?: system?.iconKey,
                parentId = budgetCategory?.parentId?.value,
                budgetable = budgetCategory?.let { category ->
                    category.isActive && category.categoryType != CategoryType.INCOME &&
                        (category.isRoot || available[category.parentId?.value]?.isActive == true) && entry != null
                } == true,
            )
        }
        val calculator = AssistantInsightCalculator(
            today, zone, rows, categoryInfo, options.merchants.associate { it.id to it.name }, currency,
            options.merchants.mapNotNull { option -> option.merchant?.let { option.id to it.avatar() } }.toMap(),
        )
        return when (tool) {
            SPENDING_INSIGHT -> calculator.distribution()
            SAVINGS_INSIGHT -> calculator.savings(recurrences.observeAll(owner).first().mapNotNull { it.insight(today) })
            BUDGET_INSIGHT -> calculator.budgets(budgets.listBudgets(owner).flatMap { it.insightScopes(today) }.toSet())
            PACE_INSIGHT -> calculator.pace()
            TREND_INSIGHT -> calculator.trend()
            else -> AssistantToolData.Unavailable()
        }
    }
}

/** Respect active category scopes, including pending changes whose start has arrived. */
internal fun Budget.insightScopes(today: LocalDate): List<Pair<Currency, String>> {
    if (status != BudgetStatus.ACTIVE) return emptyList()
    val coin = Currency.entries.find { it.name == currency } ?: return emptyList()
    val pending = pendingChange?.takeIf { it.effectiveFrom <= today }
    val effectiveScope = pending?.scope ?: scope
    val category = effectiveScope as? BudgetScope.Category ?: return emptyList()
    return listOf(coin to category.categoryId)
}

private fun RecurrenceRule.insight(today: LocalDate): AssistantInsightRecurring? {
    if (status != RecurrenceStatus.ACTIVE || endDate?.let { it < maxOf(nextDueDate, today) } == true) return null
    val template = templateTransaction
    if (template.paymentTemplateValue("type") != "EXPENSE") return null
    val coin = Currency.entries.find { it.name == template.paymentTemplateValue("currency_code") } ?: return null
    val amount = template.paymentTemplateValue("amount_minor")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val monthly = recurrenceMonthlyAmount(amount, frequency, intervalCount, customIntervalUnit) ?: return null
    return AssistantInsightRecurring(
        coin, template.paymentTemplateValue("concept") ?: "Gasto recurrente",
        template.paymentTemplateValue("category_id"), monthly, amountMode == "FIXED",
    )
}

/** Planning cadences. Daily and weekly rules use a 365-day year to estimate the monthly equivalent. */
internal fun recurrenceMonthlyAmount(amount: Long, frequency: String, interval: Long, unit: String?): Long? {
    if (amount <= 0 || interval <= 0) return null
    return when (frequency) {
        "WEEKLY" -> ratio(amount, 365, 12 * 7)
        "BIWEEKLY" -> ratio(amount, 365, 12 * 14)
        "MONTHLY" -> amount
        "ANNUALLY" -> ratio(amount, 1, 12)
        "CUSTOM" -> when (unit) {
            "DAY" -> ratio(amount, 365, 12 * interval)
            "WEEK" -> ratio(amount, 365, 12 * 7 * interval)
            "MONTH" -> ratio(amount, 1, interval)
            else -> null
        }
        else -> null
    }?.takeIf { it > 0 }
}
