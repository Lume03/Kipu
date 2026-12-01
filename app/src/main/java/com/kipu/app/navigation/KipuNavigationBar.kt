package com.kipu.app.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.kipu.app.ui.theme.KipuEasingTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.KipuMotionTokens
import com.kipu.app.R
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

/** Root navigation styled to match the compact Planning reference and selected-state indicator. */
@Composable
fun KipuNavigationBar(
    currentRoute: String?,
    onNavigateToDinero: () -> Unit,
    onNavigateToMovimientos: () -> Unit,
    modifier: Modifier = Modifier,
    onRegisterClick: (() -> Unit)? = null,
    onNavigateToPlanificacion: () -> Unit = {},
    onNavigateToAnalisis: () -> Unit = {},
    registerContentDescription: String? = null,
    registerLocked: Boolean = false,
    onRegisterLongClick: (() -> Unit)? = null,
    registerExpanded: Boolean = false,
) {
    val isDineroSelected = currentRoute == ACCOUNTS_DASHBOARD_ROUTE
    val isMovimientosSelected = currentRoute == MOVEMENTS_HISTORY_PATTERN ||
        currentRoute == MOVEMENTS_HISTORY_ROUTE ||
        currentRoute?.startsWith("movements/history") == true
    val isPlanificacionSelected = currentRoute == PLANNING_ROUTE
    val isAnalisisSelected = currentRoute == ANALYSIS_ROUTE
    val colors = rememberCalmEmeraldColors()
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val registerMovementLabel = stringResource(R.string.text_movement_register)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("kipu_bottom_navigation_bar"),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .padding(horizontal = if (largeText) 8.dp else 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.weight(1f).testTag("kipu_bottom_navigation_pill"),
                shape = RoundedCornerShape(32.dp),
                color = colors.navCapsuleBg,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KipuRootNavigationItem(
                        selected = isDineroSelected,
                        onClick = onNavigateToDinero,
                        icon = Icons.Default.AccountBalanceWallet,
                        label = "Dinero",
                        tag = "nav_item_dinero",
                        largeText = largeText,
                    )
                    KipuRootNavigationItem(
                        selected = isMovimientosSelected,
                        onClick = onNavigateToMovimientos,
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        label = "Movimientos",
                        tag = "nav_item_movimientos",
                        largeText = largeText,
                    )
                }
            }

            if (onRegisterClick != null) {
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val locked = registerLocked && isPlanificacionSelected
                val description = if (registerExpanded) "Cerrar" else registerContentDescription
                    ?: if (isPlanificacionSelected) "Crear" else registerMovementLabel
                val reduced = rememberReducedMotionEnabled()
                val iconRotation by animateFloatAsState(
                    targetValue = if (registerExpanded) 45f else 0f,
                    animationSpec = if (reduced) snap() else tween(220, easing = KipuEasingTokens.Standard),
                    label = "register_rotation",
                )
                val longClickLabel = stringResource(R.string.voice_movement_shortcut_action)
                Surface(
                    shape = CircleShape,
                    color = if (locked) colors.warningBg else colors.primaryDeep,
                    contentColor = if (locked) colors.warningText else colors.onPrimaryDeep,
                    shadowElevation = if (pressed) 6.dp else 4.dp,
                    modifier = Modifier.size(56.dp).testTag("btn_root_register"),
                ) {
                    Box(
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = androidx.compose.material3.ripple(),
                            role = Role.Button,
                            onLongClickLabel = longClickLabel.takeIf { onRegisterLongClick != null && !registerExpanded },
                            onLongClick = if (registerExpanded) null else onRegisterLongClick,
                            onClick = onRegisterClick,
                        ).semantics { contentDescription = description },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (locked && !registerExpanded) Icons.Default.Lock else Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = iconRotation },
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.weight(1f).testTag("kipu_bottom_navigation_pill_right"),
                shape = RoundedCornerShape(32.dp),
                color = colors.navCapsuleBg,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KipuRootNavigationItem(
                        selected = isPlanificacionSelected,
                        onClick = onNavigateToPlanificacion,
                        icon = Icons.Default.TrackChanges,
                        label = "Planificación",
                        tag = "nav_item_planificacion",
                        largeText = largeText,
                    )
                    KipuRootNavigationItem(
                        selected = isAnalisisSelected,
                        onClick = onNavigateToAnalisis,
                        icon = Icons.Default.BarChart,
                        label = "Análisis",
                        tag = "nav_item_analisis",
                        largeText = largeText,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.KipuRootNavigationItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    tag: String,
    largeText: Boolean,
) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val transitionMillis = if (reducedMotion) 0 else KipuMotionTokens.SegmentMillis
    val indicatorColor by animateColorAsState(
        targetValue = when {
            selected -> colors.incomeBg
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = transitionMillis),
        label = "nav_indicator_$label",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> colors.primaryDeep
            else -> colors.navUnselectedContent
        },
        animationSpec = tween(durationMillis = transitionMillis),
        label = "nav_content_$label",
    )

    Column(
        modifier = Modifier
            .weight(if (largeText && selected) 2f else 1f)
            .heightIn(min = if (largeText) 76.dp else 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .testTag(tag)
            .then(if (selected) Modifier.testTag("nav_selected_indicator") else Modifier)
            .semantics {
                contentDescription = label
                this.selected = selected
                role = Role.Tab
            }
            .padding(horizontal = 1.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(indicatorColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
        }
        if (!largeText || selected) {
            // One line that shrinks instead of clipping or splitting a word with large system text.
            val textStyle = MaterialTheme.typography.labelSmall
            BasicText(
                text = label,
                color = { contentColor },
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.sp),
                style = textStyle.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = if (largeText) 0.sp else textStyle.letterSpacing,
                    textAlign = TextAlign.Center,
                ),
                modifier = Modifier.fillMaxWidth().testTag("nav_label_${tag.removePrefix("nav_item_")}"),
            )
        }
    }
}
