package com.kipu.app.feature.notifications.presentation

import com.kipu.app.feature.assistant.presentation.maskAssistantAmounts
import com.kipu.app.feature.notifications.data.FinancialAlertSystemNotifier
import com.kipu.app.ui.component.LocalBalanceMasked
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PieChart
import com.kipu.app.ui.component.FilterOption
import com.kipu.app.ui.component.OptionFilterButton
import com.kipu.app.ui.component.OptionFilterSheet
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kipu.app.feature.notifications.domain.AppNotification
import com.kipu.app.feature.notifications.domain.NotificationCategory
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NotificationCenterScreen(
    state: NotificationsUiState,
    unreadCount: Int,
    onFilterSelected: (NotificationFilter) -> Unit,
    onMarkAllRead: () -> Unit,
    onMarkRead: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenNotification: (AppNotification) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissRead: () -> Unit = {},
    now: Instant? = null,
    reducedMotion: Boolean? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onUndoDismissal: (String) -> Unit = {},
    onCommitDismissal: (String) -> Unit = {},
    onCommitPendingDismissals: () -> Unit = {},
    onRefresh: () -> Unit = {},
) {
    val disableMotion = reducedMotion ?: rememberReducedMotionEnabled()
    CommitNotificationDismissalsOnExit(onCommitPendingDismissals)
    LaunchedEffect(state.activeUserId) {
        if (state.activeUserId != null) onRefresh()
    }
    val pendingDismissal = state.pendingDismissal
    LaunchedEffect(state.activeUserId, pendingDismissal?.token) {
        if (pendingDismissal == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "Notificación eliminada", actionLabel = "Deshacer", withDismissAction = true,
            // The shared queue owns the five-second lifetime, including across screen recreation.
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) onUndoDismissal(pendingDismissal.token)
        else onCommitDismissal(pendingDismissal.token)
    }
    val colors = rememberCalmEmeraldColors()
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val readVisibleCount = state.visibleNotifications.count { it.isRead }
    var confirmDismissRead by rememberSaveable { mutableStateOf(false) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    val referenceNow = now ?: remember(state.visibleNotifications) { Instant.now() }
    if (showFilterSheet) {
        NotificationFilterSheet(
            selected = state.selectedFilter,
            onSelect = { filter ->
                showFilterSheet = false
                onFilterSelected(filter)
            },
            onDismiss = { showFilterSheet = false },
        )
    }
    if (confirmDismissRead && readVisibleCount > 0) {
        DismissReadDialog(
            readCount = readVisibleCount,
            onConfirm = {
                confirmDismissRead = false
                onDismissRead()
            },
            onCancel = { confirmDismissRead = false },
        )
    }
    AnimatedVisibility(
        visible = true,
        enter = if (disableMotion) EnterTransition.None else slideInVertically { -it / 12 } + fadeIn(),
        modifier = modifier.fillMaxSize(),
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Surface(color = colors.surfaceCard, contentColor = colors.primaryText) {
                    Column(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                            }
                            Text(
                                "Notificaciones",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (!largeText) {
                                HeaderActions(
                                    showMarkAllRead = unreadCount > 0,
                                    showDismissRead = readVisibleCount > 0,
                                    onMarkAllRead = onMarkAllRead,
                                    onDismissRead = { confirmDismissRead = true },
                                )
                            }
                        }
                        if (largeText && (unreadCount > 0 || readVisibleCount > 0)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                HeaderActions(
                                    showMarkAllRead = unreadCount > 0,
                                    showDismissRead = readVisibleCount > 0,
                                    onMarkAllRead = onMarkAllRead,
                                    onDismissRead = { confirmDismissRead = true },
                                )
                            }
                        }
                    }
                }
            },
            containerColor = colors.background,
        ) { insets ->
            Column(
                modifier = Modifier.fillMaxSize().padding(insets),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    NotificationFilterButton(
                        selected = state.selectedFilter,
                        onClick = { showFilterSheet = true },
                    )
                    TextButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        Text(if (state.isRefreshing) "Actualizando…" else "Actualizar")
                    }
                }
                if (state.isRefreshing) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Actualizando notificaciones" },
                    )
                }
                state.errorMessage?.let { message ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("notification-error"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                            Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
                            TextButton(onClick = onRefresh, enabled = !state.isRefreshing) { Text("Reintentar") }
                        }
                    }
                }

                when {
                    state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    else -> {
                        Box(Modifier.fillMaxSize()) {
                            if (state.visibleNotifications.isEmpty() && (state.errorMessage == null || state.notifications.isNotEmpty())) {
                                val message = if (state.notifications.isEmpty()) state.emptyMessage else "No hay avisos en esta categoría."
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(32.dp).testTag("notification-empty"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsNone,
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(message, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().testTag("notification-list"),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(state.visibleNotifications, key = { it.id }) { notification ->
                                    // animateItem also fades the row out when it is dismissed.
                                    val rowModifier = if (disableMotion) Modifier else Modifier.animateItem()
                                    SwipeableNotificationRow(
                                        notification = notification,
                                        now = referenceNow,
                                        largeText = largeText,
                                        reducedMotion = disableMotion,
                                        modifier = rowModifier,
                                        onOpen = { onOpenNotification(notification) },
                                        onMarkRead = { onMarkRead(notification.id) },
                                        onDismiss = { onDismiss(notification.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderActions(
    showMarkAllRead: Boolean,
    showDismissRead: Boolean,
    onMarkAllRead: () -> Unit,
    onDismissRead: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    if (showMarkAllRead) {
        TextButton(onClick = onMarkAllRead, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Marcar todas como leídas", color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
        }
    }
    if (showDismissRead) {
        IconButton(onClick = onDismissRead, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.DeleteSweep, contentDescription = "Borrar leídas", tint = colors.secondaryMuted)
        }
    }
}

@Composable
private fun notificationFilterOptions(): List<FilterOption<NotificationFilter>> {
    val colors = rememberCalmEmeraldColors()
    return NotificationFilter.entries.map { filter ->
        val (icon, tint) = when (filter) {
            NotificationFilter.ALL -> Icons.Default.NotificationsNone to colors.primaryDeep
            NotificationFilter.BUDGETS -> Icons.Default.PieChart to colors.warningText
            NotificationFilter.GOALS -> Icons.Default.Flag to colors.incomeText
            NotificationFilter.ALERTS -> Icons.Default.WarningAmber to colors.expenseText
            NotificationFilter.REMINDERS -> Icons.Default.Schedule to colors.warningText
        }
        FilterOption(filter, filter.label, icon, tint, "notification-filter-${filter.name.lowercase()}")
    }
}

@Composable
private fun NotificationFilterButton(selected: NotificationFilter, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val option = notificationFilterOptions().first { it.value == selected }
    OptionFilterButton(
        label = selected.label,
        active = selected != NotificationFilter.ALL,
        description = "Filtrar notificaciones: ${selected.label}",
        icon = if (selected == NotificationFilter.ALL) Icons.Default.FilterList else option.icon,
        onClick = onClick,
        modifier = modifier.testTag("notification-filter-button"),
    )
}

@Composable
private fun NotificationFilterSheet(selected: NotificationFilter, onSelect: (NotificationFilter) -> Unit, onDismiss: () -> Unit) {
    OptionFilterSheet("Filtrar notificaciones", notificationFilterOptions(), selected, onSelect, onDismiss)
}

@Composable
private fun DismissReadDialog(
    readCount: Int,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val noun = if (readCount == 1) "1 notificación leída" else "$readCount notificaciones leídas"
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = colors.surfaceCard,
        title = { Text("¿Borrar leídas?", color = colors.primaryText, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "Se eliminarán $noun de esta vista. Las no leídas se mantienen.",
                color = colors.secondaryMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Borrar", color = colors.expenseText, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableNotificationRow(
    notification: AppNotification,
    now: Instant,
    largeText: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onMarkRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    // Gesture state is deliberately not saveable: undo must reinsert a settled card, not a swiped one.
    val dismissState = remember(notification.id) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { distance -> distance * NOTIFICATION_SWIPE_THRESHOLD }
    }
    var rowWidth by remember(notification.id) { mutableIntStateOf(0) }
    val reachedThreshold = rowWidth > 0 && dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart &&
        abs(dismissState.requireOffset()) >= rowWidth * NOTIFICATION_SWIPE_THRESHOLD
    val background by animateColorAsState(
        targetValue = if (reachedThreshold) colors.expenseText else colors.expenseBg,
        animationSpec = if (reducedMotion) snap() else tween(NOTIFICATION_DISMISS_MILLIS), label = "notification-delete-background",
    )
    SwipeToDismissBox(
        state = dismissState, modifier = modifier.onSizeChanged { rowWidth = it.width }.clip(RoundedCornerShape(16.dp))
            .testTag("notification-swipe-${notification.id}"),
        enableDismissFromStartToEnd = false, enableDismissFromEndToStart = true,
        onDismiss = { direction -> if (direction == SwipeToDismissBoxValue.EndToStart) onDismiss() },
        backgroundContent = {
            Row(Modifier.fillMaxSize().background(background).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                val foreground = if (reachedThreshold) colors.surfaceCard else colors.expenseText
                val iconScale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (reachedThreshold && !reducedMotion) 1.2f else 1f,
                    animationSpec = if (reducedMotion) snap() else androidx.compose.animation.core.spring(dampingRatio = 0.5f),
                    label = "notification-delete-icon",
                )
                Icon(Icons.Default.Delete, contentDescription = null, tint = foreground,
                    modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                Text("Eliminar", Modifier.padding(start = 8.dp), color = foreground, fontWeight = FontWeight.SemiBold)
            }
        },
    ) {
        NotificationRow(notification, now, largeText, onOpen = onOpen, onMarkRead = onMarkRead, onDismiss = onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationRow(
    notification: AppNotification,
    now: Instant,
    largeText: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onMarkRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    val masked = LocalBalanceMasked.current && FinancialAlertSystemNotifier.isFinancialAlert(notification.notificationType)
    val title = maskAssistantAmounts(notification.title, masked)
    val body = maskAssistantAmounts(notification.body, masked)
    val colors = rememberCalmEmeraldColors()
    // Budget payload thresholdBps records a crossed threshold, not current consumption.
    // Keep budget alerts cautionary rather than claiming every threshold means overspending.
    val eventType = notification.notificationType.trim().uppercase(Locale.ROOT)
    val (accent, iconBackground, iconTint) = when (eventType) {
        "CREDIT_THRESHOLD", "CREDIT_UTILIZATION_THRESHOLD_CROSSED" ->
            Triple(colors.expenseCoral, colors.expenseBg, colors.expenseText)
        "BUDGET_ALERT", "BILLING_DUE" -> Triple(colors.warningAmber, colors.warningBg, colors.warningText)
        "GOAL_REACHED" -> Triple(colors.incomeEmerald, colors.incomeBg, colors.incomeText)
        else -> Triple(colors.primaryDeep, colors.pillTrack, colors.primaryDeep)
    }
    val eventIcon = when (eventType) {
        "CAPTURE_REVIEW" -> Icons.Default.NotificationsNone
        "BILLING_DUE" -> Icons.Default.Schedule
        "GOAL_REACHED" -> Icons.Default.Flag
        "BUDGET_ALERT" -> Icons.Default.PieChart
        "CREDIT_THRESHOLD", "CREDIT_UTILIZATION_THRESHOLD_CROSSED" -> Icons.Default.WarningAmber
        else -> Icons.Default.Info
    }
    val timestampFormatter = remember {
        com.kipu.app.ui.component.kipuDateFormatter("d MMM · HH:mm")
            .withZone(ZoneId.systemDefault())
    }
    val kindLabel = if (notification.category == NotificationCategory.REMINDER) {
        "Recordatorio"
    } else {
        "Alerta"
    }
    val readLabel = if (notification.isRead) "Leído" else "No leído"
    val dueDateLabel = notification.expectedDueDateLabel()
    val receivedAt = timestampFormatter.format(notification.createdAt)
    val receivedRelative = relativeReceivedLabel(notification.createdAt, now)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag("notification-row-${notification.id}")
            .clickable(onClick = onOpen)
            .semantics {
                customActions = listOf(CustomAccessibilityAction("Eliminar notificación") { onDismiss(); true })
                contentDescription = listOfNotNull(
                    title,
                    kindLabel,
                    dueDateLabel,
                    body,
                    readLabel,
                    "Recibido $receivedAt",
                ).joinToString(", ")
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = colors.surfaceCard,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .drawBehind {
                    val railWidth = 4.dp.toPx()
                    val railX = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - railWidth
                    drawRect(accent, topLeft = Offset(railX, 0f), size = Size(railWidth, size.height))
                }
                .padding(start = 14.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(eventIcon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (notification.isRead) FontWeight.SemiBold else FontWeight.Bold,
                    color = colors.primaryText,
                )
                // The full body stays in the row semantics; large text never truncates.
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondaryMuted,
                    maxLines = if (largeText) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                dueDateLabel?.let { dueDate ->
                    Text(dueDate, style = MaterialTheme.typography.labelMedium, color = colors.primaryDeep)
                }
                FlowRow(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!notification.isRead) {
                        Spacer(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.primaryDeep, CircleShape)
                                .semantics { contentDescription = "Aviso sin leer" },
                        )
                    }
                    Text(receivedRelative, style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
                    Text("·", style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
                    Text(kindLabel, style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
                }
            }
            // Unread notices are marked read first; only read notices expose the delete X.
            if (notification.isRead) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Eliminar notificación" },
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        tint = colors.secondaryMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = onMarkRead,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Marcar leído: $title" },
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = colors.primaryDeep,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
