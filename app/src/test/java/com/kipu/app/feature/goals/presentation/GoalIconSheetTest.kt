package com.kipu.app.feature.goals.presentation

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.kipu.app.ui.theme.KipuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w360dp-h480dp")
class GoalIconSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `goal form opens the shared full screen icon catalog on compact screen with large text`() {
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

        compose.onNodeWithTag("goal_icon_picker").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("icon_catalog_picker").assertIsDisplayed()
        compose.onNodeWithText("Catálogo de iconos").assertIsDisplayed()
        compose.onNodeWithTag("icon_catalog_search_input").assertIsDisplayed()
        compose.onNodeWithTag("icon_catalog_preview").assertIsDisplayed()
        compose.onNodeWithTag("icon_catalog_cancel_button").assertIsDisplayed()
        compose.onNodeWithTag("icon_catalog_confirm_button").assertIsDisplayed()

        // Accent-insensitive search finds "Vehículo" via synonym "vehiculo" and selects it on confirm.
        compose.onNodeWithTag("icon_catalog_search_input").performTextInput("vehiculo")
        compose.waitForIdle()
        compose.onNodeWithTag("icon_item_directions_car").performClick()
        compose.onNodeWithText("Icono seleccionado: Auto").assertIsDisplayed()
        compose.onNodeWithTag("icon_catalog_confirm_button").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("icon_catalog_picker").assertDoesNotExist()
        assertEquals("Auto", goalIcon("directions_car").label)
    }
}
