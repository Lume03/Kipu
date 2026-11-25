package com.kipu.app.feature.recurrences.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.sync.SyncModule
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.ui.component.EntitySyncNotice
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurrenceLifecycleScreen(
    recurrences: List<RecurrenceRule>,
    isLoading: Boolean,
    errorMessage: String?,
    onPause: (RecurrenceRule) -> Unit,
    onRequestResume: (RecurrenceRule) -> Unit,
    onCancel: (RecurrenceRule) -> Unit,
    onConfirmResume: () -> Unit,
    onDismissConfirmation: () -> Unit,
    resumeDate: LocalDate? = null,
    pendingOperation: Boolean = false,
    expectedPayments: List<ExpectedPayment> = emptyList(),
    onBack: () -> Unit,
    onCreate: (() -> Unit)? = null,
    onEdit: ((RecurrenceRule) -> Unit)? = null,
    onConfirmPayment: ((RecurrenceRule, ExpectedPayment) -> Unit)? = null,
    onSkipPayment: ((ExpectedPayment) -> Unit)? = null,
    modifier: Modifier = Modifier,
    merchants: Map<String, MerchantCatalogEntry> = emptyMap(),
) {
    var reviewTarget by remember { mutableStateOf<RecurrenceRule?>(null) }
    var cancelTarget by remember { mutableStateOf<RecurrenceRule?>(null) }
    var showCancelled by remember { mutableStateOf(false) }
    val (cancelled, current) = recurrences.partition { it.status == RecurrenceStatus.CANCELLED }
    val createFabAction = onCreate?.takeIf { current.isNotEmpty() }
    val pendingByRule = expectedPayments
        .filter { it.status == ExpectedPaymentStatus.EXPECTED }
        .groupBy { it.recurrenceId }
    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    val emerald = rememberCalmEmeraldColors()

    Scaffold(
        modifier = modifier.fillMaxWidth(),
        containerColor = emerald.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Mis recurrencias",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = emerald.primaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).testTag("recurrence_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                            tint = emerald.primaryText,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = emerald.background,
                ),
            )
        },
        floatingActionButton = {
            if (createFabAction != null) {
                FloatingActionButton(
                    onClick = createFabAction,
                    containerColor = emerald.primaryDeep,
                    contentColor = emerald.onPrimaryDeep,
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp).testTag("recurrence_fab_add"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Nueva suscripción",
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = if (createFabAction != null) 72.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isLoading && recurrences.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp).testTag("recurrence_lifecycle_loading"),
                        color = emerald.primaryDeep,
                        strokeWidth = 2.5.dp,
                    )
                    Text("Cargando recurrencias…", color = emerald.secondaryMuted)
                }
            }

            if (current.isEmpty() && !isLoading && errorMessage == null) {
                RecurrenceEmptyState(onCreate = onCreate, hasCancelled = cancelled.isNotEmpty())
            }

            val collapseCancelled = cancelled.isNotEmpty() && (current.isEmpty() || cancelled.size > 2)
            for (rule in current + if (!collapseCancelled || showCancelled) cancelled else emptyList()) {
                if (collapseCancelled && rule == cancelled.first()) {
                    TextButton(
                        onClick = { showCancelled = false },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Ocultar canceladas (${cancelled.size})", color = emerald.primaryDeep)
                    }
                }
                key(rule.id) {
                    val edit = onEdit?.takeIf { rule.status != RecurrenceStatus.CANCELLED }?.let { callback ->
                        { callback(rule) }
                    }
                    RecurrenceCard(
                        rule = rule,
                        merchant = rule.templateTransaction.paymentTemplateValue("merchant_id")?.let(merchants::get),
                        expected = pendingByRule[rule.id].orEmpty().sortedBy { it.dueDate },
                        today = today,
                        pendingOperation = pendingOperation,
                        onOpen = edit ?: { reviewTarget = rule },
                        onEdit = edit,
                        onStatusChange = {
                            if (rule.status == RecurrenceStatus.ACTIVE) onPause(rule) else onRequestResume(rule)
                        },
                        onCancel = { cancelTarget = rule },
                        onConfirmPayment = onConfirmPayment,
                        onSkipPayment = onSkipPayment,
                    )
                }
            }

            if (collapseCancelled && !showCancelled) {
                TextButton(
                    onClick = { showCancelled = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Ver canceladas (${cancelled.size})", color = emerald.primaryDeep)
                }
            }

            errorMessage?.let {
                Text(
                    text = it,
                    color = emerald.expenseText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.testTag("recurrence_lifecycle_error"),
                )
            }

            if (pendingOperation) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag("recurrence_lifecycle_pending_operation"))
                }
            }
        }
    }

    reviewTarget?.let { rule ->
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text("Detalle de recurrencia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(recurrenceStateLabel(rule.status, rule.nextDueDate))
                    EntitySyncNotice(SyncModule.RECURRENCE, rule.id)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { reviewTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Cerrar") }
            },
        )
    }

    if (resumeDate != null) {
        AlertDialog(
            onDismissRequest = onDismissConfirmation,
            title = { Text("Confirmar reanudación") },
            text = { Text("La próxima fecha válida será $resumeDate. No se crearán gastos de periodos omitidos.") },
            confirmButton = {
                TextButton(
                    onClick = onConfirmResume,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("recurrence_resume_confirm"),
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissConfirmation,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("recurrence_resume_back"),
                ) { Text("Volver") }
            },
        )
    }

    cancelTarget?.let { rule ->
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Cancelar recurrencia") },
            text = { Text("La regla quedará cancelada y su historial se conservará.") },
            confirmButton = {
                TextButton(
                    onClick = { cancelTarget = null; onCancel(rule) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("recurrence_cancel_confirm"),
                ) { Text("Confirmar cancelación") }
            },
            dismissButton = {
                TextButton(
                    onClick = { cancelTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("recurrence_cancel_back"),
                ) { Text("Volver") }
            },
        )
    }
}

@Composable
private fun RecurrenceEmptyState(onCreate: (() -> Unit)?, hasCancelled: Boolean) {
    val emerald = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = emerald.surfaceCard,
        border = BorderStroke(1.dp, emerald.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .testTag("recurrence_empty_state"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(emerald.incomeBg, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Autorenew,
                    contentDescription = null,
                    tint = emerald.primaryDeep,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = if (hasCancelled) "No tienes suscripciones activas" else "Todavía no tienes suscripciones",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = emerald.primaryText,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Registra tus pagos recurrentes como Netflix, Spotify, internet o alquiler para llevar control de tus cobros y recibir recordatorios a tiempo.",
                style = MaterialTheme.typography.bodyMedium,
                color = emerald.secondaryMuted,
                textAlign = TextAlign.Center,
            )
            if (onCreate != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onCreate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emerald.primaryDeep,
                        contentColor = emerald.onPrimaryDeep,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("recurrence_empty_create"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Nueva suscripción", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun RecurrenceCard(
    rule: RecurrenceRule,
    merchant: MerchantCatalogEntry?,
    expected: List<ExpectedPayment>,
    today: LocalDate,
    pendingOperation: Boolean,
    onOpen: () -> Unit,
    onEdit: (() -> Unit)?,
    onStatusChange: () -> Unit,
    onCancel: () -> Unit,
    onConfirmPayment: ((RecurrenceRule, ExpectedPayment) -> Unit)?,
    onSkipPayment: ((ExpectedPayment) -> Unit)?,
) {
    val template = rule.templateTransaction
    val name = merchant?.name
        ?: template.paymentTemplateValue("merchant_provisional_text")?.takeIf(String::isNotBlank)
        ?: template.paymentTemplateValue("concept")?.takeIf(String::isNotBlank)
        ?: "Suscripción"
    val amount = template.paymentTemplateValue("amount_minor")?.toLongOrNull()
    val currency = template.paymentTemplateValue("currency_code")?.let { code ->
        runCatching { Currency.fromCode(code) }.getOrNull()
    }
    val cancelled = rule.status == RecurrenceStatus.CANCELLED
    val active = rule.status == RecurrenceStatus.ACTIVE
    val emerald = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val secondary = emerald.secondaryMuted
    var optionsExpanded by remember { mutableStateOf(false) }

    KipuCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen.takeUnless { pendingOperation },
        containerColor = if (cancelled) scheme.surfaceContainerLow else emerald.surfaceCard,
        contentColor = if (cancelled) secondary else emerald.primaryText,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MerchantAvatar(
                    drawableId = MerchantLogoDrawables.resolve(merchant?.logoKey),
                    profile = getMerchantVisualProfile(name, merchant?.brandColor),
                    size = 42.dp,
                    remoteLogoUrl = merchant?.logoUrl,
                    remoteDarkLogoUrl = merchant?.logoDarkUrl,
                    modifier = Modifier.alpha(if (cancelled) 0.65f else 1f),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (cancelled) secondary else emerald.primaryText,
                    )
                    Text(
                        text = recurrenceStateLabel(rule.status, expected.firstOrNull()?.dueDate ?: rule.nextDueDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                        modifier = Modifier.testTag("recurrence_state_${rule.id}"),
                    )
                }
                if (!cancelled) {
                    Box {
                        IconButton(
                            onClick = { optionsExpanded = true },
                            enabled = !pendingOperation,
                            modifier = Modifier.size(48.dp).testTag("recurrence_options_${rule.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Opciones de $name",
                                tint = secondary,
                            )
                        }
                        DropdownMenu(
                            expanded = optionsExpanded,
                            onDismissRequest = { optionsExpanded = false },
                        ) {
                            if (onEdit != null) {
                                DropdownMenuItem(
                                    text = { Text("Editar") },
                                    onClick = {
                                        optionsExpanded = false
                                        onEdit()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (active) "Pausar" else "Reanudar") },
                                onClick = { optionsExpanded = false; onStatusChange() },
                                modifier = Modifier.testTag(
                                    if (active) "recurrence_pause_${rule.id}" else "recurrence_resume_${rule.id}",
                                ),
                            )
                            DropdownMenuItem(
                                text = { Text("Cancelar recurrencia") },
                                onClick = { optionsExpanded = false; onCancel() },
                                modifier = Modifier.testTag("recurrence_cancel_${rule.id}"),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (amount != null && currency != null) {
                        MoneyText(
                            money = Money(amount, currency),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    Text(
                        text = recurrenceFrequencyLabel(rule),
                        color = secondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (rule.amountMode == "APPROXIMATE" && !cancelled) {
                    KipuStatusChip(
                        text = "Aproximado",
                        tone = KipuChipTone.WARNING,
                    )
                }
            }

            if (active) {
                expected
                    .filter { !today.isBefore(it.dueDate.minusDays(rule.reminderLeadDays.toLong())) }
                    .forEach { payment ->
                        Surface(
                            color = emerald.incomeBg,
                            contentColor = emerald.primaryText,
                            border = BorderStroke(1.dp, emerald.incomeBorder),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val date = payment.dueDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                                Text(
                                    text = "Pago pendiente · $date",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = emerald.primaryDeep,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    onConfirmPayment?.let {
                                        Button(
                                            onClick = { it(rule, payment) },
                                            enabled = !pendingOperation,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = emerald.primaryDeep,
                                                contentColor = emerald.onPrimaryDeep,
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) { Text("Confirmar pago", fontWeight = FontWeight.SemiBold) }
                                    }
                                    onSkipPayment?.let {
                                        OutlinedButton(
                                            onClick = { it(payment) },
                                            enabled = !pendingOperation,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, emerald.borderSubtle),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) { Text("No se realizó", color = emerald.primaryText) }
                                    }
                                }
                            }
                        }
                    }
            }
            EntitySyncNotice(SyncModule.RECURRENCE, rule.id, compact = true)
        }
    }
}

private fun recurrenceFrequencyLabel(rule: RecurrenceRule): String = when (rule.frequency) {
    "WEEKLY" -> "Semanal"
    "BIWEEKLY" -> "Quincenal"
    "MONTHLY" -> "Mensual"
    "ANNUALLY" -> "Anual"
    "CUSTOM" -> when (rule.customIntervalUnit) {
        "DAY" -> if (rule.intervalCount == 1L) "Cada día" else "Cada ${rule.intervalCount} días"
        "WEEK" -> if (rule.intervalCount == 1L) "Cada semana" else "Cada ${rule.intervalCount} semanas"
        "MONTH" -> if (rule.intervalCount == 1L) "Cada mes" else "Cada ${rule.intervalCount} meses"
        else -> "Personalizada"
    }
    else -> rule.frequency
}

/** "Activa · próximo 3 nov": user-facing state and next date, without internal enums or revisions. */
internal fun recurrenceStateLabel(
    status: RecurrenceStatus,
    nextDueDate: LocalDate,
): String {
    val label = when (status) {
        RecurrenceStatus.ACTIVE -> "Activa"
        RecurrenceStatus.PAUSED -> "Pausada"
        RecurrenceStatus.CANCELLED -> "Cancelada"
    }
    val pattern = if (nextDueDate.year == LocalDate.now(LIMA_BUSINESS_ZONE).year) "d MMM" else "d MMM yyyy"
    val date = nextDueDate.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("es-PE")))
    return if (status == RecurrenceStatus.CANCELLED) label else "$label · próximo $date"
}

