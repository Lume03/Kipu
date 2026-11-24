package com.kipu.app.core.security

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

/**
 * Numeric keypad in Kipu's surfaces. [leadingKey] fills the bottom-left slot (biometrics or the
 * phone's own lock); the bottom-right slot deletes.
 */
@Composable
fun KipuPinKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    leadingKey: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                row.forEach { digit ->
                    DigitKey(digit, enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDigit(digit)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Box(Modifier.size(KeySize), contentAlignment = Alignment.Center) { leadingKey?.invoke() }
            DigitKey('0', enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDigit('0')
            }
            Box(
                Modifier
                    .size(KeySize)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Borrar dígito", onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Backspace,
                    contentDescription = "Borrar",
                    tint = rememberCalmEmeraldColors().primaryText.copy(alpha = if (enabled) 1f else 0.45f),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

private val KeySize = 72.dp

@Composable
private fun DigitKey(digit: Char, enabled: Boolean, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "keyPress")
    Box(
        Modifier
            .size(KeySize)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .shadow(if (pressed) 0.dp else 2.dp, CircleShape)
            .clip(CircleShape)
            .background(if (pressed) colors.primaryDeep.copy(alpha = 0.16f) else colors.surfaceCard)
            .border(1.5.dp, if (pressed) colors.primaryDeep else colors.borderSubtle, CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Dígito $digit" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            digit.toString(),
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) colors.primaryText else colors.secondaryMuted.copy(alpha = 0.6f),
        )
    }
}

/** Ghost round key for the keypad's leading slot. */
@Composable
fun KipuPinIconKey(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Box(
        Modifier
            .size(KeySize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = colors.primaryDeep, modifier = Modifier.size(32.dp))
    }
}

/** Status line under the dots: error in red, otherwise a muted hint. Keeps its height stable. */
@Composable
fun KipuPinMessage(text: String?, isError: Boolean, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    Text(
        text.orEmpty(),
        modifier = modifier.heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) colors.expenseText else colors.secondaryMuted,
        textAlign = TextAlign.Center,
    )
}
