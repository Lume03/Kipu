package com.kipu.app.feature.plans.data.sync

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.feature.plans.data.local.OutboxStatus
import com.kipu.app.feature.plans.data.local.PlanPreferencesDao
import com.kipu.app.feature.plans.data.local.RemoteSelectionResult
import com.kipu.app.feature.plans.data.remote.PlanSelectionApi
import com.kipu.app.feature.plans.domain.model.PlanSelection
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncPlanSelectionWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val userId = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val otherUserId = UUID.fromString("10000000-0000-0000-0000-000000000002")
    private val operationId = UUID.fromString("30000000-0000-0000-0000-000000000003")
    private val otherOperationId = UUID.fromString("30000000-0000-0000-0000-000000000004")
    private val now = Instant.parse("2026-09-14T15:03:12.123456Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private lateinit var database: KipuDatabase
    private lateinit var dao: PlanPreferencesDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.planPreferencesDao()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun waitingForAuthRowsResumeAndSyncOnceAuthenticatedForSameOwner() = runTest {
        dao.confirmSelection(userId, PlanSelection.TRIAL_INTENT, now, operationId)
        dao.confirmSelection(otherUserId, PlanSelection.FREE, now, otherOperationId)
        dao.markAllWaitingForAuth(otherUserId, now)

        var networkCalls = 0
        val unauthEngine = MockEngine {
            networkCalls++
            error("network must not be called without matching session")
        }
        assertTrue(worker(unauthEngine, session = null).doWork() is ListenableWorker.Result.Success)
        assertEquals(OutboxStatus.WAITING_FOR_AUTH, dao.findOutbox(operationId)?.status)
        assertEquals(0, networkCalls)

        val authEngine = MockEngine {
            networkCalls++
            respond(
                """
                {
                  "contract_version":1,
                  "operation_id":"$operationId",
                  "result":"APPLIED",
                  "accepted_revision":"1",
                  "current_preference":{
                    "selection":"TRIAL_INTENT",
                    "selected_at":"2026-09-14T15:03:12.123456+00:00",
                    "updated_at":"2026-09-14T15:03:13.123456+00:00"
                  },
                  "free_limits":{"policy_version":1,"instruments":4,"custom_categories":5,"debts":2,"goals":2,"budgets":2},
                  "server_time":"2026-09-14T15:03:13.123456+00:00"
                }
                """.trimIndent(),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val session = AuthenticatedSession(userId, "test-token")
        assertTrue(worker(authEngine, session = session).doWork() is ListenableWorker.Result.Success)
        assertEquals(1, networkCalls)
        assertEquals(OutboxStatus.COMPLETED, dao.findOutbox(operationId)?.status)
        assertEquals(OutboxStatus.WAITING_FOR_AUTH, dao.findOutbox(otherOperationId)?.status)
    }

    @Test
    fun olderAcknowledgementKeepsNewerPendingLocalSelection() = runTest {
        dao.confirmSelection(userId, PlanSelection.TRIAL_INTENT, now, operationId)
        dao.confirmSelection(userId, PlanSelection.FREE, now.plusSeconds(1), otherOperationId)
        dao.reconcile(
            operationId, RemoteSelectionResult.APPLIED, 1, PlanSelection.TRIAL_INTENT, now, now.plusSeconds(2),
        )
        assertEquals(PlanSelection.FREE, dao.findPreference(userId)?.selection)
        dao.reconcile(
            otherOperationId, RemoteSelectionResult.APPLIED, 2, PlanSelection.FREE, now.plusSeconds(1), now.plusSeconds(3),
        )
        assertEquals(PlanSelection.FREE, dao.findPreference(userId)?.selection)
    }

    private fun worker(engine: MockEngine, session: AuthenticatedSession?): SyncPlanSelectionWorker {
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = false }) }
        }
        val api = PlanSelectionApi(client, "https://example.test/functions/v1")
        val params = mockk<WorkerParameters>(relaxed = true) {
            every { inputData } returns workDataOf(PlanSyncScheduler.USER_ID to userId.toString())
        }
        val sessions = object : AuthenticatedSessionProvider {
            override suspend fun currentSession() = session
            override suspend fun refreshSession() = session
        }
        return SyncPlanSelectionWorker(context, params, dao, api, sessions, clock)
    }
}
