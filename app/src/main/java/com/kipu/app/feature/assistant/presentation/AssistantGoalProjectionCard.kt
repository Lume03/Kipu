package com.kipu.app.feature.assistant.presentation

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.GoalForecast
import com.kipu.app.feature.assistant.data.GoalProjections
import com.kipu.app.feature.assistant.data.ProjectedGoal
import com.kipu.app.feature.goals.domain.GoalProgressCalculator
import com.kipu.app.feature.goals.presentation.goalIcon
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun GoalProjectionContent(
    data: GoalProjections,
    enabled: Boolean,
    onOpenRoute: (String) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    if (data.goals.isEmpty()) {
        Muted(stringResource(R.string.assistant_projection_empty))
    }
    data.goals.forEachIndexed { index, goal ->
        if (index > 0) HorizontalDivider(color = colors.borderSubtle)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconTile(goalIcon(goal.icon).image, colors.incomeBg, colors.primaryDeep, size = 36)
                RowName(goal.name, Modifier.weight(1f))
            }
            val masked = LocalBalanceMasked.current
            if (!masked) {
                val percent = GoalProgressCalculator.progressPercent(goal.savedMinor, goal.targetMinor)
                ProgressBar(percent.movePointLeft(2).toFloat(), colors.primaryDeep)
            }
            Muted(stringResource(
                R.string.assistant_card_of,
                plainAmount(goal.savedMinor, goal.currency),
                plainAmount(goal.targetMinor, goal.currency),
            ))
            GoalProjectionForecast(goal, masked)
            if (goal.forecast != GoalForecast.Notice(GoalForecast.Reason.ACHIEVED)) {
                RouteLink(
                    stringResource(R.string.assistant_projection_contribute),
                    enabled,
                    { onOpenRoute("goals/${Uri.encode(goal.id)}/contribute") },
                )
            }
        }
    }
}

@Composable
private fun GoalProjectionForecast(goal: ProjectedGoal, masked: Boolean) {
    when (val forecast = goal.forecast) {
        is GoalForecast.Schedule -> if (masked) {
            Muted(stringResource(R.string.assistant_projection_masked))
        } else {
            val months = forecast.months.toInt()
            val duration = pluralStringResource(R.plurals.assistant_projection_duration, months, months)
            SubHeader(stringResource(R.string.assistant_projection_arrival, duration, projectionDate(forecast.arrival)))
            Muted(stringResource(
                R.string.assistant_projection_monthly,
                plainAmount(forecast.monthlyMinor, goal.currency),
                projectionDate(forecast.firstPayment),
            ))
        }
        is GoalForecast.Notice -> Muted(stringResource(when (forecast.reason) {
            GoalForecast.Reason.ACHIEVED -> if (masked) R.string.assistant_projection_masked else R.string.assistant_goal_completed
            GoalForecast.Reason.NEED_INPUT -> R.string.assistant_projection_need_input
            GoalForecast.Reason.CURRENCY_MISMATCH -> R.string.assistant_projection_currency
            GoalForecast.Reason.TOO_SOON -> R.string.assistant_projection_too_soon
            GoalForecast.Reason.OUT_OF_RANGE -> if (masked) R.string.assistant_projection_masked else R.string.assistant_projection_out_of_range
        }))
    }
}

private val projectionDateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    .withLocale(Locale.forLanguageTag("es-PE"))

private fun projectionDate(iso: String): String = LocalDate.parse(iso).format(projectionDateFormat)
