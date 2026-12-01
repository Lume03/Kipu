package com.kipu.app.feature.assistant

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.AssistantHistory
import com.kipu.app.feature.assistant.data.AssistantMessageEntity
import com.kipu.app.feature.assistant.data.SUGGESTED_BUDGET_ROLE
import com.kipu.app.feature.budgets.data.OfflineFirstBudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetCategoryLookup
import com.kipu.app.feature.budgets.domain.BudgetError
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.budgets.domain.BudgetSchedule
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.BudgetValidator
import com.kipu.app.feature.budgets.domain.CreateBudget
import com.kipu.app.feature.budgets.domain.CreateBudgetCommand
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AssistantBudgetHistoryTest {
    @Test fun onlyOneSaveConsumesSuggestionAndAnAbortedSaveRollsBackBothWrites() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).build()
        try {
            val owner = "00000000-0000-0000-0000-000000000001"
            val session = mockk<SessionCoordinator> {
                every { currentOwner } returns LocalOwner(owner)
                every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            }
            val history = AssistantHistory(database, session)
            val chat = history.create(owner, "Presupuesto", "planificacion")
            val tx = object : DatabaseTransactionRunner {
                override suspend fun <R> invoke(block: suspend () -> R): R = database.withTransaction { block() }
            }
            val repository = OfflineFirstBudgetRepository(
                database.budgetDao(), database.budgetAlertLedgerDao(), tx, session, mockk(relaxed = true),
                Clock.systemUTC(), ZoneId.of("America/Lima"),
            )
            val create = CreateBudget(repository, BudgetValidator(mockk<BudgetCategoryLookup>()), { true })
            val pending = "00000000-0000-0000-0000-000000000002"
            val command = CreateBudgetCommand(
                pending, owner, "Compras", BudgetScope.Total, 42_000, "PEN",
                BudgetSchedule.Recurring(BudgetPeriodType.MONTHLY), today = LocalDate.of(2026, 12, 2),
            )
            history.append(owner, AssistantMessageEntity(pending, chat.id, SUGGESTED_BUDGET_ROLE, "", "[]", "[]", 0, "ready"))

            val failure = runCatching {
                history.createSuggestedBudget(owner, pending) {
                    check(create(command) is BudgetOutcome.Success)
                    error("Interrupted before consuming the suggestion")
                }
            }
            assertEquals("Interrupted before consuming the suggestion", failure.exceptionOrNull()?.message)
            assertNull(repository.getBudget(owner, pending))
            assertEquals("ready", history.open(owner, chat.id).first().single().status)

            val results = List(2) {
                async { history.createSuggestedBudget(owner, pending) { create(command) } }
            }.map { it.await() }
            assertEquals(1, results.count { it is BudgetOutcome.Success })
            assertTrue(BudgetOutcome.Rejected(BudgetError.AlreadyExists) in results)
            assertEquals(listOf(pending), repository.listBudgets(owner).map { it.id })
            assertEquals("action_done", AssistantHistory(database, session).open(owner, chat.id).first().single().status)

            val ordinary = "00000000-0000-0000-0000-000000000003"
            history.append(owner, AssistantMessageEntity(ordinary, chat.id, "asistente", "", "[]", "[]", 1, "ready"))
            val ordinaryCommand = command.copy(id = ordinary, name = "Otro")
            assertTrue(history.createSuggestedBudget(owner, ordinary) { create(ordinaryCommand) } is BudgetOutcome.Success)
            val saved = AssistantHistory(database, session).open(owner, chat.id).first().single { it.id == ordinary }
            assertEquals("action_done", saved.status)
            assertEquals(ordinary, saved.registeredMovementId)
            assertEquals(BudgetOutcome.Rejected(BudgetError.AlreadyExists),
                history.createSuggestedBudget(owner, ordinary) { create(ordinaryCommand) })
        } finally {
            database.close()
        }
    }
}
