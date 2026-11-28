package com.kipu.app.navigation

import android.net.Uri
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.feature.budgets.presentation.BudgetDetailEvent
import com.kipu.app.feature.budgets.presentation.BudgetDetailScreen
import com.kipu.app.feature.budgets.presentation.BudgetDetailViewModel
import com.kipu.app.feature.budgets.presentation.BudgetFormEvent
import com.kipu.app.feature.budgets.presentation.BudgetFormScreen
import com.kipu.app.feature.budgets.presentation.BudgetFormViewModel
import com.kipu.app.feature.budgets.presentation.BudgetFormUiState

const val BUDGET_CREATE_ROUTE = "budgets/new"

const val BUDGET_CREATE_PATTERN = "$BUDGET_CREATE_ROUTE?idea={idea}&draft={draft}"

/** Detalle por id. Lo abre tambien el centro de avisos (aviso BUDGET_ALERT, referencia BUDGET). */
const val BUDGET_DETAIL_ROUTE = "budgets/{budgetId}?action={action}"
const val BUDGET_EDIT_ROUTE = "budgets/{budgetId}/edit"

/** Budgets live in the Planning tab: there is no standalone list route any more. */
fun NavController.navigateToBudgets() = navigateToPlanning(PlanningTab.BUDGETS)

fun NavController.navigateToBudget(budgetId: String) = navigate("budgets/$budgetId")

internal fun budgetCreateDraftRoute(draftId: String) = "$BUDGET_CREATE_ROUTE?draft=${Uri.encode(draftId)}"

fun NavGraphBuilder.budgetDestinations(navController: NavController) {
    composable(
        route = BUDGET_CREATE_PATTERN,
        arguments = listOf(
            navArgument("idea") { type = NavType.StringType; nullable = true; defaultValue = null },
            navArgument("draft") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) {
        BudgetFormDestination(navController)
    }

    composable(
        route = BUDGET_EDIT_ROUTE,
        arguments = listOf(navArgument("budgetId") { type = NavType.StringType }),
    ) {
        BudgetFormDestination(navController)
    }

    composable(
        route = BUDGET_DETAIL_ROUTE,
        arguments = listOf(
            navArgument("budgetId") { type = NavType.StringType },
            navArgument("action") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) { backStackEntry ->
        val viewModel: BudgetDetailViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                when (event) {
                    BudgetDetailEvent.Deleted -> navController.popBackStack()
                    BudgetDetailEvent.Finished -> Unit
                }
            }
        }
        val budgetId = backStackEntry.arguments?.getString("budgetId").orEmpty()
        BudgetDetailScreen(
            state = state,
            onNavigateBack = { navController.popBackStack() },
            onEdit = { navController.navigate("budgets/$budgetId/edit") },
            onFinish = viewModel::finish,
            onDelete = viewModel::delete,
            onRetry = viewModel::reload,
            initialAction = backStackEntry.arguments?.getString("action"),
        )
    }
}

@androidx.compose.runtime.Composable
private fun BudgetFormDestination(navController: NavController) {
    val viewModel: BudgetFormViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draftAccess = viewModel.draftAccess
    if (draftAccess != null) {
        val access by draftAccess.collectAsStateWithLifecycle()
        val owner = (access as? LocalAccess.Available)?.userId
        val draftOwner = viewModel.draftOwner
        val ownerChanged = owner != null && draftOwner != null && owner != draftOwner
        LaunchedEffect(ownerChanged) {
            if (ownerChanged) navController.popBackStack(BUDGET_CREATE_PATTERN, inclusive = true)
        }
        if (owner == null || ownerChanged) return
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is BudgetFormEvent.Saved) {
                if ((viewModel.state.value as? BudgetFormUiState.Content)?.form?.isEdit == true) {
                    navController.popBackStack()
                } else {
                    navController.navigate("budgets/${event.budgetId}?action=created") {
                        popUpTo(BUDGET_CREATE_PATTERN) { inclusive = true }
                    }
                }
            }
        }
    }
    BudgetFormScreen(
        state = state,
        onNavigateBack = { navController.popBackStack() },
        onChange = viewModel::update,
        onSave = viewModel::save,
        onRetry = viewModel::load,
        onDismissQuota = viewModel::dismissQuotaDialog,
        onSeePlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
    )
}
