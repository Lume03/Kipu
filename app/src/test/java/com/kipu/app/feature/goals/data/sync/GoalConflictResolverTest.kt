package com.kipu.app.feature.goals.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.goals.data.local.GoalEntity
import com.kipu.app.feature.goals.data.local.GoalOutboxEntity
import com.kipu.app.feature.goals.data.remote.GoalsApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class GoalConflictResolverTest {
    private val userId = "owner-1"
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: KipuDatabase
    private val session = mockk<SessionCoordinator> { every { currentOwner } returns LocalOwner(userId) }
    private val scheduler = mockk<GoalsSyncScheduler>(relaxed = true)
    private val api = mockk<GoalsApi>(relaxed = true)
    private val applier = mockk<GoalChangeFeedApplier>(relaxed = true)

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun `retry moves conflict and blocked commands of goal and linked goals to RETRYABLE and leaves unrelated goals untouched`() = runTest {
        val goalDao = db.goalDao()
        for (goalId in listOf("goal-1", "goal-2", "goal-3", "goal-other")) {
            goalDao.insertGoal(
                GoalEntity(
                    id = goalId,
                    userId = userId,
                    name = goalId,
                    targetMinor = 10_000L,
                    currencyCode = "PEN",
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
        }
        val dao = db.goalOutboxDao()
        fun command(opId: String, goalId: String, state: String, payload: String = """{"payload":{}}""") = GoalOutboxEntity(
            userId = userId,
            operationId = opId,
            goalId = goalId,
            commandType = "TRANSFER_GOAL_RESERVE",
            requestHash = "hash-$opId",
            payload = payload,
            state = state,
            nextAttemptAt = 999L,
            leaseUntil = 888L,
            createdAt = 100L,
            updatedAt = 100L,
        )

        dao.insert(command("op-1", "goal-1", "CONFLICT", """{"payload":{"destination_goal_id":"goal-2"}}"""))
        dao.insert(command("op-2", "goal-2", "BLOCKED", """{"payload":{"replacement_goal_id":"goal-3"}}"""))
        dao.insert(command("op-3", "goal-3", "BLOCKED"))
        dao.insert(command("op-unrelated", "goal-other", "CONFLICT"))

        val resolver = GoalConflictResolver(api, applier, session, scheduler, db)
        resolver.retry(userId, "goal-1")

        for (opId in listOf("op-1", "op-2", "op-3")) {
            val updated = dao.get(userId, opId)!!
            assertEquals("RETRYABLE", updated.state)
            assertNull(updated.nextAttemptAt)
            assertNull(updated.leaseUntil)
        }
        val unrelated = dao.get(userId, "op-unrelated")!!
        assertEquals("CONFLICT", unrelated.state)
        assertEquals(999L, unrelated.nextAttemptAt)
        verify(exactly = 1) { scheduler.schedule(userId) }
    }
}
