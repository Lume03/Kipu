package com.kipu.app.navigation

import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import com.kipu.app.feature.calendar.domain.CalendarEvent
import com.kipu.app.feature.calendar.domain.CalendarEventSource
import com.kipu.app.feature.calendar.presentation.CalendarScreen
import com.kipu.app.feature.calendar.presentation.CalendarViewModel
import com.kipu.app.feature.recurrences.presentation.RecurrenceLifecycleScreen
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.feature.recurrences.presentation.RecurrenceFormDraftViewModel
import com.kipu.app.feature.recurrences.presentation.RecurrencePresentationViewModel
import com.kipu.app.feature.recurrences.presentation.RecurrenceRegistrationSheet

const val CALENDAR_ROUTE = "calendar"
private const val RECURRENCE_CREATE = "recurrences/new"

internal fun recurrenceCreateDraftRoute(draftId: String): String = "$RECURRENCE_CREATE?draft=${Uri.encode(draftId)}"

fun NavController.navigateToCalendar() {
    navigate(CALENDAR_ROUTE) { launchSingleTop = true }
}

/**
 * Cada evento abre su objeto fuente con rutas existentes. Un evento no disponible no navega.
 */
internal fun NavController.navigateToCalendarEventSource(event: CalendarEvent) {
    if (!event.isSourceAvailable) return
    when (val source = event.source) {
        is CalendarEventSource.Movement -> navigateToMovementEditor(source.transactionId)
        is CalendarEventSource.Card -> navigateToCardDetail(source.cardId)
        is CalendarEventSource.Debt -> navigateToDebtDetail(source.debtId)
        is CalendarEventSource.Recurrence -> navigate("calendar/recurrence/${Uri.encode(source.recurrenceId)}")
    }
}

fun NavGraphBuilder.calendarDestinations(navController: NavController) {
    calendarRecurrenceDestination(navController)
    composable(
        "$RECURRENCE_CREATE?draft={recurrenceDraftId}",
        arguments = listOf(navArgument("recurrenceDraftId") { type = NavType.StringType }),
    ) { entry ->
        val draftViewModel: RecurrenceFormDraftViewModel = hiltViewModel(entry)
        val access by draftViewModel.access.collectAsStateWithLifecycle()
        val prefill by draftViewModel.prefill.collectAsStateWithLifecycle()
        val owner = (access as? LocalAccess.Available)?.userId
        val close = { if (navController.currentBackStackEntry == entry) navController.popBackStack(); Unit }
        LaunchedEffect(owner, prefill?.owner) {
            if (owner != null && prefill?.owner?.let { it != owner } == true) close()
        }
        val current = prefill
        if (owner != null && current?.owner == owner) {
            RecurrenceRegistrationSheet(
                viewModel = hiltViewModel(entry),
                formOptions = hiltViewModel(entry, key = "recurrence-form-options"),
                initialDraft = current.draft,
                onDismiss = close,
                onSaved = {
                    if (navController.currentBackStackEntry == entry) {
                        close()
                        navController.navigate("recurrences") { launchSingleTop = true }
                    }
                },
            )
        }
    }
    composable(CALENDAR_ROUTE) {
        val viewModel: CalendarViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        CalendarScreen(
            state = state,
            onPreviousMonth = viewModel::previousMonth,
            onNextMonth = viewModel::nextMonth,
            onToday = viewModel::goToToday,
            onRetry = viewModel::retry,
            onEventClick = navController::navigateToCalendarEventSource,
            onNavigateBack = { navController.popBackStack() },
        )
    }
}

fun NavGraphBuilder.calendarRecurrenceDestination(
    navController: NavController,
    viewModelProvider: @androidx.compose.runtime.Composable () -> RecurrencePresentationViewModel = { hiltViewModel() },
) {
    composable(
        route = "calendar/recurrence/{recurrenceId}",
        arguments = listOf(navArgument("recurrenceId") { type = NavType.StringType }),
    ) { entry ->
        val recurrenceId = entry.arguments?.getString("recurrenceId").orEmpty()
        val viewModel = viewModelProvider()
        com.kipu.app.feature.recurrences.presentation.RecurrenceManagementRoute(
            viewModel = viewModel, recurrenceId = recurrenceId,
            onBack = { navController.popBackStack() },
        )
    }
    composable("recurrences") {
        com.kipu.app.feature.recurrences.presentation.RecurrenceManagementRoute(
            viewModel = viewModelProvider(), onBack = { navController.popBackStack() },
        )
    }
}
