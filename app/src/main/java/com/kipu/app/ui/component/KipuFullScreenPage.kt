package com.kipu.app.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kipu.app.ui.theme.KipuModalSystemBars

/**
 * Full-screen page shown over the current screen without leaving it. Pickers and long forms use it
 * instead of stacking a sheet over another sheet: there is a single level of depth, system Back
 * closes only this page, and the caller's state (for example a half-filled form) stays composed
 * underneath, so returning keeps it intact.
 */
@Composable
fun KipuFullScreenPage(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        KipuModalSystemBars()
        Surface(
            modifier = Modifier.fillMaxSize().testTag(KIPU_FULL_SCREEN_PAGE_TAG),
            color = containerColor,
        ) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                content = content,
            )
        }
    }
}

/** Test tag of the surface of every [KipuFullScreenPage]. */
const val KIPU_FULL_SCREEN_PAGE_TAG = "kipu_full_screen_page"
