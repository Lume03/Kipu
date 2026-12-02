package com.kipu.app.navigation

import android.net.Uri
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.kipu.app.feature.categories.presentation.components.rememberMerchantDiscovery
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kipu.app.feature.statements.presentation.ImportMovementsScreen
import com.kipu.app.feature.statements.presentation.StatementImportViewModel
import com.kipu.app.feature.statements.presentation.StatementReviewScreen
import com.kipu.app.feature.statements.presentation.StatementReviewViewModel
import com.kipu.app.feature.statements.presentation.statementMonth

const val STATEMENT_REVIEW_ROUTE = "statements/review/{importId}"
const val IMPORT_HUB_ROUTE = "import"

fun NavController.navigateToStatementReview(importId: String) {
    navigate("statements/review/${Uri.encode(importId)}") { launchSingleTop = true }
}

fun NavGraphBuilder.statementDestinations(navController: NavController) {
    composable(IMPORT_HUB_ROUTE) {
        ImportMovementsScreen(onBack = { navController.popBackStack() }, onYape = { navController.navigate(RECEIPTS_ROUTE) },
            onReview = navController::navigateToStatementReview, onPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) })
    }
    composable(STATEMENT_REVIEW_ROUTE, arguments = listOf(navArgument("importId") { type = NavType.StringType })) { entry ->
        val viewModel: StatementReviewViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val back: () -> Unit = { if (!navController.popBackStack()) navController.navigate(IMPORT_HUB_ROUTE) }
        val hub = remember(entry) { navController.previousBackStackEntry?.takeIf { it.destination.route == IMPORT_HUB_ROUTE } }
        val importViewModel = if (hub != null) hiltViewModel<StatementImportViewModel>(hub) else null
        val hubState = importViewModel?.state?.collectAsStateWithLifecycle()?.value
        val importId = entry.arguments?.getString("importId")
        val queue = hubState?.queue
        val current = queue?.current?.takeIf { it.id == importId }
        val next: (() -> Unit)? = if (current != null && importViewModel != null) {
            {
                back()
                importViewModel.advanceQueue(current.id, state.successCount != null, state.summary)
            }
        } else null
        LaunchedEffect(state.discarded) { if (state.discarded) (next ?: back)() }
        StatementReviewScreen(state, onBack = back, onCard = viewModel::setCard, onSelect = viewModel::selectLine,
            onSelectAll = viewModel::setAllSelected, onEdit = viewModel::editLine, onBatchCategory = viewModel::assignCategory,
            onConfirm = viewModel::confirm, onDiscard = viewModel::discard, onDismissMessage = viewModel::dismissMessage,
            onPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
            onViewMovements = { navController.navigate(MOVEMENTS_HISTORY_ROUTE) },
            onAcceptSuggestion = viewModel::acceptMerchantSuggestion, onRejectSuggestion = viewModel::rejectMerchantSuggestion,
            onChooseMerchant = viewModel::chooseMerchant, onRemoveMerchant = viewModel::removeMerchant,
            onRememberAlias = viewModel::setRememberMerchantAlias, onRememberCategory = viewModel::setRememberMerchantCategory,
            merchantDiscovery = rememberMerchantDiscovery(),
            queueProgress = if (current != null && queue != null) {
                "Estado ${queue.position + 1} de ${queue.statements.size} · ${current.cycleEnd.statementMonth()}"
            } else null,
            nextStatementLabel = if (queue?.hasNext == true) "Siguiente estado" else "Ver resumen total",
            onNextStatement = next, onDuplicateDecision = viewModel::setDuplicateDecision,
            onDuplicateTarget = viewModel::setDuplicateTarget,
            onAdjustOpeningDebt = viewModel::adjustOpeningDebt)
    }
}
