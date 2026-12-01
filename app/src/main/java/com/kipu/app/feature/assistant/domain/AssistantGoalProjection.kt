package com.kipu.app.feature.assistant.domain

import com.kipu.app.feature.assistant.data.GoalForecast
import com.kipu.app.feature.assistant.data.GoalProjections
import com.kipu.app.feature.assistant.data.ProjectedGoal
import com.kipu.app.feature.assistant.data.ToolArguments
import com.kipu.app.feature.assistant.data.validAgentId
import com.kipu.app.feature.goals.domain.GoalProgressCalculator
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.goals.domain.model.GoalSyncState
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first

internal suspend fun GoalRepository.projectGoals(owner: String, args: ToolArguments, today: LocalDate): GoalProjections {
    val goals = observeGoals(owner).first().filter {
        it.userId == owner && validAgentId(it.id) && it.syncState != GoalSyncState.DELETE_PENDING &&
            it.status in listOf(GoalStatus.ACTIVE, GoalStatus.COMPLETED)
    }
    val name = args.texto?.let(::agentEntityKey)
    val matches = if (name.isNullOrBlank()) {
        goals.filter { it.status == GoalStatus.ACTIVE }.ifEmpty { goals }
    } else {
        goals.filter { agentEntityKey(it.name) == name }.ifEmpty {
            goals.filter { " ${agentEntityKey(it.name)} ".contains(" $name ") }
        }
    }
    return GoalProjections(matches.take(20).map { goal ->
        val progress = GoalProgressCalculator.calculate(goal, observeEvents(owner, goal.id).first())
        val saved = progress.reserved.minorUnits
        val remaining = Math.subtractExact(goal.target.minorUnits, saved).coerceAtLeast(0)
        val forecast = when {
            remaining == 0L -> GoalForecast.Notice(GoalForecast.Reason.ACHIEVED)
            args.moneda != null && args.moneda != goal.currency.name -> GoalForecast.Notice(GoalForecast.Reason.CURRENCY_MISMATCH)
            else -> goalForecast(remaining, today, args.aporte_menor, args.fecha_objetivo)
        }
        ProjectedGoal(goal.id, goal.name, goal.iconKey, goal.currency.name, saved, goal.target.minorUnits, forecast)
    })
}

/** One deposit per month, starting one month from today, clamped to month end for shorter months. */
internal fun goalForecast(remaining: Long, today: LocalDate, monthly: Long?, deadline: String?): GoalForecast {
    require(remaining > 0)
    val first = today.plusMonths(1)
    fun ceilDivide(n: Long, d: Long) = 1L + (n - 1L) / d
    val months: Long
    val installment: Long
    if (monthly != null && monthly > 0 && deadline == null) {
        installment = monthly
        months = ceilDivide(remaining, monthly)
        if (months > ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.of(9999, 12))) {
            return GoalForecast.Notice(GoalForecast.Reason.OUT_OF_RANGE)
        }
    } else if (monthly == null && deadline != null) {
        val date = runCatching { LocalDate.parse(deadline) }.getOrNull() ?: return GoalForecast.Notice(GoalForecast.Reason.NEED_INPUT)
        if (date < first) return GoalForecast.Notice(GoalForecast.Reason.TOO_SOON)
        val delta = ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.from(date))
        months = if (today.plusMonths(delta) > date) delta - 1 else delta
        installment = ceilDivide(remaining, months)
    } else return GoalForecast.Notice(GoalForecast.Reason.NEED_INPUT)
    // Rounding the monthly amount up to a cent can complete a small goal before its deadline.
    val count = ceilDivide(remaining, installment)
    return GoalForecast.Schedule(installment, count, first.toString(), today.plusMonths(count).toString())
}
