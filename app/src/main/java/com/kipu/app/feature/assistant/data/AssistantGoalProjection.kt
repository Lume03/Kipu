package com.kipu.app.feature.assistant.data

import kotlinx.serialization.Serializable

internal const val GOAL_PROJECTION = "simular_meta"

/** Stored in the local chat snapshot. The agent only receives the call acknowledgement. */
@Serializable
internal data class GoalProjections(val goals: List<ProjectedGoal>) : AssistantToolData

@Serializable
internal data class ProjectedGoal(
    val id: String,
    val name: String,
    val icon: String?,
    val currency: String,
    val savedMinor: Long,
    val targetMinor: Long,
    val forecast: GoalForecast,
)

@Serializable
internal sealed interface GoalForecast {
    @Serializable
    data class Schedule(
        val monthlyMinor: Long,
        val months: Long,
        val firstPayment: String,
        val arrival: String,
    ) : GoalForecast

    @Serializable
    data class Notice(val reason: Reason) : GoalForecast

    @Serializable
    enum class Reason { ACHIEVED, NEED_INPUT, CURRENCY_MISMATCH, TOO_SOON, OUT_OF_RANGE }
}
