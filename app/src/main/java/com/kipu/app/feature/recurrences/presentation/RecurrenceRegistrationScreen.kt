package com.kipu.app.feature.recurrences.presentation

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantDiscoveryViewModel
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.MerchantPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.categories.presentation.components.rememberMerchantDiscovery
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.recurrences.data.sync.RecurrenceReminderWorker
import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft
import com.kipu.app.feature.recurrences.domain.customIntervalRange
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceSyncState
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import com.kipu.app.ui.component.KipuAmountCard
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.KipuDatePickerDialog
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuSegmentedControl
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
    stickyActions: Boolean = false,
) {
    val transaction = source?.transaction
    val key = editingRule?.id ?: transaction?.id
    val template = editingRule?.templateTransaction ?: initialDraft?.templateTransaction
    fun initial(field: String) = template?.paymentTemplateValue(field)

    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    val type = rememberSaveable(key) { initial("type") ?: transaction?.type?.name ?: "EXPENSE" }
    val isIncome = type == "INCOME"

    var amountMode by rememberSaveable(key) {
        mutableStateOf(editingRule?.amountMode ?: initialDraft?.amountMode ?: "FIXED")
    }
    var frequency by rememberSaveable(key) {
        mutableStateOf(editingRule?.frequency ?: initialDraft?.frequency ?: "MONTHLY")
    }
    var customIntervalUnit by rememberSaveable(key) {
        mutableStateOf(editingRule?.customIntervalUnit ?: initialDraft?.customIntervalUnit ?: "DAY")
    }
    var customInterval by rememberSaveable(key) {
        mutableStateOf((editingRule?.intervalCount ?: initialDraft?.intervalCount ?: 1L).toString())
    }
    val existingDate = initialDraft?.nextDueDate ?: editingRule?.nextDueDate
    var nextDueDate by rememberSaveable(key) {
        mutableStateOf((existingDate ?: today).toString())
    }
    var reminderLeadDays by rememberSaveable(key) {
        mutableIntStateOf((editingRule?.reminderLeadDays ?: initialDraft?.reminderLeadDays ?: 2).coerceIn(0, 30))
    }
    // Se preserva cualquier concepto legado o proveniente del movimiento origen si la regla no tenía merchant_id;
    // al elegir un servicio/comercio nuevo o texto libre, el nombre de la suscripción se deriva automáticamente de él.
    var fallbackConcept by rememberSaveable(key) {
        mutableStateOf(
            initial("concept")?.trim()?.takeIf(String::isNotBlank)
                ?: source?.merchantName?.trim()?.takeIf(String::isNotBlank)
                ?: source?.categoryName?.trim()?.takeIf(String::isNotBlank),
        )
    }
    var selectedMerchantName by rememberSaveable(key) {
        mutableStateOf(
            initial("merchant_provisional_text")?.trim()?.takeIf(String::isNotBlank)
                ?: source?.merchantName?.trim()?.takeIf(String::isNotBlank),
        )
    }
    var amount by rememberSaveable(key) {
        mutableStateOf(
            (initial("amount_minor")?.toLongOrNull() ?: transaction?.amountMinor)
                ?.takeIf { it > 0L }
                ?.let { BigDecimal.valueOf(it, 2).toPlainString() }
                .orEmpty(),
        )
    }
    var currency by rememberSaveable(key) {
        mutableStateOf(initial("currency_code") ?: transaction?.currency ?: "PEN")
    }
    var accountId by rememberSaveable(key) {
        mutableStateOf(initial("source_account_id") ?: transaction?.sourceAccountId)
    }
    val initialCategoryId = initial("category_id")?.takeIf(String::isNotBlank) ?: transaction?.categoryId
    var categoryId by rememberSaveable(key) { mutableStateOf(initialCategoryId) }
    var categoryExplicitlySelected by rememberSaveable(key) {
        mutableStateOf(initialCategoryId != null)
    }
    var merchantId by rememberSaveable(key) {
        mutableStateOf(initial("merchant_id")?.takeIf(String::isNotBlank) ?: transaction?.merchantId)
    }
    var merchantText by rememberSaveable(key) {
        mutableStateOf(initial("merchant_provisional_text")?.takeIf(String::isNotBlank) ?: transaction?.merchantProvisionalText)
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    val parsedDate = remember(nextDueDate) { runCatching { LocalDate.parse(nextDueDate) }.getOrNull() }

    fun anchorFor(date: LocalDate): LocalDate {
        val rule = editingRule
        if (rule != null && existingDate == date && rule.frequency == frequency &&
            (frequency != "CUSTOM" || rule.intervalCount == customInterval.toLongOrNull() && rule.customIntervalUnit == customIntervalUnit)
        ) return rule.startDate
        return initialDraft?.takeIf { editingRule == null && it.nextDueDate == date }?.startDate ?: date
    }

    val colors = rememberCalmEmeraldColors()
    var showDatePicker by remember { mutableStateOf(false) }
    var showFrequencySheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }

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

    if (showDatePicker) {
        KipuDatePickerDialog(
            initialDate = parsedDate,
            onConfirm = { date ->
                nextDueDate = date.toString()
                validationError = null
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            confirmLabel = "Listo",
            confirmTestTag = "recurrence_date_confirm",
            pickerTestTag = "recurrence_date_picker",
        )
    }

    if (showFrequencySheet) {
        FrequencyPickerSheet(
            selected = frequency,
            onSelect = { chosen ->
                frequency = chosen
                validationError = null
                showFrequencySheet = false
            },
            onDismiss = { showFrequencySheet = false },
        )
    }

    if (showReminderSheet) {
        ReminderPickerSheet(
            leadDays = reminderLeadDays,
            onChange = { days ->
                reminderLeadDays = days.coerceIn(0, 30)
                validationError = null
            },
            onDismiss = { showReminderSheet = false },
        )
    }

    val effectiveConcept = (selectedMerchantName?.trim()?.takeIf(String::isNotBlank)
        ?: merchantText?.trim()?.takeIf(String::isNotBlank)
        ?: fallbackConcept?.trim()?.takeIf(String::isNotBlank))
        .orEmpty()

    val fields: @Composable ColumnScope.() -> Unit = {
        if (showTitle) {
            RecurrenceFormTitle(editingRule != null)
        }

        // 1. Modalidad del importe (Monto fijo vs Aproximado) al estilo Gasto/Ingreso
        KipuSegmentedControl(
            options = listOf("FIXED", "APPROXIMATE"),
            selected = amountMode,
            onSelect = { mode ->
                amountMode = mode
                validationError = null
            },
            label = { if (it == "FIXED") "Monto fijo" else "Aproximado" },
            icon = { if (it == "FIXED") Icons.Rounded.Pin else Icons.Rounded.Tune },
            selectedColors = {
                if (it == "FIXED") colors.incomeBg to colors.primaryDeep
                else colors.warningBg to colors.warningText
            },
            tag = {
                if (it == "FIXED") "recurrence_amount_mode_fixed"
                else "recurrence_amount_mode_approximate"
            },
            enabled = !isSaving,
        )

        // 2. Tarjeta de Monto grande con selector PEN / USD integrado
        KipuAmountCard(
            label = "Monto",
            symbol = currencySymbol(currency),
            amountText = amount,
            onAmountChanged = { raw ->
                amount = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(12)
                validationError = null
            },
            amountColor = if (type == "INCOME") colors.incomeText else colors.expenseText,
            inputTag = "recurrence_amount",
            enabled = !isSaving,
            chip = {
                CurrencyInlineSelector(
                    selected = currency,
                    enabled = !isSaving,
                    onSelect = { code ->
                        if (currency != code) {
                            currency = code
                            accountId = null
                            validationError = null
                        }
                    },
                )
            },
            footer = {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (amountMode == "APPROXIMATE") {
                        "Monto aproximado · podrás ajustar el importe exacto al confirmar cada pago"
                    } else {
                        "Monto fijo esperado · no se registra como pago"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (amountMode == "APPROXIMATE") colors.warningText else colors.secondaryMuted,
                )
            },
        )

        // 3. Filas de Servicio/Comercio, Categoría y Cuenta/Tarjeta
        if (formOptions != null && type in setOf("EXPENSE", "INCOME")) {
            RecurrenceTemplateFields(
                viewModel = formOptions,
                currency = currency,
                accountId = accountId,
                categoryId = categoryId,
                categoryExplicitlySelected = categoryExplicitlySelected,
                merchantId = merchantId,
                merchantText = merchantText,
                fallbackDisplayName = fallbackConcept,
                enabled = !isSaving,
                isIncome = isIncome,
                onAccount = { id ->
                    accountId = id
                    validationError = null
                },
                onCategoryExplicit = { id ->
                    categoryId = id
                    categoryExplicitlySelected = true
                    validationError = null
                },
                onCategoryAutoSuggested = { id ->
                    if (!categoryExplicitlySelected) {
                        categoryId = id
                    }
                },
                onResolvedMerchantDisplayName = { resolvedName ->
                    if (!resolvedName.isNullOrBlank()) {
                        selectedMerchantName = resolvedName
                    }
                },
                onMerchant = { id, name, provisional ->
                    merchantId = id
                    merchantText = provisional
                    selectedMerchantName = name?.trim()?.takeIf(String::isNotBlank)
                    fallbackConcept = name?.trim()?.takeIf(String::isNotBlank)
                    if (id == null && provisional == null && !categoryExplicitlySelected) {
                        categoryId = null
                    }
                    validationError = null
                },
            )
        } else if (effectiveConcept.isNotBlank() || source?.categoryName != null) {
            // Vista compacta de respaldo cuando se renderiza sin QuickMovementViewModel (ej. vista aislada desde movimiento)
            KipuFieldGroup {
                KipuFieldRow(
                    icon = Icons.Rounded.Storefront,
                    iconBg = colors.pillTrack,
                    iconTint = colors.secondaryMuted,
                    label = "Servicio o comercio",
                    value = effectiveConcept.ifBlank { "Suscripción" },
                    onClick = null,
                    tag = "recurrence_merchant_selector",
                    leading = effectiveConcept.takeIf(String::isNotBlank)?.let { name ->
                        {
                            MerchantAvatar(
                                drawableId = MerchantLogoDrawables.resolve(source?.merchantLogoKey),
                                profile = getMerchantVisualProfile(name),
                                size = 40.dp,
                                remoteLogoUrl = null,
                                remoteDarkLogoUrl = null,
                            )
                        }
                    },
                )
                source?.categoryName?.takeIf(String::isNotBlank)?.let { catName ->
                    KipuFieldRowDivider()
                    KipuFieldRow(
                        icon = Icons.Rounded.Category,
                        iconBg = colors.pillTrack,
                        iconTint = colors.secondaryMuted,
                        label = "Categoría",
                        value = catName,
                        onClick = null,
                        tag = "recurrence_category_selector",
                    )
                }
            }
        }

        // 4. Programación y Recordatorio (Frecuencia, Próxima fecha, Recordatorio)
        KipuFieldGroup {
            KipuFieldRow(
                icon = Icons.Rounded.Autorenew,
                iconBg = colors.pillTrack,
                iconTint = colors.secondaryMuted,
                label = "Frecuencia",
                value = frequencySummaryLabel(frequency, customInterval, customIntervalUnit),
                onClick = { showFrequencySheet = true },
                enabled = !isSaving,
                tag = "recurrence_frequency_selector",
                hint = if (frequency == "BIWEEKLY") {
                    "Quincenal: cada 2 semanas (14 días), desde la fecha elegida."
                } else {
                    null
                },
            )

            if (frequency == "CUSTOM") {
                HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Repetir cada",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.secondaryMuted,
                    )
                    KipuSegmentedControl(
                        options = listOf("DAY", "WEEK", "MONTH"),
                        selected = customIntervalUnit,
                        onSelect = { unit ->
                            customIntervalUnit = unit
                            validationError = null
                        },
                        label = { unit ->
                            when (unit) {
                                "DAY" -> "Días"
                                "WEEK" -> "Semanas"
                                else -> "Meses"
                            }
                        },
                        tag = { unit -> "recurrence_custom_unit_${unit.lowercase()}" },
                        enabled = !isSaving,
                        minimumHeight = 48.dp,
                    )
                    OutlinedTextField(
                        value = customInterval,
                        onValueChange = {
                            customInterval = it.filter(Char::isDigit).take(5)
                            validationError = null
                        },
                        label = { Text("Cantidad de ${customUnitPlural(customIntervalUnit)}") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("recurrence_custom_interval"),
                    )
                }
            }

            KipuFieldRowDivider()

            KipuFieldRow(
                icon = Icons.Rounded.CalendarToday,
                iconBg = colors.pillTrack,
                iconTint = colors.secondaryMuted,
                label = "Próxima fecha de cobro",
                value = parsedDate?.format(SPANISH_DATE_FORMAT) ?: "Seleccionar fecha",
                valueMuted = parsedDate == null,
                onClick = { showDatePicker = true },
                enabled = !isSaving,
                tag = "recurrence_next_due_date",
            )

            KipuFieldRowDivider()

            val reminderActive = reminderLeadDays > 0
            KipuFieldRow(
                icon = if (reminderActive) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                iconBg = colors.pillTrack,
                iconTint = colors.secondaryMuted,
                label = "Recordatorio",
                value = reminderValueLabel(reminderLeadDays),
                valueMuted = !reminderActive,
                onClick = { showReminderSheet = true },
                enabled = !isSaving,
                tag = "recurrence_reminder_lead_days",
                hint = reminderHintLabel(reminderLeadDays),
            )
            if (reminderLeadDays > 0 && !notificationsEnabled) {
                RecurrenceNotificationsOffLine(
                    onEnable = {
                        if (!permissionRequested && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionRequested = true
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    },
                )
            }
        }

        validationError?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.expenseText,
            )
        }
        saveError?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.expenseText,
                modifier = Modifier.testTag("recurrence_save_error"),
            )
        }
        savedRule?.let {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.incomeBg,
                border = BorderStroke(1.dp, colors.incomeBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (it.syncState == RecurrenceSyncState.PENDING) {
                            "Guardado en este dispositivo · pendiente de sincronización"
                        } else {
                            "Suscripción sincronizada"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primaryDeep,
                        modifier = Modifier.testTag("recurrence_save_result"),
                    )
                    Text(
                        text = recurrenceStateLabel(it.status, it.nextDueDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                    )
                }
            }
        }

        if (isSaving) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag("recurrence_loading"))
            }
        }

    }
    val actions: @Composable ColumnScope.() -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Text("Cancelar", color = colors.primaryText, fontWeight = FontWeight.SemiBold)
            }
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryDeep,
                    contentColor = colors.onPrimaryDeep,
                ),
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    val date = parsedDate
                    val amountMinor = MoneyInputParser.parseMinorUnits(amount)
                    val normalizedProvisional = if (merchantId == null) {
                        merchantText?.trim()?.takeIf(String::isNotBlank)
                    } else {
                        null
                    }
                    when {
                        effectiveConcept.isBlank() ->
                            validationError = if (isIncome) "Elige el concepto del ingreso" else "Elige el servicio o comercio de la suscripción"
                        amountMinor == null || amountMinor <= 0 ->
                            validationError = "Ingresa un monto mayor a cero"
                        type == "EXPENSE" && categoryId == null ->
                            validationError = "Selecciona una categoría"
                        accountId == null && (type == "EXPENSE" || isIncome) ->
                            validationError = if (isIncome) "Selecciona la cuenta donde recibes el ingreso"
                                else "Selecciona la cuenta o tarjeta con la que pagas"
                        date == null || date.year !in 1..9999 ->
                            validationError = "Selecciona la próxima fecha de cobro"
                        editingRule == null && date < today ->
                            validationError = "Elige hoy o una fecha futura"
                        frequency !in FREQUENCIES ->
                            validationError = "Selecciona una frecuencia válida"
                        reminderLeadDays !in 0..30 ->
                            validationError = "El recordatorio debe estar entre 0 y 30 días"
                        frequency == "CUSTOM" && customInterval.toLongOrNull()?.let { it in customIntervalRange(customIntervalUnit) } != true ->
                            validationError = "Ingresa un intervalo válido"
                        !RecurrenceScheduleCalculator.isOccurrence(
                            anchorFor(date),
                            frequency,
                            if (frequency == "CUSTOM") customInterval.toLong() else 1L,
                            if (frequency == "CUSTOM") customIntervalUnit else null,
                            date,
                        ) -> validationError = "La próxima fecha no coincide con la frecuencia elegida"
                        else -> {
                            validationError = null
                            onCreate(
                                buildRecurrenceDraft(
                                    concept = effectiveConcept,
                                    type = type,
                                    amountMinor = amountMinor,
                                    currency = currency,
                                    sourceAccountId = accountId,
                                    destinationAccountId = initial("destination_account_id") ?: transaction?.destinationAccountId,
                                    categoryId = categoryId.takeUnless { isIncome },
                                    merchantId = merchantId,
                                    merchantProvisionalText = normalizedProvisional,
                                    amountMode = amountMode,
                                    frequency = frequency,
                                    customInterval = customInterval.toLongOrNull() ?: 1L,
                                    customUnit = customIntervalUnit,
                                    startDate = anchorFor(date),
                                    nextDueDate = date,
                                    reminderLeadDays = reminderLeadDays,
                                    recurrenceId = initialDraft?.recurrenceId,
                                ),
                            )
                        }
                    }
                },
                enabled = !isSaving && savedRule == null,
                modifier = Modifier.weight(1.3f).heightIn(min = 52.dp).testTag("recurrence_save"),
            ) {
                Text(
                    text = if (editingRule != null) "Guardar cambios" else "Guardar suscripción",
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        onManageRecurrences?.let { manage ->
            TextButton(
                onClick = manage,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Ver mis recurrencias", color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (stickyActions) {
        // Full-screen page: the fields scroll and Cancelar/Guardar stay pinned at the bottom.
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = fields,
            )
            Surface(color = colors.surfaceCard, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("recurrence_sticky_actions"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    content = actions,
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            fields()
            actions()
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** One compact line under "Recordatorio" when the device blocks notifications; colour marks the state. */
@Composable
private fun RecurrenceNotificationsOffLine(onEnable: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 72.dp, end = 8.dp, bottom = 4.dp)
            .testTag("recurrence_notifications_off"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.NotificationsOff,
            contentDescription = null,
            tint = colors.warningText,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = RECURRENCE_NOTIFICATIONS_OFF_TEXT,
            style = MaterialTheme.typography.bodySmall,
            color = colors.warningText,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onEnable, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Activar", fontWeight = FontWeight.Bold, color = colors.primaryDeep)
        }
    }
}

internal const val RECURRENCE_NOTIFICATIONS_OFF_TEXT = "Notificaciones del teléfono desactivadas"

@Composable
internal fun RecurrenceFormTitle(editing: Boolean, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = if (editing) "Editar suscripción" else "Nueva suscripción",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.primaryText,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = if (editing) {
                "Actualiza el comercio, monto o fecha de tus avisos"
            } else {
                "Registra pagos periódicos como streaming, internet o alquiler"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryMuted,
        )
    }
}

@Composable
private fun CurrencyInlineSelector(
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    Row(
        modifier = Modifier
            .selectableGroup()
            .background(colors.pillTrack, RoundedCornerShape(14.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("PEN", "USD").forEach { code ->
            val isSelected = code == selected
            val bg by animateColorAsState(if (isSelected) colors.surfaceCard else androidx.compose.ui.graphics.Color.Transparent, label = "currencyBg")
            val fg by animateColorAsState(if (isSelected) colors.primaryDeep else colors.secondaryMuted, label = "currencyFg")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(bg)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(code) },
                    )
                    .semantics {
                        contentDescription = if (code == "USD") "Moneda dólares (USD)" else "Moneda soles (PEN)"
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("recurrence_currency_${code.lowercase()}"),
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = fg,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurrenceTemplateFields(
    viewModel: QuickMovementViewModel,
    currency: String,
    accountId: String?,
    categoryId: String?,
    categoryExplicitlySelected: Boolean,
    merchantId: String?,
    merchantText: String?,
    fallbackDisplayName: String?,
    enabled: Boolean,
    isIncome: Boolean,
    onAccount: (String) -> Unit,
    onCategoryExplicit: (String) -> Unit,
    onCategoryAutoSuggested: (String?) -> Unit,
    onResolvedMerchantDisplayName: (String?) -> Unit,
    onMerchant: (String?, String?, String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val merchantVm: MerchantPickerViewModel = hiltViewModel(key = "recurrence-merchant")
    val discoveryVm: MerchantDiscoveryViewModel = hiltViewModel(key = "recurrence-merchant-discovery")
    val categoryResolverVm: RecurrenceCategoryResolverViewModel = hiltViewModel(key = "recurrence-category-resolver")
    val merchantState by merchantVm.uiState.collectAsStateWithLifecycle()
    val discovery = rememberMerchantDiscovery(discoveryVm)
    val scope = rememberCoroutineScope()
    var preferenceJob by remember { mutableStateOf<Job?>(null) }
    var picker by remember { mutableStateOf<String?>(null) }

    val merchant = merchantState.selectedMerchant?.takeIf { it.id.value == merchantId }
        ?: merchantState.catalogEntries.firstOrNull { it.id.value == merchantId }
    val account = state.availableAccounts.firstOrNull { it.id.value == accountId }
    val card = state.availableCreditCards.firstOrNull { it.id.value == accountId }
    val category = state.availableCategories.firstOrNull { it.id == categoryId }

    val colors = rememberCalmEmeraldColors()
    val merchantDisplayName = merchant?.name
        ?: merchantText?.trim()?.takeIf(String::isNotBlank)
        ?: fallbackDisplayName?.trim()?.takeIf(String::isNotBlank)

    LaunchedEffect(merchant?.id?.value, merchant?.name) {
        if (merchant != null) {
            onResolvedMerchantDisplayName(merchant.name)
        }
    }

    // Si viene preseleccionado un comercio de catálogo sin categoría manual previa, sugerir su categoría por defecto
    LaunchedEffect(merchant?.id?.value, state.availableCategories.size) {
        if (!isIncome && merchant != null && !categoryExplicitlySelected && categoryId == null && state.availableCategories.isNotEmpty()) {
            val availableIds = state.availableCategories.mapTo(mutableSetOf()) { it.id }
            merchant.defaultCategoryId?.value?.takeIf { it in availableIds }?.let(onCategoryAutoSuggested)
            val resolved = categoryResolverVm.resolveExpenseCategoryId(merchant, availableIds)
            if (resolved != null) onCategoryAutoSuggested(resolved)
        }
    }

    fun applyCatalogMerchant(entry: MerchantCatalogEntry) {
        preferenceJob?.cancel()
        onMerchant(entry.id.value, entry.name, null)
        if (!isIncome && !categoryExplicitlySelected) {
            val availableIds = state.availableCategories.mapTo(mutableSetOf()) { it.id }
            val immediate = entry.defaultCategoryId?.value?.takeIf { it in availableIds }
            onCategoryAutoSuggested(immediate)
            preferenceJob = scope.launch {
                val resolved = categoryResolverVm.resolveExpenseCategoryId(entry, availableIds)
                onCategoryAutoSuggested(resolved)
            }
        }
    }

    val accountName = account?.alias ?: card?.let { it.alias ?: it.issuer }

    KipuFieldGroup {
        KipuFieldRow(
            icon = Icons.Rounded.Storefront,
            iconBg = colors.pillTrack,
            iconTint = colors.secondaryMuted,
            label = if (isIncome) "Concepto del ingreso" else "Servicio o comercio",
            value = merchantDisplayName ?: if (isIncome) "Elegir concepto del ingreso" else "Elegir comercio o servicio",
            onClick = { picker = "merchant" },
            enabled = enabled,
            tag = "recurrence_merchant_selector",
            valueMuted = merchantDisplayName == null,
            leading = merchantDisplayName?.let { name ->
                {
                    MerchantAvatar(
                        drawableId = MerchantLogoDrawables.resolve(merchant?.logoKey),
                        profile = getMerchantVisualProfile(name, merchant?.brandColor),
                        size = 40.dp,
                        remoteLogoUrl = merchant?.logoUrl,
                        remoteDarkLogoUrl = merchant?.logoDarkUrl,
                    )
                }
            },
        )
        if (!isIncome) {
            KipuFieldRowDivider()
            KipuFieldRow(
                icon = if (category != null) resolveCategoryIcon(category.icon) else Icons.Rounded.Category,
                iconBg = colors.pillTrack,
                iconTint = colors.secondaryMuted,
                label = "Categoría",
                value = category?.name ?: "Elegir categoría",
                onClick = { picker = "category" },
                enabled = enabled,
                tag = "recurrence_category_selector",
                valueMuted = category == null,
            )
        }
        KipuFieldRowDivider()
        KipuFieldRow(
            icon = if (card != null) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,
            iconBg = colors.pillTrack,
            iconTint = colors.secondaryMuted,
            label = if (isIncome) "Se recibe en" else "Se paga con",
            value = accountName ?: if (isIncome) "Elegir cuenta" else "Elegir cuenta o tarjeta",
            onClick = { picker = "account" },
            enabled = enabled,
            tag = "recurrence_account_selector",
            valueMuted = accountName == null,
        )
    }

    when (picker) {
        "merchant" -> MerchantPickerBottomSheet(
            state = merchantState.copy(
                selectedMerchant = merchant,
                provisionalText = merchantText ?: fallbackDisplayName?.takeIf { merchant == null }.orEmpty(),
            ),
            discovery = discovery,
            fullScreen = true,
            onQueryChange = merchantVm::onQueryChanged,
            title = if (isIncome) "Concepto del ingreso" else "Servicio o comercio",
            subtitle = if (isIncome) "Escribe el concepto del ingreso recurrente"
                else "Elige Netflix, Spotify, internet u otro servicio, o escribe su nombre",
            selectedMerchantIds = setOfNotNull(merchantId),
            onSelectMerchant = { entry ->
                merchantVm.selectMerchant(entry)
                merchantVm.onQueryChanged("")
                applyCatalogMerchant(entry)
                picker = null
            },
            onSetProvisionalText = { text ->
                val clean = text.trim()
                preferenceJob?.cancel()
                merchantVm.setProvisionalText(clean)
                merchantVm.onQueryChanged("")
                onMerchant(null, clean, clean)
                if (!categoryExplicitlySelected) onCategoryAutoSuggested(null)
                picker = null
            },
            onClearSelection = {
                preferenceJob?.cancel()
                merchantVm.clearSelection()
                merchantVm.onQueryChanged("")
                onMerchant(null, null, null)
                picker = null
            },
            onDismiss = {
                merchantVm.onQueryChanged("")
                picker = null
            },
        )

        "account" -> AccountSelectorBottomSheet(
            accounts = state.availableAccounts.filter {
                it.currency.name == currency && (!isIncome || it.type != com.kipu.app.feature.accounts.domain.model.AccountType.TRANSPORT_CARD)
            },
            creditCards = state.availableCreditCards.filter { !isIncome && it.currency.name == currency },
            selectedAccountId = account?.id?.value,
            selectedCardId = card?.id?.value,
            onAccountSelected = {
                onAccount(it.id.value)
                picker = null
            },
            onCardSelected = {
                onAccount(it.id.value)
                picker = null
            },
            accountBalances = state.accountBalances,
            cardDebts = state.creditCardDebts,
            cardAvailableCredits = state.creditCardAvailableCredits,
            showNewAccountAction = false,
            onDismissRequest = { picker = null },
        )

        "category" -> PastelCategoryPickerBottomSheet(
            categories = state.availableCategories,
            selectedCategoryId = categoryId,
            onSelect = {
                onCategoryExplicit(it.id)
                picker = null
            },
            allowCreate = false,
            onDismiss = { picker = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrequencyPickerSheet(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val options = listOf(
        Triple("WEEKLY", "Semanal", "Cada semana en el mismo día"),
        Triple("BIWEEKLY", "Quincenal", "Cada 2 semanas (14 días)"),
        Triple("MONTHLY", "Mensual", "Una vez al mes (streaming, alquiler, servicios)"),
        Triple("ANNUALLY", "Anual", "Una vez al año (dominios, membresías anuales)"),
        Triple("CUSTOM", "Personalizada", "Define cada cuántos días, semanas o meses"),
    )
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        header = {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Frecuencia de cobro",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.primaryText,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Elige cada cuánto tiempo se repite esta suscripción",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (code, title, subtitle) ->
                val isSelected = selected == code
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) colors.incomeBg else colors.surfaceCard,
                    border = BorderStroke(1.dp, if (isSelected) colors.incomeBorder else colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.RadioButton) { onSelect(code) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("recurrence_frequency_${code.lowercase()}"),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) colors.primaryDeep else colors.primaryText,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryMuted,
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Seleccionado",
                                tint = colors.primaryDeep,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderPickerSheet(
    leadDays: Int,
    onChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val presets = listOf(
        0 to "Sin recordatorio",
        1 to "1 día antes",
        2 to "2 días antes",
        3 to "3 días antes",
        7 to "1 semana antes (7 días)",
    )
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        header = {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Recordatorio por notificación",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.primaryText,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = reminderHintLabel(leadDays),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            presets.forEach { (days, label) ->
                val isSelected = leadDays == days
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) colors.incomeBg else colors.surfaceCard,
                    border = BorderStroke(1.dp, if (isSelected) colors.incomeBorder else colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(role = Role.RadioButton) {
                                onChange(days)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        KipuIconTile(
                            icon = if (days == 0) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
                            background = if (days == 0) colors.pillTrack else colors.warningBg,
                            tint = if (days == 0) colors.secondaryMuted else colors.warningText,
                            size = 36.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) colors.primaryDeep else colors.primaryText,
                            )
                            if (days == 2) {
                                Text(
                                    text = "Recomendado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.primaryDeep,
                                )
                            } else if (days == 0) {
                                Text(
                                    text = "No recibirás avisos antes del cobro",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.secondaryMuted,
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Seleccionado",
                                tint = colors.primaryDeep,
                            )
                        }
                    }
                }
            }

            // Control personalizado 0–30 días con botones táctiles ≥48dp
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Otro número de días",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primaryText,
                        )
                        Text(
                            text = "Entre 0 y 30 días antes",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondaryMuted,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.pillTrack,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            IconButton(
                                onClick = { if (leadDays > 0) onChange(leadDays - 1) },
                                enabled = leadDays > 0,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recurrence_reminder_minus")
                                    .semantics { contentDescription = "Disminuir días de aviso" },
                            ) {
                                Text(
                                    text = "−",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (leadDays > 0) colors.primaryText else colors.secondaryMuted,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            }
                            Text(
                                text = if (leadDays == 0) "Sin aviso" else "$leadDays d",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.primaryText,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            IconButton(
                                onClick = { if (leadDays < 30) onChange(leadDays + 1) },
                                enabled = leadDays < 30,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("recurrence_reminder_plus")
                                    .semantics { contentDescription = "Aumentar días de aviso" },
                            ) {
                                Text(
                                    text = "+",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (leadDays < 30) colors.primaryText else colors.secondaryMuted,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryDeep,
                    contentColor = colors.onPrimaryDeep,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text("Listo", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private val FREQUENCIES = setOf("WEEKLY", "BIWEEKLY", "MONTHLY", "ANNUALLY", "CUSTOM")

private val SPANISH_LOCALE = Locale.forLanguageTag("es-PE")
private val SPANISH_DATE_FORMAT = com.kipu.app.ui.component.kipuDateFormatter("d MMM yyyy")

private fun frequencySummaryLabel(frequency: String, customInterval: String, customUnit: String): String =
    when (frequency) {
        "WEEKLY" -> "Semanal"
        "BIWEEKLY" -> "Quincenal · cada 14 días"
        "MONTHLY" -> "Mensual"
        "ANNUALLY" -> "Anual"
        "CUSTOM" -> {
            val count = customInterval.toLongOrNull() ?: 1L
            when (customUnit) {
                "DAY" -> if (count == 1L) "Cada día" else "Cada $count días"
                "WEEK" -> if (count == 1L) "Cada semana" else "Cada $count semanas"
                "MONTH" -> if (count == 1L) "Cada mes" else "Cada $count meses"
                else -> "Personalizada"
            }
        }
        else -> "Mensual"
    }

private fun customUnitPlural(unit: String): String = when (unit) {
    "DAY" -> "días"
    "WEEK" -> "semanas"
    else -> "meses"
}

private fun reminderValueLabel(leadDays: Int): String = when (leadDays) {
    0 -> "Sin recordatorio"
    1 -> "1 día antes"
    else -> "$leadDays días antes"
}

private fun reminderHintLabel(leadDays: Int): String = when (leadDays) {
    0 -> "No te enviaremos notificaciones para esta suscripción"
    1 -> "Te enviaremos una notificación 1 día antes del cobro"
    else -> "Te enviaremos una notificación $leadDays días antes del cobro"
}

private fun recurrenceNotificationsEnabled(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
    val channel = manager.getNotificationChannel(RecurrenceReminderWorker.CHANNEL_ID)
    return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
}

