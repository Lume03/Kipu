package com.kipu.app.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kipu.app.feature.plans.presentation.PlanSelectionRoute
import com.kipu.app.feature.plans.presentation.PlanPurchaseRoute

const val PLAN_SELECTION_ROUTE = "onboarding/plan-selection"
const val PLAN_PURCHASE_ROUTE = "billing/purchase"
const val PLAN_PREFERENCE_ROUTE = "settings/plan-preference"

fun NavGraphBuilder.planSelectionDestination(navController: NavController, onConfirmed: () -> Unit) {
    composable(PLAN_SELECTION_ROUTE) { PlanSelectionRoute(onConfirmed) }
    composable(
        "$PLAN_PREFERENCE_ROUTE?current={current}",
        arguments = listOf(androidx.navigation.navArgument("current") { nullable = true; defaultValue = null }),
    ) { entry ->
        PlanSelectionRoute(
            onConfirmed = { navController.popBackStack() },
            onNavigateBack = { navController.popBackStack() },
            currentOption = entry.arguments?.getString("current")?.let { name ->
                com.kipu.app.feature.plans.domain.model.CommercialOption.entries.firstOrNull { it.name == name }
            },
        )
    }
    composable(PLAN_PURCHASE_ROUTE) { PlanPurchaseRoute(onNavigateBack = { navController.popBackStack() }) }
}

/**
 * Single source of the authenticated app graph. MainActivity's NavHost must use this builder:
 * a hand-copied list once omitted [calendarDestinations] and crashed "Calendario financiero".
 */
fun NavGraphBuilder.appDestinations(
    navController: NavController,
    onAuthenticated: (com.kipu.app.feature.auth.presentation.AuthNavigationEvent.NavigateToHome) -> Unit,
    onSignOut: () -> Unit,
) {
    authDestinations(navController = navController, onAuthenticated = onAuthenticated)
    planSelectionDestination(navController = navController, onConfirmed = { navController.navigate(BIOMETRIC_ROUTE) })
    settingsDestinations(navController = navController, onSignOut = onSignOut)
    accountsDestinations(navController = navController)
    receiptDestinations(navController)
    statementDestinations(navController)
    captureDestinations(navController = navController)
    movementsDestinations(navController = navController)
    debtDestinations(navController = navController)
    notificationDestinations(navController = navController)
    goalDestinations(navController = navController)
    calendarDestinations(navController = navController)
    budgetDestinations(navController = navController)
    analyticsDestinations(navController = navController)
    assistantDestinations(navController = navController)
}

/** Plan picker opened from Ajustes; [current] marks the plan already in use ("Plan actual"). */
fun planPreferenceRoute(current: com.kipu.app.feature.plans.domain.model.CommercialOption? = null): String =
    if (current == null) PLAN_PREFERENCE_ROUTE else "$PLAN_PREFERENCE_ROUTE?current=${current.name}"
