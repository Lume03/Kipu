package com.kipu.app.feature.debts.presentation

import com.kipu.app.ui.theme.rememberKipuColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.component.KipuBottomSheet
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.model.CloseDebtAction
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.ui.theme.rememberPlanningColors
import com.kipu.app.core.finance.domain.model.Currency as KipuCurrency
import com.kipu.app.ui.component.KipuDatePickerDialog
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatShortSpanishDate
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Locale

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.approximateLoanTeaPercent
import com.kipu.app.ui.component.KipuOptionalDateField

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebtScheduleScreen(
    state: DebtScheduleUiState,
    onInstallmentCountChange: (String) -> Unit,
    onFirstDueDateChange: (String) -> Unit,
    onReminderLeadDaysChange: (Int?) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit,
    onCloseDebt: (CloseDebtAction, String) -> Unit,
    onNavigateBack: () -> Unit,
    onAdjustmentAmountChange: (String) -> Unit = {},
    onForgivenessAmountChange: (String) -> Unit = {},
    onClosureReasonChange: (String) -> Unit = {},
    onSettleInstallment: () -> Unit = {},
    onOpenRecalculateLoan: () -> Unit = {},
    onDismissRecalculateLoan: () -> Unit = {},
    onRecalcOriginalPrincipalChange: (String) -> Unit = {},
    onRecalcFixedPaymentChange: (String) -> Unit = {},
    onRecalcInstallmentCountChange: (String) -> Unit = {},
    onRecalcPreviouslyPaidChange: (String) -> Unit = {},
    onRecalcNextDueDateChange: (String) -> Unit = {},
    onRecalcFrequencyChange: (LoanFrequency) -> Unit = {},
    onConfirmRecalculateLoan: () -> Unit = {},
    startWithClosure: Boolean = false,
) {
    val debt = state.debt
    val emeraldColors = rememberPlanningColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    var attemptedAction by remember(debt?.debtId) { mutableStateOf<Pair<CloseDebtAction, String>?>(null) }
    var showScheduleReplacementConfirmation by remember(debt?.debtId) { mutableStateOf(false) }
    var selectedTab by remember(debt?.debtId) {
        mutableIntStateOf(if (startWithClosure || (debt != null && debt.remainingPrincipalMinor == 0L)) 1 else 0)
    }
    var showContextualHelp by remember(debt?.debtId) { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                if (isLargeFont) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                        }
                        ScheduleHelpButton(selectedTab, onClick = { showContextualHelp = true })
                    }
                    Text(
                        if (selectedTab == 0) "Cuotas y cronograma" else "Ajustes y cierre contable",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                        }
                        Text(
                            if (selectedTab == 0) "Cuotas y cronograma" else "Ajustes y cierre contable",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ScheduleHelpButton(selectedTab, onClick = { showContextualHelp = true })
                    }
                }

                // Tab Selector: Cuotas vs Ajustes
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = emeraldColors.primaryDeep,
                    indicator = { tabPositions ->
                        if (selectedTab < tabPositions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = emeraldColors.primaryDeep,
                                height = 3.dp,
                            )
                        }
                    },
                    divider = { HorizontalDivider(color = emeraldColors.borderSubtle) },
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Text(
                                "Cuotas y cronograma",
                                fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                                color = if (selectedTab == 0) emeraldColors.primaryDeep else emeraldColors.secondaryMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Clip,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = {
                            Text(
                                "Ajustes y cierre",
                                fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                                color = if (selectedTab == 1) emeraldColors.primaryDeep else emeraldColors.secondaryMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Clip,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (debt == null) {
                if (state.isLoading) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = emeraldColors.primaryDeep)
                        Text("Cargando deuda…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Text(
                        state.errorMessage ?: "No se encontró esta deuda.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                if (selectedTab == 0) {
                    if (debt.loanInstallmentCount != null) {
                        FixedLoanScheduleTab(
                            debt = debt,
                            state = state,
                            emeraldColors = emeraldColors,
                            reducedMotion = reducedMotion,
                            onSettleInstallment = onSettleInstallment,
                            onOpenRecalculateLoan = onOpenRecalculateLoan,
                        )
                    } else {
                        // ==========================================
                        // TAB 0: CUOTAS Y CRONOGRAMA (GENÉRICO)
                        // ==========================================
                        ScheduleProjectionTab(
                            debt = debt,
                            state = state,
                            emeraldColors = emeraldColors,
                            reducedMotion = reducedMotion,
                            onInstallmentCountChange = onInstallmentCountChange,
                            onFirstDueDateChange = onFirstDueDateChange,
                            onReminderLeadDaysChange = onReminderLeadDaysChange,
                            onSchedule = {
                                if (state.installments.any { it.status == "PENDING" || it.status == "PARTIAL" }) {
                                    showScheduleReplacementConfirmation = true
                                } else {
                                    onSchedule()
                                }
                            },
                            onCancelSchedule = onCancelSchedule,
                        )
                    }
                } else {
                    // ==========================================
                    // TAB 1: AJUSTES Y CIERRE CONTABLE
                    // ==========================================
                    AdjustmentsAndClosureTab(
                        debt = debt,
                        state = state,
                        emeraldColors = emeraldColors,
                        reducedMotion = reducedMotion,
                        onAdjustmentAmountChange = onAdjustmentAmountChange,
                        onForgivenessAmountChange = onForgivenessAmountChange,
                        onClosureReasonChange = onClosureReasonChange,
                        onRequestAction = { action, reason -> attemptedAction = action to reason },
                    )
                }
            }
        }
    }

    if (state.isRecalculatingLoan && debt != null) {
        RecalculateFixedLoanDialog(
            debt = debt,
            state = state,
            emeraldColors = emeraldColors,
            onDismiss = onDismissRecalculateLoan,
            onOriginalPrincipalChange = onRecalcOriginalPrincipalChange,
            onFixedPaymentChange = onRecalcFixedPaymentChange,
            onInstallmentCountChange = onRecalcInstallmentCountChange,
            onPreviouslyPaidChange = onRecalcPreviouslyPaidChange,
            onNextDueDateChange = onRecalcNextDueDateChange,
            onFrequencyChange = onRecalcFrequencyChange,
            onConfirm = onConfirmRecalculateLoan,
        )
    }

    if (showContextualHelp) {
        val isScheduleHelp = selectedTab == 0
        val isFixedLoan = debt?.loanInstallmentCount != null
        DebtInfoSheet(
            icon = if (isScheduleHelp) Icons.Rounded.CalendarMonth else Icons.Rounded.AccountBalanceWallet,
            title = if (isScheduleHelp) "Cuotas y cronograma" else "Ajustes y cierre contable",
            subtitle = when {
                isScheduleHelp && isFixedLoan -> "Controla tus cuotas fijas y registra cada pago a tiempo."
                isScheduleHelp -> "Organiza el saldo pendiente en fechas con recordatorios."
                else -> "Corrige diferencias de saldo o cierra una deuda ya resuelta."
            },
            bullets = when {
                isScheduleHelp && isFixedLoan -> listOf(
                    DebtInfoBullet(
                        icon = Icons.Rounded.ReceiptLong,
                        title = "Desglose por cuota",
                        description = "Toca cualquier cuota para ver cuánto corresponde a capital e interés.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.CheckCircle,
                        title = "Registra tu próximo pago",
                        description = "Toca la cuota destacada para abrir el registro con el monto sugerido.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.SwapHoriz,
                        title = "Recalcular préstamo",
                        description = "Úsalo si cambió la cuota fija, la fecha o la cantidad de cuotas.",
                    ),
                )
                isScheduleHelp -> listOf(
                    DebtInfoBullet(
                        icon = Icons.Rounded.Event,
                        title = "Solo planificación",
                        description = "Las cuotas organizan el saldo en fechas. No registran pagos ni reducen el saldo.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.Notifications,
                        title = "Avisos a tiempo",
                        description = "Elige cuántos días antes quieres recibir un recordatorio.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.EditCalendar,
                        title = "Cambios cuando necesites",
                        description = "Puedes ajustar la cantidad de cuotas, la fecha o cancelar el cronograma.",
                    ),
                )
                else -> listOf(
                    DebtInfoBullet(
                        icon = Icons.Rounded.SwapHoriz,
                        title = "Ajuste manual de saldo",
                        description = "Corrige diferencias o redondeos. Cada ajuste queda en el historial con su motivo.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.VolunteerActivism,
                        title = "Condonación de deuda",
                        description = "Perdona parte o todo el saldo pendiente sin mover dinero de tus cuentas.",
                    ),
                    DebtInfoBullet(
                        icon = Icons.Rounded.CheckCircle,
                        title = "Cierre definitivo",
                        description = "Liquida la deuda al llegar a saldo cero o archívala para ocultarla del panel activo.",
                    ),
                )
            },
            onDismiss = { showContextualHelp = false },
        )
    }

    if (showScheduleReplacementConfirmation) {
        AlertDialog(
            onDismissRequest = { showScheduleReplacementConfirmation = false },
            title = { Text("Reemplazar cronograma") },
            text = { Text("Las cuotas pendientes o parciales del cronograma actual pasarán al historial como canceladas. El saldo pendiente no cambia y no se registran pagos. ¿Quieres reemplazarlo?") },
            confirmButton = {
                Button(onClick = {
                    showScheduleReplacementConfirmation = false
                    onSchedule()
                }) { Text("Reemplazar cronograma") }
            },
            dismissButton = {
                TextButton(onClick = { showScheduleReplacementConfirmation = false }) { Text("Conservar actual") }
            },
        )
    }

    attemptedAction?.let { (action, reason) ->
        AlertDialog(
            onDismissRequest = { attemptedAction = null },
            title = { Text(closureTitle(action), fontWeight = FontWeight.Bold) },
            text = { Text("El motivo y el saldo actualizado quedarán en el historial.") },
            confirmButton = {
                Button(
                    onClick = {
                        val currentAction = action
                        attemptedAction = null
                        onCloseDebt(currentAction, reason)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { attemptedAction = null }) { Text("Volver") } },
        )
    }
}


@Composable
private fun ScheduleHelpButton(
    selectedTab: Int,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .testTag("debt-contextual-help"),
    ) {
        Icon(
            if (selectedTab == 0) Icons.Rounded.HelpOutline else Icons.Rounded.Info,
            contentDescription = if (selectedTab == 0) {
                "Ayuda sobre cuotas y cronograma"
            } else {
                "Ayuda sobre ajustes y cierre contable"
            },
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// =========================================================================
// TAB 0: CUOTAS Y CRONOGRAMA IMPLEMENTATION
// =========================================================================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FixedLoanScheduleTab(
    debt: DebtSummary,
    state: DebtScheduleUiState,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    reducedMotion: Boolean,
    onSettleInstallment: () -> Unit,
    onOpenRecalculateLoan: () -> Unit,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberPlanningColors()
    val kipuCurrency = KipuCurrency.fromCode(debt.currencyCode)
    val isMasked = LocalBalanceMasked.current
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val projection = remember(debt, state.installments) {
        buildFixedLoanScheduleProjection(debt, state.installments)
    }
    var showPaidInstallments by remember(debt.debtId) { mutableStateOf(false) }
    var expandedInstallmentNumber by remember(debt.debtId) { mutableStateOf<Int?>(null) }

    fun money(minor: Long): String = formatMoneyTextDisplay(
        amount = formatMinorUnits(minor),
        currencySymbol = kipuCurrency.symbol(),
        isMasked = isMasked,
    )

    if (projection == null) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("fixed-loan-repair-banner"),
            color = semanticColors.warningBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, semanticColors.warningAmber),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Cronograma pendiente de recalcular",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = semanticColors.warningText,
                )
                Text(
                    "Faltan datos del cronograma fijo o las cuotas quedaron inconsistentes. Usa «Recalcular préstamo» para regenerar el plan con su desglose de capital e interés.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semanticColors.warningText,
                )
                Button(
                    onClick = onOpenRecalculateLoan,
                    modifier = Modifier.fillMaxWidth().testTag("fixed-loan-repair-button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) {
                    Text("Recalcular préstamo", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    if (projection.hasInconsistentSchedule) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("fixed-loan-repair-banner"),
            color = semanticColors.warningBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, semanticColors.warningAmber),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.PriorityHigh,
                        contentDescription = null,
                        tint = semanticColors.warningText,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "Cuotas pendientes canceladas o desactualizadas",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = semanticColors.warningText,
                    )
                }
                Text(
                    "Las cuotas pendientes de este préstamo fueron canceladas o reemplazadas. Recalcula el préstamo para restaurar las cuotas con su capital e interés reales.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semanticColors.warningText,
                )
                Button(
                    onClick = onOpenRecalculateLoan,
                    modifier = Modifier.fillMaxWidth().testTag("fixed-loan-repair-button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) {
                    Text("Recalcular préstamo", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    val nextRow = projection.nextRow
    val ratePercent = String.format(Locale.US, "%.2f%%", projection.loan.periodicRate * 100.0)
    val teaPercent = String.format(Locale.US, "%.1f%%", projection.loan.approximateTeaPercent)
    val freqPeriodLabel = when (projection.loan.frequency) {
        LoanFrequency.MONTHLY -> "mensual"
        LoanFrequency.EVERY_TWO_WEEKS -> "quincenal"
        LoanFrequency.WEEKLY -> "semanal"
    }
    val progress = if (projection.totalCount > 0) {
        (projection.paidCount.toFloat() / projection.totalCount).coerceIn(0f, 1f)
    } else {
        0f
    }

    // Simplified Summary Card: cuota fija & progress first, totals in a compact secondary row.
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("fixed-loan-summary-card"),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = debt.counterpartyName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = emeraldColors.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Tasa $freqPeriodLabel $ratePercent · TEA aprox. $teaPercent",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Cuota fija (${projection.loan.frequency.label.lowercase()})",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
                MoneyText(
                    minorUnits = projection.loan.fixedPaymentMinor,
                    currency = kipuCurrency,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = emeraldColors.primaryText,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "${projection.paidCount} de ${projection.totalCount} pagadas",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = emeraldColors.primaryDeep,
                    )
                    if (nextRow != null) {
                        Text(
                            text = "Próxima: ${formatShortSpanishDate(nextRow.dueDate)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = emeraldColors.primaryDeep,
                    trackColor = emeraldColors.pillTrack,
                )
            }

            HorizontalDivider(color = emeraldColors.borderSubtle)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScheduleSummaryMetric(
                    label = "Total pendiente",
                    minorUnits = projection.pendingTotalMinor,
                    currency = kipuCurrency,
                    valueColor = emeraldColors.primaryDeep,
                    bold = true,
                )
                ScheduleSummaryMetric(
                    label = "Capital",
                    minorUnits = projection.pendingPrincipalMinor,
                    currency = kipuCurrency,
                    valueColor = emeraldColors.primaryText,
                )
                ScheduleSummaryMetric(
                    label = "Interés",
                    minorUnits = projection.pendingInterestMinor,
                    currency = kipuCurrency,
                    valueColor = emeraldColors.primaryText,
                )
            }
        }
    }

    AnimatedVisibility(
        visible = state.errorMessage != null || state.successMessage != null,
        enter = reducedMotionEnterTransition(reducedMotion),
        exit = reducedMotionExitTransition(reducedMotion),
    ) {
        val feedback = state.errorMessage ?: state.successMessage.orEmpty()
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (state.errorMessage != null) semanticColors.expenseBg else emeraldColors.pillTrack,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                feedback,
                color = if (state.errorMessage != null) semanticColors.expenseText else emeraldColors.primaryDeep,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(14.dp),
            )
        }
    }

    Text(
        text = "Cuotas del préstamo",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = emeraldColors.primaryText,
    )

    // Grouped paid installments, collapsed by default at the top.
    val paidRows = projection.paidRows
    if (paidRows.isNotEmpty()) {
        val preKipuCount = projection.preKipuRows.size
        val paidTitle = if (paidRows.size == 1) "1 cuota pagada" else "${paidRows.size} cuotas pagadas"
        val paidSubtitle = when {
            preKipuCount == paidRows.size -> "Pagadas antes de Kipu"
            preKipuCount > 0 -> "Incluye $preKipuCount previas a Kipu"
            else -> "Toca para ver el detalle"
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fixed-loan-pre-kipu-summary"),
            shape = RoundedCornerShape(16.dp),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { stateDescription = if (showPaidInstallments) "Expandido" else "Contraído" }
                        .clickable { showPaidInstallments = !showPaidInstallments }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = semanticColors.incomeText,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = paidTitle,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = emeraldColors.primaryText,
                            )
                            Text(
                                text = paidSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showPaidInstallments) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showPaidInstallments) "Ocultar cuotas pagadas" else "Ver cuotas pagadas",
                        tint = emeraldColors.secondaryMuted,
                    )
                }

                AnimatedVisibility(
                    visible = showPaidInstallments,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        paidRows.forEach { row ->
                            HorizontalDivider(color = emeraldColors.borderSubtle)
                            FixedLoanLightInstallmentRow(
                                row = row,
                                currencyCode = debt.currencyCode,
                                emeraldColors = emeraldColors,
                                reducedMotion = reducedMotion,
                                isLargeFont = isLargeFont,
                                expanded = expandedInstallmentNumber == row.number,
                                onToggleExpand = {
                                    expandedInstallmentNumber = if (expandedInstallmentNumber == row.number) null else row.number
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // Highlighted next installment + lighter grouped upcoming installments.
    val upcomingRows = projection.upcomingRows
    val highlightedNext = upcomingRows.firstOrNull { it.isNextActionable }
    val remainingUpcoming = upcomingRows.filterNot { it == highlightedNext }

    if (highlightedNext != null) {
        FixedLoanNextInstallmentCard(
            row = highlightedNext,
            currencyCode = debt.currencyCode,
            emeraldColors = emeraldColors,
            isLargeFont = isLargeFont,
            onClick = if (debt.remainingPrincipalMinor > 0L) onSettleInstallment else null,
        )
    }

    if (remainingUpcoming.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                remainingUpcoming.forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(color = emeraldColors.borderSubtle)
                    }
                    FixedLoanLightInstallmentRow(
                        row = row,
                        currencyCode = debt.currencyCode,
                        emeraldColors = emeraldColors,
                        reducedMotion = reducedMotion,
                        isLargeFont = isLargeFont,
                        expanded = expandedInstallmentNumber == row.number,
                        onToggleExpand = {
                            expandedInstallmentNumber = if (expandedInstallmentNumber == row.number) null else row.number
                        },
                    )
                }
            }
        }
    }

    // Secondary CTA: Recalcular préstamo
    OutlinedButton(
        onClick = onOpenRecalculateLoan,
        enabled = !state.isSaving,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("fixed-loan-recalculate-button"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, emeraldColors.primaryDeep),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = emeraldColors.primaryDeep),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Recalcular préstamo", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ScheduleSummaryMetric(
    label: String,
    minorUnits: Long,
    currency: KipuCurrency,
    valueColor: Color,
    bold: Boolean = false,
) {
    val colors = rememberPlanningColors()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryMuted,
        )
        MoneyText(
            minorUnits = minorUnits,
            currency = currency,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixedLoanNextInstallmentCard(
    row: FixedLoanInstallmentUiRow,
    currencyCode: String,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    isLargeFont: Boolean,
    onClick: (() -> Unit)?,
) {
    val semanticColors = rememberPlanningColors()
    val kipuCurrency = KipuCurrency.fromCode(currencyCode)
    val isMasked = LocalBalanceMasked.current
    fun money(minor: Long): String = formatMoneyTextDisplay(
        amount = formatMinorUnits(minor),
        currencySymbol = kipuCurrency.symbol(),
        isMasked = isMasked,
    )

    val (chipLabel, chipBg, chipFg) = when (row.status) {
        FixedLoanInstallmentRowStatus.OVERDUE -> Triple("Vencida", semanticColors.expenseBg, semanticColors.expenseText)
        FixedLoanInstallmentRowStatus.PARTIAL -> Triple("Pago parcial", semanticColors.warningBg, semanticColors.warningText)
        else -> Triple("Próxima", semanticColors.warningBg, semanticColors.warningText)
    }
    val borderColor = if (row.status == FixedLoanInstallmentRowStatus.OVERDUE) {
        semanticColors.expenseText
    } else {
        semanticColors.warningAmber
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fixed-loan-next-installment")
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = emeraldColors.surfaceCard,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val leftContent: @Composable () -> Unit = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(chipBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = row.number.toString(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = chipFg,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Cuota ${row.number}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = emeraldColors.primaryText,
                            )
                            Surface(shape = RoundedCornerShape(6.dp), color = chipBg) {
                                Text(
                                    text = chipLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = chipFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = formatShortSpanishDate(row.dueDate),
                            style = MaterialTheme.typography.bodySmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                }
            }

            val amountContent: @Composable () -> Unit = {
                MoneyText(
                    minorUnits = row.totalMinor,
                    currency = kipuCurrency,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = emeraldColors.primaryText,
                )
            }

            if (isLargeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    leftContent()
                    amountContent()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(Modifier.weight(1f).padding(end = 12.dp)) {
                        leftContent()
                    }
                    amountContent()
                }
            }

            HorizontalDivider(color = emeraldColors.borderSubtle)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Capital ${money(row.principalMinor)} · Interés ${money(row.interestMinor)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
                if (onClick != null) {
                    Text(
                        text = "Registrar pago →",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = emeraldColors.primaryDeep,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixedLoanLightInstallmentRow(
    row: FixedLoanInstallmentUiRow,
    currencyCode: String,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    reducedMotion: Boolean,
    isLargeFont: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberPlanningColors()
    val kipuCurrency = KipuCurrency.fromCode(currencyCode)
    val isMasked = LocalBalanceMasked.current

    fun money(minor: Long): String = formatMoneyTextDisplay(
        amount = formatMinorUnits(minor),
        currencySymbol = kipuCurrency.symbol(),
        isMasked = isMasked,
    )

    // Show a state chip only where meaningful; future pending rows stay clean.
    val chip: Triple<String, Color, Color>? = when (row.status) {
        FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU -> Triple("Previa a Kipu", themeColors.surfaceVariant, themeColors.inkSecondary)
        FixedLoanInstallmentRowStatus.PAID -> Triple("Pagada", semanticColors.incomeBg, semanticColors.incomeText)
        FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT -> Triple("Pago general", semanticColors.incomeBg, semanticColors.incomeText)
        FixedLoanInstallmentRowStatus.NEXT -> Triple("Próxima", semanticColors.warningBg, semanticColors.warningText)
        FixedLoanInstallmentRowStatus.PARTIAL -> Triple("Pago parcial", semanticColors.warningBg, semanticColors.warningText)
        FixedLoanInstallmentRowStatus.OVERDUE -> Triple("Vencida", semanticColors.expenseBg, semanticColors.expenseText)
        FixedLoanInstallmentRowStatus.CANCELLED -> Triple("Cancelada", semanticColors.expenseBg, semanticColors.expenseText)
        FixedLoanInstallmentRowStatus.PENDING -> null
    }

    val isPaid = row.status == FixedLoanInstallmentRowStatus.PAID ||
        row.status == FixedLoanInstallmentRowStatus.COVERED_BY_GENERAL_PAYMENT ||
        row.status == FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU
    val isMuted = isPaid || row.status == FixedLoanInstallmentRowStatus.CANCELLED
    val titleColor = if (isMuted) emeraldColors.secondaryMuted else emeraldColors.primaryText

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("fixed-loan-installment-${row.number}")
            .semantics { stateDescription = if (expanded) "Desglose visible" else "Desglose oculto" }
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val leftContent: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Cuota ${row.number}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = titleColor,
                    )
                    chip?.let { (label, bg, fg) ->
                        Surface(shape = RoundedCornerShape(6.dp), color = bg) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = fg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = formatShortSpanishDate(row.dueDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
            }
        }

        val amountAndChevron: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MoneyText(
                    minorUnits = row.totalMinor,
                    currency = kipuCurrency,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Ocultar desglose" else "Ver desglose",
                    tint = emeraldColors.secondaryMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (isLargeFont) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                leftContent()
                amountAndChevron()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.weight(1f).padding(end = 12.dp)) {
                    leftContent()
                }
                amountAndChevron()
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = reducedMotionEnterTransition(reducedMotion),
            exit = reducedMotionExitTransition(reducedMotion),
        ) {
            Text(
                text = "Capital ${money(row.principalMinor)} · Interés ${money(row.interestMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = emeraldColors.secondaryMuted,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecalculateFixedLoanDialog(
    debt: DebtSummary,
    state: DebtScheduleUiState,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    onDismiss: () -> Unit,
    onOriginalPrincipalChange: (String) -> Unit,
    onFixedPaymentChange: (String) -> Unit,
    onInstallmentCountChange: (String) -> Unit,
    onPreviouslyPaidChange: (String) -> Unit,
    onNextDueDateChange: (String) -> Unit,
    onFrequencyChange: (LoanFrequency) -> Unit,
    onConfirm: () -> Unit,
) {
    val semanticColors = rememberPlanningColors()
    val kipuCurrency = KipuCurrency.fromCode(debt.currencyCode)
    val isMasked = LocalBalanceMasked.current
    val preview = remember(
        state.recalcOriginalPrincipal,
        state.recalcFixedPayment,
        state.recalcInstallmentCount,
        state.recalcPreviouslyPaid,
        state.recalcNextDueDate,
        state.recalcFrequency,
        debt,
        state.installments,
    ) {
        state.previewRecalculatedFixedLoan()
    }
    val paidInKipuCount = state.installments.count { it.plannedInterestMinor != null && it.status == "PAID" }
    val isHistorical = debt.openingMode.name == "HISTORICAL"
    val fieldShape = RoundedCornerShape(14.dp)

    fun money(minor: Long): String = formatMoneyTextDisplay(
        amount = formatMinorUnits(minor),
        currencySymbol = kipuCurrency.symbol(),
        isMasked = isMasked,
    )

    KipuBottomSheet(
        onDismissRequest = { if (!state.isSaving) onDismiss() },
        containerColor = emeraldColors.surfaceCard,
        modifier = Modifier.testTag("recalc-sheet"),
        footer = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = emeraldColors.borderSubtle)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    KipuPrimaryButton(
                        text = if (state.isSaving) "Recalculando…" else "Recalcular cuotas",
                        onClick = onConfirm,
                        enabled = preview != null && !state.isSaving,
                        minimumHeight = 52.dp,
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.testTag("recalc-confirm"),
                    )
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Cancelar", color = emeraldColors.primaryDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(semanticColors.incomeBg, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = emeraldColors.primaryDeep,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Recalcular préstamo",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = emeraldColors.primaryText,
                    )
                    Text(
                        "Cambia la cuota, el plazo o la fecha. Las cuotas ya pagadas no se tocan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = emeraldColors.secondaryMuted,
                    )
                }
            }

            if (isHistorical && paidInKipuCount == 0) {
                OutlinedTextField(
                    value = state.recalcOriginalPrincipal,
                    onValueChange = onOriginalPrincipalChange,
                    modifier = Modifier.fillMaxWidth().testTag("recalc-original-principal"),
                    label = { Text("Monto prestado original") },
                    prefix = { Text("${currencySymbol(debt.currencyCode)} ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = fieldShape,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = state.recalcFixedPayment,
                    onValueChange = onFixedPaymentChange,
                    modifier = Modifier.weight(1.4f).testTag("recalc-fixed-payment"),
                    label = { Text("Cuota fija") },
                    prefix = { Text("${currencySymbol(debt.currencyCode)} ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = fieldShape,
                )
                OutlinedTextField(
                    value = state.recalcInstallmentCount,
                    onValueChange = onInstallmentCountChange,
                    modifier = Modifier.weight(1f).testTag("recalc-installment-count"),
                    label = { Text("N.° cuotas") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = fieldShape,
                )
            }
            if (isHistorical && paidInKipuCount == 0) {
                OutlinedTextField(
                    value = state.recalcPreviouslyPaid,
                    onValueChange = onPreviouslyPaidChange,
                    modifier = Modifier.fillMaxWidth().testTag("recalc-previously-paid"),
                    label = { Text("Cuotas ya pagadas antes de Kipu") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = fieldShape,
                )
            }
            KipuOptionalDateField(
                value = state.recalcNextDueDate,
                onValueChange = onNextDueDateChange,
                label = "Próximo pago",
                calendarContentDescription = "Seleccionar fecha del próximo pago",
                tag = "recalc-next-due",
                calendarOnly = true,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Frecuencia de pago",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = emeraldColors.primaryText,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(emeraldColors.pillTrack)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LoanFrequency.entries.forEach { freq ->
                        val selected = state.recalcFrequency == freq
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) emeraldColors.primaryDeep else Color.Transparent)
                                .selectable(selected = selected, role = Role.RadioButton) { onFrequencyChange(freq) }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                freq.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) emeraldColors.onPrimaryDeep else emeraldColors.secondaryMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (preview != null) {
                val ratePct = String.format(Locale.US, "%.2f%%", preview.periodicRate * 100.0)
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("recalc-preview"),
                    shape = RoundedCornerShape(16.dp),
                    color = semanticColors.incomeBg,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Así quedará tu préstamo",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = emeraldColors.primaryDeep,
                        )
                        RecalcPreviewRow("Cuotas pendientes", "${preview.pending.size}", emeraldColors)
                        RecalcPreviewRow("Capital pendiente", money(preview.remainingPrincipalMinor), emeraldColors)
                        RecalcPreviewRow("Interés pendiente", money(preview.pendingInterestMinor), emeraldColors)
                        RecalcPreviewRow("Tasa por periodo", ratePct, emeraldColors)
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = semanticColors.warningBg,
                ) {
                    Text(
                        "Revisa los datos: el total de las cuotas debe superar lo que falta pagar y la fecha debe ser válida.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semanticColors.warningText,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            state.errorMessage?.let { err ->
                Text(
                    err,
                    style = MaterialTheme.typography.bodySmall,
                    color = semanticColors.expenseText,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun RecalcPreviewRow(
    label: String,
    value: String,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = emeraldColors.secondaryMuted,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = emeraldColors.primaryText,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScheduleProjectionTab(
    debt: DebtSummary,
    state: DebtScheduleUiState,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    reducedMotion: Boolean,
    onInstallmentCountChange: (String) -> Unit,
    onFirstDueDateChange: (String) -> Unit,
    onReminderLeadDaysChange: (Int?) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberPlanningColors()
    val formatter = currencyFormatter(debt.currencyCode)
    val kipuCurrency = KipuCurrency.fromCode(debt.currencyCode)
    val isMasked = LocalBalanceMasked.current
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val count = scheduleInstallmentCount(state.installmentCount)
    val approxPerQuotaMinor = if (count > 0) debt.remainingPrincipalMinor / count else 0L

    var showDatePicker by remember { mutableStateOf(false) }

    // Header Card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(com.kipu.app.ui.theme.rememberPlanningColors().incomeBg, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(24.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        debt.counterpartyName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (debt.status == DebtLifecycleStatus.CANCELLED) semanticColors.expenseBg else semanticColors.incomeBg,
                    ) {
                        Text(
                            when (debt.status) {
                                DebtLifecycleStatus.ACTIVE -> "Activa"
                                DebtLifecycleStatus.SETTLED -> "Liquidada"
                                DebtLifecycleStatus.CANCELLED -> "Cancelada"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (debt.status == DebtLifecycleStatus.CANCELLED) semanticColors.expenseText else semanticColors.incomeText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text("Saldo pendiente a programar", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
            if (debt.status == DebtLifecycleStatus.CANCELLED && debt.remainingPrincipalMinor > 0L) {
                Text("Saldo pendiente no pagado", style = MaterialTheme.typography.bodySmall, color = semanticColors.expenseText)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Total", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
                MoneyText(
                    minorUnits = debt.remainingPrincipalMinor,
                    currency = kipuCurrency,
                    modifier = Modifier.testTag("debt-schedule-total"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }

    // Aviso contable importante banner
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = semanticColors.transferBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, semanticColors.transferBg),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(semanticColors.transferBg, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = semanticColors.transferBlue, modifier = Modifier.size(18.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Aviso contable importante", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = semanticColors.transferBlue)
                Text(
                    "Las cuotas son planificación: no registran pagos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semanticColors.transferBlue,
                    lineHeight = 18.sp,
                )
            }
        }
    }

    // Section: Configurar cronograma de pagos
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Configurar cronograma de pagos", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = com.kipu.app.ui.theme.rememberPlanningColors().incomeBg,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(14.dp))
                Text("Kipu Auto", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = emeraldColors.primaryDeep)
            }
        }
    }

    // Steppers Grid: Cantidad de cuotas & Avisar días antes
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cantidad de cuotas
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = emeraldColors.surfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Cantidad de cuotas", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = themeColors.surfaceVariant,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(
                            onClick = { if (count > 1) onInstallmentCountChange((count - 1).toString()) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Menos", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            count.toString(),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        IconButton(
                            onClick = { onInstallmentCountChange(scheduleInstallmentCount((count + 1).toString()).toString()) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Más", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(14.dp))
                    val quotaDisplay = formatMoneyTextDisplay(
                        amount = formatMinorUnits(approxPerQuotaMinor),
                        currencySymbol = kipuCurrency.symbol(),
                        isMasked = isMasked,
                    )
                    Text(
                        "Aprox. $quotaDisplay / cuota",
                        style = MaterialTheme.typography.labelSmall,
                        color = emeraldColors.primaryDeep,
                    )
                }
            }
        }

        // Avisar días antes
        val leadDays = state.reminderLeadDays ?: 2
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = emeraldColors.surfaceCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Avisar días antes", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = themeColors.surfaceVariant,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(
                            onClick = { onReminderLeadDaysChange(if (leadDays > 0) leadDays - 1 else 0) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Menos", modifier = Modifier.size(18.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                "$leadDays días",
                            modifier = Modifier.testTag("debt_reminder_lead_days"),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        IconButton(
                            onClick = { onReminderLeadDaysChange(nextScheduleReminderDays(leadDays)) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Más", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Text("Dejar en 0 para desactivar recordatorios", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
            }
        }
    }

    // Primer vencimiento card
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showDatePicker = true },
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Primer vencimiento", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = themeColors.surfaceSubtle,
                border = BorderStroke(1.dp, themeColors.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(18.dp))
                        Text(
                            (runCatching { LocalDate.parse(state.firstDueDate) }.getOrNull()?.let { formatShortSpanishDate(it) } ?: state.firstDueDate),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    Icon(Icons.Rounded.EditCalendar, contentDescription = "Editar fecha", tint = themeColors.inkSecondary, modifier = Modifier.size(20.dp))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Periodicidad", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
                Text("Mensual (mismo día cada mes)", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = themeColors.inkSecondary)
            }
        }
    }

    // Section: Cronograma proyectado
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text("Cronograma proyectado", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = themeColors.border,
            ) {
                Text(
                    "$count cuotas",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = themeColors.inkPrimary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    softWrap = false,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(6.dp).background(semanticColors.warningText, CircleShape))
                Text("Sin amortizar", style = MaterialTheme.typography.labelSmall, color = semanticColors.warningText, softWrap = false)
            }
        }
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val available = Constraints(maxWidth = width)
        val (title, counter, status) = measurables.map { it.measure(available) }
        val fitsOnOneRow = title.width + gap + counter.width + status.width <= width
        val metadataHeight = maxOf(counter.height, status.height)
        val height = if (fitsOnOneRow) maxOf(title.height, metadataHeight) else title.height + gap + metadataHeight
        val metadataTop = if (fitsOnOneRow) 0 else title.height + gap
        val rowHeight = if (fitsOnOneRow) height else metadataHeight
        layout(width, height) {
            title.placeRelative(0, if (fitsOnOneRow) (height - title.height) / 2 else 0)
            counter.placeRelative(if (fitsOnOneRow) title.width + gap else 0, metadataTop + (rowHeight - counter.height) / 2)
            status.placeRelative(width - status.width, metadataTop + (rowHeight - status.height) / 2)
        }
    }

    // List of projected or saved cuotas in one lighter grouped card.
    val projectedItems = remember(debt, count, state.firstDueDate, state.installments, state.reminderLeadDays) {
        calculateProjections(state)
    }

    if (projectedItems.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, emeraldColors.borderSubtle),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                projectedItems.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(color = emeraldColors.borderSubtle)
                    }
                    val leftContent: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "Cuota ${index + 1}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = emeraldColors.primaryText,
                                )
                                if (index == 0) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = semanticColors.warningBg,
                                    ) {
                                        Text(
                                            "Pendiente",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = semanticColors.warningText,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                item.formattedDate,
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                    }
                    val amountContent: @Composable () -> Unit = {
                        MoneyText(
                            minorUnits = item.amountMinor,
                            currency = kipuCurrency,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = emeraldColors.primaryText,
                        )
                    }
                    if (isLargeFont) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            leftContent()
                            amountContent()
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(Modifier.weight(1f).padding(end = 12.dp)) {
                                leftContent()
                            }
                            amountContent()
                        }
                    }
                }
            }
        }
    }

    // Total projection sum card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = themeColors.surfaceSubtle,
        border = BorderStroke(1.dp, themeColors.border),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(16.dp))
                Text("Suma total proyectada:", style = MaterialTheme.typography.bodySmall, color = themeColors.inkSecondary)
            }
            val sumDisplay = formatMoneyTextDisplay(
                amount = formatMinorUnits(debt.remainingPrincipalMinor),
                currencySymbol = kipuCurrency.symbol(),
                isMasked = isMasked,
            )
            Text(
                if (isMasked) sumDisplay else "$sumDisplay exactos",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = semanticColors.incomeText,
            )
        }
    }

    // Primary CTA: Guardar cronograma
    Button(
        onClick = onSchedule,
        enabled = !state.isSaving,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                if (state.isSaving) "Guardando…" else "Guardar cronograma",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    AnimatedVisibility(
        visible = state.errorMessage != null || state.successMessage != null,
        enter = reducedMotionEnterTransition(reducedMotion),
        exit = reducedMotionExitTransition(reducedMotion),
    ) {
        val feedback = state.errorMessage ?: state.successMessage.orEmpty()
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (state.errorMessage != null) semanticColors.expenseBg else emeraldColors.pillTrack,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                feedback,
                color = if (state.errorMessage != null) semanticColors.expenseText else emeraldColors.primaryDeep,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(14.dp),
            )
        }
    }

    Text(
        "Podrás modificar las fechas en cualquier momento",
        style = MaterialTheme.typography.labelSmall,
        color = themeColors.inkSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    if (state.installments.any { it.status == "PENDING" || it.status == "PARTIAL" }) {
        OutlinedButton(
            onClick = onCancelSchedule,
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("debt-schedule-cancel"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, semanticColors.expenseBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = semanticColors.expenseText),
        ) { Text("Cancelar cuotas y avisos") }
    }

    if (showDatePicker) {
        KipuDatePickerDialog(
            initialDate = runCatching { LocalDate.parse(state.firstDueDate) }.getOrNull(),
            onConfirm = { localDate ->
                onFirstDueDateChange(localDate.toString())
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

// =========================================================================
// TAB 1: AJUSTES Y CIERRE CONTABLE IMPLEMENTATION
// =========================================================================

private enum class AdjustmentSection {
    ADJUST,
    FORGIVE,
    CLOSE,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdjustmentsAndClosureTab(
    debt: DebtSummary,
    state: DebtScheduleUiState,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    reducedMotion: Boolean,
    onAdjustmentAmountChange: (String) -> Unit,
    onForgivenessAmountChange: (String) -> Unit,
    onClosureReasonChange: (String) -> Unit,
    onRequestAction: (CloseDebtAction, String) -> Unit,
) {
    val themeColors = rememberKipuColors()
    val semanticColors = rememberPlanningColors()
    val kipuCurrency = KipuCurrency.fromCode(debt.currencyCode)
    val isMasked = LocalBalanceMasked.current
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val isZeroBalance = debt.remainingPrincipalMinor == 0L
    var isReduce by remember { mutableStateOf(true) }
    var adjustmentReason by androidx.compose.runtime.saveable.rememberSaveable(debt.debtId) { mutableStateOf("") }
    var attemptedAdjustmentSubmit by remember { mutableStateOf(false) }
    val adjustmentValid = isDebtAdjustmentValid(state.adjustmentAmount, adjustmentReason, debt.remainingPrincipalMinor)

    // Accordion state: all sections start collapsed; only one expanded at a time.
    var expandedSection by remember(debt.debtId) { mutableStateOf<AdjustmentSection?>(null) }

    // Validation state
    val parsedForgivenessMinor = remember(state.forgivenessAmount) {
        DebtAmountParser.toMinorUnits(state.forgivenessAmount)
    }
    val isForgivenessExceeded = parsedForgivenessMinor != null && parsedForgivenessMinor > debt.remainingPrincipalMinor
    var attemptedForgivenessSubmit by remember { mutableStateOf(false) }
    val isReasonMissing = attemptedForgivenessSubmit && state.closureReason.isBlank()
    val hasValidationError = isForgivenessExceeded || isReasonMissing || (state.errorMessage != null)
    val isSection1Error = attemptedAdjustmentSubmit && !adjustmentValid && !isZeroBalance
    val isSection2Error = (isForgivenessExceeded || isReasonMissing) && !isZeroBalance

    // Compact Hero Balance Card
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("debt-closure-hero"),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = debt.counterpartyName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = emeraldColors.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        isZeroBalance -> semanticColors.incomeBg
                        hasValidationError -> semanticColors.expenseBg
                        else -> emeraldColors.pillTrack
                    },
                ) {
                    Text(
                        text = if (isZeroBalance) "Saldada" else "Activa",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = when {
                            isZeroBalance -> semanticColors.incomeText
                            hasValidationError -> semanticColors.expenseText
                            else -> emeraldColors.secondaryMuted
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isZeroBalance) "Saldo liquidado" else "Saldo pendiente",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
                MoneyText(
                    minorUnits = debt.remainingPrincipalMinor,
                    currency = kipuCurrency,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (hasValidationError && !isZeroBalance) semanticColors.expenseText else emeraldColors.primaryText,
                )
            }

            Text(
                text = if (isZeroBalance) {
                    "Saldo en cero. Puedes cerrar la deuda definitivamente."
                } else {
                    "El cierre definitivo se habilita cuando el saldo llega a cero."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isZeroBalance) semanticColors.incomeText else emeraldColors.secondaryMuted,
            )
        }
    }

    // Validation Error Banner
    AnimatedVisibility(
        visible = hasValidationError,
        enter = reducedMotionEnterTransition(reducedMotion),
        exit = reducedMotionExitTransition(reducedMotion),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = semanticColors.expenseBg,
            border = BorderStroke(1.dp, semanticColors.expenseBorder),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = semanticColors.expenseText,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Error de validación",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = semanticColors.expenseText,
                    )
                    Text(
                        state.errorMessage ?: "Revisa los campos señalados antes de continuar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semanticColors.expenseText,
                    )
                }
            }
        }
    }

    // SECTION 1: Ajuste manual de saldo
    CollapsibleActionCard(
        icon = Icons.Rounded.SwapHoriz,
        iconBg = if (isSection1Error) semanticColors.expenseBg else emeraldColors.pillTrack,
        iconTint = if (isSection1Error) semanticColors.expenseText else emeraldColors.primaryDeep,
        title = "1. Ajuste manual de saldo",
        description = if (isZeroBalance) {
            "Sin saldo pendiente para ajustar"
        } else {
            "Incrementar o reducir el saldo por diferencia"
        },
        expanded = expandedSection == AdjustmentSection.ADJUST,
        reducedMotion = reducedMotion,
        borderColor = if (isSection1Error) semanticColors.expenseText else emeraldColors.borderSubtle,
        borderWidth = if (isSection1Error) 1.5.dp else 1.dp,
        testTag = "debt-section-adjust",
        onToggle = {
            expandedSection = if (expandedSection == AdjustmentSection.ADJUST) null else AdjustmentSection.ADJUST
        },
    ) {
        if (isZeroBalance) {
            Text(
                text = "Esta deuda ya tiene saldo cero. No hay ajustes disponibles.",
                style = MaterialTheme.typography.bodySmall,
                color = emeraldColors.secondaryMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Monto del ajuste (+/-)",
                    style = MaterialTheme.typography.labelMedium,
                    color = emeraldColors.secondaryMuted,
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = emeraldColors.pillTrack,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val reduceModifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isReduce) emeraldColors.primaryDeep else Color.Transparent)
                        .clickable {
                            isReduce = true
                            onAdjustmentAmountChange(signedDebtAdjustment(state.adjustmentAmount, true))
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                    val increaseModifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (!isReduce) emeraldColors.primaryDeep else Color.Transparent)
                        .clickable {
                            isReduce = false
                            onAdjustmentAmountChange(signedDebtAdjustment(state.adjustmentAmount, false))
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)

                    if (isLargeFont) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().then(reduceModifier), contentAlignment = Alignment.Center) {
                                Text(
                                    "- Reducir saldo",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isReduce) emeraldColors.onPrimaryDeep else emeraldColors.secondaryMuted,
                                )
                            }
                            Box(modifier = Modifier.fillMaxWidth().then(increaseModifier), contentAlignment = Alignment.Center) {
                                Text(
                                    "+ Aumentar saldo",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (!isReduce) emeraldColors.onPrimaryDeep else emeraldColors.secondaryMuted,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f).then(reduceModifier), contentAlignment = Alignment.Center) {
                                Text(
                                    "- Reducir",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isReduce) emeraldColors.onPrimaryDeep else emeraldColors.secondaryMuted,
                                )
                            }
                            Box(modifier = Modifier.weight(1f).then(increaseModifier), contentAlignment = Alignment.Center) {
                                Text(
                                    "+ Aumentar",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (!isReduce) emeraldColors.onPrimaryDeep else emeraldColors.secondaryMuted,
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = state.adjustmentAmount.removePrefix("-").removePrefix("+"),
                    onValueChange = { onAdjustmentAmountChange(signedDebtAdjustment(it, isReduce)) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Ej: 10.00") },
                    prefix = { Text("${currencySymbol(debt.currencyCode)} ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                )

                Text(
                    if (debt.obligationType == com.kipu.app.feature.debts.domain.model.DebtObligationType.PAYABLE) {
                        "El signo negativo reduce el saldo que debes pagar."
                    } else {
                        "El signo negativo reduce el saldo exigible al deudor."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )

                OutlinedTextField(
                    value = adjustmentReason,
                    onValueChange = { adjustmentReason = it.take(500) },
                    isError = attemptedAdjustmentSubmit && !adjustmentValid,
                    supportingText = if (attemptedAdjustmentSubmit && !adjustmentValid) {
                        { Text("Ingresa un motivo y un ajuste válido que no deje el saldo por debajo de cero.") }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Motivo del ajuste *") },
                    placeholder = { Text("Ej: Corrección de cálculo inicial o redondeo") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                )

                OutlinedButton(
                    onClick = {
                        attemptedAdjustmentSubmit = true
                        if (adjustmentValid) onRequestAction(CloseDebtAction.ADJUST, adjustmentReason)
                    },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, emeraldColors.primaryDeep),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(18.dp))
                        Text("Aplicar ajuste de saldo", color = emeraldColors.primaryDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // SECTION 2: Condonación de deuda
    CollapsibleActionCard(
        icon = Icons.Rounded.VolunteerActivism,
        iconBg = if (isSection2Error) semanticColors.expenseBg else semanticColors.incomeBg,
        iconTint = if (isSection2Error) semanticColors.expenseText else semanticColors.incomeText,
        title = "2. Condonación de deuda",
        description = if (isZeroBalance) {
            "Sin saldo pendiente por condonar"
        } else {
            "Extinción parcial o total sin ingreso monetario"
        },
        expanded = expandedSection == AdjustmentSection.FORGIVE,
        reducedMotion = reducedMotion,
        borderColor = if (isSection2Error) semanticColors.expenseText else emeraldColors.borderSubtle,
        borderWidth = if (isSection2Error) 1.5.dp else 1.dp,
        testTag = "debt-section-forgive",
        onToggle = {
            expandedSection = if (expandedSection == AdjustmentSection.FORGIVE) null else AdjustmentSection.FORGIVE
        },
    ) {
        if (isZeroBalance) {
            Text(
                "Esta deuda ya tiene saldo cero. No hay saldo pendiente por condonar.",
                style = MaterialTheme.typography.bodySmall,
                color = emeraldColors.secondaryMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = emeraldColors.pillTrack,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            onForgivenessAmountChange(
                                String.format(Locale.US, "%.2f", debt.remainingPrincipalMinor / 100.0),
                            )
                        },
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Aplicar saldo total",
                            style = MaterialTheme.typography.labelLarge,
                            color = emeraldColors.primaryText,
                        )
                        MoneyText(
                            minorUnits = debt.remainingPrincipalMinor,
                            currency = kipuCurrency,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = emeraldColors.primaryDeep,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Monto a condonar (${currencySymbol(debt.currencyCode)}) *",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isForgivenessExceeded) semanticColors.expenseText else emeraldColors.secondaryMuted,
                        )
                        Text(
                            "Máx: ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                    OutlinedTextField(
                        value = state.forgivenessAmount,
                        onValueChange = {
                            attemptedForgivenessSubmit = false
                            onForgivenessAmountChange(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        prefix = { Text("${currencySymbol(debt.currencyCode)} ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        isError = isForgivenessExceeded,
                        trailingIcon = if (isForgivenessExceeded) {
                            { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = semanticColors.expenseText) }
                        } else null,
                    )
                    if (isForgivenessExceeded) {
                        Text(
                            "$PRINCIPAL_EXCEEDS_REMAINING (${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = semanticColors.expenseText,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Motivo de condonación * (Requerido para auditoría)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isReasonMissing) semanticColors.expenseText else emeraldColors.secondaryMuted,
                    )
                    OutlinedTextField(
                        value = state.closureReason,
                        onValueChange = {
                            attemptedForgivenessSubmit = false
                            onClosureReasonChange(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Escribe el justificativo obligatorio...") },
                        shape = RoundedCornerShape(12.dp),
                        minLines = 2,
                        maxLines = 4,
                        isError = isReasonMissing,
                        trailingIcon = if (isReasonMissing) {
                            { Icon(Icons.Rounded.PriorityHigh, contentDescription = null, tint = semanticColors.expenseText) }
                        } else null,
                    )
                    if (isReasonMissing) {
                        Text(
                            "Falta el motivo (obligatorio).",
                            style = MaterialTheme.typography.bodySmall,
                            color = semanticColors.expenseText,
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isForgivenessExceeded || state.closureReason.isBlank() || parsedForgivenessMinor == null) {
                            attemptedForgivenessSubmit = true
                        } else {
                            onRequestAction(CloseDebtAction.FORGIVE, state.closureReason)
                        }
                    },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emeraldColors.primaryDeep,
                        contentColor = emeraldColors.onPrimaryDeep,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.VolunteerActivism, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Registrar condonación", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // SECTION 3: Cierre y liquidación
    CollapsibleActionCard(
        icon = if (isZeroBalance) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
        iconBg = if (isZeroBalance) semanticColors.incomeBg else emeraldColors.pillTrack,
        iconTint = if (isZeroBalance) emeraldColors.primaryDeep else emeraldColors.secondaryMuted,
        title = "3. Cierre y liquidación",
        description = if (isZeroBalance) {
            "Saldo en cero: paso final disponible"
        } else {
            "Liquida al llegar a cero o archiva la deuda"
        },
        badgeText = if (isZeroBalance) "Habilitado" else "Bloqueado",
        badgeBg = if (isZeroBalance) semanticColors.incomeBg else emeraldColors.pillTrack,
        badgeFg = if (isZeroBalance) emeraldColors.primaryDeep else emeraldColors.secondaryMuted,
        expanded = expandedSection == AdjustmentSection.CLOSE,
        reducedMotion = reducedMotion,
        borderColor = if (isZeroBalance) semanticColors.incomeBorder else emeraldColors.borderSubtle,
        borderWidth = 1.dp,
        testTag = "debt-section-close",
        onToggle = {
            expandedSection = if (expandedSection == AdjustmentSection.CLOSE) null else AdjustmentSection.CLOSE
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isZeroBalance) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = semanticColors.incomeBg,
                    border = BorderStroke(1.dp, semanticColors.incomeBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = semanticColors.incomeText, modifier = Modifier.size(18.dp))
                        Text(
                            "Obligación elegible para liquidación definitiva",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = semanticColors.incomeText,
                        )
                    }
                }

                Text(
                    "Se archivará y quedará en tu historial.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )

                Button(
                    onClick = { onRequestAction(CloseDebtAction.SETTLE, "") },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emeraldColors.primaryDeep,
                        contentColor = emeraldColors.onPrimaryDeep,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            "Liquidar obligación (Cierre definitivo)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                OutlinedButton(
                    onClick = { onRequestAction(CloseDebtAction.CANCEL, state.closureReason) },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Archivar obligación sin liquidar")
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = themeColors.surfaceSubtle,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = emeraldColors.secondaryMuted, modifier = Modifier.size(18.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Cierre de obligación no disponible",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = emeraldColors.primaryText,
                            )
                            Text(
                                "Faltan ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}. Amortiza, ajusta o condona para liquidar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                    }
                }

                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = emeraldColors.pillTrack,
                        disabledContentColor = emeraldColors.secondaryMuted,
                    ),
                ) {
                    Text("Liquidar obligación (Cierre definitivo)")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = emeraldColors.borderSubtle)
                    Text("O", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)
                    HorizontalDivider(modifier = Modifier.weight(1f), color = emeraldColors.borderSubtle)
                }

                OutlinedButton(
                    onClick = { onRequestAction(CloseDebtAction.CANCEL, state.closureReason) },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Archivar obligación sin liquidar")
                    }
                }

                Text(
                    "Mantiene el saldo exigible de ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)} pero se oculta del panel activo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollapsibleActionCard(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    description: String,
    expanded: Boolean,
    reducedMotion: Boolean,
    borderColor: Color,
    borderWidth: androidx.compose.ui.unit.Dp,
    testTag: String,
    onToggle: () -> Unit,
    badgeText: String? = null,
    badgeBg: Color = Color.Unspecified,
    badgeFg: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val colors = rememberPlanningColors()
    Surface(
        modifier = Modifier.fillMaxWidth().testTag(testTag),
        color = colors.surfaceCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
                    .clickable(onClick = onToggle)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(iconBg, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.primaryText,
                            )
                            if (badgeText != null) {
                                Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Contraer $title" else "Expandir $title",
                    tint = colors.secondaryMuted,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = reducedMotionEnterTransition(reducedMotion),
                exit = reducedMotionExitTransition(reducedMotion),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = colors.borderSubtle)
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        content()
                    }
                }
            }
        }
    }
}

// =========================================================================
// HELPERS
// =========================================================================

private data class ProjectedQuota(
    val installmentNumber: Int,
    val amountMinor: Long,
    val formattedDate: String,
    val caption: String,
)

private fun calculateProjections(state: DebtScheduleUiState): List<ProjectedQuota> {
    val plan = state.previewSchedule() as? com.kipu.app.feature.debts.domain.model.DebtPlanResult.Valid ?: return emptyList()
    return plan.value.installments.map { item ->
        ProjectedQuota(item.installmentNumber, item.principalMinor, formatShortSpanishDate(item.dueDate), "Cuota planificada")
    }
}


private fun currencyFormatter(currencyCode: String): NumberFormat =
    NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("es").setRegion("PE").build()).apply {
        runCatching { Currency.getInstance(currencyCode) }.getOrNull()?.let { currency = it }
    }

private fun closureTitle(action: CloseDebtAction): String = when (action) {
    CloseDebtAction.SETTLE -> "Marcar como liquidada"
    CloseDebtAction.CANCEL -> "Cancelar o archivar obligación"
    CloseDebtAction.ADJUST -> "Aplicar ajuste de saldo"
    CloseDebtAction.FORGIVE -> "Registrar condonación"
}


internal fun scheduleInstallmentCount(input: String): Int =
    input.toIntOrNull()?.coerceIn(1, SetDebtSchedule.MAX_INSTALLMENTS) ?: 3

internal fun nextScheduleReminderDays(current: Int): Int =
    current.coerceIn(0, SetDebtSchedule.MAX_REMINDER_LEAD_DAYS - 1) + 1
