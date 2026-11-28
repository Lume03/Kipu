package com.kipu.app.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.navArgument
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.presentation.UpcomingDuesScreen
import com.kipu.app.feature.debts.presentation.UpcomingDuesViewModel
import com.kipu.app.feature.debts.presentation.DebtDetailScreen
import com.kipu.app.feature.debts.presentation.DebtDetailUiEvent
import com.kipu.app.feature.debts.presentation.DebtDetailViewModel
import com.kipu.app.feature.debts.presentation.DebtEditDetailsScreen
import com.kipu.app.feature.debts.presentation.DebtEditUiEvent
import com.kipu.app.feature.debts.presentation.DebtEditViewModel
import com.kipu.app.feature.debts.presentation.DebtListUiState
import com.kipu.app.feature.debts.presentation.DebtOpeningUiEvent
import com.kipu.app.feature.debts.presentation.DebtOpeningViewModel
import com.kipu.app.feature.debts.presentation.DebtPlanLimitSheet
import com.kipu.app.feature.debts.presentation.DebtSettlementScreen
import com.kipu.app.feature.debts.presentation.DebtSettlementUiEvent
import com.kipu.app.feature.debts.presentation.DebtSettlementViewModel
import com.kipu.app.feature.debts.presentation.DebtScheduleScreen
import com.kipu.app.feature.debts.presentation.DebtScheduleUiEvent
import com.kipu.app.feature.debts.presentation.DebtScheduleViewModel
import com.kipu.app.feature.debts.presentation.DebtOpeningFormScreen
import com.kipu.app.feature.movements.presentation.MovementHistoryRoute
import com.kipu.app.feature.movements.presentation.MovementHistoryViewModel
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

const val UPCOMING_DUES_ROUTE = "debts/upcoming-dues"

fun NavController.navigateToUpcomingDues() {
    navigate(UPCOMING_DUES_ROUTE) { launchSingleTop = true }
}

const val DEBT_OPENING_ROUTE = "debts/open/{obligationType}?draft={draft}"
const val DEBT_DETAIL_ROUTE = "debts/detail/{debtId}?action={action}"
const val DEBT_EDIT_ROUTE = "debts/detail/{debtId}/edit"
const val DEBT_SETTLE_ROUTE = "debts/detail/{debtId}/settle"
const val DEBT_SCHEDULE_ROUTE = "debts/detail/{debtId}/schedule?close={close}"
const val DEBT_REMINDER_DEEP_LINK = "kipu://debts/detail/{debtId}"

fun NavController.navigateToDebtOpening(type: DebtObligationType = DebtObligationType.PAYABLE) {
    navigate("debts/open/${type.name}")
}

internal fun debtOpeningDraftRoute(type: DebtObligationType?, draftId: String) =
    "debts/open/${(type ?: DebtObligationType.PAYABLE).name}?draft=${Uri.encode(draftId)}"

fun NavController.navigateToDebtDetail(debtId: String) {
    navigate("debts/detail/$debtId")
}

fun NavController.navigateToDebtSettlement(debtId: String) {
    navigate("debts/detail/$debtId/settle")
}

fun NavController.navigateToDebtSchedule(debtId: String) {
    navigate("debts/detail/$debtId/schedule")
}

fun NavController.navigateToDebtClosure(debtId: String) {
    navigate("debts/detail/$debtId/schedule?close=true")
}

fun NavGraphBuilder.debtDestinations(navController: NavController) {
    composable(UPCOMING_DUES_ROUTE) {
        val viewModel: UpcomingDuesViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        UpcomingDuesScreen(
            state = state, onNavigateBack = { navController.popBackStack() },
            onOriginSelected = viewModel::selectOrigin, onStatusSelected = viewModel::selectStatus,
            onTypeSelected = viewModel::selectType, onCurrencySelected = viewModel::selectCurrency,
            onOpenDebt = navController::navigateToDebtDetail, onOpenCard = navController::navigateToCardInstallments,
            onSettleDebt = navController::navigateToDebtSettlement, onRetry = viewModel::retry,
        )
    }

    composable("debts/movement/{transactionId}", arguments = listOf(navArgument("transactionId") { type = NavType.StringType })) { entry ->
        val viewModel: MovementHistoryViewModel = hiltViewModel()
        val history by viewModel.uiState.collectAsStateWithLifecycle()
        val id = entry.arguments?.getString("transactionId").orEmpty()
        LaunchedEffect(id, history.ownerId) {
            if (history.ownerId != null) viewModel.onOpenDetailById(id)
        }
        MovementHistoryRoute(
            viewModel = viewModel,
            onNavigateToSettings = { navController.navigate(PROFILE_SETTINGS_ROUTE) },
            onNavigateToNewAccount = navController::navigateToAccountForm,
            onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
            onDetailDismissed = { navController.popBackStack() },
        )
    }
    composable(
        DEBT_OPENING_ROUTE,
        arguments = listOf(
            navArgument("obligationType") { type = NavType.StringType },
            navArgument("draft") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) {
        val viewModel: DebtOpeningViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val draftAccess = viewModel.draftAccess
        if (draftAccess != null) {
            val access by draftAccess.collectAsStateWithLifecycle()
            val owner by viewModel.draftOwner.collectAsStateWithLifecycle()
            val activeOwner = (access as? LocalAccess.Available)?.userId
            val ownerChanged = activeOwner != null && owner != null && activeOwner != owner
            LaunchedEffect(ownerChanged) {
                if (ownerChanged) navController.popBackStack(DEBT_OPENING_ROUTE, inclusive = true)
            }
            if (activeOwner == null || owner != activeOwner) return@composable
        }
        var limitActiveCount by rememberSaveable { mutableStateOf<Int?>(null) }
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                when (event) {
                    is DebtOpeningUiEvent.Saved -> navController.navigate("debts/detail/${event.debtId}") {
                        if (draftAccess != null) popUpTo(DEBT_OPENING_ROUTE) { inclusive = true }
                        else popUpTo(ACCOUNTS_DASHBOARD_ROUTE) { inclusive = false }
                    }
                    is DebtOpeningUiEvent.PlanLimitReached -> limitActiveCount = event.activeCount
                }
            }
        }
        DebtOpeningFormScreen(
            obligationType = state.obligationType,
            state = state,
            onObligationTypeChange = viewModel::onObligationTypeChange,
            onCounterpartyNameChange = viewModel::onCounterpartyNameChange,
            onPrincipalAmountChange = viewModel::onPrincipalAmountChange,
            onCurrencyChange = viewModel::onCurrencyChange,
            onOpeningModeChange = viewModel::onOpeningModeChange,
            onAccountSelected = viewModel::onAccountSelected,
            onDueDateChange = viewModel::onDueDateChange,
            onNotesChange = viewModel::onNotesChange,
            onFixedLoanChange = viewModel::onFixedLoanChange,
            onLoanReminderChange = viewModel::onLoanReminderChange,
            onSave = viewModel::save,
            onNavigateBack = navController::popBackStack,
            onCreateAccount = navController::navigateToAccountForm,
        )
        limitActiveCount?.let { count ->
            DebtPlanLimitSheet(
                activeCount = count,
                limit = DebtListUiState.FREE_ACTIVE_DEBT_LIMIT,
                onDismiss = { limitActiveCount = null },
                onSeePlans = {
                    limitActiveCount = null
                    navController.navigate(PLAN_PURCHASE_ROUTE)
                },
                onSeeActiveDebts = {
                    limitActiveCount = null
                    navController.popBackStack()
                    navController.navigateToPlanning(PlanningTab.DEBTS)
                },
            )
        }
    }
    composable(
        DEBT_DETAIL_ROUTE,
        arguments = listOf(
            navArgument("debtId") { type = NavType.StringType },
            navArgument("action") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
        deepLinks = listOf(navDeepLink { uriPattern = DEBT_REMINDER_DEEP_LINK }),
    ) { backStackEntry ->
        val viewModel: DebtDetailViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                if (event is DebtDetailUiEvent.Deleted) navController.popBackStack()
            }
        }
        when {
            state.isLoading -> CenteredDebtLoading()
            state.debt == null -> Text(
                state.errorMessage ?: "No se encontró esta deuda.",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(24.dp),
            )
            else -> DebtDetailScreen(
                debt = state.debt!!,
                hasFinancialHistory = state.hasFinancialHistory,
                onNavigateBack = navController::popBackStack,
                onEdit = { navController.navigate("debts/detail/${viewModel.debtId}/edit") },
                onDelete = viewModel::delete,
                onSettle = { navController.navigateToDebtSettlement(viewModel.debtId) },
                onSchedule = { navController.navigateToDebtSchedule(viewModel.debtId) },
                onClose = { navController.navigateToDebtClosure(viewModel.debtId) },
                onOpenMovement = { navController.navigate("debts/movement/$it") },
                errorMessage = state.errorMessage,
                onVoidPayment = viewModel::selectPaymentToVoid,
                activities = state.activities,
                closure = state.closure,
                installments = state.installments,
                initialAction = backStackEntry.arguments?.getString("action"),
            )
        }
        state.selectedPayment?.let { payment ->
            com.kipu.app.feature.debts.presentation.DebtPaymentVoidDialog(
                payment = payment, isVoiding = state.isVoidingPayment, errorMessage = state.voidError,
                onDismiss = viewModel::dismissPaymentVoid, onConfirm = viewModel::confirmPaymentVoid,
            )
        }
    }
    composable(
        DEBT_SCHEDULE_ROUTE,
        arguments = listOf(
            navArgument("debtId") { type = NavType.StringType },
            navArgument("close") { type = NavType.BoolType; defaultValue = false },
        ),
    ) { backStackEntry ->
        val viewModel: DebtScheduleViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                if (event is DebtScheduleUiEvent.Closed) navController.popBackStack()
            }
        }
        DebtScheduleScreen(
            state = state,
            startWithClosure = backStackEntry.arguments?.getBoolean("close") == true,
            onInstallmentCountChange = viewModel::onInstallmentCountChange,
            onFirstDueDateChange = viewModel::onFirstDueDateChange,
            onReminderLeadDaysChange = viewModel::onReminderLeadDaysChange,
            onSchedule = viewModel::saveSchedule,
            onCancelSchedule = viewModel::cancelSchedule,
            onCloseDebt = viewModel::closeDebt,
            onNavigateBack = navController::popBackStack,
            onAdjustmentAmountChange = viewModel::onAdjustmentAmountChange,
            onForgivenessAmountChange = viewModel::onForgivenessAmountChange,
            onClosureReasonChange = viewModel::onClosureReasonChange,
            onSettleInstallment = { navController.navigateToDebtSettlement(viewModel.debtId) },
            onOpenRecalculateLoan = viewModel::openRecalculateLoan,
            onDismissRecalculateLoan = viewModel::dismissRecalculateLoan,
            onRecalcOriginalPrincipalChange = viewModel::onRecalcOriginalPrincipalChange,
            onRecalcFixedPaymentChange = viewModel::onRecalcFixedPaymentChange,
            onRecalcInstallmentCountChange = viewModel::onRecalcInstallmentCountChange,
            onRecalcPreviouslyPaidChange = viewModel::onRecalcPreviouslyPaidChange,
            onRecalcNextDueDateChange = viewModel::onRecalcNextDueDateChange,
            onRecalcFrequencyChange = viewModel::onRecalcFrequencyChange,
            onConfirmRecalculateLoan = viewModel::recalculateFixedLoan,
        )
    }
    composable(
        DEBT_SETTLE_ROUTE,
        arguments = listOf(navArgument("debtId") { type = NavType.StringType }),
    ) {
        val viewModel: DebtSettlementViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                if (event is DebtSettlementUiEvent.Settled) navController.popBackStack()
            }
        }
        when {
            state.isLoading -> CenteredDebtLoading()
            state.debt == null -> DebtRouteMessage(state.errorMessage ?: "No se encontró esta deuda.")
            else -> DebtSettlementScreen(
                debt = state.debt!!,
                state = state,
                onPrincipalAmountChange = viewModel::onPrincipalAmountChange,
                onInterestAmountChange = viewModel::onInterestAmountChange,
                onAccountSelected = viewModel::onAccountSelected,
                onInterestCategorySelected = viewModel::onInterestCategorySelected,
                onOccurredDateChange = viewModel::onOccurredDateChange,
                onUseNextInstallment = viewModel::useNextInstallment,
                onUseFullPrincipal = viewModel::useFullPrincipal,
                onSave = viewModel::save,
                onNavigateBack = navController::popBackStack,
                onCreateAccount = navController::navigateToAccountForm,
            )
        }
    }
    composable(
        DEBT_EDIT_ROUTE,
        arguments = listOf(navArgument("debtId") { type = NavType.StringType }),
    ) {
        val viewModel: DebtEditViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                if (event is DebtEditUiEvent.Saved) navController.popBackStack()
            }
        }
        DebtEditDetailsScreen(
            state = state,
            onCounterpartyNameChange = viewModel::onCounterpartyNameChange,
            onPrincipalAmountChange = viewModel::onPrincipalAmountChange,
            onDueDateChange = viewModel::onDueDateChange,
            onNotesChange = viewModel::onNotesChange,
            onSave = viewModel::save,
            onNavigateBack = navController::popBackStack,
        )
    }
}

/** Paints the screen background so route transitions never reveal the bare window. */
@Composable
private fun CenteredDebtLoading() {
    Column(
        modifier = Modifier.fillMaxSize().background(rememberCalmEmeraldColors().background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { CircularProgressIndicator() }
}

@Composable
private fun DebtRouteMessage(message: String) {
    Column(Modifier.fillMaxSize().background(rememberCalmEmeraldColors().background)) {
        Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
    }
}
