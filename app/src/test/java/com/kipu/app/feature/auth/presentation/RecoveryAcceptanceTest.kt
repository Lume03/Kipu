package com.kipu.app.feature.auth.presentation

import com.kipu.app.feature.auth.data.remote.ApiResponse
import com.kipu.app.feature.auth.data.remote.AuthApi
import com.kipu.app.feature.auth.data.remote.LoginRequestDto
import com.kipu.app.feature.auth.domain.CompletePasswordReset
import com.kipu.app.feature.auth.domain.RequestPasswordRecovery
import com.kipu.app.feature.auth.domain.VerifyPasswordRecovery
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Runs the ViewModel and Auth client against a stub of Edge and Supabase Auth. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecoveryAcceptanceTest {
    private val dispatcher = StandardTestDispatcher()
    private val email = "owner@example.test"
    private val sessionJson =
        """{"accessToken":"temporary","refreshToken":"refresh","expiresIn":3600,"userId":"owner"}"""
    private var password = "OldPassword123"
    private var verified = false
    private var expired = false
    private var rejectUpdate = false
    private var updates = 0

    private val client = HttpClient(MockEngine { request ->
        val payload = (request.body as? TextContent)?.text?.let { Json.parseToJsonElement(it).jsonObject }
        val headers = headersOf(HttpHeaders.ContentType, "application/json")
        when (request.url.encodedPath) {
            "/functions/v1/auth-access/recovery" -> {
                assertEquals(email, payload?.get("email")?.jsonPrimitive?.content)
                respond("{}", HttpStatusCode.Accepted, headers)
            }
            "/functions/v1/auth-access/verify-recovery" -> {
                assertEquals(email, payload?.get("email")?.jsonPrimitive?.content)
                val code = payload?.get("token")?.jsonPrimitive?.content
                when {
                    expired -> respond("{}", HttpStatusCode.Gone, headers)
                    code != "012345" || verified -> respond("{}", HttpStatusCode.BadRequest, headers)
                    else -> {
                        verified = true
                        respond(sessionJson, HttpStatusCode.OK, headers)
                    }
                }
            }
            "/auth/v1/user" -> {
                assertEquals(HttpMethod.Put, request.method)
                assertEquals("Bearer temporary", request.headers[HttpHeaders.Authorization])
                updates++
                if (rejectUpdate) respond("{}", HttpStatusCode.Unauthorized, headers)
                else {
                    password = payload!!.getValue("password").jsonPrimitive.content
                    respond("{}", HttpStatusCode.OK, headers)
                }
            }
            "/auth/v1/logout" -> {
                assertEquals("local", request.url.parameters["scope"])
                respond("", HttpStatusCode.NoContent)
            }
            "/functions/v1/auth-access/login" ->
                if (payload?.get("password")?.jsonPrimitive?.content == password) {
                    respond(sessionJson, HttpStatusCode.OK, headers)
                } else respond("{}", HttpStatusCode.Unauthorized, headers)
            else -> error("Unexpected Auth path: ${request.url.encodedPath}")
        }
    }) {
        expectSuccess = false
        install(ContentNegotiation) { json() }
        defaultRequest { url("https://provider.example.test/") }
    }
    private val api = AuthApi(client)
    private val verifyCode = VerifyPasswordRecovery(api)

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { client.close(); Dispatchers.resetMain() }

    private fun requestCode() = RecoveryViewModel(RequestPasswordRecovery(api), CompletePasswordReset(api), verifyCode).apply {
        onEmailChanged(email)
        submitRecoveryRequest()
    }

    private suspend fun RecoveryViewModel.awaitOperation() = uiState.first { !it.isLoading }

    @Test fun validCodeUpdatesPasswordOnlyOnceAndNewPasswordSignsIn() = runTest(dispatcher) {
        val vm = requestCode()
        assertTrue(vm.awaitOperation().isRequestAccepted)
        vm.onCodeChanged("012345")
        vm.verifyCode()
        vm.awaitOperation()
        assertTrue(vm.uiState.value.isCodeVerified)
        assertEquals("", vm.uiState.value.code)

        vm.onNewPasswordChanged("NewPassword456")
        vm.submitNewPassword()
        vm.awaitOperation()
        assertTrue(vm.uiState.value.isPasswordResetSuccess)
        assertEquals("", vm.uiState.value.newPassword)
        vm.submitNewPassword()
        assertEquals(1, updates)
        assertTrue(verifyCode(email, "012345").isFailure)
        assertTrue(api.login(LoginRequestDto(email, "OldPassword123")) is ApiResponse.Error)
        assertTrue(api.login(LoginRequestDto(email, "NewPassword456")) is ApiResponse.Success)
    }

    @Test fun wrongCodeKeepsPasswordAndAllowsAnotherAttempt() = runTest(dispatcher) {
        val vm = requestCode()
        assertTrue(vm.awaitOperation().isRequestAccepted)
        vm.onCodeChanged("123456")
        vm.verifyCode()
        vm.awaitOperation()
        assertFalse(vm.uiState.value.isCodeVerified)
        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals(0, updates)
        assertEquals("OldPassword123", password)
        vm.onCodeChanged("012345")
        vm.verifyCode()
        vm.awaitOperation()
        assertTrue(vm.uiState.value.isCodeVerified)
    }

    @Test fun expiredCodeKeepsPassword() = runTest(dispatcher) {
        expired = true
        val vm = requestCode()
        assertTrue(vm.awaitOperation().isRequestAccepted)
        vm.onCodeChanged("012345")
        vm.verifyCode()
        vm.awaitOperation()
        assertFalse(vm.uiState.value.isCodeVerified)
        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals(0, updates)
    }

    @Test fun expiredSessionReturnsToCodeEntry() = runTest(dispatcher) {
        val vm = requestCode()
        assertTrue(vm.awaitOperation().isRequestAccepted)
        vm.onCodeChanged("012345")
        vm.verifyCode()
        vm.awaitOperation()
        rejectUpdate = true
        vm.onNewPasswordChanged("NewPassword456")
        vm.submitNewPassword()
        vm.awaitOperation()
        assertFalse(vm.uiState.value.isCodeVerified)
        assertFalse(vm.uiState.value.isPasswordResetSuccess)
        assertNotNull(vm.uiState.value.errorMessage)
        assertEquals("OldPassword123", password)
    }
}
