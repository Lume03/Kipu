package com.kipu.app.feature.debts.presentation

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.kipu.app.ui.theme.rememberKipuColors
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.LinearProgressIndicator
import com.kipu.app.ui.component.PlanningNotice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtScheduleItem
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.dueAmountMinor
import com.kipu.app.ui.theme.rememberPlanningColors
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.kipu.app.core.finance.domain.model.Currency as KipuCurrency
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatShortSpanishDate
import com.kipu.app.ui.component.symbol
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import kotlin.math.absoluteValue

data class DebtSettlementActivity(
    val eventId: String,
    val principalMinor: Long,
    val interestMinor: Long,
    val occurredAt: Long,
    val isVoided: Boolean,
    val eventType: String = "PAYMENT",
    val principalDeltaMinor: Long? = null,
    val transactionId: String? = null,
    val syncStatus: String? = null,
    val installmentNumber: Int? = null,
)

@Composable
fun DebtDetailScreen(
    debt: DebtSummary,
    hasFinancialHistory: Boolean,
    onNavigateBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSettle: () -> Unit = {},
    onSchedule: () -> Unit = {},
    errorMessage: String? = null,
    activities: List<DebtSettlementActivity> = emptyList(),
    closure: DebtClosureSummary = DebtClosureSummary(),
    installments: List<DebtScheduleItem> = emptyList(),
    initialAction: String? = null,
    onClose: () -> Unit = onSchedule,
    onOpenMovement: (String) -> Unit = {},
    onVoidPayment: (DebtSettlementActivity) -> Unit = {},
) {
    var showDeleteConfirmation by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialAction == "manage") }
    var showHistory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialAction == "history") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    val currency = runCatching { Currency.getInstance(debt.currencyCode) }.getOrNull()
    val formatter = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("es").setRegion("PE").build())
    if (currency != null) formatter.currency = currency
    val emeraldColors = rememberPlanningColors()

    val isLiquidated = debt.status == DebtLifecycleStatus.SETTLED && debt.remainingPrincipalMinor == 0L

    Scaffold(
        containerColor = emeraldColors.background,
        bottomBar = {
            if (!isLiquidated) Surface(color = emeraldColors.surfaceCard, shadowElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onSchedule, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.CalendarMonth, null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(18.dp))
                            Text("Cuotas", Modifier.padding(start = 6.dp), color = emeraldColors.primaryDeep)
                        }
                        OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Edit, null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(18.dp))
                            Text("Editar", Modifier.padding(start = 6.dp), color = emeraldColors.primaryDeep)
                        }
                    }
                    Button(onClick = onSettle, enabled = debt.remainingPrincipalMinor > 0L && debt.status == DebtLifecycleStatus.ACTIVE,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep, contentColor = emeraldColors.onPrimaryDeep)) {
                        Icon(Icons.Rounded.ReceiptLong, null, Modifier.size(20.dp))
                        Text(if (debt.obligationType == DebtObligationType.PAYABLE) "Registrar pago" else "Registrar cobro",
                            Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                    Text(
                        "Detalle de deuda",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = { showOverflowMenu = true }, modifier = Modifier.testTag("debt_detail_options")) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones")
                }

            }
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = if (isLiquidated) Arrangement.Center else Arrangement.spacedBy(14.dp),
        ) {
            com.kipu.app.ui.component.EntitySyncNotice(com.kipu.app.core.sync.SyncModule.DEBT, debt.debtId)
            if (isLiquidated) {
                // ==========================================
                // VISTA: OBLIGACIÓN LIQUIDADA CON ÉXITO
                // ==========================================
                LiquidatedDebtSuccessView(
                    debt = debt,
                    formatter = formatter,
                    closure = closure,
                    emeraldColors = emeraldColors,
                    onHistory = { showHistory = true },
                    onReturn = onNavigateBack,
                )
            } else {
                // ==========================================
                // VISTA: DETALLE DE DEUDA ACTIVA (GESTIÓN)
                // ==========================================
                ActiveDebtDetailView(
                    debt = debt,
                    formatter = formatter,
                    hasFinancialHistory = hasFinancialHistory,
                    onEdit = onEdit,
                    onSettle = onSettle,
                    onSchedule = onSchedule,
                    onDeleteRequest = { showDeleteConfirmation = true },
                    activities = activities,
                    installments = installments,
                    emeraldColors = emeraldColors,
                    errorMessage = errorMessage,
                    onHistory = { showHistory = true },
                    onMovement = onOpenMovement,
                    onVoidPayment = onVoidPayment,
                )
            }
        }
    }

    if (showOverflowMenu) {
        DebtActionsSheet(debt, { showOverflowMenu = false }, {}, onSettle,
            { showHistory = true }, onEdit, onClose, { showDeleteConfirmation = true })
    }
    if (showHistory) {
        DebtHistorySheet(debt, activities, onDismiss = { showHistory = false }, onOpenMovement = onOpenMovement, onVoidPayment = onVoidPayment)
    }
    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(if (hasFinancialHistory) "Historial protegido" else "¿Eliminar esta deuda?") },
            text = { Text(if (hasFinancialHistory)
                "Tiene movimientos. Para resolverla, usa Cerrar deuda."
                else "Se elimina la obligación y sus cuotas sin pagos asociados. Esta acción no se puede deshacer.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        onDelete()
                    },
                    enabled = !hasFinancialHistory,
                    modifier = Modifier.testTag("confirm-delete-debt"),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.expenseText),
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun ActiveDebtDetailView(
    debt: DebtSummary,
    formatter: NumberFormat,
    hasFinancialHistory: Boolean,
    onEdit: () -> Unit,
    onSettle: () -> Unit,
    onSchedule: () -> Unit,
    onDeleteRequest: () -> Unit,
    activities: List<DebtSettlementActivity>,
    installments: List<DebtScheduleItem>,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    errorMessage: String?,
    onHistory: () -> Unit,
    onMovement: (String) -> Unit,
    onVoidPayment: (DebtSettlementActivity) -> Unit,
) {
    val payable = debt.obligationType.name == "PAYABLE"
    val isMasked = LocalBalanceMasked.current
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val currency = KipuCurrency.fromCode(debt.currencyCode)
    val originalPrincipal = debt.originalLoanPrincipalMinor ?: debt.principalMinor
    val amortizedMinor = (originalPrincipal - debt.remainingPrincipalMinor).coerceAtLeast(0L)
    val amortizedFraction = if (originalPrincipal > 0L) {
        (amortizedMinor.toFloat() / originalPrincipal).coerceIn(0f, 1f)
    } else 1f
    val amortizedPercent = (amortizedFraction * 100).toInt()
    val orderedInstallments = installments.sortedBy(DebtScheduleItem::installmentNumber)
    val loanInstallmentCount = debt.loanInstallmentCount
    val isFixedLoan = loanInstallmentCount != null
    val nextInstallment = if (isFixedLoan) {
        orderedInstallments.firstOrNull {
            it.plannedInterestMinor != null && it.status in setOf("PENDING", "PARTIAL", "PLANNED")
        }
    } else {
        orderedInstallments.firstOrNull { it.status in setOf("PENDING", "PARTIAL", "PLANNED") }
    }
    val paidLoanInstallments = ((debt.loanPreviouslyPaid ?: 0) + orderedInstallments.count {
        it.plannedInterestMinor != null && it.status == "PAID"
    }).coerceAtMost(loanInstallmentCount ?: Int.MAX_VALUE)
    val progressByInstallment = isFixedLoan
    val fixedLoanInconsistent = isFixedLoan &&
        debt.remainingPrincipalMinor > 0L &&
        paidLoanInstallments < requireNotNull(loanInstallmentCount) &&
        nextInstallment == null

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = emeraldColors.incomeBg, shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Rounded.ReceiptLong, null, tint = emeraldColors.primaryDeep, modifier = Modifier.padding(14.dp).size(26.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (payable) "DEUDA POR PAGAR" else "PRÉSTAMO POR COBRAR", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
            Text(
                debt.counterpartyName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("debt_balance_summary"),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailPill(if (payable) "Debo" else "Me deben", emeraldColors.primaryDeep, emeraldColors.incomeBg)
                DetailPill(if (debt.status == DebtLifecycleStatus.CANCELLED) "Cancelada" else "Activa",
                    if (debt.status == DebtLifecycleStatus.CANCELLED) emeraldColors.expenseText else emeraldColors.primaryDeep,
                    if (debt.status == DebtLifecycleStatus.CANCELLED) emeraldColors.expenseBg else emeraldColors.incomeBg)
                DetailPill(debt.currencyCode, emeraldColors.secondaryMuted, emeraldColors.pillTrack)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Saldo pendiente", style = MaterialTheme.typography.bodyMedium, color = emeraldColors.secondaryMuted)
                MoneyText(
                    minorUnits = debt.remainingPrincipalMinor,
                    currency = currency,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = emeraldColors.primaryText,
                )
            }
            LinearProgressIndicator(
                progress = {
                    when {
                        progressByInstallment -> (paidLoanInstallments.toFloat() / requireNotNull(loanInstallmentCount)).coerceIn(0f, 1f)
                        isMasked -> 0f
                        else -> amortizedFraction
                    }
                },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).semantics {
                    if (isMasked && !progressByInstallment) contentDescription = "Progreso del principal oculto"
                },
                color = emeraldColors.incomeEmerald,
                trackColor = emeraldColors.incomeBg,
            )
            Text(
                when {
                    progressByInstallment -> "$paidLoanInstallments de $loanInstallmentCount cuotas pagadas"
                    isMasked -> "Principal resuelto"
                    else -> "$amortizedPercent% del principal resuelto"
                },
                style = MaterialTheme.typography.labelLarge,
                color = emeraldColors.primaryDeep,
            )
            HorizontalDivider(color = emeraldColors.borderSubtle)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Monto original", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
                    MoneyText(
                        minorUnits = originalPrincipal,
                        currency = currency,
                        fontWeight = FontWeight.Bold,
                        color = emeraldColors.primaryText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Principal resuelto", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
                    MoneyText(
                        minorUnits = amortizedMinor,
                        currency = currency,
                        fontWeight = FontWeight.Bold,
                        color = emeraldColors.primaryDeep,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text("Registrada el ${formatSpanishDate(debt.openedOn)}", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
        }
    }
    errorMessage?.let { PlanningNotice("No se pudo completar la acción", it, isError = true) }

    if (fixedLoanInconsistent) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("fixed-loan-inconsistent-warning"),
            shape = RoundedCornerShape(18.dp),
            color = emeraldColors.warningBg,
            border = BorderStroke(1.dp, emeraldColors.warningAmber),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "PRÓXIMA CUOTA · CRONOGRAMA POR RECALCULAR",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = emeraldColors.warningText,
                )
                Text(
                    "Las cuotas pendientes de este préstamo fueron canceladas o modificadas. Recalcula el préstamo para restaurar las cuotas con su capital e interés.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.warningText,
                )
                Button(
                    onClick = onSchedule,
                    modifier = Modifier.fillMaxWidth().testTag("detail-recalculate-loan"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) {
                    Text("Recalcular préstamo", fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        // Next installment, or the due date when there is no schedule.
        val dueDate = nextInstallment?.dueDate ?: if (!isFixedLoan) debt.dueDate else null
        if (dueDate != null && debt.remainingPrincipalMinor > 0L && orderedInstallments.isEmpty()) {
            val days = ChronoUnit.DAYS.between(LocalDate.now(), dueDate)
            val overdue = days < 0
            val soon = !overdue && days <= 7
            val background = when {
                overdue -> emeraldColors.expenseBg
                soon -> emeraldColors.warningBg
                else -> emeraldColors.surfaceCard
            }
            val accent = when {
                overdue -> emeraldColors.expenseText
                soon -> emeraldColors.warningText
                else -> emeraldColors.primaryDeep
            }
            val whenText = when {
                overdue -> "venció hace ${-days} ${if (days == -1L) "día" else "días"}"
                days == 0L -> "vence hoy"
                else -> "vence en $days ${if (days == 1L) "día" else "días"}"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (nextInstallment != null) Modifier.clickable(onClick = onSettle) else Modifier),
                shape = RoundedCornerShape(18.dp),
                color = background,
                border = if (soon || overdue) null else BorderStroke(1.dp, emeraldColors.borderSubtle),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(if (soon) emeraldColors.warningAmber else accent.copy(alpha = 0.12f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Event,
                            contentDescription = null,
                            tint = if (soon) emeraldColors.primaryText else accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val plannedInterest = nextInstallment?.plannedInterestMinor
                        val fixedNext = nextInstallment != null && plannedInterest != null && loanInstallmentCount != null
                        Text(
                            if (fixedNext) {
                                "PRÓXIMA CUOTA"
                            } else if (nextInstallment != null) {
                                "PRÓXIMA CUOTA · ${nextInstallment.installmentNumber} de ${orderedInstallments.size}"
                            } else {
                                "VENCIMIENTO"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                        val nextAmt = formatMoneyTextDisplay(
                            amount = formatMinorUnits(nextInstallment?.dueAmountMinor() ?: 0L),
                            currencySymbol = currency.symbol(),
                            isMasked = isMasked,
                        )
                        Text(
                            if (fixedNext) {
                                "Cuota ${nextInstallment.installmentNumber} de $loanInstallmentCount · $nextAmt · ${formatSpanishDate(dueDate, includeYear = false)}"
                            } else if (nextInstallment != null) {
                                "$nextAmt · $whenText"
                            } else {
                                whenText.replaceFirstChar { it.uppercase() }
                            },
                            modifier = Modifier.semantics {
                                if (isMasked && nextInstallment != null && !fixedNext) {
                                    contentDescription = "Próxima cuota oculta · $whenText"
                                }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            (if (fixedNext) whenText.replaceFirstChar { it.uppercase() } else formatSpanishDate(dueDate)) +
                                if (nextInstallment?.status == "PARTIAL") " · Pago parcial" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }

    // Installment summary: numbered cells for the whole plan plus the next installment.
    val visibleInstallments = if (isFixedLoan) {
        val activeOrPaid = orderedInstallments.filter { it.status != "CANCELLED" }
        if (activeOrPaid.isNotEmpty()) activeOrPaid else orderedInstallments
    } else {
        orderedInstallments
    }
    if (visibleInstallments.isNotEmpty()) {
        val totalInstallmentCount = if (isFixedLoan) requireNotNull(loanInstallmentCount) else visibleInstallments.size
        val paidInstallmentCount = if (isFixedLoan) {
            paidLoanInstallments
        } else {
            visibleInstallments.count { it.status == "PAID" }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().animateContentSize().testTag("debt-installment-plan"),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "Cuotas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = emeraldColors.primaryText,
                        )
                        // The hero card already shows the count for fixed loans.
                        if (!progressByInstallment) {
                            Text(
                                "$paidInstallmentCount de $totalInstallmentCount pagadas",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = emeraldColors.primaryDeep,
                            )
                        }
                    }
                    TextButton(
                        onClick = onSchedule,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            "Ver cronograma",
                            color = emeraldColors.primaryDeep,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                DebtInstallmentCells(
                    installments = visibleInstallments,
                    nextInstallment = nextInstallment,
                )
                if (nextInstallment != null && debt.remainingPrincipalMinor > 0L) {
                    HorizontalDivider(color = emeraldColors.borderSubtle)
                    DebtNextInstallmentBlock(
                        installment = nextInstallment,
                        totalInstallmentCount = totalInstallmentCount,
                        currencyCode = debt.currencyCode,
                        onClick = onSettle,
                    )
                } else if (paidInstallmentCount >= totalInstallmentCount && totalInstallmentCount > 0) {
                    Text(
                        "Todas las cuotas están pagadas",
                        style = MaterialTheme.typography.bodySmall,
                        color = emeraldColors.primaryDeep,
                    )
                }
            }
        }
    }

    // History of payments, adjustments and forgiveness (auditable, latest 3 rows).
    if (activities.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth().animateContentSize().testTag("debt-settlement-activities"),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        if (payable) "Historial de pagos" else "Historial de cobros",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = emeraldColors.primaryText,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    if (activities.size > 3) {
                        TextButton(
                            onClick = onHistory,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("debt_history_all"),
                        ) {
                            Text(
                                "Ver todo",
                                color = emeraldColors.primaryDeep,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                activities.take(3).forEach { activity ->
                    HorizontalDivider(color = emeraldColors.borderSubtle)
                    DebtHistoryActivityRow(
                        activity = activity,
                        payable = payable,
                        currency = currency,
                        emeraldColors = emeraldColors,
                        isLargeFont = isLargeFont,
                        onOpenMovement = onMovement,
                        trailing = { DebtPaymentOverflowMenu(activity, onVoidPayment) },
                    )
                    DebtPaymentSyncNote(activity)
                }
            }
        }
    }

    debt.notes?.takeIf(String::isNotBlank)?.let { notes ->
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(notes, style = MaterialTheme.typography.bodyMedium, color = emeraldColors.secondaryMuted, modifier = Modifier.padding(14.dp))
        }
    }
}

@Composable
private fun DebtHistoryActivityRow(
    activity: DebtSettlementActivity,
    payable: Boolean,
    currency: KipuCurrency,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    isLargeFont: Boolean,
    onOpenMovement: (String) -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val dateLabel = formatSpanishDate(debtHistoryTime(activity.occurredAt).toLocalDate())
    val isPayment = activity.eventType == "PAYMENT"
    val displayedAmountMinor = if (isPayment) {
        activity.principalMinor + activity.interestMinor
    } else {
        (activity.principalDeltaMinor ?: activity.principalMinor).absoluteValue
    }
    val reducesBalance = if (isPayment) {
        payable
    } else {
        activity.eventType != "ADJUSTMENT" || (activity.principalDeltaMinor ?: 0L) < 0L
    }
    val amountSign = if (reducesBalance) "−" else "+"
    val amountColor = when {
        activity.isVoided -> emeraldColors.secondaryMuted
        isPayment && payable -> emeraldColors.primaryText
        isPayment -> emeraldColors.incomeText
        reducesBalance -> emeraldColors.primaryDeep
        else -> emeraldColors.expenseText
    }
    val amountStyle = MaterialTheme.typography.titleSmall.copy(
        fontWeight = FontWeight.Bold,
        textDecoration = if (activity.isVoided) TextDecoration.LineThrough else TextDecoration.None,
    )
    val primaryColor = if (activity.isVoided) emeraldColors.secondaryMuted else emeraldColors.primaryText

    val detailsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isPayment) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryColor,
                )
                if (activity.installmentNumber != null || activity.isVoided) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        activity.installmentNumber?.let { number ->
                            Text(
                                text = "Cuota $number",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                        if (activity.isVoided) {
                            VoidedBadge(emeraldColors)
                        }
                    }
                }
            } else {
                val title = when (activity.eventType) {
                    "ADJUSTMENT" -> "Ajuste de principal"
                    "FORGIVENESS" -> "Condonación de principal"
                    else -> "Movimiento de deuda"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryColor,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = emeraldColors.secondaryMuted,
                    )
                    when (activity.eventType) {
                        "ADJUSTMENT" -> Text(
                            text = if ((activity.principalDeltaMinor ?: 0L) >= 0L) "Aumenta el saldo" else "Reduce el saldo",
                            style = MaterialTheme.typography.bodySmall,
                            color = emeraldColors.secondaryMuted,
                        )
                        "FORGIVENESS" -> Text(
                            text = "Reduce el saldo",
                            style = MaterialTheme.typography.bodySmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                    if (activity.isVoided) {
                        VoidedBadge(emeraldColors)
                    }
                }
            }
        }
    }

    val amountContent: @Composable () -> Unit = {
        MoneyText(
            amount = "$amountSign ${formatMinorUnits(displayedAmountMinor)}",
            currencySymbol = currency.symbol(),
            style = amountStyle,
            color = amountColor,
        )
    }

    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clickable(enabled = activity.transactionId != null) {
            activity.transactionId?.let(onOpenMovement)
        }
        .padding(vertical = 12.dp)

    if (isLargeFont) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            detailsContent()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                amountContent()
                trailing()
            }
        }
    } else {
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(end = 12.dp)) {
                detailsContent()
            }
            amountContent()
            trailing()
        }
    }
}

// Numbered cells give a quick read of the whole plan: paid, next and pending.
@Composable
private fun DebtInstallmentCells(
    installments: List<DebtScheduleItem>,
    nextInstallment: DebtScheduleItem?,
) {
    val colors = rememberPlanningColors()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            installments.take(MAX_INSTALLMENT_CELLS).forEach { installment ->
                val paid = installment.status == "PAID"
                val cancelled = installment.status == "CANCELLED"
                val next = installment == nextInstallment
                val background = when {
                    paid -> colors.incomeBg
                    next -> colors.warningBg
                    cancelled -> colors.expenseBg
                    else -> colors.pillTrack
                }
                val foreground = when {
                    paid -> colors.primaryDeep
                    next -> colors.warningText
                    cancelled -> colors.expenseText
                    else -> colors.secondaryMuted
                }
                val border = when {
                    next -> BorderStroke(1.5.dp, colors.warningAmber)
                    paid -> BorderStroke(1.dp, colors.incomeEmerald)
                    else -> null
                }
                val stateLabel = when {
                    paid && installment.coveredByGeneralPayment -> "cubierta por pago general"
                    paid -> "pagada"
                    cancelled -> "cancelada"
                    next -> "próxima"
                    else -> "pendiente"
                }
                Surface(
                    color = background,
                    shape = RoundedCornerShape(12.dp),
                    border = border,
                    modifier = Modifier
                        .size(44.dp)
                        .semantics { contentDescription = "Cuota ${installment.installmentNumber}: $stateLabel" },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (paid) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = foreground, modifier = Modifier.size(20.dp))
                        } else {
                            Text(installment.installmentNumber.toString(), color = foreground, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (installments.size > MAX_INSTALLMENT_CELLS) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "+${installments.size - MAX_INSTALLMENT_CELLS}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.secondaryMuted,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            InstallmentLegendDot(colors.incomeEmerald, "Pagada")
            InstallmentLegendDot(colors.warningAmber, "Próxima")
            InstallmentLegendDot(colors.borderSubtle, "Pendiente")
        }
    }
}

@Composable
private fun InstallmentLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.bodySmall, color = rememberPlanningColors().secondaryMuted)
    }
}

// Next installment: a label, the amount as the main figure, then the due date in plain words.
@Composable
private fun DebtNextInstallmentBlock(
    installment: DebtScheduleItem,
    totalInstallmentCount: Int,
    currencyCode: String,
    onClick: () -> Unit,
) {
    val colors = rememberPlanningColors()
    val days = ChronoUnit.DAYS.between(LocalDate.now(), installment.dueDate)
    val overdue = days < 0
    val accent = when {
        overdue -> colors.expenseText
        days <= 7 -> colors.warningText
        else -> colors.primaryDeep
    }
    val whenText = when {
        overdue -> "Venció hace ${-days} ${if (days == -1L) "día" else "días"}"
        days == 0L -> "Vence hoy"
        days == 1L -> "Vence mañana"
        else -> "Vence en $days días"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("debt_next_installment")
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "PRÓXIMA CUOTA · ${installment.installmentNumber} DE $totalInstallmentCount",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            MoneyText(
                minorUnits = installment.dueAmountMinor(),
                currency = KipuCurrency.fromCode(currencyCode),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = colors.primaryText,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "$whenText · ${formatSpanishDate(installment.dueDate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) colors.expenseText else colors.secondaryMuted,
                )
                if (installment.status == "PARTIAL") {
                    Surface(shape = RoundedCornerShape(6.dp), color = colors.warningBg) {
                        Text(
                            "Pago parcial",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.warningText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Registrar pago de esta cuota",
            tint = colors.primaryDeep,
        )
    }
}

private const val MAX_INSTALLMENT_CELLS = 12

@Composable
private fun VoidedBadge(colors: com.kipu.app.ui.theme.CalmEmeraldColors) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.pillTrack,
    ) {
        Text(
            text = "Anulado",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.secondaryMuted,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun DebtInstallmentRow(
    installment: DebtScheduleItem,
    currencyCode: String,
    isNext: Boolean = false,
    isLargeFont: Boolean = LocalDensity.current.fontScale >= 1.3f,
    onClick: (() -> Unit)? = null,
) {
    val colors = rememberPlanningColors()
    val isOverdue = installment.status in setOf("PENDING", "PARTIAL", "PLANNED") && installment.dueDate.isBefore(LocalDate.now())
    val badge: Triple<String, Color, Color>? = when {
        installment.status == "PAID" && installment.coveredByGeneralPayment ->
            Triple("Pago general", colors.incomeBg, colors.primaryDeep)
        installment.status == "PAID" -> Triple("Pagada", colors.incomeBg, colors.primaryDeep)
        installment.status == "CANCELLED" -> Triple("Cancelada", colors.expenseBg, colors.expenseText)
        installment.status == "PARTIAL" -> Triple("Pago parcial", colors.warningBg, colors.warningText)
        isOverdue -> Triple("Vencida", colors.expenseBg, colors.expenseText)
        isNext -> Triple("Próxima", colors.warningBg, colors.warningText)
        else -> null
    }
    val detailsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Cuota ${installment.installmentNumber}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryText,
                )
                badge?.let { (badgeLabel, badgeBg, badgeFg) ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg,
                    ) {
                        Text(
                            badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                formatSpanishDate(installment.dueDate),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
            )
        }
    }
    val amountContent: @Composable () -> Unit = {
        MoneyText(
            minorUnits = installment.dueAmountMinor(),
            currency = KipuCurrency.fromCode(currencyCode),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colors.primaryText,
        )
    }
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 6.dp)

    if (isLargeFont) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            detailsContent()
            amountContent()
        }
    } else {
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(end = 12.dp)) {
                detailsContent()
            }
            amountContent()
        }
    }
}

@Composable
private fun DetailPill(text: String, textColor: Color, background: Color) {
    Surface(shape = RoundedCornerShape(20.dp), color = background) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LiquidatedDebtSuccessView(
    debt: DebtSummary,
    formatter: NumberFormat,
    closure: DebtClosureSummary,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    onHistory: () -> Unit,
    onReturn: () -> Unit,
) {
    val payable = debt.obligationType == DebtObligationType.PAYABLE
    val closedOn = closure.closedAt?.let {
        java.time.Instant.ofEpochMilli(it).atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LiquidatedDebtCelebration(emeraldColors)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Deuda liquidada", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, color = emeraldColors.primaryText)
            Text(listOfNotNull(debt.counterpartyName, closedOn?.let { formatSpanishDate(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = emeraldColors.secondaryMuted, textAlign = TextAlign.Center)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(), color = emeraldColors.surfaceCard,
            shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            val isMasked = LocalBalanceMasked.current
            val currency = KipuCurrency.fromCode(debt.currencyCode)
            fun formatSettlement(minor: Long): String =
                formatMoneyTextDisplay(formatMinorUnits(minor), currency.symbol(), isMasked)

            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettlementRow("Monto original", formatSettlement(debt.originalLoanPrincipalMinor ?: debt.principalMinor))
                val paidLabel = when {
                    debt.originalLoanPrincipalMinor != null -> "Capital pagado en Kipu"
                    payable -> "Pagado"
                    else -> "Cobrado"
                }
                SettlementRow(paidLabel, formatSettlement(closure.paidMinor))
                if (closure.forgivenMinor != 0L) SettlementRow("Condonado", formatSettlement(closure.forgivenMinor))
                if (closure.adjustedMinor != 0L) SettlementRow("Ajustado", formatSettlement(closure.adjustedMinor))
                LinearProgressIndicator(progress = { if (isMasked) 0f else 1f }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                    color = emeraldColors.primaryDeep, trackColor = emeraldColors.pillTrack)
                Text(if (isMasked) "Obligación liquidada" else "Saldo liquidado", style = MaterialTheme.typography.labelLarge,
                    color = emeraldColors.primaryDeep, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onHistory, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep, contentColor = emeraldColors.onPrimaryDeep)) {
                Text("Ver historial", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = onReturn, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, emeraldColors.borderSubtle)) {
                Text("Volver a Deudas", color = emeraldColors.primaryDeep, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LiquidatedDebtCelebration(colors: com.kipu.app.ui.theme.CalmEmeraldColors) {
    val reducedMotion = rememberReducedMotionEnabled()
    val pulse = if (!reducedMotion) {
        val transition = rememberInfiniteTransition(label = "halo")
        transition.animateFloat(1f, 1.12f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "halo scale").value
    } else 1f
    val confetti = remember { Animatable(0f) }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) confetti.animateTo(1f, tween(1800)) else confetti.snapTo(1f)
    }
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        if (!reducedMotion && confetti.value < 1f) {
            val palette = listOf(colors.primaryDeep, colors.incomeText, colors.warningAmber, colors.expenseText)
            Canvas(Modifier.fillMaxSize()) {
                val progress = confetti.value
                repeat(24) { index ->
                    val x = size.width * (0.08f + ((index * 37) % 85) / 100f)
                    val y = size.height * (-0.15f + progress * (1.1f + (index % 4) * 0.12f) - (index % 5) * 0.08f)
                    drawCircle(palette[index % palette.size].copy(alpha = (1f - progress).coerceIn(0f, 1f)),
                        radius = (3 + index % 3).dp.toPx(), center = Offset(x, y))
                }
            }
        }
        Box(Modifier.size(122.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
            .background(colors.incomeBg, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(86.dp).background(colors.primaryDeep, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimaryDeep, modifier = Modifier.size(48.dp))
            }
        }
    }
}

@Composable
private fun SettlementRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    val themeColors = rememberKipuColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = themeColors.inkSecondary)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (valueColor != Color.Unspecified) valueColor else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatSpanishDate(date: LocalDate, includeYear: Boolean = true): String =
    formatShortSpanishDate(date, includeYear = includeYear)
