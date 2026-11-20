package com.kipu.app.feature.movements.presentation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.ui.theme.KipuTheme
import org.junit.Rule
import org.junit.Test

/** Entry-point coverage for HU-24; financial effects are delegated to debts and goals. */
class MovementObligationEntryPointTest {
    @get:Rule val compose = createComposeRule()

    private fun show(type: MovementType) {
        compose.setContent { KipuTheme {
            QuickMovementContent(uiState = QuickMovementUiState(type = type), onTypeSelected = {},
                onAmountChanged = {}, onSourceAccountSelected = {}, onSourceCardSelected = {},
                onDestinationAccountSelected = {}, onCategorySelected = {}, onOpenMerchantPicker = {},
                onClearMerchant = {}, onNoteChanged = {}, onOpenDatePicker = {}, onToggleMoreDetails = {},
                onSave = {}, onClose = {}, accountBalances = emptyMap(), creditCardDebts = emptyMap(),
                creditCardAvailableCredits = emptyMap(), mostUsedAccountId = null, onNavigateToNewAccount = {},
                onCreateSubcategory = { _, _, _, _, _ -> error("unused") }, isCreatingSubcategory = false,
                categoryCreationError = null)
        } }
    }

    @Test fun expenseOffersDebtPrincipalApplication() {
        show(MovementType.EXPENSE)
        assertApplicationPicker("Pago de deuda (opcional)", "Vincular a una deuda")
    }

    @Test fun incomeOffersLoanPrincipalCollection() {
        show(MovementType.INCOME)
        assertApplicationPicker("Cobro de préstamo (opcional)", "Vincular a un préstamo")
    }

    @Test fun transferOffersGoalSelectionBeforeQuotaValidation() {
        show(MovementType.TRANSFER)
        assertApplicationPicker("Aporte a meta (opcional)", "Vincular a una meta")
    }

    private fun assertApplicationPicker(label: String, title: String) {
        compose.onNodeWithText("Más opciones").performScrollTo().performClick()
        compose.onNodeWithTag("quick_apply_to").performScrollTo().assert(hasText(label)).performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
