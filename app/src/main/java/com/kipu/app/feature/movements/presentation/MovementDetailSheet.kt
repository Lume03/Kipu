package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.domain.model.isCardPurchase

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.movements.domain.model.*
import com.kipu.app.ui.component.KipuFullScreenPage
import com.kipu.app.ui.component.formatShortSpanishDateTime
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementDetailSheet(
    item: TransactionItem,
    revisions: List<MovementRevisionAudit>,
    loading: Boolean,
    error: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onVoid: () -> Unit,
    onDiscardRejected: () -> Unit = {},
    receiptAttached: Boolean = false,
    onAttachReceipt: () -> Unit = {},
    onOpenReceipt: () -> Unit = {},
    onRegisterRecurrence: () -> Unit = {},
    canRegisterRefund: Boolean = false,
    refundRemainingMinor: Long = 0L,
    refundRejectionReason: String? = null,
    onRegisterRefund: () -> Unit = {},
    onVoidRejectedRefund: () -> Unit = {},
    recurrenceName: String? = null,
    onOpenRecurrence: () -> Unit = {},
    lineItems: List<com.kipu.app.feature.movements.domain.model.MovementLineItem> = emptyList(),
    onOpenGeneratedOrigin: ((GeneratedMovementLink) -> Unit)? = null,
) {
    val emeraldColors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val tx = item.transaction
    val voided = tx.status == TransactionStatus.VOIDED
    val terminalError = tx.syncStatus == MovementSyncStatus.FAILED_PERMANENT
    val correctionRejected = terminalError || revisions.maxByOrNull { it.createdAt }?.rejectedSnapshot != null
    val pending = tx.syncStatus == MovementSyncStatus.PENDING || tx.syncStatus == MovementSyncStatus.IN_FLIGHT
    val specialized = isSpecializedMovement(item)
    val cardPurchase = tx.isCardPurchase
    val cardPurchaseAwaitingSync = cardPurchase && pending
    val formatInstant = { millis: Long ->
        formatShortSpanishDateTime(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime())
    }
    var showRevisions by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    val canRegisterRecurrence = !voided && tx.type == MovementType.EXPENSE && !specialized && recurrenceName == null
    var confirmRejectedRefundVoid by remember { mutableStateOf(false) }

    val amountPrefix = when (tx.type) {
        MovementType.EXPENSE -> "− "
        MovementType.INCOME -> "+ "
        MovementType.TRANSFER -> ""
    }
    val currencySymbol = currencySymbol(tx.currency)
    val amountColor = if (voided) {
        emeraldColors.secondaryMuted
    } else when (tx.type) {
        MovementType.INCOME -> emeraldColors.incomeText
        MovementType.EXPENSE -> emeraldColors.expenseText
        MovementType.TRANSFER -> emeraldColors.primaryDeep
    }

    val debtSettlement = isDebtSettlementMovement(item)
    val typeLabel = if (debtSettlement) {
        if (tx.operationKind == "DEBT_AMORTIZATION") "Interés de deuda" else if (tx.type == MovementType.INCOME) "Cobro de préstamo" else "Pago de deuda"
    } else when (tx.type) {
        MovementType.EXPENSE -> "Gasto"
        MovementType.INCOME -> "Ingreso"
        MovementType.TRANSFER -> "Transferencia"
    }

    val typeIcon: ImageVector = when (tx.type) {
        MovementType.EXPENSE -> Icons.Rounded.ShoppingBag
        MovementType.INCOME -> Icons.Rounded.Work
        MovementType.TRANSFER -> Icons.Rounded.SwapHoriz
    }

    val merchantDisplay = item.merchantName?.takeIf { it.isNotBlank() }
        ?: item.categoryName?.takeIf { it.isNotBlank() }
        ?: if (tx.type == MovementType.TRANSFER) "Entre cuentas propias" else typeLabel

    val headerAvatar: @Composable () -> Unit = {
        val merchantName = item.merchantName
        if (!voided && tx.type != MovementType.TRANSFER && tx.merchantId != null && !merchantName.isNullOrBlank()) {
            MerchantAvatar(
                drawableId = MerchantLogoDrawables.resolve(item.merchantLogoKey),
                remoteLogoUrl = item.merchantLogoUrl,
                remoteDarkLogoUrl = item.merchantLogoDarkUrl,
                profile = getMerchantVisualProfile(merchantName, item.merchantBrandColor),
                size = 44.dp,
            )
        } else {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(
                    when (tx.type) {
                        MovementType.EXPENSE -> emeraldColors.expenseBg
                        MovementType.INCOME -> emeraldColors.incomeBg
                        MovementType.TRANSFER -> emeraldColors.transferBg
                    }
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(typeIcon, contentDescription = null, tint = when (tx.type) {
                    MovementType.EXPENSE -> emeraldColors.expenseText
                    MovementType.INCOME -> emeraldColors.incomeText
                    MovementType.TRANSFER -> emeraldColors.primaryDeep
                }, modifier = Modifier.size(24.dp))
            }
        }
    }

    // Full-screen page: Back and the close button return to the history; the void confirmation is
    // shown over this page, so cancelling it lands here again.
    KipuFullScreenPage(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("movement_detail_sheet"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_close_movement_detail"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.history_detail_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Detalle del movimiento",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Box {
                IconButton(
                    onClick = { showOverflow = true },
                    modifier = Modifier.size(48.dp).testTag("detail_overflow"),
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Más acciones")
                }
                DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                    if (canRegisterRecurrence) {
                        DropdownMenuItem(
                            text = { Text("Registrar pago recurrente") },
                            leadingIcon = { Icon(Icons.Rounded.Repeat, contentDescription = null) },
                            onClick = { showOverflow = false; onRegisterRecurrence() },
                            modifier = Modifier.testTag("detail_register_recurrence"),
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (showRevisions) "Ocultar historial" else "Ver historial (${revisions.size})") },
                        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        onClick = { showOverflow = false; showRevisions = !showRevisions },
                        modifier = Modifier.testTag("detail_toggle_history"),
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            com.kipu.app.ui.component.EntitySyncNotice(com.kipu.app.core.sync.SyncModule.MOVEMENT, tx.id)
            // === 1. HERO CARD PRINCIPAL ===
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = emeraldColors.surfaceCard),
                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Merchant Header with badges
                    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
                    val badgesContent = @Composable {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Type pill
                            Surface(
                                shape = CircleShape,
                                color = if (voided) emeraldColors.pillTrack else when (tx.type) {
                                    MovementType.EXPENSE -> emeraldColors.expenseBg
                                    MovementType.INCOME -> emeraldColors.incomeBg
                                    MovementType.TRANSFER -> emeraldColors.transferBg
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (voided) emeraldColors.borderSubtle else when (tx.type) {
                                        MovementType.EXPENSE -> emeraldColors.expenseBorder
                                        MovementType.INCOME -> emeraldColors.incomeBorder
                                        MovementType.TRANSFER -> emeraldColors.transferBorder
                                    }
                                ),
                            ) {
                                Text(
                                    text = if (voided) "Anulado" else typeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (voided) emeraldColors.secondaryMuted else when (tx.type) {
                                        MovementType.EXPENSE -> emeraldColors.expenseText
                                        MovementType.INCOME -> emeraldColors.incomeText
                                        MovementType.TRANSFER -> emeraldColors.primaryDeep
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }

                            // Verified badge
                            if (!voided) {
                                val isSynced = tx.syncStatus == MovementSyncStatus.SYNCED
                                val badgeBg = when {
                                    pending -> emeraldColors.warningBg
                                    isSynced -> emeraldColors.incomeBg
                                    correctionRejected -> MaterialTheme.colorScheme.errorContainer
                                    else -> emeraldColors.expenseBg
                                }
                                val badgeBorder = when {
                                    pending -> emeraldColors.warningBorder
                                    isSynced -> emeraldColors.incomeBorder
                                    correctionRejected -> MaterialTheme.colorScheme.error
                                    else -> emeraldColors.expenseBorder
                                }
                                val badgeTint = when {
                                    pending -> emeraldColors.warningText
                                    isSynced -> emeraldColors.incomeText
                                    correctionRejected -> MaterialTheme.colorScheme.onErrorContainer
                                    else -> emeraldColors.expenseText
                                }
                                val badgeIcon = when {
                                    pending -> Icons.Rounded.Sync
                                    isSynced -> Icons.Rounded.CheckCircle
                                    else -> Icons.Rounded.Cancel
                                }
                                val badgeText = when {
                                    terminalError -> "No sincronizado"
                                    pending -> "Pendiente de sincronizar"
                                    correctionRejected -> "Corrección no aplicada"
                                    isSynced -> "Sincronizado"
                                    tx.syncStatus == MovementSyncStatus.CONFLICT -> "Conflicto de sincronización"
                                    else -> "No se pudo sincronizar"
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = badgeBg,
                                    border = BorderStroke(1.dp, badgeBorder),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = badgeIcon,
                                            contentDescription = null,
                                            tint = badgeTint,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = badgeTint,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isLargeFont) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                headerAvatar()
                                Column(modifier = Modifier.weight(1f)) {
                                    if (debtSettlement || !item.merchantName.isNullOrBlank() || tx.type == MovementType.TRANSFER) Text(
                                        text = if (debtSettlement) "OPERACIÓN DE DEUDA" else if (tx.type == MovementType.EXPENSE) "COMERCIO" else if (tx.type == MovementType.INCOME) "ORIGEN" else "OPERACIÓN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = emeraldColors.secondaryMuted,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = merchantDisplay,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.padding(start = 56.dp),
                            ) {
                                badgesContent()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                headerAvatar()
                                Column {
                                    if (debtSettlement || !item.merchantName.isNullOrBlank() || tx.type == MovementType.TRANSFER) Text(
                                        text = if (debtSettlement) "OPERACIÓN DE DEUDA" else if (tx.type == MovementType.EXPENSE) "COMERCIO" else if (tx.type == MovementType.INCOME) "ORIGEN" else "OPERACIÓN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = emeraldColors.secondaryMuted,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = merchantDisplay,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            badgesContent()
                        }
                    }


                    if (correctionRejected && !pending && !terminalError) {
                        val isMasked = LocalBalanceMasked.current
                        val retainedAmount = formatMoneyTextDisplay(
                            amount = formatMinorUnits(tx.amountMinor),
                            currencySymbol = currencySymbol,
                            isMasked = isMasked,
                        )
                        Text(
                            text = "No se pudo aplicar la corrección. Se mantiene $retainedAmount.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .testTag("detail_correction_rejected")
                                .semantics {
                                    if (isMasked) {
                                        contentDescription = "No se pudo aplicar la corrección. Se mantiene monto oculto."
                                    }
                                },
                        )
                    }

                    // Monto Hero
                    Column {
                        MoneyText(
                            amount = "$amountPrefix${formatMinorUnits(tx.amountMinor)}",
                            currencySymbol = currencySymbol,
                            color = amountColor,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            modifier = Modifier.testTag("detail_amount"),
                        )
                        if (tx.type == MovementType.TRANSFER) {
                            Text(
                                text = "Movimiento interno · Sin impacto en balance neto",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                        // Imported from an old card statement: kept for history, outside balances and debt.
                        if (tx.statementHistorical) {
                            Row(
                                modifier = Modifier.padding(top = 6.dp).testTag("detail_statement_historical"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                com.kipu.app.feature.statements.presentation.StatementToneChip("Histórico", "blue")
                                Text(
                                    text = "No cambió tu saldo ni tu deuda.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = emeraldColors.secondaryMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        tx.paymentChannel?.let { channel ->
                            Text(
                                text = "Pagado con ${if (channel == "YAPE") "Yape" else "Plin"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = emeraldColors.secondaryMuted,
                            )
                        }
                    }

                    // Notice if VOIDED
                    if (voided) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = emeraldColors.expenseBg,
                            border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = emeraldColors.expenseText,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Este movimiento fue anulado. El saldo fue restituido a la cuenta de origen y no afecta el balance contable actual.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = emeraldColors.expenseText,
                                )
                            }
                        }
                    }
                }
            }

                // Comprobante banner si es Gasto o si tiene archivo
                if (tx.type == MovementType.EXPENSE || receiptAttached) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (receiptAttached) emeraldColors.primaryDeep else emeraldColors.secondaryMuted,
                                    modifier = Modifier.size(24.dp),
                                )
                                Column {
                                    Text(
                                        text = if (receiptAttached) "Comprobante_Adjunto.pdf" else "Comprobante",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (receiptAttached) "Archivo PDF · Guardado en este dispositivo" else "Sin adjunto",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = emeraldColors.secondaryMuted,
                                    )
                                }
                            }

                            if (receiptAttached) {
                                TextButton(
                                    onClick = onOpenReceipt,
                                    modifier = Modifier.testTag("btn_open_movement_receipt"),
                                ) {
                                    Text("Abrir", color = emeraldColors.primaryDeep, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                TextButton(
                                    onClick = onAttachReceipt,
                                    modifier = Modifier.testTag("btn_attach_movement_receipt"),
                                ) {
                                    Text("Adjuntar", color = emeraldColors.primaryDeep, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

            // === 2. DETALLES FINANCIEROS AGRUPADOS (M3 CONTAINER) ===
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = emeraldColors.surfaceCard),
                border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    if (tx.type == MovementType.TRANSFER) {
                        DetailRow(
                            icon = Icons.Rounded.AccountBalance,
                            label = "Cuenta de origen",
                            value = item.sourceAccountAlias ?: "Origen",
                            iconColor = emeraldColors.secondaryMuted,
                        )
                        HorizontalDivider(color = emeraldColors.borderSubtle, thickness = 0.8.dp)
                        DetailRow(
                            icon = Icons.Rounded.AccountBalance,
                            label = "Cuenta de destino",
                            value = item.destinationAccountAlias ?: "Destino",
                            iconColor = emeraldColors.secondaryMuted,
                        )
                    } else if (item.cardAlias != null) {
                        DetailRow(
                            icon = Icons.Rounded.CreditCard,
                            label = "Tarjeta utilizada",
                            value = item.cardAlias,
                            iconColor = emeraldColors.secondaryMuted,
                        )
                    } else {
                        DetailRow(
                            icon = Icons.Rounded.AccountBalance,
                            label = if (tx.type == MovementType.INCOME) "Cuenta de destino" else "Cuenta de origen",
                            value = item.sourceAccountAlias ?: item.destinationAccountAlias ?: "Cuenta registrada",
                            iconColor = emeraldColors.secondaryMuted,
                        )
                    }

                    item.categoryName?.let { cat ->
                        HorizontalDivider(color = emeraldColors.borderSubtle, thickness = 0.8.dp)
                        DetailRow(
                            icon = Icons.Rounded.LocalOffer,
                            label = "Categoría",
                            value = cat,
                            iconColor = emeraldColors.primaryDeep,
                        )
                    }

                    HorizontalDivider(color = emeraldColors.borderSubtle, thickness = 0.8.dp)
                    DetailRow(
                        icon = Icons.Rounded.Schedule,
                        label = "Fecha y hora",
                        value = formatInstant(tx.occurredAt),
                        iconColor = emeraldColors.secondaryMuted,
                    )

                    HorizontalDivider(color = emeraldColors.borderSubtle, thickness = 0.8.dp)
                    DetailRow(
                        icon = Icons.Rounded.Payment,
                        label = "Método de registro",
                        value = when {
                            tx.captureSource.isPhraseEntry -> movementSourceLabel(tx.captureSource)
                            item.cardAlias != null -> "Tarjeta · ${item.cardAlias}"
                            tx.type == MovementType.TRANSFER -> "Transferencia de fondos"
                            else -> tx.captureSource.label
                        },
                        iconColor = emeraldColors.secondaryMuted,
                    )

                    if (lineItems.isNotEmpty()) {
                        MovementLineItemsTable(lineItems, tx.currency, initiallyExpanded = false)
                    }

                    tx.note?.takeIf(String::isNotBlank)?.let { noteText ->
                        HorizontalDivider(color = emeraldColors.borderSubtle, thickness = 0.8.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Notes,
                                    contentDescription = null,
                                    tint = emeraldColors.secondaryMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Notas",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = emeraldColors.secondaryMuted,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 30.dp),
                            ) {
                                Text(
                                    text = noteText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }

            // === 3. TRAZABILIDAD Y AUDITORÍA (abierta desde el menú ⋮) ===
            AnimatedVisibility(
                visible = showRevisions,
                enter = if (reducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (reducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("detail_revision_history"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Historial de revisiones",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.semantics { heading() },
                    )
                    when {
                        loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(24.dp))
                        error -> Text("Error cargando revisiones", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        revisions.isEmpty() -> Text("Sin modificaciones posteriores.", style = MaterialTheme.typography.bodySmall, color = emeraldColors.secondaryMuted)
                        else -> revisions.forEach { rev ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "Revisión ${rev.revision} · ${if (rev.operation == "CORRECTION_REJECTED") "Corrección no aplicada" else mapRevisionOperation(rev.operation)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Text(
                                        text = formatInstant(rev.createdAt),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = emeraldColors.secondaryMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // === 4. BOTONES DE ACCIÓN INFERIORES ===
            if (!voided && tx.type == MovementType.EXPENSE && canRegisterRefund && refundRemainingMinor > 0L) {
                OutlinedButton(
                    onClick = onRegisterRefund,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("detail_register_refund"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Registrar reembolso", fontWeight = FontWeight.Bold)
                }
            }
            if (!voided && tx.operationKind.equals("REFUND", ignoreCase = true) && !refundRejectionReason.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = emeraldColors.expenseBg,
                    border = BorderStroke(1.dp, emeraldColors.expenseBorder),
                    modifier = Modifier.fillMaxWidth().testTag("refund_rejection_notice"),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(refundRejectionReason, color = emeraldColors.expenseText, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(
                            onClick = { confirmRejectedRefundVoid = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("detail_void_rejected_refund"),
                            border = BorderStroke(1.dp, emeraldColors.expenseText),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = emeraldColors.expenseText),
                        ) { Text("Anular reembolso rechazado") }
                    }
                }
            }
            if (recurrenceName != null) {
                TextButton(onClick = onOpenRecurrence, modifier = Modifier.fillMaxWidth()) {
                    Text("Parte de: $recurrenceName")
                }
            }
            // System-generated movements (debt disbursements, card payments, goal funding, openings)
            // cannot be edited or voided here: say why and open the place that manages them.
            val generatedOrigin = if (voided) null else generatedMovementOrigin(item)
            if (generatedOrigin != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = emeraldColors.surfaceCard,
                    border = BorderStroke(1.dp, emeraldColors.borderSubtle),
                    modifier = Modifier.fillMaxWidth().testTag("detail_generated_origin"),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = emeraldColors.primaryDeep,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = generatedOrigin.explanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        val link = generatedOrigin.link
                        if (link != null && generatedOrigin.actionLabel != null && onOpenGeneratedOrigin != null) {
                            OutlinedButton(
                                onClick = { onOpenGeneratedOrigin(link) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .testTag("detail_open_generated_origin"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, emeraldColors.primaryDeep),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = emeraldColors.primaryDeep),
                            ) {
                                Text(generatedOrigin.actionLabel, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            if (!voided && item.voidBlockCode != null) {
                Text(movementVoidError(item.voidBlockCode), style = MaterialTheme.typography.bodyMedium)
            }
            if (!voided && canVoidMovement(item)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onVoid,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("detail_void"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = emeraldColors.expenseText,
                        ),
                        border = BorderStroke(1.dp, emeraldColors.expenseText),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Anular",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    Button(
                        onClick = onEdit,
                        enabled = (!specialized || cardPurchase) && !cardPurchaseAwaitingSync,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("detail_edit"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = emeraldColors.primaryDeep,
                            contentColor = emeraldColors.onPrimaryDeep,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (correctionRejected) "Revisar cambios" else "Editar",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
                if ((specialized && !cardPurchase) || cardPurchaseAwaitingSync) {
                    Text(
                        text = when {
                            cardPurchaseAwaitingSync -> "Podrás editar la compra cuando termine de sincronizarse."
                            debtSettlement -> "Este movimiento pertenece a una deuda: corrígelo desde la deuda o anúlalo aquí."
                            else -> "Este movimiento tiene cuotas o una tarjeta asociada: se corrige desde su gestión específica."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = emeraldColors.secondaryMuted,
                        modifier = Modifier.fillMaxWidth().testTag("detail_edit_unavailable_reason"),
                    )
                }
            } else if (voided) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = emeraldColors.primaryDeep),
                ) {
                    Text("Cerrar detalle", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (confirmRejectedRefundVoid) {
        AlertDialog(
            onDismissRequest = { confirmRejectedRefundVoid = false },
            title = { Text("Anular el reembolso rechazado") },
            text = { Text("Se revertirá solo este reembolso. La compra original y su fecha permanecerán intactas.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRejectedRefundVoid = false
                    onVoidRejectedRefund()
                }) { Text("Anular reembolso") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRejectedRefundVoid = false }) { Text("Conservar") }
            },
        )
    }
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    iconColor: Color,
) {
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    if (isLargeFont) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(start = 30.dp),
            )
        }
    } else {
        // The label keeps its natural width (labels are short) and the value takes the rest, wrapping
        // onto a second line when long. Measuring the value first squeezed the label to one letter per line.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.End,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun mapRevisionOperation(operation: String): String = when (operation.uppercase(Locale.ROOT)) {
    "VOID", "VOID_TRANSACTION", "LOCAL_REJECTION_VOID" -> "Anulación"
    "REVISE", "REVISE_TRANSACTION" -> "Corrección"
    "REGISTER", "REGISTER_TRANSACTION", "CREATE", "MIGRATION_BASELINE" -> "Registro inicial"
    else -> "Registro conservado"
}
