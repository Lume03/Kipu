package com.kipu.app.ui.component

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.theme.KipuEasingTokens
import com.kipu.app.ui.theme.KipuMotionTokens
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@Composable
internal fun KipuMainTopBar(
    title: String,
    scrolled: Boolean,
    leading: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val surfaceTint = MaterialTheme.colorScheme.surfaceTint
    val transition = updateTransition(scrolled, label = "main top bar scroll")
    val elevation by transition.animateDp(
        transitionSpec = { tween(KipuMotionTokens.QuickMillis, easing = KipuEasingTokens.Standard) },
        label = "shadow elevation",
    ) { if (it) 3.dp else 0.dp }
    val background by transition.animateColor(
        transitionSpec = { tween(KipuMotionTokens.QuickMillis, easing = KipuEasingTokens.Standard) },
        label = "background tint",
    ) {
        if (it) surfaceTint.copy(alpha = 0.05f).compositeOver(colors.background) else colors.background
    }
    val titleStyle = MaterialTheme.typography.headlineMedium

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation, clip = false)
            .background(background)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            subtitle?.let {
                BasicText(
                    text = it,
                    style = MaterialTheme.typography.labelMedium.copy(color = colors.secondaryMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp),
                )
            }
            BasicText(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = titleStyle.copy(color = colors.primaryText, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = titleStyle.fontSize),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
internal fun KipuMainTopBarAction(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCalmEmeraldColors()
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(colors.surfaceCard, CircleShape)
                .border(BorderStroke(1.dp, colors.borderSubtle), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
