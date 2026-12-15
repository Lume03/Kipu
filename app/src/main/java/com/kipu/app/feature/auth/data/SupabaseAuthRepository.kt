package com.kipu.app.feature.auth.data

import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.network.requiresReauthentication
import kotlinx.coroutines.CancellationException
import com.kipu.app.core.security.KeystoreEncryptedSessionStorage
import com.kipu.app.core.security.accessTokenSubject
import com.kipu.app.core.security.StoredAuthSession
import com.kipu.app.core.session.PendingChangesRepository
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.auth.data.remote.ApiResponse
import com.kipu.app.feature.auth.data.remote.AuthApi
import com.kipu.app.feature.auth.data.remote.LoginRequestDto
import com.kipu.app.feature.auth.data.remote.RegisterRequestDto
import com.kipu.app.feature.auth.data.remote.ResendOtpRequestDto
import com.kipu.app.feature.auth.data.remote.VerifyOtpRequestDto
import com.kipu.app.feature.auth.domain.model.OtpException
import com.kipu.app.feature.auth.domain.model.OtpFailure
import com.kipu.app.feature.auth.domain.AuthRepository
import com.kipu.app.feature.auth.domain.PasswordValidator
import com.kipu.app.feature.auth.domain.model.AuthCredentials
import com.kipu.app.feature.auth.domain.model.AuthResult
import com.kipu.app.feature.auth.domain.model.CooldownState
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Digits in the confirmation code mailed at registration (Supabase email OTP default). */
const val OTP_LENGTH = 6

@Singleton
class SupabaseAuthRepository @Inject constructor(
    private val authApi: AuthApi,
    private val sessionStorage: KeystoreEncryptedSessionStorage,
    private val sessionCoordinator: SessionCoordinator,
    private val supabaseClient: SupabaseClient,
    private val pendingChangesRepository: PendingChangesRepository,
    private val sessionGate: AuthSessionGate,
    private val verifier: AuthSessionVerifier,
    private val planOnboarding: PlanOnboardingStore,
) : AuthRepository {

    private var revalidationJob: kotlinx.coroutines.Job? = null

    private val _cooldownState = MutableStateFlow(CooldownState())
    override val cooldownState: StateFlow<CooldownState> = _cooldownState.asStateFlow()

    override suspend fun register(credentials: AuthCredentials): Result<AuthResult> {
        val emailValidation = PasswordValidator.validateEmail(credentials.email)
        if (!emailValidation.isValid) {
            return Result.failure(Exception((emailValidation as PasswordValidator.ValidationResult.Invalid).reason))
        }
        val passwordValidation = PasswordValidator.validatePassword(credentials.password)
        if (!passwordValidation.isValid) {
            return Result.failure(Exception((passwordValidation as PasswordValidator.ValidationResult.Invalid).reason))
        }

        val normalizedEmail = PasswordValidator.normalizeEmail(credentials.email)
        val response = authApi.register(
            RegisterRequestDto(
                email = normalizedEmail,
                password = credentials.password,
            )
        )

        return when (response) {
            is ApiResponse.Success -> {
                markRegistered(normalizedEmail)
                Result.success(AuthResult.ConfirmationRequired(normalizedEmail))
            }
            is ApiResponse.Error -> {
                when (response.statusCode) {
                    409 -> Result.success(AuthResult.AccountAlreadyExists)
                    429 -> {
                        val retry = response.retryAfter ?: 60
                        _cooldownState.value = CooldownState(retry, Instant.now().plusSeconds(retry.toLong()))
                        Result.failure(Exception("Demasiados intentos. Intenta en $retry segundos."))
                    }
                    else -> Result.failure(Exception("Error al procesar el registro."))
                }
            }
            is ApiResponse.NetworkFailure -> {
                Result.failure(Exception("Se requiere conexión a internet para registrarse."))
            }
        }
    }

    override suspend fun signIn(credentials: AuthCredentials): Result<AuthResult> =
        sessionGate.exclusive {
            try {
                withAuthTimeout { signInExclusive(credentials) }
            } catch (error: java.net.SocketTimeoutException) {
                Result.failure(Exception("Tiempo de espera agotado. Revisa tu red e intenta nuevamente.", error))
            }
        }

    private suspend fun signInExclusive(credentials: AuthCredentials): Result<AuthResult> {
        if (_cooldownState.value.isBlocked) {
            return Result.failure(Exception("Espera antes de intentar nuevamente."))
        }

        val emailValidation = PasswordValidator.validateEmail(credentials.email)
        if (!emailValidation.isValid) {
            return Result.failure(Exception("Correo o contraseña incorrectos."))
        }
        val passwordValidation = PasswordValidator.validatePassword(credentials.password)
        if (!passwordValidation.isValid) {
            return Result.failure(Exception("Correo o contraseña incorrectos."))
        }

        val normalizedEmail = PasswordValidator.normalizeEmail(credentials.email)
        val response = authApi.login(
            LoginRequestDto(
                email = normalizedEmail,
                password = credentials.password,
            )
        )

        return when (response) {
            is ApiResponse.Success -> activateSession(response.data, normalizedEmail)
            is ApiResponse.Error -> {
                when (response.statusCode) {
                    403 -> if (response.problem?.type?.substringAfterLast('/') == "email_not_confirmed") {
                        markRegistered(normalizedEmail)
                        Result.success(AuthResult.ConfirmationRequired(normalizedEmail))
                    } else Result.failure(Exception("Correo o contraseña incorrectos."))
                    429 -> {
                        val retry = response.retryAfter ?: 60
                        _cooldownState.value = CooldownState(retry, Instant.now().plusSeconds(retry.toLong()))
                        Result.failure(Exception("Demasiados intentos. Intenta en $retry segundos."))
                    }
                    else -> {
                        // FR-004: Neutral error response
                        Result.failure(Exception("Correo o contraseña incorrectos."))
                    }
                }
            }
            is ApiResponse.NetworkFailure -> {
                Result.failure(Exception("Se requiere conexión a internet para iniciar sesión."))
            }
        }
    }

    /** Imports the verified session, binds the owner and exposes it; shared by sign-in and code confirmation. */
    private suspend fun activateSession(
        envelope: com.kipu.app.feature.auth.data.remote.SessionEnvelopeDto,
        normalizedEmail: String,
        completingSignup: Boolean = false,
    ): Result<AuthResult> {
        val previousSession = supabaseClient.auth.currentSessionOrNull()
        val previousOwner = sessionCoordinator.currentOwner
        val previousRemote = sessionCoordinator.remoteSession.value
        val previousStored = try {
            sessionStorage.load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(error)
        }
        var importStarted = false
        suspend fun rollback() {
            if (!importStarted) return
            if (previousSession != null) {
                supabaseClient.auth.importSession(previousSession, autoRefresh = false)
            } else {
                supabaseClient.auth.clearSession()
            }
            // Storage may still be failing (e.g. disk full); rollback must never throw past the Result contract.
            runCatching { if (previousStored != null) sessionStorage.save(previousStored) else sessionStorage.delete() }
                .onFailure { runCatching { sessionStorage.delete() } }
            if (previousOwner != null) sessionCoordinator.setActiveOwner(previousOwner.verifiedUserId)
            else sessionCoordinator.clearActiveOwner(false)
            sessionCoordinator.updateRemoteSession(previousRemote)
        }
        return try {
            check(accessTokenSubject(envelope.accessToken) == envelope.userId) { "Auth subject mismatch" }
            val verifiedUser = verifier.retrieveUser(envelope.accessToken)
            check(verifiedUser.id == envelope.userId) { "Auth user mismatch" }
            val now = Instant.now()
            val stored = StoredAuthSession(
                accessToken = envelope.accessToken,
                refreshToken = envelope.refreshToken,
                expiresIn = envelope.expiresIn,
                tokenType = envelope.tokenType,
                userId = envelope.userId,
                expiresAtEpochSeconds = now.plusSeconds(envelope.expiresIn).epochSecond,
                verifiedUser = verifiedUser,
            )
            // Runs while the entry curtain animates, before any owner is exposed.
            importStarted = true
            supabaseClient.auth.importSession(stored.toUserSession(), autoRefresh = false)
            if (completingSignup) planOnboarding.markSetupPending(envelope.userId)
            sessionStorage.save(StoredAuthSession.encode(stored))
            planOnboarding.bindRegisteredOwner(normalizedEmail, envelope.userId)
            sessionCoordinator.setActiveOwner(envelope.userId)
            sessionCoordinator.updateRemoteSession(
                RemoteSession.Valid(envelope.userId, now.plusSeconds(envelope.expiresIn))
            )
            _cooldownState.value = CooldownState(0, null)
            Result.success(AuthResult.Success(envelope.userId))
        } catch (e: CancellationException) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { rollback() }
            throw e
        } catch (e: Exception) {
            rollback()
            SecureLog.e("SupabaseAuthRepository", "Failed to activate owner session", e)
            Result.failure(Exception(
                if (isTransportFailure(e)) "Error de red. Revisa tu conexi\u00f3n e intenta nuevamente."
                else "Error al inicializar la sesi\u00f3n.", e))
        }
    }

    private suspend fun clearFailedSession() {
        revalidationJob?.cancel()
        revalidationJob = null
        runCatching { supabaseClient.auth.clearSession() }
        sessionStorage.delete()
        sessionCoordinator.clearActiveOwner(explicit = false)
        sessionCoordinator.updateRemoteSession(RemoteSession.Absent)
    }

    override suspend fun verifyOtp(email: String, code: String): Result<AuthResult> =
        sessionGate.exclusive {
            try {
                withAuthTimeout { verifyOtpExclusive(email, code) }
            } catch (error: java.net.SocketTimeoutException) {
                Result.failure(OtpException(OtpFailure.OFFLINE))
            }
        }

    private suspend fun verifyOtpExclusive(email: String, code: String): Result<AuthResult> {
        val normalizedEmail = PasswordValidator.normalizeEmail(email)
        val digits = code.filter(Char::isDigit)
        if (digits.length != OTP_LENGTH) return Result.failure(OtpException(OtpFailure.INVALID))
        return when (val response = authApi.verifyOtp(VerifyOtpRequestDto(normalizedEmail, digits))) {
            is ApiResponse.Success -> activateSession(response.data, normalizedEmail, completingSignup = true)
            is ApiResponse.Error -> Result.failure(
                when (response.statusCode) {
                    429 -> OtpException(OtpFailure.LOCKED, retryAfterSeconds = response.retryAfter ?: 300)
                    410 -> OtpException(OtpFailure.EXPIRED)
                    400, 401, 403, 422 -> when (response.problem?.type?.substringAfterLast('/')) {
                        "otp_expired" -> OtpException(OtpFailure.EXPIRED)
                        "otp_locked" -> OtpException(OtpFailure.LOCKED, retryAfterSeconds = response.retryAfter ?: 300)
                        else -> OtpException(OtpFailure.INVALID, attemptsLeft = response.problem?.attemptsLeft)
                    }
                    else -> OtpException(OtpFailure.UNKNOWN)
                }
            )
            is ApiResponse.NetworkFailure -> Result.failure(OtpException(OtpFailure.OFFLINE))
        }
    }

    override suspend fun resendOtp(email: String): Result<Unit> {
        val normalizedEmail = PasswordValidator.normalizeEmail(email)
        return when (val response = authApi.resendOtp(ResendOtpRequestDto(normalizedEmail))) {
            is ApiResponse.Success -> Result.success(Unit)
            is ApiResponse.Error -> Result.failure(
                if (response.statusCode == 429) OtpException(OtpFailure.LOCKED, retryAfterSeconds = response.retryAfter ?: 60)
                else OtpException(OtpFailure.UNKNOWN)
            )
            is ApiResponse.NetworkFailure -> Result.failure(OtpException(OtpFailure.OFFLINE))
        }
    }

    override suspend fun signOut(explicit: Boolean): Result<Unit> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            sessionGate.exclusive { signOutExclusive(explicit) }
        }

    private suspend fun signOutExclusive(explicit: Boolean): Result<Unit> = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        revalidationJob?.cancel()
        revalidationJob = null
        try {
            val ownerId = sessionCoordinator.currentOwner?.verifiedUserId
            if (ownerId != null) {
                runCatching { UUID.fromString(ownerId) }.getOrNull()?.let { userId ->
                    try {
                        pendingChangesRepository.markWaitingForAuth(userId)
                    } catch (_: Exception) {
                        com.kipu.app.core.logging.SecureLog.w("AuthRepository", "Could not mark pending changes for authentication")
                    }
                }
            }
            try {
                sessionCoordinator.clearActiveOwner(explicit)
            } finally {
                sessionStorage.delete()
            }
            sessionCoordinator.updateRemoteSession(RemoteSession.Absent)
            try {
                supabaseClient.auth.signOut()
            } catch (_: Exception) {
                // Ignore remote network sign-out failure on offline logout per FR-016
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun verifyStoredSession(stored: StoredAuthSession): StoredAuthSession {
        val user = verifier.retrieveUser(stored.accessToken)
        check(user.id == stored.userId && accessTokenSubject(stored.accessToken) == user.id) { "Auth user mismatch" }
        return stored.copy(verifiedUser = user)
    }

    /** The marker only decides whether plan onboarding opens later; a storage failure must not crash the flow. */
    private suspend fun markRegistered(email: String) {
        try {
            planOnboarding.registered(email)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SecureLog.e("SupabaseAuthRepository", "Could not persist the registration marker", error)
        }
    }

    private fun isTransportFailure(error: Throwable): Boolean =
        error is java.io.IOException || error is java.nio.channels.UnresolvedAddressException ||
            error is io.ktor.client.plugins.HttpRequestTimeoutException ||
            // A 5xx from the auth service is an outage, not proof that the session is invalid.
            (error is io.github.jan.supabase.exceptions.RestException && error.statusCode >= 500) ||
            (error is io.ktor.client.plugins.ServerResponseException) ||
            error.cause?.let(::isTransportFailure) == true

    private fun scheduleRevalidation(stored: StoredAuthSession) {
        revalidationJob?.cancel()
        revalidationJob = verifier.whenOnline {
            // Network callbacks run in an application scope and never hold startup open.
            while (sessionCoordinator.currentOwner?.verifiedUserId == stored.userId) {
                val done = sessionGate.exclusive {
                    if (sessionCoordinator.currentOwner?.verifiedUserId != stored.userId) return@exclusive true
                    try {
                        val encoded = try {
                            sessionStorage.load()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            return@exclusive false
                        }
                        val current = encoded?.let(StoredAuthSession::parse) ?: return@exclusive true
                        if (current.userId != stored.userId) return@exclusive true
                        val candidate = if (current.hasValidAccessToken(Instant.now())) current else {
                            val refreshed = withAuthTimeout { supabaseClient.auth.refreshSession(current.refreshToken) }
                            check(refreshed.user?.id == current.userId) { "Auth user mismatch" }
                            StoredAuthSession.fromUserSession(refreshed, current.userId, Instant.now())
                                .copy(verifiedUser = current.verifiedUser).also { rotated ->
                                    // Persist the rotated refresh token before verification so a retry never reuses the old one.
                                    sessionStorage.save(StoredAuthSession.encode(rotated))
                                }
                        }
                        val verified = verifyStoredSession(candidate)
                        // Owner might have changed while Auth was in flight.
                        if (sessionCoordinator.currentOwner?.verifiedUserId != stored.userId) return@exclusive true
                        sessionStorage.save(StoredAuthSession.encode(verified))
                        supabaseClient.auth.importSession(verified.toUserSession(), autoRefresh = false)
                        sessionCoordinator.updateRemoteSession(RemoteSession.Valid(verified.userId,
                            Instant.ofEpochSecond(requireNotNull(verified.expiresAtEpochSeconds))))
                        true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (sessionCoordinator.currentOwner?.verifiedUserId != stored.userId) return@exclusive true
                        if (isTransportFailure(error)) false else {
                            // Do not cancel the currently executing revalidation while cleaning up.
                            revalidationJob = null
                            clearFailedSession()
                            true
                        }
                    }
                }
                if (done) break
                kotlinx.coroutines.delay(30_000L)
            }
        }
    }

    override suspend fun restoreSession(): Result<AuthResult?> = sessionGate.exclusive { restoreSessionExclusive() }

    private suspend fun restoreSessionExclusive(): Result<AuthResult?> {
        return try {
            val sessionJson = try {
                sessionStorage.load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return Result.failure(error)
            }
            if (sessionJson.isNullOrEmpty()) {
                sessionCoordinator.updateRemoteSession(RemoteSession.Absent)
                return Result.success(null)
            }
            val stored = StoredAuthSession.parse(sessionJson)
            if (stored == null) {
                sessionCoordinator.updateRemoteSession(RemoteSession.Absent)
                return Result.success(null)
            }
            val userId = stored.userId
            if (accessTokenSubject(stored.accessToken) != userId) {
                clearFailedSession()
                return Result.failure(IllegalStateException("Auth subject mismatch"))
            }
            if (stored.hasValidAccessToken(Instant.now())) {
                val verified = if (verifier.isOnline()) {
                    try {
                        verifyStoredSession(stored)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        // Only a transport outage permits use of an already verified encrypted session.
                        if (stored.verifiedUser?.id != userId || !isTransportFailure(error)) {
                            clearFailedSession()
                            return Result.failure(error)
                        }
                        stored
                    }
                } else {
                    if (stored.verifiedUser?.id != userId) {
                        clearFailedSession()
                        return Result.failure(IllegalStateException("Session requires online verification"))
                    }
                    stored
                }
                supabaseClient.auth.importSession(verified.toUserSession(), autoRefresh = false)
                sessionStorage.save(StoredAuthSession.encode(verified))
                sessionCoordinator.setActiveOwner(userId)
                if (!verifier.isOnline() || verified === stored) scheduleRevalidation(stored)
                sessionCoordinator.updateRemoteSession(
                    RemoteSession.Valid(userId, Instant.ofEpochSecond(requireNotNull(stored.expiresAtEpochSeconds)))
                )
                return Result.success(AuthResult.Success(userId))
            }
            if (!verifier.isOnline()) {
                if (stored.verifiedUser?.id != userId) {
                    clearFailedSession()
                    return Result.failure(IllegalStateException("Session requires online verification"))
                }
                sessionCoordinator.setActiveOwner(userId)
                sessionCoordinator.updateRemoteSession(RemoteSession.RefreshRequired(userId))
                scheduleRevalidation(stored)
                return Result.success(AuthResult.Success(userId))
            }

            var refreshError: Exception? = null
            val refreshed = try {
                withAuthTimeout { supabaseClient.auth.refreshSession(stored.refreshToken) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                refreshError = error
                null
            }
            if (refreshed != null && (refreshed.user?.id != userId || accessTokenSubject(refreshed.accessToken) != userId)) {
                clearFailedSession()
                sessionCoordinator.updateRemoteSession(RemoteSession.ReauthenticationRequired(userId))
                return Result.failure(IllegalStateException("La sesión restaurada no corresponde al usuario local"))
            }
            if (refreshed != null && refreshed.user?.id == userId) {
                val now = Instant.now()
                val rotated = StoredAuthSession.fromUserSession(refreshed, userId, now)
                var unverifiedRotation = false
                val updated = try {
                    verifyStoredSession(rotated)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // The refresh already matched the owner; an outage only postpones verification. Keep the
                    // previously verified principal and the rotated credentials so revalidation can retry.
                    if (stored.verifiedUser?.id != userId || !isTransportFailure(error)) throw error
                    unverifiedRotation = true
                    rotated.copy(verifiedUser = stored.verifiedUser)
                }
                try {
                    sessionStorage.save(StoredAuthSession.encode(updated))
                    supabaseClient.auth.importSession(updated.toUserSession(), autoRefresh = false)
                } catch (error: Exception) {
                    clearFailedSession()
                    throw error
                }
                sessionCoordinator.setActiveOwner(userId)
                if (unverifiedRotation) scheduleRevalidation(updated)
                sessionCoordinator.updateRemoteSession(RemoteSession.Valid(userId, now.plusSeconds(updated.expiresIn)))
            } else {
                if (refreshError?.let(::requiresReauthentication) == true) {
                    if (stored.verifiedUser?.id != userId) {
                        clearFailedSession()
                        return Result.failure(refreshError!!)
                    }
                    sessionCoordinator.setActiveOwner(userId)
                    sessionCoordinator.updateRemoteSession(RemoteSession.ReauthenticationRequired(userId))
                    return Result.success(AuthResult.Success(userId))
                }
                if (stored.verifiedUser?.id != userId || refreshError?.let(::isTransportFailure) != true) {
                    clearFailedSession()
                    return Result.failure(refreshError ?: IllegalStateException("Session verification failed"))
                }
                sessionCoordinator.setActiveOwner(userId)
                scheduleRevalidation(stored)
                sessionCoordinator.updateRemoteSession(
                    RemoteSession.RefreshRequired(userId)
                )
            }
            Result.success(AuthResult.Success(userId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            clearFailedSession()
            Result.failure(e)
        }
    }
}
