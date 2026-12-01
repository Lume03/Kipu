package com.kipu.app.feature.widgets.ui

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.TextAlign
import androidx.glance.color.ColorProvider
import com.kipu.app.R
import com.kipu.app.feature.widgets.data.WidgetState
import com.kipu.app.feature.widgets.di.widgetDataProvider
import com.kipu.app.navigation.CamayocWidgetAction
import com.kipu.app.ui.theme.pastelTones
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

private val compactSize = DpSize(110.dp, 50.dp)
private val wideSize = DpSize(220.dp, 50.dp)

class CamayocWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(compactSize, wideSize))

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val provider = widgetDataProvider(context)
        coroutineScope {
            // Glance can reuse a still-active session when a refresh arrives.
            val updates = refreshes.transformLatest<Long, WidgetState?> {
                emit(null)
                emit(provider.load())
            }.stateIn(this, SharingStarted.Eagerly, null)

            provideContent {
                val state by updates.collectAsState()
                CamayocWidgetContent(state)
            }
        }
    }

    internal companion object {
        private val refreshes = MutableStateFlow(0L)

        suspend fun refreshAll(context: Context) {
            refreshes.update { it + 1 }
            CamayocWidget().updateAll(context)
        }
    }
}

class CamayocReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CamayocWidget()
}

@Composable
private fun CamayocWidgetContent(state: WidgetState?) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= wideSize.width

    Box(GlanceModifier.fillMaxSize().appWidgetBackground().background(WColors.surface).cornerRadius(20.dp)) {
        if (state == WidgetState.Locked) {
            Box(
                GlanceModifier.fillMaxSize().clickable(WidgetLinks.open(context, CamayocWidgetAction.ASK.target)),
                contentAlignment = Alignment.Center,
            ) {
                Strong(context.getString(R.string.camayoc_widget_locked), 12f, maxLines = 2, align = TextAlign.Center)
            }
        } else {
            val balance = state?.camayocBalanceText(wide)
            Row(GlanceModifier.fillMaxSize().padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                CamayocShortcut(CamayocWidgetAction.ASK, wide, GlanceModifier.defaultWeight())
                CamayocShortcut(CamayocWidgetAction.EXPENSE, wide, GlanceModifier.defaultWeight())
                CamayocShortcut(CamayocWidgetAction.SCAN, wide, GlanceModifier.defaultWeight())
                if (balance != null) {
                    Column(
                        GlanceModifier.defaultWeight().padding(horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Muted(context.getString(R.string.camayoc_widget_available), 9f)
                        Strong(balance, 10f, maxLines = 2, align = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun CamayocShortcut(action: CamayocWidgetAction, wide: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val tone = when (action) {
        CamayocWidgetAction.ASK -> 0
        CamayocWidgetAction.EXPENSE -> 4
        CamayocWidgetAction.SCAN -> 1
    }
    val light = pastelTones(dark = false)[tone]
    val dark = pastelTones(dark = true)[tone]
    val background = ColorProvider(day = light.tile, night = dark.tile)
    val ink = ColorProvider(day = light.ink, night = dark.ink)
    val longLabel = context.getString(action.label)
    Column(
        modifier.fillMaxHeight().padding(horizontal = 1.dp)
            .background(background).cornerRadius(14.dp).clickable(WidgetLinks.open(context, action.target)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (action) {
            CamayocWidgetAction.ASK -> Image(
                ImageProvider(R.drawable.camayoc_widget_logo), longLabel, GlanceModifier.size(19.dp),
            )
            CamayocWidgetAction.EXPENSE -> Pic(glyph(Icons.Rounded.Add, px(21)), 19.dp, description = longLabel, tint = ink)
            CamayocWidgetAction.SCAN -> Pic(glyph(Icons.Rounded.DocumentScanner, px(21)), 19.dp, description = longLabel, tint = ink)
        }
        Strong(
            if (wide) longLabel else context.getString(action.shortLabel),
            if (wide) 10f else 9f,
            ink,
            maxLines = if (wide) 2 else 1,
            align = TextAlign.Center,
        )
    }
}
