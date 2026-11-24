package com.kipu.app.feature.recurrences.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.saveable.rememberSaveable
import com.kipu.app.ui.component.WithKipuPickerLocale
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import java.time.ZoneOffset
import java.time.Instant
import java.time.format.DateTimeFormatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft
import com.kipu.app.feature.recurrences.domain.customIntervalRange
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceSyncState
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import java.time.LocalDate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.categories.presentation.components.MerchantDiscoveryViewModel
import com.kipu.app.feature.categories.presentation.components.rememberMerchantDiscovery
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrenceRegistrationScreen(
    source: TransactionItem? = null,
    onDismiss: () -> Unit,
    onCreate: (RecurrenceDraft) -> Unit,
    isSaving: Boolean = false,
    saveError: String? = null,
    savedRule: RecurrenceRule? = null,
    onManageRecurrences: (() -> Unit)? = null,
    initialDraft: RecurrenceDraft? = null,
    editingRule: RecurrenceRule? = null,
    formOptions: QuickMovementViewModel? = null,
    showTitle: Boolean = true,
) {
    val transaction = source?.transaction
    val key = editingRule?.id ?: transaction?.id
    val template = editingRule?.templateTransaction ?: initialDraft?.templateTransaction
    fun initial(field: String) = template?.paymentTemplateValue(field)
    val today = LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)
    val type = initial("type") ?: transaction?.type?.name ?: "EXPENSE"
    var amountMode by rememberSaveable(key) { mutableStateOf(editingRule?.amountMode ?: initialDraft?.amountMode ?: "FIXED") }
    var frequency by rememberSaveable(key) { mutableStateOf(editingRule?.frequency ?: initialDraft?.frequency ?: "MONTHLY") }
    var customIntervalUnit by rememberSaveable(key) { mutableStateOf(editingRule?.customIntervalUnit ?: initialDraft?.customIntervalUnit ?: "DAY") }
    var customInterval by rememberSaveable(key) { mutableStateOf((editingRule?.intervalCount ?: initialDraft?.intervalCount ?: 1).toString()) }
    val existingDate = initialDraft?.nextDueDate ?: editingRule?.nextDueDate
    var nextDueDate by rememberSaveable(key) { mutableStateOf((existingDate ?: today).toString()) }
    var reminderLeadDays by rememberSaveable(key) { mutableStateOf((editingRule?.reminderLeadDays ?: initialDraft?.reminderLeadDays ?: 2).toString()) }
    var concept by rememberSaveable(key) {
        mutableStateOf(initial("concept") ?: source?.merchantName ?: source?.categoryName ?: "")
    }
    var amount by rememberSaveable(key) {
        mutableStateOf((initial("amount_minor")?.toLongOrNull() ?: transaction?.amountMinor)
            ?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty())
    }
    var currency by rememberSaveable(key) { mutableStateOf(initial("currency_code") ?: transaction?.currency ?: "PEN") }
    var accountId by rememberSaveable(key) { mutableStateOf(initial("source_account_id") ?: transaction?.sourceAccountId) }
    var categoryId by rememberSaveable(key) { mutableStateOf(initial("category_id") ?: transaction?.categoryId) }
    var merchantId by rememberSaveable(key) { mutableStateOf(initial("merchant_id") ?: transaction?.merchantId) }
    var merchantText by rememberSaveable(key) { mutableStateOf(initial("merchant_provisional_text") ?: transaction?.merchantProvisionalText) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val pendingDate = remember(nextDueDate) { runCatching { LocalDate.parse(nextDueDate) }.getOrNull() }
    fun anchorFor(date: LocalDate): LocalDate {
        val rule = editingRule
        if (rule != null && existingDate == date && rule.frequency == frequency &&
            (frequency != "CUSTOM" || rule.intervalCount == customInterval.toLongOrNull() && rule.customIntervalUnit == customIntervalUnit)
        ) return rule.startDate
        return initialDraft?.takeIf { editingRule == null && it.nextDueDate == date }?.startDate ?: date
    }
    val parsedDate = pendingDate
    val colors = rememberCalmEmeraldColors()
    var showDatePicker by remember { mutableStateOf(false) }
    var showFrequencyMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var notificationsEnabled by remember { mutableStateOf(recurrenceNotificationsEnabled(context)) }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = recurrenceNotificationsEnabled(context)
    }
    LifecycleResumeEffect(Unit) {
        notificationsEnabled = recurrenceNotificationsEnabled(context)
        onPauseOrDispose { }
    }
    val frequencyOptions = linkedMapOf("WEEKLY" to "Semanal", "BIWEEKLY" to "Quincenal", "MONTHLY" to "Mensual", "ANNUALLY" to "Anual", "CUSTOM" to "Personalizada")
    if (showDatePicker) {
        WithKipuPickerLocale {
            val picker = rememberDatePickerState(initialSelectedDateMillis = parsedDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = { TextButton(onClick = {
                    picker.selectedDateMillis?.let { nextDueDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    validationError = null
                    showDatePicker = false
                }, modifier = Modifier.testTag("recurrence_date_confirm")) { Text("Listo") } },
                dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") } },
            ) {
                WithKipuPickerLocale {
                    DatePicker(state = picker, modifier = Modifier.testTag("recurrence_date_picker"))
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showTitle) RecurrenceFormTitle(editingRule != null)
        OutlinedTextField(
            value = concept,
            onValueChange = { concept = it },
            label = { Text("Nombre de la suscripción") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("recurrence_concept"),
        )
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it },
            label = { Text("Monto esperado · $currency") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("recurrence_amount"),
        )
        if (formOptions != null && type == "EXPENSE") RecurrenceTemplateFields(
            formOptions, currency, accountId, categoryId, merchantId, merchantText,
            onCurrency = { if (currency != it) accountId = null; currency = it },
            onAccount = { accountId = it },
            onCategory = { categoryId = it },
            onMerchant = { id, name, provisional ->
                merchantId = id
                merchantText = provisional
                if (concept.isBlank()) concept = name.orEmpty()
            },
        )
        Text("Modalidad del importe", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (amountMode == "FIXED") Button(colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep), onClick = { amountMode = "FIXED" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recurrence_amount_mode_fixed")) { Text("Fijo") }
            else OutlinedButton(colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primaryDeep), onClick = { amountMode = "FIXED" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recurrence_amount_mode_fixed")) { Text("Fijo") }
            if (amountMode == "APPROXIMATE") Button(colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep), onClick = { amountMode = "APPROXIMATE" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recurrence_amount_mode_approximate")) { Text("Aproximado") }
            else OutlinedButton(colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primaryDeep), onClick = { amountMode = "APPROXIMATE" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recurrence_amount_mode_approximate")) { Text("Aproximado") }
        }
        if (amountMode == "APPROXIMATE") {
            Text("Monto aproximado · no es un pago realizado", color = MaterialTheme.colorScheme.tertiary)
        } else {
            Text("Monto fijo esperado · no se registra como pago", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            OutlinedButton(onClick = { showFrequencyMenu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("recurrence_frequency_selector")) {
                Text("Frecuencia: ${frequencyOptions[frequency]}", color = colors.primaryText)
            }
            DropdownMenu(expanded = showFrequencyMenu, onDismissRequest = { showFrequencyMenu = false }) {
                frequencyOptions.forEach { (value, label) ->
                    DropdownMenuItem(text = { Text(if (value == "BIWEEKLY") "$label · cada 2 semanas (14 días)" else label) },
                        onClick = { frequency = value; showFrequencyMenu = false },
                        modifier = Modifier.testTag("recurrence_frequency_${value.lowercase()}"))
                }
            }
        }
        if (frequency == "BIWEEKLY") Text("Quincenal: cada 2 semanas (14 días), desde la fecha elegida.", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
        if (frequency == "CUSTOM") {
            Box {
                var showUnits by remember { mutableStateOf(false) }
                val units = mapOf("DAY" to "Días", "WEEK" to "Semanas", "MONTH" to "Meses")
                OutlinedButton(onClick = { showUnits = true }) { Text(units.getValue(customIntervalUnit)) }
                DropdownMenu(expanded = showUnits, onDismissRequest = { showUnits = false }) {
                    units.forEach { (unit, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { customIntervalUnit = unit; showUnits = false },
                            modifier = Modifier.testTag("recurrence_custom_unit_${unit.lowercase()}"))
                    }
                }
            }
            OutlinedTextField(value = customInterval, onValueChange = { customInterval = it.filter(Char::isDigit); validationError = null }, label = { Text("Intervalo") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("recurrence_custom_interval"))
        }
        OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("recurrence_next_due_date"),
        ) {
            Text("Próxima fecha: ${parsedDate?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: "Seleccionar"}", color = colors.primaryText)
        }
        OutlinedTextField(
            value = reminderLeadDays,
            onValueChange = { reminderLeadDays = it.filter(Char::isDigit).take(3); validationError = null },
            label = { Text("Avisar días antes") },
            supportingText = { Text("Entre 0 y 30 días; 0 desactiva los recordatorios") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("recurrence_reminder_lead_days"),
        )
        if (reminderLeadDays.toIntOrNull()?.let { it > 0 } == true && !notificationsEnabled) {
            Text("Las notificaciones están desactivadas. El aviso se conservará en el centro de notificaciones cuando la recurrencia esté sincronizada.", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
            TextButton(onClick = {
                if (!permissionRequested && android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permissionRequested = true
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }) { Text("Activar notificaciones", color = colors.primaryDeep) }
        }
        validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("recurrence_save_error")) }
        savedRule?.let {
            Text(
                if (it.syncState == RecurrenceSyncState.PENDING) "Guardado en este dispositivo · pendiente de sincronización" else "Recurrencia sincronizada",
                modifier = Modifier.testTag("recurrence_save_result"),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(recurrenceStateLabel(it.status, it.nextDueDate))
        }
        if (isSaving) CircularProgressIndicator(Modifier.testTag("recurrence_loading"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Cerrar") }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                onClick = {
                    val date = parsedDate
                    val amountMinor = MoneyInputParser.parseMinorUnits(amount)
                    when {
                        date == null || date.year !in 1..9999 -> validationError = "Selecciona la próxima fecha de vencimiento"
                        editingRule == null && date < today -> validationError = "Elige hoy o una fecha futura"
                        amountMinor == null || amountMinor <= 0 -> validationError = "Ingresa un monto válido"
                        type == "EXPENSE" && (accountId == null || categoryId == null) -> validationError = "Selecciona cuenta o tarjeta y categoría"
                        concept.isBlank() -> validationError = "Escribe un concepto"
                        frequency !in FREQUENCIES -> validationError = "Selecciona una frecuencia válida"
                        reminderLeadDays.toIntOrNull()?.let { it in 0..30 } != true -> validationError = "El aviso debe estar entre 0 y 30 días"
                        frequency == "CUSTOM" && customInterval.toLongOrNull()?.let { it in customIntervalRange(customIntervalUnit) } != true -> validationError = "El intervalo debe estar dentro del rango permitido"
                        !RecurrenceScheduleCalculator.isOccurrence(anchorFor(date), frequency, if (frequency == "CUSTOM") customInterval.toLong() else 1L, if (frequency == "CUSTOM") customIntervalUnit else null, date) -> validationError = "La próxima fecha no pertenece a la secuencia"
                        else -> {
                            validationError = null
                            onCreate(
                                buildRecurrenceDraft(
                                    concept = concept, type = type, amountMinor = amountMinor,
                                    currency = currency, sourceAccountId = accountId,
                                    destinationAccountId = initial("destination_account_id") ?: transaction?.destinationAccountId,
                                    categoryId = categoryId, merchantId = merchantId, merchantProvisionalText = merchantText,
                                    amountMode = amountMode, frequency = frequency,
                                    customInterval = customInterval.toLongOrNull() ?: 1L, customUnit = customIntervalUnit,
                                    startDate = anchorFor(date), nextDueDate = date, reminderLeadDays = reminderLeadDays.toInt(),
                                    recurrenceId = initialDraft?.recurrenceId,
                                ),
                            )
                        }
                    }
                },
                enabled = !isSaving && savedRule == null,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recurrence_save"),
            ) { Text("Guardar") }
        }
        onManageRecurrences?.let { manage -> TextButton(onClick = manage, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Ver mis recurrencias") } }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun RecurrenceFormTitle(editing: Boolean, modifier: Modifier = Modifier) {
    Text(
        if (editing) "Editar suscripción" else "Nueva suscripción",
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.semantics { heading() },
    )
}

private val FREQUENCIES = setOf("WEEKLY", "BIWEEKLY", "MONTHLY", "ANNUALLY", "CUSTOM")

private fun recurrenceNotificationsEnabled(context: android.content.Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    val manager = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return false
    val channel = manager.getNotificationChannel(com.kipu.app.feature.recurrences.data.sync.RecurrenceReminderWorker.CHANNEL_ID)
    return channel == null || channel.importance != android.app.NotificationManager.IMPORTANCE_NONE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurrenceTemplateFields(
    viewModel: QuickMovementViewModel,
    currency: String,
    accountId: String?,
    categoryId: String?,
    merchantId: String?,
    merchantText: String?,
    onCurrency: (String) -> Unit,
    onAccount: (String) -> Unit,
    onCategory: (String) -> Unit,
    onMerchant: (String?, String?, String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val merchantVm: MerchantPickerViewModel = hiltViewModel(key = "recurrence-merchant")
    val discoveryVm: MerchantDiscoveryViewModel = hiltViewModel(key = "recurrence-merchant-discovery")
    val merchantState by merchantVm.uiState.collectAsStateWithLifecycle()
    val discovery = rememberMerchantDiscovery(discoveryVm)
    var picker by remember { mutableStateOf<String?>(null) }
    val merchant = merchantState.selectedMerchant?.takeIf { it.id.value == merchantId }
        ?: merchantState.catalogEntries.firstOrNull { it.id.value == merchantId }
    val account = state.availableAccounts.firstOrNull { it.id.value == accountId }
    val card = state.availableCreditCards.firstOrNull { it.id.value == accountId }
    val category = state.availableCategories.firstOrNull { it.id == categoryId }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("PEN", "USD").forEach { code ->
            if (code == currency) Button(onClick = { onCurrency(code) }) { Text(code) }
            else OutlinedButton(onClick = { onCurrency(code) }) { Text(code) }
        }
    }
    val colors = MaterialTheme.colorScheme
    val merchantName = merchant?.name ?: merchantText
    val accountName = account?.alias ?: card?.let { it.alias ?: it.issuer }
    KipuFieldGroup {
        KipuFieldRow(
            icon = Icons.Default.Store,
            iconBg = colors.primaryContainer,
            iconTint = colors.onPrimaryContainer,
            label = "Servicio o comercio",
            value = merchantName ?: "Elegir comercio o servicio",
            onClick = { picker = "merchant" },
            tag = "recurrence_merchant_selector",
            valueMuted = merchantName == null,
            leading = merchant?.let {
                {
                    MerchantAvatar(
                        drawableId = MerchantLogoDrawables.resolve(it.logoKey),
                        profile = getMerchantVisualProfile(it.name, it.brandColor),
                        size = 40.dp,
                        remoteLogoUrl = it.logoUrl,
                        remoteDarkLogoUrl = it.logoDarkUrl,
                    )
                }
            },
        )
        KipuFieldRowDivider()
        KipuFieldRow(
            icon = Icons.Default.AccountBalanceWallet,
            iconBg = colors.primaryContainer,
            iconTint = colors.onPrimaryContainer,
            label = "Se paga con",
            value = accountName ?: "Elegir cuenta o tarjeta",
            onClick = { picker = "account" },
            tag = "recurrence_account_selector",
            valueMuted = accountName == null,
        )
        KipuFieldRowDivider()
        KipuFieldRow(
            icon = Icons.Default.Category,
            iconBg = colors.primaryContainer,
            iconTint = colors.onPrimaryContainer,
            label = "Categoría",
            value = category?.name ?: "Elegir categoría",
            onClick = { picker = "category" },
            tag = "recurrence_category_selector",
            valueMuted = category == null,
        )
    }
    when (picker) {
        "merchant" -> MerchantPickerBottomSheet(
            state = merchantState, discovery = discovery, onQueryChange = merchantVm::onQueryChanged,
            onSelectMerchant = { merchantVm.selectMerchant(it); onMerchant(it.id.value, it.name, null) },
            onSetProvisionalText = { merchantVm.setProvisionalText(it); onMerchant(null, it, it) },
            onClearSelection = { merchantVm.clearSelection(); onMerchant(null, null, null) },
            onDismiss = { picker = null },
        )
        "account" -> AccountSelectorBottomSheet(
            accounts = state.availableAccounts.filter { it.currency.name == currency },
            creditCards = state.availableCreditCards.filter { it.currency.name == currency },
            selectedAccountId = account?.id?.value, selectedCardId = card?.id?.value,
            onAccountSelected = { onAccount(it.id.value) }, onCardSelected = { onAccount(it.id.value) },
            accountBalances = state.accountBalances, cardDebts = state.creditCardDebts,
            cardAvailableCredits = state.creditCardAvailableCredits,
            showNewAccountAction = false,
            onDismissRequest = { picker = null },
        )
        "category" -> PastelCategoryPickerBottomSheet(
            categories = state.availableCategories, selectedCategoryId = categoryId,
            onSelect = { onCategory(it.id); picker = null }, allowCreate = false, onDismiss = { picker = null },
        )
    }
}
