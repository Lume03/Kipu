package com.kipu.app.navigation

import android.net.Uri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kipu.app.feature.accounts.presentation.hasLocalData
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.kipu.app.feature.auth.presentation.LocalSessionEntryCurtain
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.activity.compose.BackHandler
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.presentation.AccountsViewModel
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.presentation.dashboard.DashboardScreen
import com.kipu.app.feature.assistant.domain.AssistantOrigin
import com.kipu.app.feature.analytics.presentation.AnalyticsNavigation
import com.kipu.app.feature.analytics.presentation.AnalyticsRoute
import com.kipu.app.feature.accounts.presentation.detail.AccountDetailScreen
import com.kipu.app.feature.notifications.presentation.NotificationBadgeViewModel
import com.kipu.app.navigation.navigateToNotifications
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.feature.accounts.presentation.instruments.UnifiedInstrumentFormScreen
import com.kipu.app.feature.accounts.presentation.instruments.RateCatalogScreen
import com.kipu.app.feature.settings.presentation.SettingsViewModel
import com.kipu.app.feature.movements.domain.model.WalletPaymentChannel
import com.kipu.app.ui.component.KipuNetworkStatus
import com.kipu.app.ui.component.LocalRootTabStatus
import com.kipu.app.ui.component.rememberNetworkOffline

const val ACCOUNTS_DASHBOARD_ROUTE = "accounts/dashboard"
const val ACCOUNT_FORM_ROUTE = "accounts/create"
private const val TRANSPORT_FORM_ROUTE = "accounts/create/transport"
const val CARD_FORM_ROUTE = "cards/register"
const val RATE_CATALOG_ROUTE = "cards/{cardId}/rates"
const val ACCOUNT_DETAIL_ROUTE = "accounts/instrument/{instrumentId}?isCard={isCard}&startPurchase={startPurchase}&section={section}"
const val ACCOUNT_DASHBOARD_FEEDBACK_KEY = "account_dashboard_feedback"

internal data class AccountMovementHistoryTarget(
    val accountId: String? = null,
    val paymentChannel: WalletPaymentChannel? = null,
)

internal fun Account.toMovementHistoryTarget(): AccountMovementHistoryTarget? = when (type) {
    AccountType.DIGITAL_WALLET -> when (preset) {
        AccountPreset.YAPE -> AccountMovementHistoryTarget(paymentChannel = WalletPaymentChannel.YAPE)
        AccountPreset.PLIN -> AccountMovementHistoryTarget(paymentChannel = WalletPaymentChannel.PLIN)
        AccountPreset.ASTROPAY, AccountPreset.ASTROPAY_GLOBAL, AccountPreset.LEMON ->
            AccountMovementHistoryTarget(accountId = id.value)
        else -> null
    }
    AccountType.CREDIT_LIABILITY -> null
    else -> AccountMovementHistoryTarget(accountId = id.value)
}

internal fun NavController.returnToAccountsDashboard(message: String) {
    val dashboardEntry = runCatching { getBackStackEntry(ACCOUNTS_DASHBOARD_ROUTE) }.getOrNull()
    if (dashboardEntry != null) {
        dashboardEntry.savedStateHandle[ACCOUNT_DASHBOARD_FEEDBACK_KEY] = message
        popBackStack(ACCOUNTS_DASHBOARD_ROUTE, inclusive = false)
    } else {
        navigate(ACCOUNTS_DASHBOARD_ROUTE) {
            popUpTo(graph.startDestinationId) { inclusive = true }
            launchSingleTop = true
        }
        currentBackStackEntry?.savedStateHandle?.set(ACCOUNT_DASHBOARD_FEEDBACK_KEY, message)
    }
}

fun NavController.navigateToAccountForm() {
    navigate(ACCOUNT_FORM_ROUTE)
}

fun NavController.navigateToCardForm() {
    navigate(CARD_FORM_ROUTE)
}

fun NavController.navigateToRateCatalog(cardId: String) {
    navigate("cards/$cardId/rates")
}

fun NavController.navigateToAccountDetail(accountId: String) {
    navigateToInstrumentDetail(accountId, isCard = false, startPurchase = false)
}

fun NavController.navigateToCardDetail(cardId: String, startPurchase: Boolean = false) {
    navigateToInstrumentDetail(cardId, isCard = true, startPurchase = startPurchase)
}

fun NavController.navigateToCardInstallments(cardId: String) {
    navigate("accounts/instrument/${Uri.encode(cardId)}?isCard=true&startPurchase=false&section=installments")
}

private fun NavController.navigateToInstrumentDetail(instrumentId: String, isCard: Boolean, startPurchase: Boolean) {
    navigate("accounts/instrument/${Uri.encode(instrumentId)}?isCard=$isCard&startPurchase=$startPurchase")
}

fun NavGraphBuilder.accountsDestinations(navController: NavController) {
    // One destination hosts every bottom-bar page, so switching pages never rebuilds a screen.
    composable(ACCOUNTS_DASHBOARD_ROUTE) { backStackEntry ->
        val handle = backStackEntry.savedStateHandle
        val selectedTabIndex = handle.getStateFlow(ROOT_TAB_KEY, RootTab.MONEY).collectAsStateWithLifecycle()
        val moneySelected = remember { derivedStateOf { selectedTabIndex.value == RootTab.MONEY } }
        val movementsSelected = remember { derivedStateOf { selectedTabIndex.value == RootTab.MOVEMENTS } }
        val offline = rememberNetworkOffline()
        BackHandler(enabled = selectedTabIndex.value != RootTab.MONEY) { handle[ROOT_TAB_KEY] = RootTab.MONEY }
        CompositionLocalProvider(LocalRootTabStatus provides { KipuNetworkStatus(offline) }) {
            RetainedRootTabs(selectedTabIndex = selectedTabIndex, pageCount = RootTab.COUNT) {
                RetainedRootPage(active = moneySelected.value) {
                    AccountsRootContent(navController, backStackEntry, moneySelected)
                }
                RetainedRootPage(active = movementsSelected.value) {
                    MovementHistoryContent(navController, backStackEntry, movementsSelected)
                }
                val planningSelected = selectedTabIndex.value == RootTab.PLANNING
                RetainedRootPage(active = planningSelected) {
                    PlanningRootContent(navController, backStackEntry, active = planningSelected)
                }
                RetainedRootPage(active = selectedTabIndex.value == RootTab.ANALYSIS) {
                    AnalyticsRoute(
                        onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
                        onNavigateToBasicHistory = { backStackEntry.savedStateHandle[ROOT_TAB_KEY] = RootTab.MOVEMENTS },
                        navigation = AnalyticsNavigation(
                            onOpenAccount = navController::navigateToAccountDetail,
                            onOpenCard = { navController.navigateToCardDetail(it) },
                            onOpenAccounts = { backStackEntry.savedStateHandle[ROOT_TAB_KEY] = RootTab.MONEY },
                            onOpenGoals = navController::navigateToGoals,
                            onOpenDues = navController::navigateToUpcomingDues,
                            onOpenDebts = { navController.navigateToPlanning(PlanningTab.DEBTS) },
                            onAddAccount = navController::navigateToAccountForm,
                            onOpenMovements = { backStackEntry.savedStateHandle[ROOT_TAB_KEY] = RootTab.MOVEMENTS },
                            onOpenAssistant = { navController.navigateToAssistant(AssistantOrigin.ANALISIS) },
                        ),
                        viewModel = hiltViewModel(backStackEntry),
                    )
                }
            }
        }
    }

    composable(
        route = ACCOUNT_DETAIL_ROUTE,
        arguments = listOf(
            navArgument("instrumentId") { type = NavType.StringType },
            navArgument("isCard") { type = NavType.BoolType; defaultValue = false },
            navArgument("startPurchase") { type = NavType.BoolType; defaultValue = false },
            navArgument("section") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) { backStackEntry ->
        val dashboardBackStackEntry = navController.previousBackStackEntry
            ?.takeIf { it.destination.route == ACCOUNTS_DASHBOARD_ROUTE }
        val viewModel: AccountsViewModel = dashboardBackStackEntry
            ?.let { hiltViewModel(it) }
            ?: hiltViewModel(backStackEntry)
        val instrumentId = backStackEntry.arguments?.getString("instrumentId").orEmpty()
        val isCard = backStackEntry.arguments?.getBoolean("isCard") ?: false
        val startPurchaseOnOpen = backStackEntry.arguments?.getBoolean("startPurchase") ?: false
        AccountDetailScreen(
            instrumentId = instrumentId,
            isCard = isCard,
            viewModel = viewModel,
            onNavigateBack = { navController.popBackStack() },
            onReturnToDashboard = { message ->
                navController.returnToAccountsDashboard(message)
            },
            onNavigateToRateCatalog = { cardId -> navController.navigateToRateCatalog(cardId) },
            onNavigateToMovements = { account ->
                account.toMovementHistoryTarget()?.let { target ->
                    navController.navigateToMovementHistory(
                        accountId = target.accountId,
                        paymentChannel = target.paymentChannel?.name,
                    )
                }
            },
            startPurchaseOnOpen = startPurchaseOnOpen,
            focusInstallments = backStackEntry.arguments?.getString("section") == "installments",
            onNavigateToLinkedAccount = navController::navigateToAccountDetail,
            onNavigateToNewAccount = navController::navigateToAccountForm,
        )
    }

    composable(ACCOUNT_FORM_ROUTE) {
        val viewModel: AccountsViewModel = hiltViewModel()
        UnifiedInstrumentFormScreen(
            viewModel = viewModel,
            onNavigateBack = { navController.popBackStack() },
            onSaveSuccess = { message -> navController.returnToAccountsDashboard(message) },
            onNavigateToCardDetail = { card ->
                navController.returnToAccountsDashboard("Tarjeta creada.")
                navController.navigateToCardDetail(card.id.value)
            },
            onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
            onNavigateToNewTransport = { navController.navigate(TRANSPORT_FORM_ROUTE) },
        )
    }

    composable(TRANSPORT_FORM_ROUTE) {
        UnifiedInstrumentFormScreen(
            viewModel = hiltViewModel(),
            onNavigateBack = { navController.popBackStack() },
            onSaveSuccess = { message -> navController.returnToAccountsDashboard(message) },
            initialTransportCard = true,
        )
    }

    composable(CARD_FORM_ROUTE) {
        val viewModel: AccountsViewModel = hiltViewModel()
        UnifiedInstrumentFormScreen(
            viewModel = viewModel,
            onNavigateBack = { navController.popBackStack() },
            onSaveSuccess = { message -> navController.returnToAccountsDashboard(message) },
            onNavigateToCardDetail = { card ->
                navController.returnToAccountsDashboard("Tarjeta creada.")
                navController.navigateToCardDetail(card.id.value)
            },
            initialCreditCard = true,
            onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
        )
    }

    composable(
        route = RATE_CATALOG_ROUTE,
        arguments = listOf(
            navArgument("cardId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        ),
    ) { backStackEntry ->
        val cardIdStr = backStackEntry.arguments?.getString("cardId")
        val cardId = cardIdStr?.let {
            runCatching { CardId(it) }.getOrNull()
        }
        val viewModel: AccountsViewModel = hiltViewModel()
        val products = viewModel.creditProductCatalog.collectAsStateWithLifecycle().value
        val catalogError = viewModel.creditCatalogError.collectAsStateWithLifecycle().value
        val catalogLoading = viewModel.creditCatalogLoading.collectAsStateWithLifecycle().value
        val instruments = viewModel.instrumentsUiState.collectAsStateWithLifecycle().value
        val creditCard = (instruments.activeCards + instruments.archivedCards)
            .filterIsInstance<CreditCard>()
            .firstOrNull { it.id == cardId }
        RateCatalogScreen(
            creditCard = creditCard,
            products = products,
            catalogError = catalogError,
            catalogLoading = catalogLoading,
            cardLoading = instruments.isLoading,
            events = viewModel.events,
            onLoadCatalog = viewModel::loadCreditProductCatalog,
            onUpdatePersonalTea = viewModel::updatePersonalTea,
            onNavigateBack = { navController.popBackStack() },
        )
    }
}

@Composable
private fun AccountsRootContent(navController: NavController, backStackEntry: NavBackStackEntry, selected: State<Boolean>) {
        val viewModel: AccountsViewModel = hiltViewModel()
        val settingsViewModel: SettingsViewModel = hiltViewModel()
        val notificationBadgeViewModel: NotificationBadgeViewModel = hiltViewModel()
        // Tells the "Hola de nuevo" curtain, if one is waiting after a sign-in, that the data is on screen.
        val entryCurtain = LocalSessionEntryCurtain.current
        val dashboardState by viewModel.dashboardUiState.collectAsStateWithLifecycle()
        val instrumentsState by viewModel.instrumentsUiState.collectAsStateWithLifecycle()
        val notificationsReady by viewModel.creditNotificationsSettled.collectAsStateWithLifecycle()
        val hasLocalDashboard = dashboardState.dashboardData?.hasLocalData() == true
        val dashboardLoaded = !dashboardState.isLoading && !instrumentsState.isLoading && (hasLocalDashboard || notificationsReady)
        LaunchedEffect(dashboardLoaded) {
            if (dashboardLoaded) {
                // Let Compose lay out the resolved data/error state before the iris can expose it.
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                entryCurtain?.markHomeReady()
            }
        }
        val unreadNotificationCount by notificationBadgeViewModel.unreadCount.collectAsStateWithLifecycle()
        val feedback by backStackEntry.savedStateHandle
            .getStateFlow<String?>(ACCOUNT_DASHBOARD_FEEDBACK_KEY, null)
            .collectAsStateWithLifecycle()
        val openRegisterMovement by backStackEntry.savedStateHandle
            .getStateFlow("open_register_movement", false)
            .collectAsStateWithLifecycle()
        val recurrenceState by hiltViewModel<com.kipu.app.feature.recurrences.presentation.RecurrencePresentationViewModel>(backStackEntry).state.collectAsStateWithLifecycle()
        DashboardScreen(
            viewModel = viewModel,
            onToggleMasked = { settingsViewModel.toggleHideBalances() },
            onNavigateToNewAccount = { navController.navigateToAccountForm() },
            onNavigateToNewTransport = { navController.navigate(TRANSPORT_FORM_ROUTE) },
            onNavigateToNewCard = { navController.navigateToCardForm() },
            onAccountClick = { accountId -> navController.navigateToAccountDetail(accountId) },
            onCardClick = { cardId -> navController.navigateToCardDetail(cardId) },
            onNavigateToSettings = { navController.navigate(PROFILE_SETTINGS_ROUTE) },
            onNavigateToNotifications = navController::navigateToNotifications,
            onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
            unreadNotificationCount = unreadNotificationCount,
            feedbackMessage = feedback,
            onFeedbackConsumed = { backStackEntry.savedStateHandle[ACCOUNT_DASHBOARD_FEEDBACK_KEY] = null },
            openRegisterMovement = openRegisterMovement && selected.value,
            onConsumeRegisterMovement = { backStackEntry.savedStateHandle["open_register_movement"] = false },
            onNavigateToCalendar = { navController.navigateToCalendar() },
            pendingRecurringPayments = recurrenceState.expectedPayments.count { payment ->
                payment.status == com.kipu.app.feature.capture.domain.ExpectedPaymentStatus.EXPECTED &&
                    recurrenceState.recurrences.any { rule -> rule.id == payment.recurrenceId &&
                        rule.status == com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus.ACTIVE &&
                        !java.time.LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).isBefore(payment.dueDate.minusDays(rule.reminderLeadDays.toLong())) }
            },
            onNavigateToRecurrences = { navController.navigate("recurrences") },
            onOpenAssistant = { navController.navigateToAssistant(AssistantOrigin.DINERO) },
        )
}
