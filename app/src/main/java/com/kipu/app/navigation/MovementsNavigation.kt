package com.kipu.app.navigation

import android.net.Uri
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.navigation.NavBackStackEntry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.hilt.navigation.compose.hiltViewModel
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.domain.AssistantOrigin
import com.kipu.app.feature.movements.presentation.GeneratedMovementLink
import com.kipu.app.feature.movements.presentation.MovementEditorRoute
import com.kipu.app.feature.movements.presentation.MovementHistoryRoute
import com.kipu.app.feature.movements.presentation.QuickMovementBottomSheet
import com.kipu.app.feature.recurrences.presentation.RecurrencePresentationViewModel
import com.kipu.app.feature.settings.presentation.SettingsViewModel

const val MOVEMENTS_HISTORY_ROUTE = "movements/history"
const val MOVEMENTS_HISTORY_PATTERN = "movements/history?accountId={accountId}&categoryId={categoryId}&query={query}&paymentChannel={paymentChannel}&transactionId={transactionId}&fromInclusive={fromInclusive}&toExclusive={toExclusive}&currency={currency}"
const val MOVEMENT_EDITOR_ROUTE = "movements/editor/{transactionId}?merchantName={merchantName}"
private const val MANUAL_MOVEMENT_ROUTE = "movements/new"
private const val MANUAL_MOVEMENT_PATTERN = "$MANUAL_MOVEMENT_ROUTE?draft={draft}"

internal fun NavController.navigateToManualMovement(draftId: String? = null, expenseDraft: Boolean = false) {
    val reference = draftId?.let { if (expenseDraft) "expense-$it" else it }
    navigate(reference?.let { "$MANUAL_MOVEMENT_ROUTE?draft=${Uri.encode(it)}" } ?: MANUAL_MOVEMENT_ROUTE)
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun NavGraphBuilder.manualMovementDestination(
    navController: NavController,
    session: SessionCoordinator,
    onMessage: (String) -> Unit,
) {
    // A dialog destination keeps the caller (chat, Mi dinero…) drawn under the sheet's own scrim; as a
    // composable destination the sheet opened over an empty white screen.
    dialog(
        route = MANUAL_MOVEMENT_PATTERN,
        arguments = listOf(navArgument("draft") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
        }),
        dialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) { entry ->
        TransparentDialogWindow()
        val access by session.localAccess.collectAsStateWithLifecycle()
        val owner = (access as? LocalAccess.Available)?.userId
        var formOwner by rememberSaveable { mutableStateOf(owner) }
        LaunchedEffect(owner) {
            if (owner != null) {
                if (formOwner == null) formOwner = owner
                else if (formOwner != owner) navController.popBackStack(MANUAL_MOVEMENT_PATTERN, inclusive = true)
            }
        }
        if (owner != null && (formOwner == null || formOwner == owner)) {
            QuickMovementBottomSheet(
                onDismissRequest = { if (navController.currentBackStackEntry == entry) navController.popBackStack() },
                onMessage = onMessage,
                onSaved = {
                    if (navController.currentBackStackEntry == entry) {
                        val fromAssistant = navController.previousBackStackEntry?.destination?.route?.startsWith("assistant?") == true
                        navController.popBackStack()
                        if (!fromAssistant) navController.selectRootTab(RootTab.MOVEMENTS)
                    }
                },
                onNavigateToNewAccount = { navController.navigateToAccountForm() },
            )
        }
    }
}

/** The host dialog only carries the sheet; the sheet draws the scrim, so the host must not dim twice. */
@Composable
private fun TransparentDialogWindow() {
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.apply {
            setDimAmount(0f)
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }
}

fun NavController.navigateToMovementHistory(
    accountId: String? = null,
    categoryId: String? = null,
    query: String? = null,
    paymentChannel: String? = null,
    fromInclusive: Long? = null,
    toExclusive: Long? = null,
    currency: String? = null,
) {
    navigate(movementHistoryRoute(accountId, categoryId, query, paymentChannel, fromInclusive, toExclusive, currency))
}

internal fun movementHistoryRoute(
    accountId: String? = null,
    categoryId: String? = null,
    query: String? = null,
    paymentChannel: String? = null,
    fromInclusive: Long? = null,
    toExclusive: Long? = null,
    currency: String? = null,
): String {
    val params = mutableListOf<String>()
    if (!accountId.isNullOrBlank()) params.add("accountId=${Uri.encode(accountId)}")
    if (!categoryId.isNullOrBlank()) params.add("categoryId=${Uri.encode(categoryId)}")
    if (!query.isNullOrBlank()) params.add("query=${Uri.encode(query)}")
    if (!paymentChannel.isNullOrBlank()) {
        val channel = paymentChannel.takeIf { it == "YAPE" || it == "PLIN" } ?: Uri.encode(paymentChannel)
        params.add("paymentChannel=$channel")
    }
    fromInclusive?.let { params.add("fromInclusive=$it") }
    toExclusive?.let { params.add("toExclusive=$it") }
    if (!currency.isNullOrBlank()) params.add("currency=${Uri.encode(currency)}")
    return if (params.isEmpty()) MOVEMENTS_HISTORY_ROUTE else "$MOVEMENTS_HISTORY_ROUTE?${params.joinToString("&")}"
}

fun NavController.navigateToMovementEditor(transactionId: String, merchantName: String? = null) {
    val merchantQuery = merchantName?.takeIf(String::isNotBlank)
        ?.let { "?merchantName=${Uri.encode(it)}" }
        .orEmpty()
    navigate("movements/editor/${Uri.encode(transactionId)}$merchantQuery")
}

fun NavGraphBuilder.movementsDestinations(
    navController: NavController,
) {
    composable(
        route = MOVEMENTS_HISTORY_PATTERN,
        arguments = listOf(
            navArgument("accountId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("categoryId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("query") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("paymentChannel") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("transactionId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("fromInclusive") { type = NavType.StringType; nullable = true; defaultValue = null },
            navArgument("toExclusive") { type = NavType.StringType; nullable = true; defaultValue = null },
            navArgument("currency") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
        deepLinks = listOf(
            navDeepLink { uriPattern = "kipu://movements/history?accountId={accountId}&categoryId={categoryId}&query={query}&paymentChannel={paymentChannel}&fromInclusive={fromInclusive}&toExclusive={toExclusive}&currency={currency}" },
            navDeepLink { uriPattern = "kipu://movements/history?accountId={accountId}" },
            navDeepLink { uriPattern = "kipu://movements/history?paymentChannel={paymentChannel}" },
        )
    ) { historyEntry ->
        MovementHistoryContent(navController, historyEntry)
    }
    composable(
        route = MOVEMENT_EDITOR_ROUTE,
        arguments = listOf(
            navArgument("transactionId") { type = NavType.StringType },
            navArgument("merchantName") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        )
    ) { backStackEntry ->
        val transactionId = backStackEntry.arguments?.getString("transactionId").orEmpty()
        MovementEditorRoute(
            transactionId = transactionId,
            onDismiss = {
                if (navController.currentBackStackEntry == backStackEntry) navController.popBackStack()
            },
            onSaved = { navController.previousBackStackEntry?.savedStateHandle?.set("movement_saved", true) },
        )
    }
}


@Composable
internal fun MovementHistoryContent(navController: NavController, historyEntry: NavBackStackEntry, movementsSelected: State<Boolean>? = null) {
        val saved by historyEntry.savedStateHandle.getStateFlow("movement_saved", false).collectAsStateWithLifecycle()
        val openRegisterMovement by historyEntry.savedStateHandle.getStateFlow("open_register_movement", false).collectAsStateWithLifecycle()
        MovementHistoryRoute(
            recurrenceViewModel = hiltViewModel<RecurrencePresentationViewModel>(),
            savedMessage = saved,
            onSavedMessageConsumed = { historyEntry.savedStateHandle["movement_saved"] = false },
            onNavigateToSettings = { navController.navigate(PROFILE_SETTINGS_ROUTE) },
            onReauthenticate = { navController.navigate(AUTH_LOGIN_ROUTE) { launchSingleTop = true } },
            onNavigateToNewAccount = { navController.navigateToAccountForm() },
            onNavigateToPlans = { navController.navigate(PLAN_PURCHASE_ROUTE) },
            onNavigateToImport = { navController.navigate(IMPORT_HUB_ROUTE) },
            onToggleMasked = hiltViewModel<SettingsViewModel>()::toggleHideBalances,
            openRegisterMovement = openRegisterMovement && (movementsSelected?.value != false),
            onConsumeRegisterMovement = { historyEntry.savedStateHandle["open_register_movement"] = false },
            prewarmQuickMovement = true,
            onOpenRecurrence = { navController.navigate("calendar/recurrence/${android.net.Uri.encode(it)}") },
            onOpenRecurrences = { navController.navigate("recurrences") },
            onOpenAssistant = { navController.navigateToAssistant(AssistantOrigin.MOVIMIENTOS) },
            initialDetailId = historyEntry.arguments?.getString("transactionId"),
            onOpenGeneratedOrigin = { link ->
                when (link) {
                    is GeneratedMovementLink.Debt -> link.debtId?.let(navController::navigateToDebtDetail)
                        ?: navController.navigateToPlanning(PlanningTab.DEBTS)
                    is GeneratedMovementLink.Card -> navController.navigateToCardDetail(link.cardId)
                    is GeneratedMovementLink.Account -> navController.navigateToAccountDetail(link.accountId)
                    GeneratedMovementLink.Goals -> navController.navigateToGoals()
                }
            },
        )
}
