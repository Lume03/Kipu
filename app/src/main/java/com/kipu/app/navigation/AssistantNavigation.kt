package com.kipu.app.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.feature.assistant.domain.AssistantOrigin
import com.kipu.app.feature.assistant.presentation.AssistantRoute
import com.kipu.app.feature.assistant.presentation.AssistantViewModel

/** Full-screen Camayoc AI chat. It is not a root destination, so the bottom bar is hidden while it is open. */
const val ASSISTANT_ROUTE = "assistant"
private const val ASSISTANT_PATTERN = "$ASSISTANT_ROUTE?${AssistantViewModel.ARG_ORIGIN}={${AssistantViewModel.ARG_ORIGIN}}" +
    "&${AssistantViewModel.ARG_NOTICE_QUESTION}={${AssistantViewModel.ARG_NOTICE_QUESTION}}"
private const val DATA_PRIVACY_ROUTE = "settings/data-privacy"

fun NavController.navigateToAssistant(origin: AssistantOrigin) {
    navigate("$ASSISTANT_ROUTE?${AssistantViewModel.ARG_ORIGIN}=${origin.wireName}") { launchSingleTop = true }
}

internal fun NavController.navigateToCamayocNotice(question: String) {
    navigate("$ASSISTANT_ROUTE?${AssistantViewModel.ARG_NOTICE_QUESTION}=${Uri.encode(question)}")
}

/**
 * Opens a destination named by the assistant: action routes from the executor (one-shot drafts,
 * detail screens) and the server route contract. Bottom-bar pages are tabs of the dashboard entry,
 * so they are selected instead of navigated; anything unknown is ignored rather than crashing.
 */
internal fun NavController.openAssistantDestination(route: String) {
    when (route) {
        ACCOUNTS_DASHBOARD_ROUTE -> selectRootTab(RootTab.MONEY)
        MOVEMENTS_HISTORY_ROUTE -> selectRootTab(RootTab.MOVEMENTS)
        ANALYSIS_ROUTE -> selectRootTab(RootTab.ANALYSIS)
        PLANNING_ROUTE -> selectRootTab(RootTab.PLANNING)
        "goals" -> navigateToPlanning(PlanningTab.GOALS)
        "budgets" -> navigateToPlanning(PlanningTab.BUDGETS)
        "debts" -> navigateToPlanning(PlanningTab.DEBTS)
        else -> runCatching { navigate(route) { launchSingleTop = true } }
    }
}

fun NavGraphBuilder.assistantDestinations(navController: NavController) {
    composable(
        route = ASSISTANT_PATTERN,
        arguments = listOf(AssistantViewModel.ARG_ORIGIN, AssistantViewModel.ARG_NOTICE_QUESTION).map { key ->
            navArgument(key) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        },
    ) { entry ->
        val pickReceipt by entry.savedStateHandle.getStateFlow(PICK_CAMAYOC_RECEIPT, false).collectAsStateWithLifecycle()
        AssistantRoute(
            pickReceipt = pickReceipt,
            onPickerHandled = { entry.savedStateHandle[PICK_CAMAYOC_RECEIPT] = false },
            onNavigateBack = { navController.popBackStack() },
            onOpenRoute = navController::openAssistantDestination,
            onOpenPrivacy = { navController.navigate(DATA_PRIVACY_ROUTE) { launchSingleTop = true } },
            onOpenPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) { launchSingleTop = true } },
        )
    }
}
