package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.CardKind
import com.kipu.app.feature.assistant.data.GOAL_PROJECTION
import com.kipu.app.feature.assistant.data.GoalForecast
import com.kipu.app.feature.assistant.data.GoalProjections
import com.kipu.app.feature.assistant.data.ProjectedGoal
import com.kipu.app.feature.assistant.data.ToolArguments
import com.kipu.app.feature.assistant.data.ToolSnapshot
import com.kipu.app.feature.assistant.data.agentJson
import com.kipu.app.feature.assistant.data.toBlock
import com.kipu.app.feature.assistant.domain.goalForecast
import com.kipu.app.feature.assistant.domain.projectGoals
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.Goal
import com.kipu.app.feature.goals.domain.model.GoalEvent
import com.kipu.app.feature.goals.domain.model.GoalEventType
import com.kipu.app.feature.goals.domain.model.GoalStatus
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantGoalProjectionTest {
    private val today = LocalDate.parse("2026-01-31")

    @Test fun monthlyAmountRoundsUpAndKeepsTheOriginalDayWhenPossible() {
        assertEquals(
            GoalForecast.Schedule(20_000, 2, "2026-02-28", "2026-03-31"),
            goalForecast(20_001, today, 20_000, null),
        )
    }

    @Test fun deadlineUsesOnlyInstallmentsDueBeforeOrOnThatDay() {
        assertEquals(
            GoalForecast.Schedule(3_334, 3, "2026-02-28", "2026-04-30"),
            goalForecast(10_000, today, null, "2026-05-30"),
        )
    }

    @Test fun invalidOrUnreachableInputsYieldNotices() {
        assertEquals(GoalForecast.Notice(GoalForecast.Reason.TOO_SOON), goalForecast(50, today, null, "2026-02-27"))
        assertEquals(GoalForecast.Notice(GoalForecast.Reason.NEED_INPUT), goalForecast(50, today, 0, null))
        assertEquals(GoalForecast.Notice(GoalForecast.Reason.NEED_INPUT), goalForecast(50, today, null, "2026-02-31"))
        assertEquals(GoalForecast.Notice(GoalForecast.Reason.OUT_OF_RANGE), goalForecast(Long.MAX_VALUE, today, 1, null))
    }

    @Test fun selectsOwnedGoalsAndUsesEffectiveReserves() = runTest {
        val repository = mockk<GoalRepository>()
        val trip = Goal("trip", "owner", "Viaje a Cusco", Money(50_000, Currency.PEN),
            createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        every { repository.observeGoals("owner") } returns flowOf(listOf(
            trip,
            trip.copy(id = "archived", status = GoalStatus.ARCHIVED),
            trip.copy(id = "foreign", userId = "someone-else"),
        ))
        val contribution = GoalEvent(
            "event", "owner", "trip", GoalEventType.DIRECT_DEPOSIT, Money(15_000, Currency.PEN),
            backingAccountId = null, operationId = null, occurredAt = Instant.EPOCH,
        )
        every { repository.observeEvents("owner", "trip") } returns flowOf(
            listOf(contribution, contribution.copy(id = "voided", transactionVoided = true)),
        )
        val args = ToolArguments(texto = "cusco", aporte_menor = 20_000, moneda = "PEN")
        val projected = repository.projectGoals("owner", args, today).goals.single()
        assertEquals("trip", projected.id)
        assertEquals(15_000L, projected.savedMinor)
        assertEquals(GoalForecast.Schedule(20_000, 2, "2026-02-28", "2026-03-31"), projected.forecast)
        assertEquals(
            GoalForecast.Notice(GoalForecast.Reason.CURRENCY_MISMATCH),
            repository.projectGoals("owner", args.copy(moneda = "USD"), today).goals.single().forecast,
        )
        assertTrue(repository.projectGoals("owner", args.copy(texto = "playa"), today).goals.isEmpty())
    }

    @Test fun cardRoundTripsLocallyAndWireResultOmitsPrivateData() {
        val goal = ProjectedGoal("trip", "Viaje", "flight", "PEN", 15_000, 50_000,
            GoalForecast.Notice(GoalForecast.Reason.NEED_INPUT))
        val snapshot = ToolSnapshot("call", GOAL_PROJECTION, GoalProjections(listOf(goal)))
        assertTrue(snapshot.wireResult().datos.isEmpty())
        val serialized = agentJson.encodeToString(ToolSnapshot.serializer(), snapshot)
        val restored = agentJson.decodeFromString(ToolSnapshot.serializer(), serialized)
        val reference = agentJson.parseToJsonElement("""{"tipo":"simular_meta","id_llamada":"call"}""").jsonObject
        assertEquals(
            AssistantBlock.Card(CardKind.GOAL_SIMULATION, null, null, snapshot.data),
            reference.toBlock(mapOf(restored.id to restored)),
        )
    }
}
