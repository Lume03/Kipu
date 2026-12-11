package com.kipu.app.feature.accounts.data.remote

import com.kipu.app.core.network.AuthenticatedSession
import com.kipu.app.core.network.AuthenticatedSessionProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialInstrumentsApiTest {

    @Test
    fun `expired session refreshes before requesting catalog`() = runTest {
        var refreshed = false
        val sessions = object : AuthenticatedSessionProvider {
            override suspend fun currentSession(): AuthenticatedSession? = null
            override suspend fun refreshSession(): AuthenticatedSession {
                refreshed = true
                return AuthenticatedSession(UUID.randomUUID(), "renewed-token")
            }
        }
        val client = HttpClient(MockEngine { request ->
            assertEquals("Bearer renewed-token", request.headers[HttpHeaders.Authorization])
            respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest { url("https://kipu.test/") }
        }
        try {
            assertTrue(FinancialInstrumentsApi(client, sessions).fetchCreditProducts() is FinancialApiResponse.Success)
            assertTrue(refreshed)
        } finally { client.close() }
    }

    @Test
    fun `credit catalog does not select optional institution name column`() = runTest {
        var requestedSelect: String? = null
        val client = HttpClient(MockEngine { request ->
            requestedSelect = request.url.parameters["select"]
            respond(
                content = """[{"id":"p1","institution_code":"BCP","product_name":"Visa Clásica","card_network":"VISA"}]""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest { url("https://kipu.test/") }
        }
        val api = FinancialInstrumentsApi(client, Sessions())

        val result = api.fetchCreditProducts()

        assertTrue(result is FinancialApiResponse.Success)
        assertEquals(null, (result as FinancialApiResponse.Success).data.single().institutionName)
        assertTrue(requestedSelect.orEmpty().split(',').none { it == "institution_name" })
    }

    @Test fun `pull never dispatches credentials for a different owner`() = runTest {
        val client = HttpClient(MockEngine { error("Wrong-owner request must never be sent") })
        try {
            val response = FinancialInstrumentsApi(client, Sessions()).pullChanges(PullChangesRequestDto(afterSequence = 0), "owner-A")
            assertEquals(401, (response as FinancialApiResponse.Error).statusCode)
        } finally { client.close() }
    }

    @Test fun `financial feed joins refunds to owner scoped links before checkpointing`() = runTest {
        val sessions = Sessions()
        val owner = sessions.currentSession().userId.toString()
        var requests = 0
        val client = HttpClient(MockEngine { request ->
            requests++
            val body = if (request.url.encodedPath.endsWith("transaction_links")) {
                assertEquals("eq.$owner", request.url.parameters["user_id"])
                assertEquals("eq.REFUND", request.url.parameters["link_type"])
                assertEquals("in.(refund)", request.url.parameters["target_transaction_id"])
                """[{"source_transaction_id":"purchase","target_transaction_id":"refund"}]"""
            } else """{"changes":[{"sequence":1,"entity_type":"TRANSACTION","entity_id":"refund","revision":1,"operation":"UPSERT","payload":{"operation_kind":"REFUND"}}],"next_sequence":1,"has_more":false}"""
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest { url("https://kipu.test/") }
        }
        try {
            val result = FinancialInstrumentsApi(client, sessions).pullChanges(PullChangesRequestDto(afterSequence=0), owner)
            assertTrue(result is FinancialApiResponse.Success)
            assertTrue((result as FinancialApiResponse.Success).data.changes.single().payload.toString().contains("purchase"))
            assertEquals(2, requests)
        } finally { client.close() }
    }

    @Test fun `historical refund without link succeeds while non-historical refund without link returns 409`() = runTest {
        val sessions = Sessions()
        val owner = sessions.currentSession().userId.toString()
        fun clientWithChange(payloadJson: String) = HttpClient(MockEngine { request ->
            val body = if (request.url.encodedPath.endsWith("transaction_links")) {
                "[]"
            } else {
                """{"changes":[{"sequence":1,"entity_type":"TRANSACTION","entity_id":"refund","revision":1,"operation":"UPSERT","payload":$payloadJson}],"next_sequence":1,"has_more":false}"""
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            defaultRequest { url("https://kipu.test/") }
        }

        val historicalClient = clientWithChange("""{"operation_kind":"REFUND","statement_historical":true}""")
        try {
            val result = FinancialInstrumentsApi(historicalClient, sessions).pullChanges(PullChangesRequestDto(afterSequence = 0), owner)
            assertTrue(result is FinancialApiResponse.Success)
            assertEquals("refund", (result as FinancialApiResponse.Success).data.changes.single().entityId)
        } finally { historicalClient.close() }

        val nonHistoricalClient = clientWithChange("""{"operation_kind":"REFUND","statement_historical":false}""")
        try {
            val result = FinancialInstrumentsApi(nonHistoricalClient, sessions).pullChanges(PullChangesRequestDto(afterSequence = 0), owner)
            assertTrue(result is FinancialApiResponse.Error)
            assertEquals(409, (result as FinancialApiResponse.Error).statusCode)
        } finally { nonHistoricalClient.close() }
    }

    private class Sessions : AuthenticatedSessionProvider {
        private val session = AuthenticatedSession(UUID.randomUUID(), "test-token")
        override suspend fun currentSession(): AuthenticatedSession = session
        override suspend fun refreshSession(): AuthenticatedSession = session
    }
}
