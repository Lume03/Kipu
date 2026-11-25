package com.kipu.app.feature.debts.presentation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import com.kipu.app.testing.createSyncNoticeComposeRule as createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.debts.domain.model.DebtSummary
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PayableDebtFlowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun payableFormExplainsNewAndHistoricalOpeningAndSubmitsTheSelectedBasis() {
        val state = mutableStateOf(
            DebtFormUiState(counterpartyName = "Banco local", principalAmount = "50.00"),
        )
        var submittedMode: DebtOpeningMode? = null
        compose.setContent {
            PayableDebtFormScreen(
                state = state.value,
                onCounterpartyNameChange = { state.value = state.value.copy(counterpartyName = it) },
                onPrincipalAmountChange = { state.value = state.value.copy(principalAmount = it) },
                onCurrencyChange = { state.value = state.value.copy(currencyCode = it) },
                onOpeningModeChange = { state.value = state.value.copy(openingMode = it) },
                onAccountSelected = { state.value = state.value.copy(selectedAccountId = it) },
                onDueDateChange = { raw ->
                    state.value = state.value.copy(
                        dueDateInput = raw,
                        dueDate = raw.takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    )
                },
                onNotesChange = { state.value = state.value.copy(notes = it) },
                onSave = { submittedMode = state.value.openingMode },
                onNavigateBack = {},
            )
        }

        compose.onNodeWithText("Me prestaron").assertIsDisplayed()
        compose.onNodeWithText("El saldo de la cuenta aumenta por el principal recibido.").assertIsDisplayed()
        compose.onNodeWithTag("debt-opening-mode-row").performScrollTo().performClick()
        compose.onNodeWithTag("opening-historical").performScrollTo().performClick()
        compose.onNodeWithText("El saldo ya lo refleja en tus cuentas; no se registrará un segundo movimiento.").assertIsDisplayed()
        compose.onNodeWithTag("save-debt").performClick()

        assertEquals(DebtOpeningMode.HISTORICAL, submittedMode)
    }

    @Test
    fun switchingBetweenPayableAndReceivablePreservesTypedAmountAndCounterparty() {
        val state = mutableStateOf(
            DebtFormUiState(
                obligationType = DebtObligationType.PAYABLE,
                counterpartyName = "Carlos R.",
                principalAmount = "125.50",
                openingMode = DebtOpeningMode.HISTORICAL,
            ),
        )
        compose.setContent {
            DebtOpeningFormScreen(
                obligationType = state.value.obligationType,
                state = state.value,
                onObligationTypeChange = { state.value = state.value.copy(obligationType = it) },
                onCounterpartyNameChange = { state.value = state.value.copy(counterpartyName = it) },
                onPrincipalAmountChange = { state.value = state.value.copy(principalAmount = it) },
                onCurrencyChange = { state.value = state.value.copy(currencyCode = it) },
                onOpeningModeChange = { state.value = state.value.copy(openingMode = it) },
                onAccountSelected = { state.value = state.value.copy(selectedAccountId = it) },
                onDueDateChange = {},
                onNotesChange = {},
                onSave = {},
                onNavigateBack = {},
            )
        }

        compose.onNodeWithText("A quién le debes").assertIsDisplayed()
        compose.onNodeWithTag("debt-type-receivable").performClick()
        compose.onNodeWithText("Quién te debe").assertIsDisplayed()
        assertEquals(DebtObligationType.RECEIVABLE, state.value.obligationType)
        assertEquals("Carlos R.", state.value.counterpartyName)
        assertEquals("125.50", state.value.principalAmount)
    }

    @Test
    fun dueDateFieldRetainsInputAndParsesACompleteDate() {
        val state = mutableStateOf(
            DebtFormUiState(
                counterpartyName = "Banco local",
                principalAmount = "50.00",
                openingMode = DebtOpeningMode.HISTORICAL,
            ),
        )
        compose.setContent {
            PayableDebtFormScreen(
                state = state.value,
                onCounterpartyNameChange = {},
                onPrincipalAmountChange = {},
                onCurrencyChange = {},
                onOpeningModeChange = {},
                onAccountSelected = {},
                onDueDateChange = { raw ->
                    state.value = state.value.copy(
                        dueDateInput = raw,
                        dueDate = raw.takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    )
                },
                onNotesChange = {},
                onSave = {},
                onNavigateBack = {},
            )
        }

        compose.onNodeWithTag("debt-optional-section-row").performScrollTo().performClick()
        compose.onNodeWithTag("debt-due-date-calendar").performScrollTo().performClick()
        compose.onNode(androidx.compose.ui.test.hasText("15", substring = true) and androidx.compose.ui.test.hasClickAction()).performClick()
        compose.onNodeWithTag("debt-due-date-confirm").performClick()
        org.junit.Assert.assertNotNull(state.value.dueDate)
        assertEquals(state.value.dueDate.toString(), state.value.dueDateInput)
    }

    @Test
    fun debtDetailAllowsDescriptionEditButBlocksDeletionWhenHistoryExists() {
        var edits = 0
        var deletes = 0
        compose.setContent {
            DebtDetailScreen(
                debt = debtSummary(),
                hasFinancialHistory = true,
                onNavigateBack = {},
                onEdit = { edits++ },
                onDelete = { deletes++ },
            )
        }

        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithTag("debt_action_edit").performClick()
        compose.onNodeWithText("Saldo pendiente").assertIsDisplayed()
        compose.onNodeWithText("S/ 40.00").assertIsDisplayed()
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithTag("debt_action_manage").performScrollTo().performClick()
        compose.onNodeWithText("Historial protegido").assertIsDisplayed()
        compose.onNodeWithTag("confirm-delete-debt").assertIsNotEnabled()
        compose.onNodeWithText("Tiene movimientos. Para resolverla, usa Cerrar deuda.").assertIsDisplayed()

        assertEquals(1, edits)
        assertEquals(0, deletes)
    }

    @Test
    fun debtWithoutFinancialHistoryRequiresConfirmationBeforeDeletion() {
        var deletes = 0
        compose.setContent {
            DebtDetailScreen(
                debt = debtSummary(),
                hasFinancialHistory = false,
                onNavigateBack = {},
                onEdit = {},
                onDelete = { deletes++ },
            )
        }

        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithTag("debt_action_manage").performScrollTo().performClick()
        compose.onNodeWithText("¿Eliminar esta deuda?").assertIsDisplayed()
        assertEquals(0, deletes)
        compose.onNodeWithTag("confirm-delete-debt").performClick()

        assertEquals(1, deletes)
    }

    private fun debtSummary() = DebtSummary(
        debtId = "86000000-0000-4000-8000-000000000001",
        userId = "owner",
        obligationType = DebtObligationType.PAYABLE,
        counterpartyName = "Banco local",
        principalMinor = 5_000L,
        remainingPrincipalMinor = 4_000L,
        currencyCode = "PEN",
        openedOn = LocalDate.parse("2026-10-01"),
        dueDate = null,
        reminderLeadDays = null,
        notes = null,
        status = DebtLifecycleStatus.ACTIVE,
        syncState = "SYNCED",
        revision = 2L,
    )
}
