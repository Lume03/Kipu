package com.kipu.app.feature.goals.presentation

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.kipu.app.ui.theme.KipuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w360dp-h480dp")
class GoalIconSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `goal icon sheet opens partially expanded on a compact screen with large text`() {
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f),
            ) {
                KipuTheme {
                    GoalFormScreen(
                        existingGoal = null,
                        accounts = emptyList(),
                        isSaving = false,
                        errorMessage = null,
                        onNavigateBack = {},
                        onSave = { _, _, _, _, _, _, _ -> },
                    )
                }
            }
        }

        val viewportHeight = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithTag("goal_icon_picker").performClick()
        compose.waitForIdle()

        val titleTop = compose.onNodeWithText("Elige un icono").fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Expected icon sheet title ($titleTop px) to start below half the viewport (${viewportHeight / 2f} px) when partially expanded",
            titleTop > viewportHeight / 2f,
        )
    }
}
