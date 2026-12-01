package com.kipu.app.feature.assistant.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.R
import com.kipu.app.ui.theme.LocalKipuDarkTheme
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

/**
 * Filled Camayoc button for [com.kipu.app.ui.component.KipuMainTopBar]. It is the only filled action
 * in the bar so the assistant stands out from the neutral bell, eye and settings buttons.
 */
@Composable
internal fun AssistantTopBarAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    IconButton(onClick = onClick, modifier = modifier.size(48.dp).testTag("btn_open_assistant")) {
        Box(
            Modifier.size(40.dp).background(colors.primaryDeep, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_camayoc_mono),
                contentDescription = stringResource(R.string.assistant_name),
                tint = colors.onPrimaryDeep,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Two-tone Camayoc AI robot; the dark variant keeps the face readable on dark surfaces. */
@Composable
internal fun CamayocLogo(modifier: Modifier = Modifier) {
    Image(
        painterResource(if (LocalKipuDarkTheme.current) R.drawable.ic_camayoc_dark else R.drawable.ic_camayoc),
        contentDescription = null,
        modifier = modifier,
    )
}

/** Camayoc on the selected-navigation pair (incomeBg), used for avatars and tiles. */
@Composable
internal fun AssistantLogoTile(size: Dp, logoSize: Dp, modifier: Modifier = Modifier, corner: Dp = size * 0.3f) {
    val colors = rememberCalmEmeraldColors()
    Box(
        modifier.size(size).background(colors.incomeBg, RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        CamayocLogo(Modifier.size(logoSize))
    }
}

/** Compact Mi dinero access card; same shape and density as the calendar entry next to it. */
@Composable
internal fun AssistantAccessCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("home_assistant_entry"),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        shadowElevation = 1.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistantLogoTile(size = 44.dp, logoSize = 34.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.assistant_entry_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.primaryText,
                )
                Text(
                    stringResource(R.string.assistant_entry_hint),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = colors.secondaryMuted,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.secondaryMuted)
        }
    }
}
