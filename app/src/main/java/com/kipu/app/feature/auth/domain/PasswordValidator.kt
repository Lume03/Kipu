package com.kipu.app.feature.auth.domain

/**
 * Validates password complexity and email format according to product policy.
 * Policy: 8-72 characters, at least one letter and at least one digit.
 */
object PasswordValidator {

    private fun normalized(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC)
    private fun codePoints(value: String): IntArray = normalized(value).codePoints().toArray()

    private const val MIN_LENGTH = 8
    private const val MAX_LENGTH = 72

    private val EMAIL_PATTERN = Regex(
        "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    fun hasMinLength(password: String): Boolean = normalized(password).length >= MIN_LENGTH
    fun hasLetter(password: String): Boolean = codePoints(password).any { Character.isLetter(it) }
    fun hasNumber(password: String): Boolean = codePoints(password).any { Character.getType(it) in listOf(Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt()) }
    fun hasSpecialChar(password: String): Boolean = password.any { !it.isLetterOrDigit() }
    fun passwordsMatch(password: String, confirm: String): Boolean = password.isNotEmpty() && password == confirm

    fun validatePassword(password: String): ValidationResult {
        if (!hasMinLength(password)) {
            return ValidationResult.Invalid("La contraseña debe tener al menos 8 caracteres.")
        }
        if (normalized(password).length > MAX_LENGTH) {
            return ValidationResult.Invalid("La contraseña no debe superar los 72 caracteres.")
        }
        if (!hasLetter(password)) {
            return ValidationResult.Invalid("La contraseña debe incluir al menos una letra.")
        }
        if (!hasNumber(password)) {
            return ValidationResult.Invalid("La contraseña debe incluir al menos un número.")
        }
        return ValidationResult.Valid
    }

    fun validatePasswordConfirmation(password: String, confirm: String): ValidationResult {
        if (confirm.isEmpty()) {
            return ValidationResult.Invalid("Por favor confirma tu contraseña.")
        }
        if (password != confirm) {
            return ValidationResult.Invalid("Las contraseñas no coinciden.")
        }
        return ValidationResult.Valid
    }

    fun validateEmail(email: String): ValidationResult {
        val trimmed = email.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult.Invalid("El correo no puede estar vacío.")
        }
        if (!EMAIL_PATTERN.matches(trimmed)) {
            return ValidationResult.Invalid("Formato de correo no válido.")
        }
        return ValidationResult.Valid
    }

    fun normalizeEmail(email: String): String = email.trim().lowercase()
    fun normalizePassword(password: String): String = normalized(password)

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
        val isValid: Boolean get() = this is Valid
    }
}
