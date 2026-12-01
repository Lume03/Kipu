package com.kipu.app.feature.assistant

import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.movements.data.MovementAiConsent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class KipuAgentApiTest {
    @Test fun renewsExpiredSessionAndOnlySendsForTheVerifiedOwner() = runBlocking {
        val id = UUID.randomUUID()
        val owner = id.toString()
        val sessions = mockk<AuthenticatedSessionProvider> {
            coEvery { currentSession() } returns null
            coEvery { refreshSession() } returnsMany listOf(
                AuthenticatedSession(id, "renewed-token"),
                AuthenticatedSession(UUID.randomUUID(), "different-owner-token"),
            )
        }
        val coordinator = mockk<SessionCoordinator> {
            every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            every { currentOwner } returns LocalOwner(owner)
        }
        val consent = mockk<MovementAiConsent> { every { enabled(owner) } returns true }
        val http = HttpClient(MockEngine { request ->
            assertEquals("Bearer renewed-token", request.headers["Authorization"])
            respond("""{"quota":{"used":0,"limit":3,"reset_on":"2026-12-01"}}""")
        }) {
            defaultRequest { url("https://agent.example.test/") }
        }
        http.use {
            val api = KipuAgentApi(http, sessions, consent, coordinator)
            assertEquals(AssistantQuota(0, 3, "2026-12-01"), api.quota(owner))
            val failure = runCatching { api.quota(owner) }.exceptionOrNull() as AgentFailure
            assertEquals("UNAUTHENTICATED", failure.code)
            coVerify(exactly = 2) { sessions.refreshSession() }
        }
    }

    @Test fun usesAgentRouteAndAuthHeadersAndMapsQuotaAndConsumedTurnFailures() = runBlocking {
        val id = UUID.randomUUID()
        val owner = id.toString()
        val sessions = mockk<AuthenticatedSessionProvider> {
            coEvery { currentSession() } returns AuthenticatedSession(id, "fixture-token")
        }
        val coordinator = mockk<SessionCoordinator> {
            every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
            every { currentOwner } returns LocalOwner(owner)
        }
        val consent = mockk<MovementAiConsent> { every { enabled(owner) } returns true }
        val quota = AssistantQuota(3, 3, "2026-12-01")
        val outbound = AgentRequest(listOf(AgentMessage("usuario", "Cuánto gasté")), "otro", "2026-11-30",
            "America/Lima", AgentCatalogs(emptyList(), emptyList(), emptyList(), listOf("PEN", "USD"), "PEN"))
        val methods = mutableListOf<HttpMethod>()
        val http = HttpClient(MockEngine { req ->
            assertEquals("/functions/v1/kipu-agent", req.url.encodedPath)
            assertEquals("Bearer fixture-token", req.headers["Authorization"])
            assertEquals("true", req.headers["X-Kipu-AI-Consent"])
            methods.add(req.method)
            if (req.method == HttpMethod.Get) {
                respond("""{"quota":{"used":3,"limit":3,"reset_on":"2026-12-01"}}""")
            } else {
                assertEquals("application/json", req.body.contentType.toString())
                val body = req.body.toByteArray().decodeToString()
                assertEquals(outbound, agentJson.decodeFromString<AgentRequest>(body))
                assertFalse(agentJson.decodeFromString<JsonObject>(body).containsKey("ronda"))
                if (methods.size == 2) {
                    respond("""{"code":"QUOTA_EXHAUSTED","quota":{"used":3,"limit":3,"reset_on":"2026-12-01"}}""",
                        HttpStatusCode.TooManyRequests)
                } else {
                    respond("""{"code":"TURN_ALREADY_USED"}""", HttpStatusCode.Conflict)
                }
            }
        }) {
            expectSuccess = false
            defaultRequest { url("https://agent.example.test/") }
        }
        http.use {
            val api = KipuAgentApi(http, sessions, consent, coordinator)
            assertEquals(quota, api.quota(owner))
            val error = runCatching { api.turn(owner, outbound) }.exceptionOrNull() as AgentFailure
            assertEquals("QUOTA_EXHAUSTED", error.code)
            assertEquals(quota, error.quota)
            assertFalse(error.retryable)
            val consumed = runCatching { api.turn(owner, outbound) }.exceptionOrNull() as AgentFailure
            assertEquals("TURN_ALREADY_USED", consumed.code)
            assertFalse(consumed.retryable)
            assertEquals(listOf(HttpMethod.Get, HttpMethod.Post, HttpMethod.Post), methods)
        }
    }
}
