package com.kipu.app.feature.debts.data.remote

import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtApiTest {
    @Test fun `real RPC conflict error object remains a conflict response`() = runTest {
        val client = client(MockEngine { respond(
            """{"status":"CONFLICT","debt_id":"debt-id","current_revision":2,"error":{"code":"DEBT_REVISION_CONFLICT"}}""",
            HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) })
        try {
            val response = DebtApi(client, Sessions()).execute(OWNER, "SETTLE_DEBT", buildJsonObject {})
            assertTrue(response is DebtApiResponse.Success)
            val data = (response as DebtApiResponse.Success).data
            assertEquals("CONFLICT", data.status)
            assertEquals("DEBT_REVISION_CONFLICT", data.error?.code)
        } finally { client.close() }
    }

    @Test
    fun `opening command posts owner scoped payload to the versioned debt RPC`() = runTest {
        val payload = buildJsonObject {
            put("contract_version", 1)
            put("operation_id", "debt-operation")
            put("request_hash", "a".repeat(64))
            put("debt_id", "debt-id")
            put("obligation_type", "PAYABLE")
        }
        val client = client(MockEngine { request ->
            assertEquals("/rest/v1/rpc/open_debt_v1", request.url.encodedPath)
            assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
            val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
            assertEquals(payload, body.getValue("p_payload").jsonObject)
            respond(
                """{"status":"APPLIED","debt_id":"debt-id","revision":1,"remaining_minor":5000}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        })

        try {
            val response = DebtApi(client, Sessions()).execute(OWNER, "OPEN_DEBT", payload)
            assertTrue(response is DebtApiResponse.Success)
            val result = (response as DebtApiResponse.Success).data
            assertEquals("APPLIED", result.status)
            assertEquals("debt-id", result.debtId)
            assertEquals(1L, result.revision)
            assertEquals(5_000L, result.remainingMinor)
        } finally {
            client.close()
        }
    }

    @Test
    fun `missing session returns unauthorized without network access`() = runTest {
        var requests = 0
        val client = client(MockEngine { requests++; error("No request expected") })
        val sessions = object : AuthenticatedSessionProvider {
            override suspend fun currentSession(): AuthenticatedSession? = null
            override suspend fun refreshSession(): AuthenticatedSession? = null
        }
        try {
            val response = DebtApi(client, sessions).execute(OWNER, "OPEN_DEBT", buildJsonObject {})
            assertEquals(401, (response as DebtApiResponse.Error).statusCode)
            assertEquals(0, requests)
        } finally {
            client.close()
        }
    }

    @Test
    fun `unknown command never reaches the network`() = runTest {
        var requests = 0
        val client = client(MockEngine { requests++; error("No request expected") })
        try {
            val response = DebtApi(client, Sessions()).execute(OWNER, "UNKNOWN", buildJsonObject {})
            assertEquals(400, (response as DebtApiResponse.Error).statusCode)
            assertEquals(0, requests)
        } finally {
            client.close()
        }
    }

    @Test
    fun `response survives token expiry but not owner switch`() = runTest {
        val sessions = io.mockk.mockk<AuthenticatedSessionProvider>()
        val token = AuthenticatedSession(UUID.fromString(OWNER), "session-token")
        val expired = java.util.concurrent.atomic.AtomicBoolean()
        io.mockk.coEvery { sessions.currentSession() } answers { token.takeUnless { expired.get() } }
        val access = kotlinx.coroutines.flow.MutableStateFlow<com.kipu.app.core.session.LocalAccess>(
            com.kipu.app.core.session.LocalAccess.Available(OWNER, com.kipu.app.core.session.RemoteSession.Absent),
        )
        val coordinator = io.mockk.mockk<com.kipu.app.core.session.SessionCoordinator>()
        io.mockk.every { coordinator.localAccess } returns access
        var requests = 0
        val client = client(MockEngine {
            expired.set(true)
            if (++requests == 2) access.value = com.kipu.app.core.session.LocalAccess.NoOwner
            respond("""{"status":"APPLIED","revision":2}""", HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try {
            val api = DebtApi(client, sessions, coordinator)
            val applied = api.execute(OWNER, "SETTLE_DEBT", buildJsonObject {}) as DebtApiResponse.Success
            assertEquals(2L, applied.data.revision)
            expired.set(false)
            val refused = api.execute(OWNER, "SETTLE_DEBT", buildJsonObject {}) as DebtApiResponse.Error
            assertEquals(401, refused.statusCode)
            assertEquals(2, requests)
        } finally { client.close() }
    }

    private fun client(engine: MockEngine) = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { encodeDefaults = true }) }
        defaultRequest { url("https://kipu.test/") }
    }

    private companion object { const val OWNER = "11111111-1111-4111-8111-111111111111" }

    private class Sessions : AuthenticatedSessionProvider {
        private val session = AuthenticatedSession(UUID.fromString(OWNER), "session-token")
        override suspend fun currentSession(): AuthenticatedSession = session
        override suspend fun refreshSession(): AuthenticatedSession = session
    }
}
