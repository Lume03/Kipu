package com.kipu.app.navigation

import androidx.navigation.NavController
import com.kipu.app.R
import com.kipu.app.feature.assistant.domain.AssistantOrigin

internal enum class CamayocWidgetAction(val target: String, val label: Int, val shortLabel: Int) {
    ASK("camayoc/ask", R.string.camayoc_widget_ask, R.string.camayoc_widget_ask_short),
    EXPENSE("camayoc/expense", R.string.camayoc_widget_expense, R.string.camayoc_widget_expense_short),
    SCAN("camayoc/scan", R.string.camayoc_widget_scan, R.string.camayoc_widget_scan_short),

    ;

    companion object {
        fun fromTarget(target: String): CamayocWidgetAction? = entries.firstOrNull { it.target == target }
    }
}

internal const val PICK_CAMAYOC_RECEIPT = "pick_camayoc_receipt"

internal fun NavController.openCamayocWidgetTarget(target: String): Boolean {
    val action = CamayocWidgetAction.fromTarget(target) ?: return false
    if (action == CamayocWidgetAction.EXPENSE) {
        selectRootTab(RootTab.MONEY)
        navigateToManualMovement()
    } else {
        if (currentDestination?.route?.substringBefore('?') != ASSISTANT_ROUTE) {
            selectRootTab(RootTab.MONEY)
            navigateToAssistant(AssistantOrigin.OTHER)
        }
        currentBackStackEntry?.savedStateHandle?.set(PICK_CAMAYOC_RECEIPT, action == CamayocWidgetAction.SCAN)
    }
    return true
}
