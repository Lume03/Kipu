package com.kipu.app.feature.goals.data.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.goals.data.local.GoalEntity
import com.kipu.app.feature.goals.data.local.GoalLocalDataSource
import com.kipu.app.feature.goals.data.local.GoalOutboxEntity
import com.kipu.app.feature.goals.data.remote.GoalsApi
import com.kipu.app.feature.goals.data.remote.GoalsApiResponse
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncGoalsWorkerAuthTest {
    private val userId = "owner-1"
    private lateinit var db: KipuDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun http401MovesGoalOutboxToWaitingForAuthAndResumeAuthRestoresPending() = runBlocking {
        db.goalDao().insertGoal(
            GoalEntity(
                id = "goal-1",
                userId = userId,
                name = "Viaje",
                targetMinor = 50_000L,
                currencyCode = "PEN",
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )
        val outbox = GoalOutboxEntity(
            userId = userId,
            operationId = "op-1",
            goalId = "goal-1",
            commandType = "UPDATE_GOAL",
            requestHash = "hash-1",
            payload = """{"goal_id":"goal-1","payload":{}}""",
            state = "LEASED",
            leaseUntil = 999_999L,
            createdAt = 100L,
            updatedAt = 100L,
        )
        db.goalOutboxDao().insert(outbox)

        val goalsApi = mockk<GoalsApi>()
        coEvery { goalsApi.execute(userId, any(), any()) } returns GoalsApiResponse.Error(401, "Unauthorized")
        val session = mockk<SessionCoordinator> {
            every { currentOwner } returns LocalOwner(userId)
            every { remoteSession } returns MutableStateFlow<RemoteSession>(RemoteSession.Absent)
        }
        val params = mockk<WorkerParameters>(relaxed = true)
        every { params.inputData } returns workDataOf(SyncGoalsWorker.KEY_USER_ID to userId)

        val worker = SyncGoalsWorker(
            appContext = ApplicationProvider.getApplicationContext(),
            workerParams = params,
            outboxDao = db.goalOutboxDao(),
            localDataSource = GoalLocalDataSource(db, db.goalDao(), db.goalOutboxDao(), db.movementDao()),
            goalsApi = goalsApi,
            financialApi = mockk<FinancialInstrumentsApi>(relaxed = true),
            changeFeedApplier = mockk<GoalChangeFeedApplier>(relaxed = true),
            database = db,
            sessionCoordinator = session,
            movementSyncScheduler = mockk<MovementSyncScheduler>(relaxed = true),
        )

        assertTrue(worker.sendCommand(outbox))

        val stored = db.goalOutboxDao().get(userId, "op-1")!!
        assertEquals("WAITING_FOR_AUTH", stored.state)
        assertEquals("HTTP_401", stored.lastErrorCode)
        assertNull(stored.nextAttemptAt)
        assertTrue(db.goalOutboxDao().getPendingForUser(userId).isEmpty())
        assertEquals(1, db.goalOutboxDao().countPending(userId, "goal-1"))

        assertEquals(1, db.goalOutboxDao().resumeAuth(userId, 500L))
        val resumed = db.goalOutboxDao().get(userId, "op-1")!!
        assertEquals("PENDING", resumed.state)
        assertNull(resumed.lastErrorCode)
    }
}
