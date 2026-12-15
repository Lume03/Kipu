package com.kipu.app.feature.recurrences.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.ui.component.KipuFullScreenPage
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrenceManagementRoute(
    viewModel: RecurrencePresentationViewModel,
    onBack: () -> Unit,
    recurrenceId: String? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val merchantState by hiltViewModel<MerchantPickerViewModel>(key = "recurrence-merchant").uiState.collectAsStateWithLifecycle()
    val merchants = remember(merchantState.catalogEntries) { merchantState.catalogEntries.associateBy { it.id.value } }
    var create by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RecurrenceRule?>(null) }
    var confirming by remember { mutableStateOf<Pair<RecurrenceRule, ExpectedPayment>?>(null) }
    var skipping by remember { mutableStateOf<ExpectedPayment?>(null) }
    val rule = state.recurrences.firstOrNull { it.id == recurrenceId }
    RecurrenceLifecycleScreen(
        modifier = Modifier.fillMaxSize(),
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
        val payment = state.expectedPayments.filter {
            it.recurrenceId == target?.id && it.status == ExpectedPaymentStatus.EXPECTED
        }.minByOrNull { it.dueDate }
        val close = { create = false; editing = null }
        RecurrenceRegistrationSheet(
            viewModel = viewModel,
            formOptions = hiltViewModel(key = "recurrence-form-options"),
            editingRule = target?.let { if (payment == null) it else it.copy(nextDueDate = payment.dueDate) },
            onDismiss = close,
            onSaved = close,
        )
    }
    confirming?.let { (target, payment) ->
        ConfirmExpectedPaymentDialog(
            rule = target,
            payment = payment,
            merchants = merchants,
            saving = state.isSaving,
            error = state.errorMessage,
            onDismiss = { confirming = null },
            onConfirm = { amount, date -> viewModel.resolve(payment, amount, date) { confirming = null } },
        )
    }
    skipping?.let { payment ->
        AlertDialog(
            onDismissRequest = { if (!state.isSaving) skipping = null },
            title = { Text("¿Omitir este pago?") },
            text = { Text(state.errorMessage ?: "Se programará el siguiente cobro.") },
            confirmButton = {
                TextButton(
                    enabled = !state.isSaving,
                    onClick = { viewModel.resolve(payment, null, payment.dueDate) { skipping = null } },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Omitir") }
            },
            dismissButton = {
                TextButton(
                    onClick = { skipping = null },
                    enabled = !state.isSaving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Volver") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurrenceRegistrationSheet(
    viewModel: RecurrencePresentationViewModel,
    formOptions: QuickMovementViewModel,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    editingRule: RecurrenceRule? = null,
    initialDraft: RecurrenceDraft? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isSaving by rememberUpdatedState(state.isSaving)
    val close = {
        if (!isSaving) {
            viewModel.clearSavedRule()
            onDismiss()
        }
    }
    LaunchedEffect(state.savedRule, state.isSaving) {
        if (state.savedRule != null && !state.isSaving) {
            viewModel.clearSavedRule()
            onSaved()
        }
    }
    // Full-screen page: the long form gets the whole height and Guardar stays pinned at the bottom.
    KipuFullScreenPage(onDismissRequest = close, modifier = Modifier.testTag("recurrence_form_page")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = close, enabled = !state.isSaving, modifier = Modifier.testTag("recurrence_form_close")) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar")
            }
            RecurrenceFormTitle(editingRule != null, Modifier.weight(1f))
        }
        RecurrenceRegistrationScreen(
            onDismiss = close,
            onCreate = { if (editingRule == null) viewModel.create(it) else viewModel.edit(editingRule, it) },
            isSaving = state.isSaving,
            saveError = state.errorMessage,
            savedRule = state.savedRule,
            editingRule = editingRule,
            initialDraft = initialDraft,
            formOptions = formOptions,
            showTitle = false,
            stickyActions = true,
        )
    }
}

@Composable
private fun ConfirmExpectedPaymentDialog(
    rule: RecurrenceRule,
    payment: ExpectedPayment,
    merchants: Map<String, MerchantCatalogEntry>,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (Long, LocalDate) -> Unit,
) {
    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    val template = rule.templateTransaction
    val options by hiltViewModel<QuickMovementViewModel>(key = "recurrence-form-options").uiState.collectAsStateWithLifecycle()
    val sourceId = template.paymentTemplateValue("source_account_id")
    val account = options.availableAccounts.firstOrNull { it.id.value == sourceId }?.alias
        ?: options.availableCreditCards.firstOrNull { it.id.value == sourceId }?.let { it.alias ?: it.issuer }
    val category = options.availableCategories.firstOrNull { it.id == template.paymentTemplateValue("category_id") }?.name
    val displayName = template.paymentTemplateValue("merchant_id")?.let(merchants::get)?.name
        ?: template.paymentTemplateValue("merchant_provisional_text")?.takeIf(String::isNotBlank)
        ?: template.paymentTemplateValue("concept")
        ?: "Pago recurrente"
    val formState = rememberConfirmExpectedPaymentFormState(payment = payment, today = today)
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Confirmar pago") },
        text = {
            ConfirmExpectedPaymentFields(
                currency = payment.currency,
                displayName = displayName,
                account = account,
                category = category,
                formState = formState,
                error = error,
            )
        },
        confirmButton = {
            ConfirmExpectedPaymentSubmitButton(
                formState = formState,
                saving = saving,
                onConfirm = onConfirm,
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !saving,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Volver") }
        },
    )
}

internal data class ConfirmPaymentDateValidation(
    val parsedDate: LocalDate?,
    val errorMessage: String?,
)

internal fun defaultConfirmPaymentDate(dueDate: LocalDate, today: LocalDate): LocalDate =
    minOf(dueDate, today)

internal fun validateConfirmPaymentDate(input: String, today: LocalDate): ConfirmPaymentDateValidation {
    val parsed = runCatching { LocalDate.parse(input.trim()) }.getOrNull()?.takeIf { it.year in 1..9999 }
        ?: return ConfirmPaymentDateValidation(
            parsedDate = null,
            errorMessage = if (input.isBlank()) null else "Usa una fecha válida con formato AAAA-MM-DD.",
        )
    return if (parsed > today) {
        ConfirmPaymentDateValidation(
            parsedDate = null,
            errorMessage = "La fecha del pago no puede ser futura.",
        )
    } else {
        ConfirmPaymentDateValidation(parsedDate = parsed, errorMessage = null)
    }
}

@Stable
internal class ConfirmExpectedPaymentFormState(
    initialAmount: String,
    initialDate: String,
    private val today: LocalDate,
) {
    var amount by mutableStateOf(initialAmount)
    var date by mutableStateOf(initialDate)

    val parsedAmount: Long?
        get() = MoneyInputParser.parseMinorUnits(amount)?.takeIf { it > 0 }

    val dateValidation: ConfirmPaymentDateValidation
        get() = validateConfirmPaymentDate(date, today)

    val parsedDate: LocalDate?
        get() = dateValidation.parsedDate
}

@Composable
internal fun rememberConfirmExpectedPaymentFormState(
    payment: ExpectedPayment,
    today: LocalDate,
): ConfirmExpectedPaymentFormState = remember(payment.id) {
    ConfirmExpectedPaymentFormState(
        initialAmount = payment.expectedAmountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
        initialDate = defaultConfirmPaymentDate(payment.dueDate, today).toString(),
        today = today,
    )
}

@Composable
internal fun ConfirmExpectedPaymentFields(
    currency: String,
    displayName: String,
    account: String?,
    category: String?,
    formState: ConfirmExpectedPaymentFormState,
    error: String?,
) {
    val dateValidation = formState.dateValidation
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(displayName, fontWeight = FontWeight.SemiBold)
        listOfNotNull(account, category).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            value = formState.amount,
            onValueChange = { formState.amount = it },
            modifier = Modifier.fillMaxWidth().testTag("confirm_payment_amount"),
            singleLine = true,
            label = { Text("Monto · $currency") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(
            value = formState.date,
            onValueChange = { formState.date = it },
            modifier = Modifier.fillMaxWidth().testTag("confirm_payment_date"),
            singleLine = true,
            isError = dateValidation.errorMessage != null,
            supportingText = dateValidation.errorMessage?.let { message -> { Text(message) } },
            label = { Text("Fecha del pago (AAAA-MM-DD)") },
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun ConfirmExpectedPaymentSubmitButton(
    formState: ConfirmExpectedPaymentFormState,
    saving: Boolean,
    onConfirm: (Long, LocalDate) -> Unit,
) {
    val parsedAmount = formState.parsedAmount
    val parsedDate = formState.parsedDate
    TextButton(
        enabled = !saving && parsedAmount != null && parsedDate != null,
        onClick = { if (parsedAmount != null && parsedDate != null) onConfirm(parsedAmount, parsedDate) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_payment_submit"),
    ) { Text("Guardar pago") }
}
