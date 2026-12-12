package com.kipu.app.feature.categories.presentation

internal fun mapCategoryErrorToSpanish(error: Throwable?, fallback: String): String {
    val raw = error?.message?.trim().orEmpty()
    if (raw.isEmpty()) return fallback
    val lower = raw.lowercase()
    return when {
        lower.contains("no active") || lower.contains("owner changed") ->
            "No hay una sesión activa. Vuelve a intentarlo."
        lower.contains("does not belong") || lower.contains("another owner") || lower.contains("unavailable to this owner") ->
            "Esta categoría no se puede modificar."
        lower.contains("free plan") || lower.contains("blocked by the free") || lower.contains("quota") || lower.contains("limit") ->
            "Esta acción requiere el plan Pro."
        lower.contains("premium") ->
            "Esta función está disponible solo en el plan Pro."
        lower.contains("not found") || lower.contains("unavailable") ->
            "El elemento ya no está disponible. Actualiza e inténtalo de nuevo."
        lower.contains("revision") || lower.contains("already exists") ->
            "Los datos cambiaron recientemente. Actualiza e inténtalo de nuevo."
        lower.contains("inactive") ->
            "La categoría seleccionada está inactiva."
        lower.contains("normalized") || lower.contains("too long") || lower.contains("empty") || lower.contains("blank") ->
            "Revisa los datos ingresados e inténtalo de nuevo."
        else -> fallback
    }
}
