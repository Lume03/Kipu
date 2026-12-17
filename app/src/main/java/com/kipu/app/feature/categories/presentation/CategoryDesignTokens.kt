package com.kipu.app.feature.categories.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Label
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.kipu.app.ui.component.resolveKipuIcon
import java.util.Locale

fun resolveCategoryIcon(iconId: String): ImageVector {
    val normalized = iconId.trim().lowercase(Locale.ROOT)
    // Preserve previous category icon mapping for the legacy "laptop" key.
    if (normalized == "laptop") return Icons.Default.Devices
    return resolveKipuIcon(iconId, fallback = Icons.Default.Label)
}

fun parseHexColor(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Color(0xFF0F766E)
    }
}
