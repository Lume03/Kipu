package com.kipu.app.feature.debts.presentation

import com.kipu.app.ui.theme.rememberKipuColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.component.formatMinorUnits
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
        AlertDialog(
            onDismissRequest = { showContextualHelp = false },
            title = {
                Text(if (isScheduleHelp) "Cuotas y cronograma" else "Ajustes y cierre contable")
            },
            text = {
                Text(
                    if (isScheduleHelp) {
                        if (debt?.loanInstallmentCount != null) {
                            "El cronograma muestra el desglose de capital e interés de cada cuota fija. Toca la próxima cuota para registrar su pago o usa «Recalcular préstamo» si necesitas corregir los datos."
                        } else {
                            "Las cuotas organizan el saldo en fechas. No registran pagos ni reducen el saldo."
                        }
                    } else {
                        "Un ajuste cambia el saldo y queda en el historial con su motivo."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { showContextualHelp = false }) {
                    Text("Entendido")
                }
            },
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
    val projection = remember(debt, state.installments) {
        buildFixedLoanScheduleProjection(debt, state.installments)
    }
    var showPreKipu by remember(debt.debtId) { mutableStateOf(false) }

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

    // Top Summary Card
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("fixed-loan-summary-card"),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(semanticColors.incomeBg, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ReceiptLong,
                        contentDescription = null,
                        tint = emeraldColors.primaryDeep,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        debt.counterpartyName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (nextRow != null) {
                            "Cuota ${nextRow.number} de ${projection.totalCount} · ${projection.paidCount} de ${projection.totalCount} pagadas"
                        } else {
                            "${projection.paidCount} de ${projection.totalCount} cuotas pagadas"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = emeraldColors.primaryDeep,
                    )
                }
            }

            HorizontalDivider(color = emeraldColors.borderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Cuota fija (${projection.loan.frequency.label.lowercase()})",
                        style = MaterialTheme.typography.labelSmall,
                        color = emeraldColors.secondaryMuted,
                    )
                    Text(
                        money(projection.loan.fixedPaymentMinor),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = emeraldColors.primaryText,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Tasa $freqPeriodLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = emeraldColors.secondaryMuted,
                    )
                    Text(
                        "$ratePercent (TEA aprox. $teaPercent)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = emeraldColors.primaryDeep,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = themeColors.surfaceSubtle,
                border = BorderStroke(1.dp, themeColors.border),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Capital pendiente", style = MaterialTheme.typography.bodySmall, color = themeColors.inkSecondary)
                        Text(
                            money(projection.pendingPrincipalMinor),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = themeColors.inkPrimary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Interés pendiente", style = MaterialTheme.typography.bodySmall, color = themeColors.inkSecondary)
                        Text(
                            money(projection.pendingInterestMinor),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = themeColors.inkPrimary,
                        )
                    }
                    HorizontalDivider(color = themeColors.border)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Total por pagar", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = themeColors.inkPrimary)
                        Text(
                            money(projection.pendingTotalMinor),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = emeraldColors.primaryDeep,
                        )
                    }
                    if (nextRow != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Próxima fecha", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
                            Text(
                                formatShortSpanishDate(nextRow.dueDate),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = emeraldColors.primaryDeep,
                            )
                        }
                    }
                }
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Cuotas del préstamo",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = semanticColors.incomeBg,
        ) {
            Text(
                "${projection.paidCount} de ${projection.totalCount} pagadas",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = emeraldColors.primaryDeep,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }

    // Pre-Kipu collapsible summary row (1..previouslyPaid)
    if (projection.preKipuRows.isNotEmpty()) {
        val countPre = projection.preKipuRows.size
        val rangeLabel = if (countPre == 1) {
            "Cuota 1 pagada antes de Kipu"
        } else {
            "Cuotas 1–$countPre pagadas antes de Kipu"
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fixed-loan-pre-kipu-summary")
                .clickable { showPreKipu = !showPreKipu },
            shape = RoundedCornerShape(16.dp),
            color = themeColors.surfaceSubtle,
            border = BorderStroke(1.dp, themeColors.border),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = themeColors.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            rangeLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = themeColors.inkPrimary,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = themeColors.surfaceVariant,
                    ) {
                        Text(
                            "Pagada antes de Kipu",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = themeColors.inkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Icon(
                        if (showPreKipu) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showPreKipu) "Ocultar cuotas previas" else "Ver cuotas previas",
                        tint = themeColors.inkSecondary,
                    )
                }
                Text(
                    "Capital ${money(projection.loan.preKipuPrincipalMinor)} · Interés ${money(projection.loan.preKipuInterestMinor)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = themeColors.inkSecondary,
                )
            }
        }

        AnimatedVisibility(visible = showPreKipu) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                projection.preKipuRows.forEach { row ->
                    FixedLoanInstallmentCard(
                        row = row,
                        currencyCode = debt.currencyCode,
                        emeraldColors = emeraldColors,
                        onClick = null,
                    )
                }
            }
        }
    }

    // Kipu rows (previouslyPaid + 1 .. totalInstallments)
    projection.kipuRows.forEach { row ->
        val isActionable = row.isNextActionable && debt.remainingPrincipalMinor > 0L
        FixedLoanInstallmentCard(
            row = row,
            currencyCode = debt.currencyCode,
            emeraldColors = emeraldColors,
            onClick = if (isActionable) onSettleInstallment else null,
        )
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
private fun FixedLoanInstallmentCard(
    row: FixedLoanInstallmentUiRow,
    currencyCode: String,
    emeraldColors: com.kipu.app.ui.theme.CalmEmeraldColors,
    onClick: (() -> Unit)?,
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

    val (chipLabel, chipBg, chipFg) = when (row.status) {
        FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU -> Triple(
            "Pagada antes de Kipu",
            themeColors.surfaceVariant,
            themeColors.inkSecondary,
        )
        FixedLoanInstallmentRowStatus.PAID -> Triple(
            "Pagada",
            semanticColors.incomeBg,
            semanticColors.incomeText,
        )
        FixedLoanInstallmentRowStatus.NEXT -> Triple(
            "Próxima",
            semanticColors.warningBg,
            semanticColors.warningText,
        )
        FixedLoanInstallmentRowStatus.PARTIAL -> Triple(
            "Pago parcial",
            semanticColors.warningBg,
            semanticColors.warningText,
        )
        FixedLoanInstallmentRowStatus.OVERDUE -> Triple(
            "Vencida",
            semanticColors.expenseBg,
            semanticColors.expenseText,
        )
        FixedLoanInstallmentRowStatus.PENDING -> Triple(
            "Pendiente",
            themeColors.surfaceVariant,
            themeColors.inkSecondary,
        )
        FixedLoanInstallmentRowStatus.CANCELLED -> Triple(
            "Cancelada",
            semanticColors.expenseBg,
            semanticColors.expenseText,
        )
    }

    val isHighlighted = row.isNextActionable
    val isMuted = row.status == FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU ||
        row.status == FixedLoanInstallmentRowStatus.CANCELLED
    val borderColor = when {
        row.status == FixedLoanInstallmentRowStatus.OVERDUE && isHighlighted -> semanticColors.expenseText
        isHighlighted -> semanticColors.warningAmber
        row.status == FixedLoanInstallmentRowStatus.PAID -> semanticColors.incomeBorder
        else -> emeraldColors.borderSubtle
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) Modifier.testTag("fixed-loan-next-installment")
                else Modifier.testTag("fixed-loan-installment-${row.number}")
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = if (isMuted) themeColors.surfaceSubtle else emeraldColors.surfaceCard,
        border = BorderStroke(if (isHighlighted) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(chipBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (row.status == FixedLoanInstallmentRowStatus.PAID ||
                            row.status == FixedLoanInstallmentRowStatus.PAID_BEFORE_KIPU
                        ) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = chipFg,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text(
                                row.number.toString(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = chipFg,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "Cuota ${row.number}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isMuted) themeColors.inkSecondary else themeColors.inkPrimary,
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = chipBg,
                            ) {
                                Text(
                                    chipLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = chipFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            formatShortSpanishDate(row.dueDate),
                            style = MaterialTheme.typography.labelSmall,
                            color = themeColors.inkSecondary,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(
                        minorUnits = row.totalMinor,
                        currency = kipuCurrency,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (isMuted) themeColors.inkSecondary else themeColors.inkPrimary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Capital ${money(row.principalMinor)} · Interés ${money(row.interestMinor)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = themeColors.inkSecondary,
                )
                if (onClick != null) {
                    Text(
                        "Toca para registrar pago →",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = emeraldColors.primaryDeep,
                    )
                }
            }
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

    fun money(minor: Long): String = formatMoneyTextDisplay(
        amount = formatMinorUnits(minor),
        currencySymbol = kipuCurrency.symbol(),
        isMasked = isMasked,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Recalcular préstamo", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Actualiza los datos del préstamo para regenerar las cuotas pendientes de forma atómica.",
                    style = MaterialTheme.typography.bodySmall,
                    color = emeraldColors.secondaryMuted,
                )
                if (isHistorical && paidInKipuCount == 0) {
                    OutlinedTextField(
                        value = state.recalcOriginalPrincipal,
                        onValueChange = onOriginalPrincipalChange,
                        modifier = Modifier.fillMaxWidth().testTag("recalc-original-principal"),
                        label = { Text("Monto prestado original") },
                        prefix = { Text("${currencyLabel(debt.currencyCode)} ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    value = state.recalcFixedPayment,
                    onValueChange = onFixedPaymentChange,
                    modifier = Modifier.fillMaxWidth().testTag("recalc-fixed-payment"),
                    label = { Text("Cuota fija") },
                    prefix = { Text("${currencyLabel(debt.currencyCode)} ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.recalcInstallmentCount,
                        onValueChange = onInstallmentCountChange,
                        modifier = Modifier.weight(1f).testTag("recalc-installment-count"),
                        label = { Text("Total cuotas") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    if (isHistorical && paidInKipuCount == 0) {
                        OutlinedTextField(
                            value = state.recalcPreviouslyPaid,
                            onValueChange = onPreviouslyPaidChange,
                            modifier = Modifier.weight(1f).testTag("recalc-previously-paid"),
                            label = { Text("Ya pagadas") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }
                }
                KipuOptionalDateField(
                    value = state.recalcNextDueDate,
                    onValueChange = onNextDueDateChange,
                    label = "Próximo pago",
                    calendarContentDescription = "Seleccionar fecha del próximo pago",
                    tag = "recalc-next-due",
                    calendarOnly = true,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LoanFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = state.recalcFrequency == freq,
                            onClick = { onFrequencyChange(freq) },
                            label = { Text(freq.label) },
                        )
                    }
                }

                if (preview != null) {
                    val ratePct = String.format(Locale.US, "%.2f%%", preview.periodicRate * 100.0)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = semanticColors.incomeBg,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "${preview.pending.size} cuotas pendientes · Tasa $ratePct",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = emeraldColors.primaryDeep,
                            )
                            Text(
                                "Capital pendiente: ${money(preview.remainingPrincipalMinor)} · Interés pendiente: ${money(preview.pendingInterestMinor)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.primaryDeep,
                            )
                        }
                    }
                } else {
                    Text(
                        "Verifica que el total de las cuotas supere el monto prestado y la fecha sea válida.",
                        style = MaterialTheme.typography.labelSmall,
                        color = semanticColors.expenseText,
                    )
                }

                state.errorMessage?.let { err ->
                    Text(
                        err,
                        style = MaterialTheme.typography.labelSmall,
                        color = semanticColors.expenseText,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = preview != null && !state.isSaving,
                modifier = Modifier.testTag("recalc-confirm"),
                colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
            ) {
                Text(if (state.isSaving) "Recalculando…" else "Recalcular cuotas")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
                            formatReadableSpanishDate(state.firstDueDate),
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

    // List of projected or saved cuotas
    val projectedItems = remember(debt, count, state.firstDueDate, state.installments, state.reminderLeadDays) {
        calculateProjections(state)
    }

    projectedItems.forEachIndexed { index, item ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = emeraldColors.surfaceCard,
            border = BorderStroke(1.dp, if (index == 0) emeraldColors.primaryDeep.copy(alpha = 0.5f) else emeraldColors.borderSubtle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(if (index == 0) com.kipu.app.ui.theme.rememberPlanningColors().incomeBg else themeColors.surfaceVariant, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            (index + 1).toString(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (index == 0) emeraldColors.primaryDeep else themeColors.inkSecondary,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Cuota ${index + 1}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (index == 0) semanticColors.warningBg else themeColors.surfaceVariant,
                            ) {
                                Text(
                                    if (index == 0) "Pendiente" else "Futura",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (index == 0) semanticColors.warningText else themeColors.inkSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(14.dp))
                            Text(item.formattedDate, style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(
                        minorUnits = item.amountMinor,
                        currency = kipuCurrency,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(item.caption, style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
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
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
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
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = runCatching {
                LocalDate.parse(state.firstDueDate).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val localDate = Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                            onFirstDueDateChange(localDate.toString())
                        }
                        showDatePicker = false
                    },
                ) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") } },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

// =========================================================================
// TAB 1: AJUSTES Y CIERRE CONTABLE IMPLEMENTATION
// =========================================================================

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
    val formatter = currencyFormatter(debt.currencyCode)
    val kipuCurrency = KipuCurrency.fromCode(debt.currencyCode)
    val isMasked = LocalBalanceMasked.current
    val isZeroBalance = debt.remainingPrincipalMinor == 0L
    var isReduce by remember { mutableStateOf(true) }
    var adjustmentReason by androidx.compose.runtime.saveable.rememberSaveable(debt.debtId) { mutableStateOf("") }
    var attemptedAdjustmentSubmit by remember { mutableStateOf(false) }
    val adjustmentValid = isDebtAdjustmentValid(state.adjustmentAmount, adjustmentReason, debt.remainingPrincipalMinor)
    var isSection1Expanded by remember { mutableStateOf(!isZeroBalance) }

    // Validation state
    val parsedForgivenessMinor = remember(state.forgivenessAmount) {
        DebtAmountParser.toMinorUnits(state.forgivenessAmount)
    }
    val isForgivenessExceeded = parsedForgivenessMinor != null && parsedForgivenessMinor > debt.remainingPrincipalMinor
    var attemptedForgivenessSubmit by remember { mutableStateOf(false) }
    val isReasonMissing = attemptedForgivenessSubmit && state.closureReason.isBlank()
    val hasValidationError = isForgivenessExceeded || isReasonMissing || (state.errorMessage != null)

    // Top Header Card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = themeColors.surfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(if (isZeroBalance) semanticColors.incomeText else semanticColors.warningText, CircleShape),
                        )
                        Text(debt.counterpartyName, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                    }
                }

                if (isZeroBalance) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = semanticColors.incomeBg,
                        border = BorderStroke(1.dp, semanticColors.incomeBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = semanticColors.incomeText, modifier = Modifier.size(14.dp))
                            Text("Saldada", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = semanticColors.incomeText)
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(if (hasValidationError) semanticColors.expenseBg else com.kipu.app.ui.theme.rememberPlanningColors().incomeBg, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = if (hasValidationError) semanticColors.expenseText else emeraldColors.primaryDeep,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Text(
                if (isZeroBalance) "Saldo pendiente liquidación" else "Saldo pendiente exigible",
                style = MaterialTheme.typography.bodySmall,
                color = emeraldColors.secondaryMuted,
            )

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MoneyText(
                    minorUnits = debt.remainingPrincipalMinor,
                    currency = kipuCurrency,
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (hasValidationError && !isZeroBalance) semanticColors.expenseText else MaterialTheme.colorScheme.onSurface,
                )
                if (isZeroBalance) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = semanticColors.incomeBg,
                    ) {
                        Text(
                            "100% amortizado",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = semanticColors.incomeText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else if (hasValidationError) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = semanticColors.expenseBg,
                    ) {
                        Text(
                            "Activa",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = semanticColors.expenseText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (isZeroBalance) {
                Text("Saldo liquidado · Listo para cierre contable", style = MaterialTheme.typography.bodySmall, color = semanticColors.incomeText)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semanticColors.incomeBg,
                    border = BorderStroke(1.dp, semanticColors.incomeBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = semanticColors.incomeText, modifier = Modifier.size(20.dp))
                        Text(
                            "Saldo en cero. Puedes cerrar la deuda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semanticColors.incomeText,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                Text(
                    "Obligación contable ${debt.counterpartyName}. Liquidación sujeta a balance cero.",
                    style = MaterialTheme.typography.bodySmall,
                    color = themeColors.inkSecondary,
                )
            }
        }
    }

    // Validation Error Banner (if error message exists or client validation fails)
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
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = semanticColors.expenseText, modifier = Modifier.size(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Error de validación contable", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = semanticColors.expenseText)
                    Text(
                        state.errorMessage ?: "Revisa los campos señalados antes de procesar el ajuste contable. Hay montos excedentes y campos obligatorios vacíos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semanticColors.expenseText,
                    )
                }
            }
        }
    }

    // SECTION 1: Ajuste manual de saldo
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { if (!isZeroBalance) isSection1Expanded = !isSection1Expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(themeColors.surfaceVariant, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("1. Ajuste manual de saldo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            if (isZeroBalance) "Variaciones de redondeo o notas" else "Incrementar o debitar saldo por diferencia",
                            style = MaterialTheme.typography.labelSmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                }
                if (isZeroBalance) {
                    Surface(shape = RoundedCornerShape(6.dp), color = themeColors.surfaceVariant) {
                        Text("Sin ajustes", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                } else {
                    Icon(
                        if (isSection1Expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = themeColors.inkSecondary,
                    )
                }
            }

            AnimatedVisibility(
                visible = isSection1Expanded && !isZeroBalance,
                enter = reducedMotionEnterTransition(reducedMotion),
                exit = reducedMotionExitTransition(reducedMotion),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Monto del ajuste (+/-)", style = MaterialTheme.typography.labelSmall, color = emeraldColors.secondaryMuted)

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = themeColors.surfaceVariant,
                        ) {
                            Row(modifier = Modifier.padding(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isReduce) emeraldColors.primaryDeep else Color.Transparent)
                                        .clickable { isReduce = true; onAdjustmentAmountChange(signedDebtAdjustment(state.adjustmentAmount, true)) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        "- Reducir",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isReduce) themeColors.onPrimary else themeColors.inkSecondary,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (!isReduce) emeraldColors.primaryDeep else Color.Transparent)
                                        .clickable { isReduce = false; onAdjustmentAmountChange(signedDebtAdjustment(state.adjustmentAmount, false)) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        "+ Aumentar",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (!isReduce) themeColors.onPrimary else themeColors.inkSecondary,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = state.adjustmentAmount.removePrefix("-").removePrefix("+"),
                            onValueChange = { onAdjustmentAmountChange(signedDebtAdjustment(it, isReduce)) },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Ej: 10.00") },
                            prefix = { Text(if (debt.currencyCode == "PEN") "S/ " else "${debt.currencyCode} ") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                        )
                    }

                    Text(
                        if (debt.obligationType == com.kipu.app.feature.debts.domain.model.DebtObligationType.PAYABLE)
                            "El signo negativo reduce el saldo que debes pagar."
                        else "El signo negativo reduce el saldo exigible al deudor.",
                        style = MaterialTheme.typography.labelSmall,
                        color = themeColors.inkSecondary,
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
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, emeraldColors.primaryDeep),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = emeraldColors.primaryDeep, modifier = Modifier.size(18.dp))
                            Text("Aplicar ajuste de saldo", color = emeraldColors.primaryDeep, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    // SECTION 2: Condonación de deuda
    val isSection2Error = (isForgivenessExceeded || isReasonMissing) && !isZeroBalance
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            if (isSection2Error) 1.5.dp else 1.dp,
            if (isSection2Error) semanticColors.expenseText else emeraldColors.borderSubtle,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(if (isSection2Error) semanticColors.expenseBg else semanticColors.incomeBg, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.VolunteerActivism,
                            contentDescription = null,
                            tint = if (isSection2Error) semanticColors.expenseText else semanticColors.incomeText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text("2. Condonación de deuda", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            "Extinción parcial o total sin ingreso monetario",
                            style = MaterialTheme.typography.labelSmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                }
            }

            if (isZeroBalance) {
                Text(
                    "Esta deuda ya tiene saldo cero. No hay saldo pendiente por condonar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = themeColors.inkSecondary,
                )
            } else {
                // Shortcut row: Atajo: Aplicar saldo total S/ XX.XX
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Atajo:", style = MaterialTheme.typography.bodySmall, color = themeColors.inkSecondary)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = themeColors.surfaceVariant,
                        border = BorderStroke(1.dp, themeColors.border),
                        modifier = Modifier.clickable {
                            onForgivenessAmountChange(
                                String.format(Locale.US, "%.2f", debt.remainingPrincipalMinor / 100.0),
                            )
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Aplicar saldo total",
                                style = MaterialTheme.typography.labelSmall,
                                color = themeColors.inkPrimary,
                            )
                            MoneyText(
                                minorUnits = debt.remainingPrincipalMinor,
                                currency = kipuCurrency,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = emeraldColors.primaryDeep,
                            )
                        }
                    }
                }

                // Field: Monto a condonar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Monto a condonar (${currencyLabel(debt.currencyCode)}) *",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isForgivenessExceeded) semanticColors.expenseText else emeraldColors.secondaryMuted,
                        )
                        Text("Máx: ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
                    }
                    OutlinedTextField(
                        value = state.forgivenessAmount,
                        onValueChange = {
                            attemptedForgivenessSubmit = false
                            onForgivenessAmountChange(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        prefix = { Text(if (debt.currencyCode == "PEN") "S/ " else "${debt.currencyCode} ") },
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
                            "El monto supera el saldo (${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}).",
                            style = MaterialTheme.typography.labelSmall,
                            color = semanticColors.expenseText,
                        )
                    }
                }

                // Field: Motivo de condonación
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Motivo de condonación * (Requerido para auditoría)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isReasonMissing) semanticColors.expenseText else emeraldColors.secondaryMuted,
                    )
                    OutlinedTextField(
                        value = state.closureReason,
                        onValueChange = {
                            attemptedForgivenessSubmit = false
                            onClosureReasonChange(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Escribe el justificativo contable obligatorio...") },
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
                            style = MaterialTheme.typography.labelSmall,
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
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.VolunteerActivism, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Registrar condonación", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // SECTION 3: Cierre y Liquidación
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = emeraldColors.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(if (isZeroBalance) 1.5.dp else 1.dp, if (isZeroBalance) semanticColors.incomeText else emeraldColors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(if (isZeroBalance) com.kipu.app.ui.theme.rememberPlanningColors().incomeBg else themeColors.surfaceVariant, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isZeroBalance) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (isZeroBalance) emeraldColors.primaryDeep else themeColors.inkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text("3. Cierre y Liquidación", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            if (isZeroBalance) "Paso final disponible" else "Estado final de la obligación en libros",
                            style = MaterialTheme.typography.labelSmall,
                            color = emeraldColors.secondaryMuted,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isZeroBalance) com.kipu.app.ui.theme.rememberPlanningColors().incomeBg else themeColors.surfaceVariant,
                ) {
                    Text(
                        if (isZeroBalance) "Habilitado" else "Bloqueado",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isZeroBalance) emeraldColors.primaryDeep else themeColors.inkSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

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
                        Text("Obligación elegible para liquidación definitiva", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = semanticColors.incomeText)
                    }
                }

                Text(
                    "Se archivará y quedará en tu historial.",
                    style = MaterialTheme.typography.bodySmall,
                    color = themeColors.inkSecondary,
                    lineHeight = 18.sp,
                )

                Button(
                    onClick = { onRequestAction(CloseDebtAction.SETTLE, "") },
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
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
                    border = BorderStroke(1.dp, themeColors.border),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Cierre de obligación no disponible", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                "Faltan ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)}. Amortiza, ajusta o condona para liquidar.",
                                style = MaterialTheme.typography.labelSmall,
                                color = themeColors.inkSecondary,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }

                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(disabledContainerColor = themeColors.border, disabledContentColor = themeColors.inkSecondary),
                ) {
                    Text("Liquidar obligación (Cierre definitivo)")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = themeColors.border)
                    Text("O ALTERNATIVAMENTE", style = MaterialTheme.typography.labelSmall, color = themeColors.inkSecondary)
                    HorizontalDivider(modifier = Modifier.weight(1f), color = themeColors.border)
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

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = themeColors.inkSecondary, modifier = Modifier.size(14.dp))
                    Text(
                        "Mantiene el saldo exigible de ${formatMoneyTextDisplay(formatMinorUnits(debt.remainingPrincipalMinor), kipuCurrency.symbol(), isMasked)} pero se oculta del panel de cobro activo.",
                        style = MaterialTheme.typography.labelSmall,
                        color = themeColors.inkSecondary,
                    )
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

private fun formatShortSpanishDate(date: LocalDate): String {
    val months = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Set", "Oct", "Nov", "Dic")
    return "${date.dayOfMonth} ${months[date.monthValue - 1]} ${date.year}"
}

private fun formatReadableSpanishDate(dateStr: String): String {
    val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return dateStr
    val months = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "setiembre", "octubre", "noviembre", "diciembre",
    )
    return "${date.dayOfMonth} de ${months[date.monthValue - 1]} de ${date.year}"
}

private fun currencyFormatter(currencyCode: String): NumberFormat =
    NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("es").setRegion("PE").build()).apply {
        runCatching { Currency.getInstance(currencyCode) }.getOrNull()?.let { currency = it }
    }

private fun currencyLabel(currencyCode: String): String = if (currencyCode == "PEN") "S/" else currencyCode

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
