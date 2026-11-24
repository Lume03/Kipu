package com.kipu.app.feature.recurrences.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.ui.component.KipuBottomSheet
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrenceManagementRoute(
    viewModel: RecurrencePresentationViewModel,
    onBack: () -> Unit,
    recurrenceId: String? = null,
    createInitially: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val merchantState by hiltViewModel<MerchantPickerViewModel>(key = "recurrence-merchant").uiState.collectAsStateWithLifecycle()
    val merchants = remember(merchantState.catalogEntries) { merchantState.catalogEntries.associateBy { it.id.value } }
    var create by remember { mutableStateOf(createInitially) }
    var editing by remember { mutableStateOf<RecurrenceRule?>(null) }
    var confirming by remember { mutableStateOf<Pair<RecurrenceRule, ExpectedPayment>?>(null) }
    var skipping by remember { mutableStateOf<ExpectedPayment?>(null) }
    val rule = state.recurrences.firstOrNull { it.id == recurrenceId }
    RecurrenceLifecycleScreen(
        modifier = Modifier.safeDrawingPadding(),
        merchants = merchants,
        recurrences = if (recurrenceId == null) state.recurrences else listOfNotNull(rule),
        expectedPayments = state.expectedPayments,
        isLoading = state.isLoading,
        errorMessage = if (!state.isLoading && recurrenceId != null && rule == null)
            "La recurrencia ya no está disponible" else state.errorMessage,
        onPause = viewModel::pause,
        onRequestResume = viewModel::requestResume,
        onCancel = viewModel::cancel,
        onConfirmResume = viewModel::confirmResume,
        onDismissConfirmation = viewModel::dismissConfirmation,
        resumeDate = state.resumePreview?.firstFutureDueDate,
        pendingOperation = state.isSaving,
        onBack = onBack,
        onCreate = if (recurrenceId == null) ({ viewModel.clearSavedRule(); create = true }) else null,
        onEdit = { viewModel.clearSavedRule(); editing = it },
        onConfirmPayment = { target, payment -> viewModel.clearSavedRule(); confirming = target to payment },
        onSkipPayment = { viewModel.clearSavedRule(); skipping = it },
    )
    if (create || editing != null) {
        val target = editing
        val payment = state.expectedPayments.filter { it.recurrenceId == target?.id &&
            it.status == com.kipu.app.feature.capture.domain.ExpectedPaymentStatus.EXPECTED }.minByOrNull { it.dueDate }
        val close = { create = false; editing = null; viewModel.clearSavedRule() }
        LaunchedEffect(state.savedRule) { if (state.savedRule != null) close() }
        KipuBottomSheet(
            onDismissRequest = close,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            header = { RecurrenceFormTitle(target != null, Modifier.padding(horizontal = 20.dp)) },
        ) {
            RecurrenceRegistrationScreen(
                onDismiss = close,
                onCreate = { if (target == null) viewModel.create(it) else viewModel.edit(target, it) },
                isSaving = state.isSaving, saveError = state.errorMessage, savedRule = state.savedRule,
                editingRule = target?.let { if (payment == null) it else it.copy(nextDueDate = payment.dueDate) },
                formOptions = hiltViewModel<QuickMovementViewModel>(key = "recurrence-form-options"),
                showTitle = false,
            )
        }
    }
    confirming?.let { (target, payment) ->
        ConfirmExpectedPaymentDialog(target, payment, state.isSaving, state.errorMessage,
            onDismiss = { confirming = null },
            onConfirm = { amount, date -> viewModel.resolve(payment, amount, date) { confirming = null } })
    }
    skipping?.let { payment ->
        AlertDialog(
            onDismissRequest = { if (!state.isSaving) skipping = null },
            title = { Text("¿Omitir este pago?") },
            text = { Text(state.errorMessage ?: "Se programará el siguiente cobro.") },
            confirmButton = { TextButton(enabled = !state.isSaving, onClick = {
                viewModel.resolve(payment, null, payment.dueDate) { skipping = null }
            }) { Text("Omitir") } },
            dismissButton = { TextButton(onClick = { skipping = null }, enabled = !state.isSaving) { Text("Volver") } },
        )
    }
}

@Composable
private fun ConfirmExpectedPaymentDialog(
    rule: RecurrenceRule,
    payment: ExpectedPayment,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (Long, LocalDate) -> Unit,
) {
    var amount by remember(payment.id) { mutableStateOf(payment.expectedAmountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    var date by remember(payment.id) { mutableStateOf(payment.dueDate.toString()) }
    val parsedAmount = MoneyInputParser.parseMinorUnits(amount)?.takeIf { it > 0 }
    val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()?.takeIf { it <= today && it.year in 1..9999 }
    val template = rule.templateTransaction
    val options by hiltViewModel<QuickMovementViewModel>(key = "recurrence-form-options").uiState.collectAsStateWithLifecycle()
    val sourceId = template.paymentTemplateValue("source_account_id")
    val account = options.availableAccounts.firstOrNull { it.id.value == sourceId }?.alias
        ?: options.availableCreditCards.firstOrNull { it.id.value == sourceId }?.let { it.alias ?: it.issuer }
    val category = options.availableCategories.firstOrNull { it.id == template.paymentTemplateValue("category_id") }?.name
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Confirmar pago") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(template.paymentTemplateValue("concept") ?: "Pago recurrente")
                listOfNotNull(account, category).takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · ")) }
                OutlinedTextField(amount, { amount = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Monto · ${payment.currency}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(date, { date = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Fecha del pago (AAAA-MM-DD)") })
                error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = !saving && parsedAmount != null && parsedDate != null, onClick = {
            if (parsedAmount != null && parsedDate != null) onConfirm(parsedAmount, parsedDate)
        }) { Text("Guardar pago") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Volver") } },
    )
}
