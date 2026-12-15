package com.kipu.app.feature.plans.data

import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.feature.auth.data.PlanOnboardingStore
import com.kipu.app.feature.plans.data.local.PlanPreferencesDao
import com.kipu.app.feature.plans.data.remote.PlanSelectionApi
import com.kipu.app.feature.plans.data.sync.PlanSyncScheduler
import com.kipu.app.feature.plans.domain.model.TrialEligibilitySnapshot
import com.kipu.app.feature.plans.domain.model.TrialEligibilityStatus
import com.kipu.app.feature.plans.domain.model.PlanSelection
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.mockk.mockk
import io.mockk.coEvery
import io.mockk.coVerify
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class OfflineFirstPlanPreferencesRepositoryTest {
    private val userId = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val clock = Clock.fixed(Instant.parse("2026-09-14T15:03:12Z"), ZoneOffset.UTC)
    private val sessions = object : AuthenticatedSessionProvider {
        override suspend fun currentSession() = AuthenticatedSession(userId, "token")
        override suspend fun refreshSession() = currentSession()
    }

    @Test
    fun `confirmSelection tolerates onboarding marker storage failure and still enqueues plan`() = runTest {
        val dao = mockk<PlanPreferencesDao>(relaxed = true)
        val scheduler = mockk<PlanSyncScheduler>(relaxed = true)
        val onboarding = mockk<PlanOnboardingStore>()
        coEvery { onboarding.completed(userId.toString()) } throws IllegalStateException("commit failed")
        val client = HttpClient(MockEngine { error("No request expected") })
        try {
            val repository = OfflineFirstPlanPreferencesRepository(
                dao, sessions, PlanSelectionApi(client, "https://example.test/functions/v1"), scheduler,
                clock, onboarding,
            )

            repository.confirmSelection(PlanSelection.FREE, UUID.randomUUID())

            coVerify(exactly = 1) { dao.confirmSelection(userId, PlanSelection.FREE, clock.instant(), any()) }
            coVerify(exactly = 1) { scheduler.enqueue(userId) }
        } finally {
            client.close()
        }
    }

    @Test
    fun `refreshEligibility parses offset timestamps and falls back to unknown on parse or shape error`() = runTest {
        val responses = ArrayDeque(
            listOf(
                """{"status":"ELIGIBLE","source":"VERIFIED_ACCOUNT_HISTORY","verified_at":"2026-09-14T15:03:12.123456+00:00","valid_until":"2026-09-21T15:03:12.123456+00:00"}""",
                """{"status":"ELIGIBLE","source":"VERIFIED_ACCOUNT_HISTORY","verified_at":"not-a-timestamp","valid_until":"2026-09-21T15:03:12+00:00"}""",
                """{"status":"UNKNOWN","source":"UNAVAILABLE","verified_at":"2026-09-14T15:03:12Z","valid_until":null}""",
            ),
        )
        val client = HttpClient(
            MockEngine {
                respond(
                    responses.removeFirst(),
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        ) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repository = OfflineFirstPlanPreferencesRepository(
                dao = mockk<PlanPreferencesDao>(relaxed = true),
                sessions = sessions,
                api = PlanSelectionApi(client, "https://example.test/functions/v1"),
                scheduler = mockk<PlanSyncScheduler>(relaxed = true),
                clock = clock,
                planOnboarding = mockk<PlanOnboardingStore>(relaxed = true),
            )

            repository.refreshEligibility()
            assertEquals(TrialEligibilityStatus.ELIGIBLE, repository.eligibility.value.status)
            assertEquals(Instant.parse("2026-09-21T15:03:12.123456Z"), repository.eligibility.value.validUntil)

            repository.refreshEligibility()
            assertEquals(TrialEligibilitySnapshot.UNKNOWN, repository.eligibility.value)

            repository.refreshEligibility()
            assertEquals(TrialEligibilitySnapshot.UNKNOWN, repository.eligibility.value)
        } finally {
            client.close()
        }
    }
}
