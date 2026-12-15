package com.kipu.app.feature.auth.domain

import com.kipu.app.feature.auth.data.remote.ApiResponse
import com.kipu.app.feature.auth.data.remote.AuthApi
import com.kipu.app.feature.auth.data.remote.RecoveryRequestDto
import com.kipu.app.feature.auth.data.remote.VerifyOtpRequestDto
import javax.inject.Inject
import javax.inject.Singleton

internal const val RECOVERY_CODE_LENGTH = 6
internal const val OTP_RESEND_SECONDS = 60

class RecoveryRequestException(val retryAfterSeconds: Int = 0) : Exception(
    if (retryAfterSeconds > 0) "Demasiados intentos. Intenta en $retryAfterSeconds segundos."
    else "No se pudo solicitar la recuperación. Intenta nuevamente."
)

@Singleton
open class RequestPasswordRecovery @Inject constructor(
    private val authApi: AuthApi,
) {
    /**
     * Solicits password recovery instructions for the provided email via auth-access.
     * Complies with FR-008 and SC-002: always returns Success with the same neutral message
     * regardless of whether the email exists or not, and respects rate limiting (FR-050).
     */
    open suspend operator fun invoke(email: String): Result<Unit> {
        val validation = PasswordValidator.validateEmail(email)
        if (!validation.isValid) {
            return Result.failure(Exception("Formato de correo no válido."))
        }
        val normalized = PasswordValidator.normalizeEmail(email)
        return when (val response = authApi.recovery(RecoveryRequestDto(email = normalized))) {
            is ApiResponse.Success -> Result.success(Unit)
            is ApiResponse.Error -> {
                if (response.statusCode == 429) {
                    val retry = response.retryAfter ?: OTP_RESEND_SECONDS
                    Result.failure(RecoveryRequestException(retry.coerceIn(1, 3600)))
                } else if (response.statusCode >= 500) {
                    Result.failure(RecoveryRequestException())
                } else {
                    Result.success(Unit)
                }
            }
            is ApiResponse.NetworkFailure -> {
                Result.failure(Exception("Se requiere conexión a internet para solicitar la recuperación."))
            }
        }
    }
}

class RecoveryCodeException : Exception("El código es incorrecto, ya fue usado o venció. Puedes solicitar otro.")

@Singleton
class VerifyPasswordRecovery @Inject constructor(private val authApi: AuthApi) {
    suspend operator fun invoke(email: String, code: String): Result<String> =
        when (val response = authApi.verifyRecovery(VerifyOtpRequestDto(PasswordValidator.normalizeEmail(email), code))) {
            is ApiResponse.Success -> Result.success(response.data.accessToken)
            is ApiResponse.NetworkFailure ->
                Result.failure(Exception("Se requiere conexión a internet para verificar el código."))
            is ApiResponse.Error -> Result.failure(
                when (response.statusCode) {
                    429 -> RecoveryRequestException((response.retryAfter ?: OTP_RESEND_SECONDS).coerceIn(1, 3600))
                    in 500..599 -> Exception("No se pudo verificar el código. Intenta nuevamente.")
                    else -> RecoveryCodeException()
                }
            )
        }
}

@Singleton
open class CompletePasswordReset @Inject constructor(
    private val authApi: AuthApi,
) {
    open suspend operator fun invoke(accessToken: String?, newPassword: String): Result<Unit> {
        val validation = PasswordValidator.validatePassword(newPassword)
        if (validation is PasswordValidator.ValidationResult.Invalid) return Result.failure(Exception(validation.reason))
        if (accessToken.isNullOrBlank()) return Result.failure(RecoveryCodeException())
        // Sent exactly as typed, like login and register, so the new password signs in with the same input.
        return when (val response = authApi.updateRecoveryPassword(accessToken, newPassword)) {
            is ApiResponse.Success -> Result.success(Unit)
            is ApiResponse.NetworkFailure ->
                Result.failure(Exception("Se requiere conexión a internet para actualizar la contraseña."))
            is ApiResponse.Error -> Result.failure(
                when (response.statusCode) {
                    401, 403 -> RecoveryCodeException()
                    422 -> Exception("La contraseña no cumple los requisitos. Prueba con otra.")
                    else -> Exception("No se pudo actualizar la contraseña. Intenta nuevamente.")
                }
            )
        }
    }
}
