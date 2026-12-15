package com.kipu.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.kipu.app.feature.assistant.presentation.AssistantConsentCard
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.movements.presentation.CategoryOption
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.feature.recurrences.presentation.RecurrenceRegistrationScreen
import com.kipu.app.navigation.PlanningCreateSheet
import com.kipu.app.navigation.PlanningTab
import com.kipu.app.ui.component.KIPU_FULL_SCREEN_PAGE_TAG
import com.kipu.app.ui.theme.KipuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lot 6 screens: creation menu limits, full-screen pickers and forms, Camayoc consent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w375dp-h812dp")
class Lot6ScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test fun limitedOptionExplainsTheFreeLimitInsideTheMenu() {
        val selected = mutableListOf<PlanningTab>()
        var plans = 0
        var manage = 0
        compose.setContent {
            KipuTheme {
                PlanningCreateSheet(
                    barHeight = 0.dp,
                    onDismiss = {},
                    onSelect = { selected += it },
                    onCreateRecurrence = {},
                    limitedTabs = setOf(PlanningTab.GOALS),
                    onSeePlans = { plans++ },
                    onManageRecurrences = { manage++ },
                )
            }
        }
        compose.onNodeWithText("Límite del Plan Free alcanzado").assertIsDisplayed()
        compose.onNodeWithTag("planning_create_goals").performClick()
        assertTrue(selected.isEmpty())
        compose.onNodeWithTag("planning_limit_notice_goals").assertIsDisplayed()
        compose.onNodeWithTag("planning_limit_see_plans").performClick()
        assertEquals(1, plans)

        compose.onNodeWithTag("planning_create_budgets").performClick()
        assertEquals(listOf(PlanningTab.BUDGETS), selected)
        compose.onNodeWithText("Pago recurrente").assertIsDisplayed()
        compose.onNodeWithTag("planning_manage_recurrences").performClick()
        assertEquals(1, manage)
    }

    @Test fun categoryPickerOpensAsAFullScreenFlatList() {
        val categories = listOf(CategoryOption("food", "Alimentación", "restaurant", CategoryType.EXPENSE)) +
            (1..6).map { CategoryOption("sub$it", "Sub $it", "restaurant", CategoryType.EXPENSE, parentCategoryId = "food", parentName = "Alimentación") }
        compose.setContent {
            KipuTheme {
                PastelCategoryPickerBottomSheet(categories = categories, selectedCategoryId = null, onSelect = {}, onDismiss = {})
            }
        }
        compose.onNodeWithTag(KIPU_FULL_SCREEN_PAGE_TAG).assertIsDisplayed()
        compose.onNodeWithTag("category_picker_full_screen").assertIsDisplayed()
        compose.onNodeWithText("6 subcategorías").assertIsDisplayed()
        compose.onNodeWithText("6 Subc").assertDoesNotExist()
    }

    @Test fun recurrenceFormKeepsSaveAndCancelPinnedOnItsPage() {
        compose.setContent {
            KipuTheme {
                RecurrenceRegistrationScreen(onDismiss = {}, onCreate = {}, showTitle = false, stickyActions = true)
            }
        }
        compose.onNodeWithTag("recurrence_sticky_actions").assertIsDisplayed()
        compose.onNodeWithTag("recurrence_save").assertIsDisplayed()
        compose.onNodeWithText("Monto fijo").assertIsDisplayed()
    }

    @Test fun camayocConsentCardExplainsAndActivates() {
        var activated = 0
        compose.setContent { KipuTheme { AssistantConsentCard(onActivate = { activated++ }) } }
        compose.onNodeWithText("Activa Camayoc para conversar").assertIsDisplayed()
        compose.onNodeWithText("Activar Camayoc").performClick()
        assertEquals(1, activated)
    }
}
