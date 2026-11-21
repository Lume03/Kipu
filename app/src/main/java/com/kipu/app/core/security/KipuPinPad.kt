package com.kipu.app.core.security

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

/**
 * Six dots that fill as digits are typed. [errorTick] changes on every rejected PIN to replay a
 * shake; the dots turn red while [isError].
 */
@Composable
fun KipuPinDots(filled: Int, isError: Boolean, errorTick: Int, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorTick) {
        if (errorTick > 0 && !reducedMotion) {
            shake.animateTo(0f, keyframes {
                durationMillis = 420
                -14f at 60; 12f at 120; -9f at 180; 7f at 240; -4f at 300; 0f at 420
            })
        }
    }
    Row(
        modifier
            .graphicsLayer { translationX = shake.value * density }
            .semantics(mergeDescendants = true) {
                contentDescription = "$filled de $KIPU_PIN_LENGTH dígitos ingresados"
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(KIPU_PIN_LENGTH) { index ->
            val on = index < filled
            val scale by animateFloatAsState(
                if (on) 1f else 0.8f,
                if (reducedMotion) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "pinDot",
            )
            val fill by animateColorAsState(
                when {
                    isError -> colors.expenseText
                    on -> colors.primaryDeep
                    else -> Color.Transparent
                },
                label = "pinDotColor",
            )
            Box(
                Modifier
                    .size(16.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(CircleShape)
                    .background(fill)
                    .border(2.dp, if (isError) colors.expenseText else if (on) colors.primaryDeep else colors.borderSubtle, CircleShape),
            )
        }
    }
}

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
        modifier.widthIn(max = 320.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit ->
                    DigitKey(digit, enabled, Modifier.weight(1f)) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDigit(digit)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.weight(1f).aspectRatio(1.35f), contentAlignment = Alignment.Center) { leadingKey?.invoke() }
            DigitKey('0', enabled, Modifier.weight(1f)) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDigit('0')
            }
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1.35f)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Borrar dígito", onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Backspace,
                    contentDescription = "Borrar",
                    tint = rememberCalmEmeraldColors().primaryText,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Box(
        modifier
            .aspectRatio(1.35f)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            digit.toString(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) colors.primaryText else colors.secondaryMuted,
        )
    }
}

/** Round icon key for the keypad's leading slot. */
@Composable
fun KipuPinIconKey(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(colors.incomeBg)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = colors.primaryDeep, modifier = Modifier.size(28.dp))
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
