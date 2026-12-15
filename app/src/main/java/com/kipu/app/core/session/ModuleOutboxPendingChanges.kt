package com.kipu.app.core.session

import com.kipu.app.core.database.KipuDatabase
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pending-changes contribution of the module outboxes that the aggregate repository does not
 * cover directly (plans, profile and instruments): movements, debts, goals, budgets,
 * recurrences and categories. Keeps the sign-out warning and auth-wait marking complete.
 */
class ModuleOutboxPendingChanges @Inject constructor(
    private val database: KipuDatabase,
) : PendingChangesSource {
    private data class Queue(val table: String, val extraFilter: String = "")

    private val queues = listOf(
        Queue("movement_outbox"),
        Queue("debt_command_outbox", " AND command_type != 'REMOTE_SNAPSHOT'"),
        Queue("goal_command_outbox"),
        Queue("budget_sync_outbox"),
        Queue("recurrence_command_outbox"),
        Queue("category_sync_outbox"),
    )

    override suspend fun count(userId: UUID): Int = withContext(Dispatchers.IO) {
        queues.sumOf { queue ->
            database.openHelper.readableDatabase.query(
                "SELECT COUNT(*) FROM ${queue.table} WHERE user_id = ? AND state NOT IN ($SETTLED_STATES)${queue.extraFilter}",
                arrayOf(userId.toString()),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        }
    }

    override suspend fun markWaitingForAuth(userId: UUID) {
        val owner = userId.toString()
        database.movementDao().waitForAuth(owner)
        database.debtOutboxDao().waitForAuth(owner)
        database.goalOutboxDao().waitForAuth(owner)
        database.budgetDao().waitForAuth(owner)
        database.recurrenceOutboxDao().waitForAuth(owner)
        database.categoryDao().waitForAuth(owner)
    }

    private companion object {
        const val SETTLED_STATES = "'APPLIED','DUPLICATE','COMPLETED','SYNCED','SUCCEEDED','DISCARDED'"
    }
}
