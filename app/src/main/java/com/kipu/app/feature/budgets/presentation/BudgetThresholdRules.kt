package com.kipu.app.feature.budgets.presentation

import com.kipu.app.feature.budgets.domain.Budget

/**
 * Rules of the "Avisarme al llegar a" editor: the last alert is always 100 % and fixed; the others
 * are whole percents kept in ascending order, each strictly between its neighbours.
 */
internal object BudgetThresholdRules {
    const val FIXED_PERCENT = 100

    /** Editable alerts (whole percents, ascending), without the fixed 100 %. */
    fun editablePercents(raw: String): List<Int> =
        (BudgetFormParser.parseThresholdsBps(raw) ?: Budget.DEFAULT_THRESHOLDS_BPS)
            .sorted().filter { it < FIXED_PERCENT * 100 }.map { it / 100 }

    /** Allowed values for the alert at [index]: above the previous one and below the next one (or 100 %). */
    fun bounds(editable: List<Int>, index: Int): IntRange {
        val lower = if (index == 0) 1 else editable[index - 1] + 1
        val upper = if (index == editable.lastIndex) FIXED_PERCENT - 1 else editable[index + 1] - 1
        return lower..upper
    }

    /** Form text after setting the alert at [index] to [percent], clamped to its [bounds]. */
    fun update(editable: List<Int>, index: Int, percent: Int): String {
        val updated = editable.toMutableList().also { it[index] = percent.coerceIn(bounds(editable, index)) }
        return (updated + FIXED_PERCENT).joinToString(", ")
    }
}
