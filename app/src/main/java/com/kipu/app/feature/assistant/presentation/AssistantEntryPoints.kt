package com.kipu.app.feature.assistant.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
