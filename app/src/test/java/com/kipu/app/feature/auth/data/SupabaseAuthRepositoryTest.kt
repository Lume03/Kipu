package com.kipu.app.feature.auth.data

import com.kipu.app.core.network.SupabaseAuthenticatedSessionProvider
import com.kipu.app.core.security.KeystoreEncryptedSessionStorage
import com.kipu.app.core.security.StoredAuthSession
import com.kipu.app.core.session.*
import com.kipu.app.feature.auth.data.remote.*
import com.kipu.app.feature.auth.domain.model.AuthCredentials
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.user.UserSession
import io.mockk.*
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [28])
class SupabaseAuthRepositoryTest {
    private val owner = "11111111-1111-4111-8111-111111111111"
    private val api = mockk<AuthApi>()
    private val storage = mockk<KeystoreEncryptedSessionStorage>(relaxed = true)
    private val coordinator = mockk<SessionCoordinator>(relaxed = true)
    private val auth = mockk<Auth>(relaxed = true)
    private val client = mockk<SupabaseClient>()
    private val imported = slot<UserSession>()
    private val gate = AuthSessionGate()
    private val verifier = mockk<AuthSessionVerifier>(relaxed = true)
    private val onboarding = mockk<PlanOnboardingStore>(relaxed = true)
    private val verifiedUser = io.github.jan.supabase.auth.user.UserInfo(aud = "authenticated", id = owner, email = "test@example.com")
    private fun token(subject: String) = "e30." + Base64.getUrlEncoder().withoutPadding()
        .encodeToString("{\"sub\":\"$subject\"}".toByteArray()) + ".signature"
    private fun repository(accessToken: String = token(owner)): SupabaseAuthRepository {
        every { client.pluginManager } returns mockk {
            every { installedPlugins } returns mapOf(Auth.key to auth)
        }
        coEvery { api.login(any()) } returns ApiResponse.Success(
            SessionEnvelopeDto(accessToken, "refresh", 3600, "bearer", owner))
        coEvery { verifier.retrieveUser(any()) } returns verifiedUser
        every { verifier.isOnline() } returns true
        coEvery { auth.importSession(capture(imported), any(), any()) } returns Unit
        every { auth.currentSessionOrNull() } answers { if (imported.isCaptured) imported.captured else null }
        every { coordinator.currentOwner } returns LocalOwner(owner)
        every { coordinator.remoteSession } returns MutableStateFlow(RemoteSession.Absent)
        every { coordinator.localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        return SupabaseAuthRepository(api, storage, coordinator, client,
            mockk<PendingChangesRepository>(relaxed = true), gate, verifier, onboarding)
    }
    private val credentials = AuthCredentials("test@example.com", "Password123")

    @Test fun `registration preserves existing account validation rate limit and offline results`() = runTest {
        val repo = repository()
        coEvery { api.register(any()) } returns ApiResponse.Error(409, null)
        assertEquals(com.kipu.app.feature.auth.domain.model.AuthResult.AccountAlreadyExists, repo.register(credentials).getOrThrow())
        coEvery { api.register(any()) } returns ApiResponse.Error(422, null)
        assertEquals("Error al procesar el registro.", repo.register(credentials).exceptionOrNull()?.message)
        coEvery { api.register(any()) } returns ApiResponse.Error(429, null, retryAfter = 10)
        assertEquals("Demasiados intentos. Intenta en 10 segundos.", repo.register(credentials).exceptionOrNull()?.message)
        assertTrue(repo.cooldownState.value.isBlocked)
        coEvery { api.register(any()) } returns ApiResponse.NetworkFailure(java.io.IOException("offline"))
        assertEquals("Se requiere conexión a internet para registrarse.", repo.register(credentials).exceptionOrNull()?.message)
    }

    @Test fun `registration marker storage failure does not crash registration`() = runTest {
        val repo = repository()
        coEvery { api.register(any()) } returns ApiResponse.Success(RegisterResponseDto("ok"))
        coEvery { onboarding.registered(any()) } throws java.io.IOException("commit failed")
        assertTrue(repo.register(credentials).getOrThrow() is com.kipu.app.feature.auth.domain.model.AuthResult.ConfirmationRequired)
    }

    @Test fun `unconfirmed login returns confirmation requirement without activating a session`() = runTest {
        val repo = repository()
        coEvery { api.login(any()) } returns ApiResponse.Error(403, ProblemDto(type = "email_not_confirmed"))
        assertEquals(com.kipu.app.feature.auth.domain.model.AuthResult.ConfirmationRequired(credentials.email), repo.signIn(credentials).getOrThrow())
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()); storage.save(any()); auth.importSession(any(), any(), any()) }
    }

    @Test fun `verified code persists setup pending before session is exposed`() = runTest {
        val repo = repository()
        coEvery { api.verifyOtp(any()) } returns ApiResponse.Success(SessionEnvelopeDto(token(owner), "refresh", 3600, "bearer", owner))
        assertTrue(repo.verifyOtp(credentials.email, "123456").isSuccess)
        coVerifyOrder { onboarding.markSetupPending(owner); storage.save(any()); coordinator.setActiveOwner(owner) }
    }

    @Test fun `unrelated forbidden login keeps neutral credentials error`() = runTest {
        val repo = repository()
        coEvery { api.login(any()) } returns ApiResponse.Error(403, ProblemDto(type = "forbidden"))
        assertEquals("Correo o contraseña incorrectos.", repo.signIn(credentials).exceptionOrNull()?.message)
        coVerify(exactly = 0) { onboarding.registered(any()) }
    }

    @Test fun `sign in binds JWT subject and reuses memory without storage reads`() = runTest {
        assertTrue(repository().signIn(credentials).isSuccess)
        val provider = SupabaseAuthenticatedSessionProvider(client, storage, coordinator, gate)
        repeat(4) { assertEquals(owner, provider.currentSession()!!.userId.toString()) }
        coVerify(exactly = 1) { storage.load() }
        coVerify(exactly = 1) { storage.save(any()) }
    }

    @Test fun `different JWT subject rejects envelope before import or owner activation`() = runTest {
        assertTrue(repository(token("22222222-2222-4222-8222-222222222222")).signIn(credentials).isFailure)
        coVerify(exactly = 0) { auth.importSession(any(), any(), any()) }
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        coVerify(exactly = 0) { auth.clearSession(); storage.delete(); coordinator.clearActiveOwner(false) }
    }

    @Test fun `malformed token fails closed`() = runTest {
        assertTrue(repository("not-a-jwt").signIn(credentials).isFailure)
        coVerify(exactly = 0) { storage.save(any()); coordinator.setActiveOwner(any()) }
    }

    @Test fun `encrypted persistence failure clears imported session and returns login error`() = runTest {
        val repo = repository()
        coEvery { storage.save(any()) } throws java.io.IOException("disk full")
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 1) { auth.importSession(any(), any(), any()) }
        coVerify(exactly = 1) { coordinator.setActiveOwner(owner) }
        coVerify { auth.clearSession(); storage.delete() }
    }

    @Test fun `restoration rejects stored owner inconsistent with token`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(StoredAuthSession(
            token("other-owner"), "refresh", 3600, "bearer", owner, java.time.Instant.now().epochSecond + 3600))
        assertTrue(repo.restoreSession().isFailure)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        coVerify { auth.clearSession(); storage.delete() }
    }
    @Test fun `Auth rejects invalid signature despite matching payload and owner stays inactive`() = runTest {
        val repo = repository()
        coEvery { verifier.retrieveUser(any()) } throws IllegalStateException("Auth 401 invalid JWT signature/header")
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()); auth.importSession(any(), any(), any()); storage.save(any()) }
        coVerify(exactly = 0) { auth.clearSession(); storage.delete() }
    }

    @Test fun `Auth user id must match subject and envelope`() = runTest {
        val repo = repository()
        coEvery { verifier.retrieveUser(any()) } returns verifiedUser.copy(id = "other")
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        coVerify(exactly = 0) { auth.clearSession(); storage.delete(); coordinator.clearActiveOwner(false) }
    }

    @Test fun `returned Auth user is imported and persisted before owner activates`() = runTest {
        val repo = repository()
        assertTrue(repo.signIn(credentials).isSuccess)
        assertEquals(verifiedUser, imported.captured.user)
        coVerifyOrder { verifier.retrieveUser(any()); auth.importSession(any(), any(), any()); storage.save(any()); coordinator.setActiveOwner(owner) }
        coVerify { storage.save(match { StoredAuthSession.parse(it)?.verifiedUser == verifiedUser }) }
    }

    private fun stored(verified: Boolean = true) = StoredAuthSession(token(owner), "refresh", 3600, "bearer", owner,
        java.time.Instant.now().epochSecond + 3600, verifiedUser.takeIf { verified })

    @Test fun `offline startup accepts only previously verified encrypted session without network wait`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        assertTrue(repo.restoreSession().isSuccess)
        coVerify(exactly = 0) { verifier.retrieveUser(any()); auth.refreshSession(any()) }
        coVerify { coordinator.setActiveOwner(owner) }
        verify(exactly = 1) { verifier.whenOnline(any()) }
    }

    @Test fun `offline legacy unverified session never activates owner`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        coEvery { storage.load() } returns StoredAuthSession.encode(stored(false))
        assertTrue(repo.restoreSession().isFailure)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
    }

    @Test fun `online restoration rejects Auth identity mismatch even with previous verification`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } returns verifiedUser.copy(id = "other")
        assertTrue(repo.restoreSession().isFailure)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        coVerify { storage.delete(); auth.clearSession() }
    }

    @Test fun `online restoration transport outage retains verified session and schedules retry`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } throws java.io.IOException("network lost")
        assertTrue(repo.restoreSession().isSuccess)
        coVerify { coordinator.setActiveOwner(owner) }
        verify { verifier.whenOnline(any()) }
    }

    private fun authRest(code: String, status: io.ktor.http.HttpStatusCode): io.github.jan.supabase.auth.exception.AuthRestException {
        val request = mockk<io.ktor.client.request.HttpRequest> {
            every { url } returns io.ktor.http.Url("https://example.test")
            every { headers } returns io.ktor.http.Headers.Empty
            every { method } returns io.ktor.http.HttpMethod.Post
        }
        val call = mockk<io.ktor.client.call.HttpClientCall> { every { this@mockk.request } returns request }
        val response = mockk<io.ktor.client.statement.HttpResponse> {
            every { this@mockk.call } returns call
            every { this@mockk.status } returns status
        }
        return io.github.jan.supabase.auth.exception.AuthRestException(code, "failure", response)
    }

    @Test fun `auth service 5xx during online restoration keeps verified session and schedules retry`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } throws authRest("unexpected_failure", io.ktor.http.HttpStatusCode.ServiceUnavailable)
        assertTrue(repo.restoreSession().isSuccess)
        coVerify { coordinator.setActiveOwner(owner) }
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()) }
        verify { verifier.whenOnline(any()) }
    }

    @Test fun `auth service 401 during online restoration still clears the session`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } throws authRest("bad_jwt", io.ktor.http.HttpStatusCode.Unauthorized)
        assertTrue(repo.restoreSession().isFailure)
        coVerify { storage.delete() }
    }

    @Test fun `auth service 5xx on background revalidation keeps verified owner`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        val action = slot<suspend () -> Unit>()
        every { verifier.whenOnline(capture(action)) } returns kotlinx.coroutines.Job()
        assertTrue(repo.restoreSession().isSuccess)
        coEvery { verifier.retrieveUser(any()) } throws authRest("unexpected_failure", io.ktor.http.HttpStatusCode.BadGateway)
        val job = async { action.captured.invoke() }
        runCurrent()
        job.cancel()
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()) }
    }

    private fun rotatedSession(subject: String = owner) = UserSession(
        accessToken = token(subject), refreshToken = "rotated", expiresIn = 3600, tokenType = "bearer",
        user = io.github.jan.supabase.auth.user.UserInfo(aud = "authenticated", id = subject),
        expiresAt = kotlin.time.Instant.fromEpochSeconds(java.time.Instant.now().epochSecond + 3600))

    @Test fun `expired token refreshed for same owner then auth 503 keeps verified owner and rotated credentials`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1))
        coEvery { auth.refreshSession(any()) } returns rotatedSession()
        coEvery { verifier.retrieveUser(any()) } throws authRest("unexpected_failure", io.ktor.http.HttpStatusCode.ServiceUnavailable)
        assertTrue(repo.restoreSession().isSuccess)
        coVerify { coordinator.setActiveOwner(owner) }
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()) }
        coVerify { storage.save(match { StoredAuthSession.parse(it)?.let { s -> s.refreshToken == "rotated" && s.verifiedUser == verifiedUser } == true }) }
        verify { verifier.whenOnline(any()) }
    }

    @Test fun `background revalidation after refresh then 503 retries with the rotated refresh token`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        val persisted = java.util.concurrent.atomic.AtomicReference(StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1)))
        coEvery { storage.load() } answers { persisted.get() }
        coEvery { storage.save(any()) } answers { persisted.set(firstArg()) }
        val action = slot<suspend () -> Unit>()
        every { verifier.whenOnline(capture(action)) } returns kotlinx.coroutines.Job()
        assertTrue(repo.restoreSession().isSuccess)
        coEvery { auth.refreshSession("refresh") } returns rotatedSession()
        coEvery { verifier.retrieveUser(any()) } throws authRest("unexpected_failure", io.ktor.http.HttpStatusCode.ServiceUnavailable)
        val job = async { action.captured.invoke() }
        runCurrent()
        // Auth calls run on Dispatchers.IO (withIsolatedNetworkCall), so runCurrent() alone does not wait for them.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.withTimeout(10_000) {
                while (StoredAuthSession.parse(persisted.get())?.refreshToken != "rotated") kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
        assertEquals("rotated", StoredAuthSession.parse(persisted.get())?.refreshToken)
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()) }
    }

    @Test fun `expired token refreshed for same owner then auth 401 still clears the session`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1))
        coEvery { auth.refreshSession(any()) } returns rotatedSession()
        coEvery { verifier.retrieveUser(any()) } throws authRest("bad_jwt", io.ktor.http.HttpStatusCode.Unauthorized)
        assertTrue(repo.restoreSession().isFailure)
        coVerify { storage.delete() }
    }

    @Test fun `expired token refreshed for a different owner clears the session`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1))
        coEvery { auth.refreshSession(any()) } returns rotatedSession("22222222-2222-4222-8222-222222222222")
        assertTrue(repo.restoreSession().isFailure)
        coVerify { storage.delete() }
    }

    @Test fun `owner stays inactive until Auth verification finishes during welcome`() = runTest {
        val repo = repository()
        val verification = kotlinx.coroutines.CompletableDeferred<io.github.jan.supabase.auth.user.UserInfo>()
        coEvery { verifier.retrieveUser(any()) } coAnswers { verification.await() }
        val entry = com.kipu.app.feature.auth.presentation.SessionEntryCurtain()
        entry.start(credentials.email)
        val login = async { repo.signIn(credentials) }
        runCurrent()
        assertNotNull(entry.state.value)
        assertFalse(login.isCompleted)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        verification.complete(verifiedUser)
        assertTrue(login.await().isSuccess)
    }

    @Test fun `offline verified session is revalidated after network becomes available`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        val action = slot<suspend () -> Unit>()
        every { verifier.whenOnline(capture(action)) } returns kotlinx.coroutines.Job()
        assertTrue(repo.restoreSession().isSuccess)
        coVerify(exactly = 0) { verifier.retrieveUser(any()) }
        action.captured.invoke()
        coVerify(exactly = 1) { verifier.retrieveUser(any()) }
        coVerify { storage.save(match { StoredAuthSession.parse(it)?.verifiedUser == verifiedUser }) }
    }

    @Test fun `Auth rejection on deferred revalidation clears previously verified owner`() = runTest {
        val repo = repository()
        every { verifier.isOnline() } returns false
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        val action = slot<suspend () -> Unit>()
        every { verifier.whenOnline(capture(action)) } returns kotlinx.coroutines.Job()
        assertTrue(repo.restoreSession().isSuccess)
        coEvery { verifier.retrieveUser(any()) } throws IllegalStateException("Auth rejected signature")
        action.captured.invoke()
        coVerify { storage.delete(); coordinator.clearActiveOwner(false); auth.clearSession() }
    }

    @Test fun `verification deadline clears session and never activates owner`() = runTest {
        val repo = repository()
        coEvery { verifier.retrieveUser(any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        val result = repo.signIn(credentials)
        assertTrue(result.isFailure)
        assertEquals(0L, testScheduler.currentTime)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()); auth.importSession(any(), any(), any()) }
        coVerify(exactly = 0) { auth.clearSession(); storage.delete(); coordinator.clearActiveOwner(false) }
    }

    @Test fun `caller cancellation during verification propagates after cleanup`() = runTest {
        val repo = repository()
        coEvery { verifier.retrieveUser(any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        val login = async { repo.signIn(credentials) }
        runCurrent()
        login.cancel()
        login.join()
        assertTrue(login.isCancelled)
        coVerify(exactly = 0) { coordinator.setActiveOwner(any()) }
        coVerify(exactly = 0) { auth.clearSession(); storage.delete() }
    }

    @Test fun `sign out attempts local deletion when owner clearing fails`() = runTest {
        val repo = repository()
        coEvery { coordinator.clearActiveOwner(true) } throws IllegalStateException("failure")
        assertTrue(repo.signOut(true).isFailure)
        coVerify(exactly = 1) { storage.delete() }
    }
    @Test fun `refresh timeout releases gate for sign out`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1))
        coEvery { auth.refreshSession(any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        val result = repo.restoreSession()
        assertTrue(result.isSuccess)
        coVerify { coordinator.updateRemoteSession(RemoteSession.RefreshRequired(owner)) }
        assertTrue(repo.signOut(true).isSuccess)
        coVerify { storage.delete() }
    }

    @Test fun `sign in timeout before activation preserves previous session`() = runTest {
        val repo = repository()
        val existing = mockk<UserSession>()
        every { auth.currentSessionOrNull() } returns existing
        every { coordinator.remoteSession } returns MutableStateFlow(RemoteSession.RefreshRequired(owner))
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()); auth.clearSession() }
    }

    @Test fun `sign in verification timeout preserves verified local owner without SDK session`() = runTest {
        val repo = repository()
        every { auth.currentSessionOrNull() } returns null
        every { coordinator.remoteSession } returns MutableStateFlow(RemoteSession.RefreshRequired(owner))
        coEvery { storage.load() } returns StoredAuthSession.encode(stored())
        coEvery { verifier.retrieveUser(any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()); auth.clearSession() }
    }

    @Test fun `sign in snapshot storage error returns failure preserving existing session`() = runTest {
        val repo = repository()
        every { auth.currentSessionOrNull() } returns mockk<UserSession>()
        coEvery { storage.load() } throws java.io.IOException("unavailable")
        assertTrue(repo.signIn(credentials).isFailure)
        coVerify(exactly = 0) { auth.importSession(any(), any(), any()); auth.clearSession(); storage.delete(); coordinator.clearActiveOwner(any()) }
    }

    @Test fun `OTP snapshot storage error returns failure preserving existing session`() = runTest {
        val repo = repository()
        every { auth.currentSessionOrNull() } returns mockk<UserSession>()
        coEvery { api.verifyOtp(any()) } returns ApiResponse.Success(SessionEnvelopeDto(token(owner), "refresh", 3600, "bearer", owner))
        coEvery { storage.load() } throws java.io.IOException("unavailable")
        assertTrue(repo.verifyOtp(credentials.email, "123456").isFailure)
        coVerify(exactly = 0) { auth.importSession(any(), any(), any()); auth.clearSession(); storage.delete(); coordinator.clearActiveOwner(any()) }
    }

    @Test fun `revoked refresh reports reauthentication without deleting verified owner`() = runTest {
        val repo = repository()
        coEvery { storage.load() } returns StoredAuthSession.encode(stored().copy(expiresAtEpochSeconds = 1))
        val request = mockk<io.ktor.client.request.HttpRequest> {
            every { url } returns io.ktor.http.Url("https://example.test")
            every { headers } returns io.ktor.http.Headers.Empty
            every { method } returns io.ktor.http.HttpMethod.Post
        }
        val call = mockk<io.ktor.client.call.HttpClientCall> { every { this@mockk.request } returns request }
        val response = mockk<io.ktor.client.statement.HttpResponse> {
            every { this@mockk.call } returns call
            every { status } returns io.ktor.http.HttpStatusCode.Unauthorized
        }
        coEvery { auth.refreshSession(any()) } throws io.github.jan.supabase.auth.exception.AuthRestException(
            "refresh_token_already_used", "revoked", response)
        assertTrue(repo.restoreSession().isSuccess)
        coVerify { coordinator.updateRemoteSession(RemoteSession.ReauthenticationRequired(owner)) }
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()) }
    }
    @Test fun `restore preserves encrypted session on transient storage error`() = runTest {
        val repo = repository()
        coEvery { storage.load() } throws java.io.IOException("unavailable")
        assertTrue(repo.restoreSession().isFailure)
        coVerify(exactly = 0) { storage.delete(); coordinator.clearActiveOwner(any()); auth.clearSession() }
    }
}
