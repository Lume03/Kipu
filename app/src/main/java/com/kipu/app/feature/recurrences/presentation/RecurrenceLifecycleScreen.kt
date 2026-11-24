package com.kipu.app.feature.recurrences.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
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
import com.kipu.app.feature.recurrences.domain.model.RecurrenceSyncState
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.ui.component.EntitySyncNotice
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.MoneyText
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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
    val pendingByRule = expectedPayments.filter { it.status == ExpectedPaymentStatus.EXPECTED }.groupBy { it.recurrenceId }
    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Mis recurrencias", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        onCreate?.let { androidx.compose.material3.Button(onClick = it) { Text("Nueva suscripción / pago recurrente") } }
        if (isLoading && recurrences.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.testTag("recurrence_lifecycle_loading"))
                Text("Cargando recurrencias…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (recurrences.isEmpty() && !isLoading && errorMessage == null) {
            Text("Todavía no tienes recurrencias")
        }
        val collapseCancelled = cancelled.size > 2
        if (current.isEmpty() && collapseCancelled) {
            Text("No tienes recurrencias vigentes", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (rule in current + if (!collapseCancelled || showCancelled) cancelled else emptyList()) {
            if (collapseCancelled && rule == cancelled.first()) {
                TextButton(onClick = { showCancelled = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Ocultar canceladas (${cancelled.size})")
                }
            }
            key(rule.id) {
                RecurrenceCard(
                    rule = rule,
                    merchant = rule.templateTransaction.paymentTemplateValue("merchant_id")?.let(merchants::get),
                    expected = pendingByRule[rule.id].orEmpty().sortedBy { it.dueDate },
                    today = today,
                    pendingOperation = pendingOperation,
                    onOpen = {
                        if (rule.status != RecurrenceStatus.CANCELLED && onEdit != null) onEdit(rule)
                        else reviewTarget = rule
                    },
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
            TextButton(onClick = { showCancelled = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Ver canceladas (${cancelled.size})")
            }
        }
        errorMessage?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("recurrence_lifecycle_error"),
            )
        }
        if (pendingOperation) CircularProgressIndicator(Modifier.testTag("recurrence_lifecycle_pending_operation"))
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Volver") }
    }
    reviewTarget?.let { rule -> AlertDialog(
        onDismissRequest = { reviewTarget = null },
        title = { Text("Detalle de recurrencia") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(recurrenceStateLabel(rule.status, rule.nextDueDate))
            com.kipu.app.ui.component.EntitySyncNotice(com.kipu.app.core.sync.SyncModule.RECURRENCE, rule.id)
        } },
        confirmButton = { TextButton(onClick = { reviewTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cerrar") } },
    ) }
    if (resumeDate != null) AlertDialog(
        onDismissRequest = onDismissConfirmation,
        title = { Text("Confirmar reanudación") },
        text = { Text("La próxima fecha válida será $resumeDate. No se crearán gastos de periodos omitidos.") },
        confirmButton = { TextButton(onClick = onConfirmResume, modifier = Modifier.testTag("recurrence_resume_confirm")) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = onDismissConfirmation, modifier = Modifier.testTag("recurrence_resume_back")) { Text("Volver") } },
    )
    cancelTarget?.let { rule -> AlertDialog(
        onDismissRequest = { cancelTarget = null },
        title = { Text("Cancelar recurrencia") },
        text = { Text("La regla quedará cancelada y su historial se conservará.") },
        confirmButton = { TextButton(onClick = { cancelTarget = null; onCancel(rule) }, modifier = Modifier.testTag("recurrence_cancel_confirm")) { Text("Confirmar cancelación") } },
        dismissButton = { TextButton(onClick = { cancelTarget = null }, modifier = Modifier.testTag("recurrence_cancel_back")) { Text("Volver") } },
    ) }
}

@Composable
private fun RecurrenceCard(
    rule: RecurrenceRule,
    merchant: MerchantCatalogEntry?,
    expected: List<ExpectedPayment>,
    today: LocalDate,
    pendingOperation: Boolean,
    onOpen: () -> Unit,
    onStatusChange: () -> Unit,
    onCancel: () -> Unit,
    onConfirmPayment: ((RecurrenceRule, ExpectedPayment) -> Unit)?,
    onSkipPayment: ((ExpectedPayment) -> Unit)?,
) {
    val template = rule.templateTransaction
    val name = template.paymentTemplateValue("concept") ?: "Obligación"
    val amount = template.paymentTemplateValue("amount_minor")?.toLongOrNull()
    val currency = template.paymentTemplateValue("currency_code")?.let { code ->
        runCatching { Currency.fromCode(code) }.getOrNull()
    }
    val cancelled = rule.status == RecurrenceStatus.CANCELLED
    val active = rule.status == RecurrenceStatus.ACTIVE
    val colors = MaterialTheme.colorScheme
    val secondary = colors.onSurfaceVariant
    var optionsExpanded by remember { mutableStateOf(false) }
    KipuCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen.takeUnless { pendingOperation },
        containerColor = if (cancelled) colors.surfaceContainerLow else colors.surface,
        contentColor = if (cancelled) secondary else colors.onSurface,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MerchantAvatar(
                    drawableId = MerchantLogoDrawables.resolve(merchant?.logoKey),
                    profile = getMerchantVisualProfile(merchant?.name ?: template.paymentTemplateValue("merchant_provisional_text") ?: name, merchant?.brandColor),
                    size = 40.dp,
                    remoteLogoUrl = merchant?.logoUrl,
                    remoteDarkLogoUrl = merchant?.logoDarkUrl,
                    modifier = Modifier.alpha(if (cancelled) 0.65f else 1f),
                )
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        recurrenceStateLabel(rule.status, expected.firstOrNull()?.dueDate ?: rule.nextDueDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                        modifier = Modifier.testTag("recurrence_state_${rule.id}"),
                    )
                }
                if (!cancelled) Box {
                    IconButton(
                        onClick = { optionsExpanded = true },
                        enabled = !pendingOperation,
                        modifier = Modifier.testTag("recurrence_options_${rule.id}"),
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Opciones de $name")
                    }
                    DropdownMenu(expanded = optionsExpanded, onDismissRequest = { optionsExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(if (active) "Pausar" else "Reanudar") },
                            onClick = { optionsExpanded = false; onStatusChange() },
                            modifier = Modifier.testTag(if (active) "recurrence_pause_${rule.id}" else "recurrence_resume_${rule.id}"),
                        )
                        DropdownMenuItem(
                            text = { Text("Cancelar recurrencia") },
                            onClick = { optionsExpanded = false; onCancel() },
                            modifier = Modifier.testTag("recurrence_cancel_${rule.id}"),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (amount != null && currency != null) {
                    MoneyText(Money(amount, currency), style = MaterialTheme.typography.titleMedium)
                }
                Text(recurrenceFrequencyLabel(rule), color = secondary, style = MaterialTheme.typography.bodySmall)
            }
            if (active) expected.filter { !today.isBefore(it.dueDate.minusDays(rule.reminderLeadDays.toLong())) }.forEach { payment ->
                Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val date = payment.dueDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        Text("Pago pendiente · $date", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            onConfirmPayment?.let {
                                Button(
                                    onClick = { it(rule, payment) },
                                    enabled = !pendingOperation,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Confirmar pago") }
                            }
                            onSkipPayment?.let {
                                OutlinedButton(
                                    onClick = { it(payment) },
                                    enabled = !pendingOperation,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("No se realizó") }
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
    status: com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus,
    nextDueDate: java.time.LocalDate,
): String {
    val label = when (status) {
        com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus.ACTIVE -> "Activa"
        com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus.PAUSED -> "Pausada"
        com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus.CANCELLED -> "Cancelada"
    }
    val pattern = if (nextDueDate.year == java.time.LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).year) "d MMM" else "d MMM yyyy"
    val date = nextDueDate.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.forLanguageTag("es-PE")))
    return if (status == com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus.CANCELLED) label else "$label · próximo $date"
}
