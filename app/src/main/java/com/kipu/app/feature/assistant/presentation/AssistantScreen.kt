package com.kipu.app.feature.assistant.presentation

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.ui.draw.alpha
import com.kipu.app.feature.assistant.data.FollowUpField

import android.content.res.Configuration
import kotlinx.coroutines.flow.first

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringArrayResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.AssistantConversation
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantQuota
import com.kipu.app.feature.assistant.domain.AssistantError
import com.kipu.app.feature.assistant.domain.AssistantProgress
import com.kipu.app.feature.assistant.domain.AssistantSuggestion
import com.kipu.app.feature.assistant.domain.proposalId
import com.kipu.app.feature.movements.presentation.VoiceMovementSheet
import com.kipu.app.feature.notifications.presentation.relativeReceivedLabel
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.rememberNetworkOffline
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Without AI consent the empty chat leads with the consent card instead of a notice under the composer. */
internal fun assistantNeedsConsent(blocker: AssistantError?): Boolean = blocker == AssistantError.CONSENT

internal fun assistantCanSend(blocker: AssistantError?, merchantAnswer: Boolean, sending: Boolean): Boolean =
    !sending && (blocker == null || merchantAnswer && blocker != AssistantError.OFFLINE)

/** States in which the chat stays readable but cannot send (offline is read live from the network). */
private val BLOCKING = setOf(
    AssistantError.CONSENT, AssistantError.QUOTA, AssistantError.DAILY_LIMIT, AssistantError.DISABLED, AssistantError.SIGN_IN,
)

@Composable
internal fun AssistantRoute(
    onNavigateBack: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenPlans: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
    pickReceipt: Boolean = false,
    onPickerHandled: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val question = viewModel.noticeQuestion.orEmpty()
        mutableStateOf(TextFieldValue(question, TextRange(question.length)))
    }
    val inputFocus = remember { FocusRequester() }
    val offline = rememberNetworkOffline()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AssistantEvent.Navigate -> onOpenRoute(event.route)
                is AssistantEvent.PrefillInput -> {
                    val text = event.text.trimEnd() + " "
                    input = TextFieldValue(text, TextRange(text.length))
                    runCatching { inputFocus.requestFocus() }
                }
            }
        }
    }
    // Consent or a plan purchase happen on other screens; re-read availability on return and reconnection.
    LifecycleResumeEffect(offline) {
        if (!offline) viewModel.refreshQuota()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.error) {
        if (state.error in BLOCKING) viewModel.refreshQuota()
    }

    val blocker = if (offline) AssistantError.OFFLINE else state.availabilityError?.takeIf { it in BLOCKING }
    val receiptDraft by viewModel.receiptDraft.collectAsStateWithLifecycle()
    val hasReceipt = receiptDraft.attachments.isNotEmpty()
    AssistantScreen(
        state = state,
        input = input,
        onInput = { input = it },
        inputFocus = inputFocus,
        blocker = blocker,
        hasReceipt = hasReceipt,
        preparingReceipt = receiptDraft.preparing,
        receiptError = receiptDraft.errorRes,
        receiptStrip = {
            ReceiptAttachmentStrip(
                receiptDraft.attachments, !state.sending && !receiptDraft.preparing,
                viewModel::removeReceiptAttachment,
            )
        },
        attachment = {
            key(state.conversationId) {
                AssistantReceiptAttachment(
                    pickFromGallery = pickReceipt && state.historyReady,
                    onPickerHandled = onPickerHandled,
                    enabled = blocker == null && !state.sending && !receiptDraft.preparing,
                    onPick = viewModel::addReceiptAttachments,
                    onError = viewModel::receiptError,
                )
            }
        },
        onSend = {
            val text = input.text
            val merchantAnswer = !hasReceipt && state.activeFollowUp?.second?.field == FollowUpField.MERCHANT
            if ((hasReceipt || text.isNotBlank()) && assistantCanSend(blocker, merchantAnswer, state.sending) && !receiptDraft.preparing) {
                if (hasReceipt) viewModel.sendReceipt(text) else viewModel.sendText(text)
                // Keep the draft when validation rejected it, so nothing typed is lost.
                if (viewModel.state.value.sending) {
                    input = TextFieldValue()
                    // Leave room for the answer: the list then scrolls to the reply in progress.
                    keyboard?.hide()
                    focusManager.clearFocus()
                }
            }
        },
        onSuggestion = viewModel::useSuggestion,
        onFollowUp = {
            keyboard?.hide()
            focusManager.clearFocus()
            viewModel.sendText(it)
        },
        onRetry = viewModel::retry,
        onConfirm = viewModel::confirmAction,
        onEdit = viewModel::editAction,
        onSplit = viewModel::splitReceipt,
        onProposalAnswer = viewModel::answerProposal,
        onBudgetSuggestion = viewModel::proposeInsightBudget,
        onNewConversation = {
            viewModel.newConversation()
            input = TextFieldValue()
        },
        onOpenConversation = viewModel::openConversation,
        onDeleteConversation = viewModel::deleteConversation,
        onDeleteAll = viewModel::deleteAllConversations,
        onNavigateBack = onNavigateBack,
        onOpenRoute = viewModel::openDestination,
        onOpenPrivacy = onOpenPrivacy,
        onOpenPlans = onOpenPlans,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantScreen(
    state: AssistantUiState,
    input: TextFieldValue,
    onInput: (TextFieldValue) -> Unit,
    inputFocus: FocusRequester,
    blocker: AssistantError?,
    hasReceipt: Boolean,
    preparingReceipt: Boolean,
    receiptError: Int?,
    receiptStrip: @Composable () -> Unit,
    attachment: @Composable () -> Unit,
    onSend: () -> Unit,
    onSuggestion: (AssistantSuggestion) -> Unit,
    onFollowUp: (String) -> Unit,
    onRetry: () -> Unit,
    onConfirm: (AssistantProposalId) -> Unit,
    onEdit: (AssistantProposalId) -> Unit,
    onSplit: (AssistantProposalId) -> Unit,
    onProposalAnswer: (AssistantProposalId, String) -> Unit,
    onBudgetSuggestion: (AssistantProposalId, AssistantInsightBudget) -> Unit,
    onNewConversation: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onDeleteAll: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenPlans: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var dictating by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val reducedMotion = rememberReducedMotionEnabled()
    val showEmpty = state.messages.isEmpty() && state.conversationId == null && !state.sending
    val canInteract = blocker == null && !state.sending
    val merchantAnswer = !hasReceipt && state.activeFollowUp?.second?.field == FollowUpField.MERCHANT
    val last = state.messages.lastOrNull()
    val failedTurn = last?.role == AssistantRole.USER && last.status == AssistantMessageStatus.FAILED && !state.sending
    val failedReceipt = failedTurn && isReceiptMessage(last.text, stringResource(R.string.assistant_receipt_attached))
    val turnError = state.error?.takeIf { it != AssistantError.INVALID_MESSAGE && it !in BLOCKING }
    val showTurnError = failedTurn || (turnError != null && !state.sending)
    val lastKey = when {
        state.sending -> "progress"
        showTurnError -> "turn_error"
        else -> last?.id
    }
    val expectedItems = state.messages.size + if (state.sending || showTurnError) 1 else 0
    val receiptLabel = stringResource(R.string.assistant_receipt_attached)
    val readingReceipt = state.sending && state.messages.lastOrNull { it.role == AssistantRole.USER }
        ?.let { isReceiptMessage(it.text, receiptLabel) } == true
    // Replies that arrive while the screen is open slide in; history opened later appears as is.
    var settledIds by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(state.sending) {
        if (state.sending) settledIds = state.messages.mapTo(mutableSetOf()) { it.id }
    }
    LaunchedEffect(state.conversationId) {
        if (!state.sending) settledIds = null
    }
    var nearBottom by remember { mutableStateOf(true) }
    var previousSending by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.lastOrNull()
            item == null || !listState.canScrollForward ||
                (item.index == layout.totalItemsCount - 1 &&
                    item.offset + item.size <= layout.viewportEndOffset + (layout.viewportEndOffset - layout.viewportStartOffset) / 6)
        }.collect { nearBottom = it }
    }
    LaunchedEffect(state.conversationId, lastKey, expectedItems) {
        val sent = state.sending && !previousSending
        previousSending = state.sending
        if (lastKey != null && (sent || nearBottom)) {
            withFrameNanos {}
            snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it == expectedItems }
            val lastIndex = expectedItems - 1
            if (reducedMotion) listState.scrollToItem(lastIndex) else listState.animateScrollToItem(lastIndex)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding().testTag("assistant_screen"),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = colors.background,
        topBar = {
            AssistantHeader(
                canStartNew = state.messages.isNotEmpty() || state.conversationId != null,
                onBack = onNavigateBack,
                onHistory = { showHistory = true },
                onNew = onNewConversation,
            )
        },
        bottomBar = {
            Surface(color = colors.background) {
                Column(
                    Modifier.fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val consentCardShown = showEmpty && assistantNeedsConsent(blocker)
                    if (consentCardShown) {
                        Text(
                            stringResource(R.string.assistant_consent_composer_off),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                            modifier = Modifier.fillMaxWidth().testTag("assistant_consent_composer_off"),
                        )
                    } else {
                        blocker?.let { AvailabilityNotice(it, state.quota, onOpenPrivacy, onOpenPlans) }
                    }
                    if (blocker == null) QuotaHint(state.quota)
                    if (state.error == AssistantError.INVALID_MESSAGE) {
                        Text(
                            stringResource(AssistantError.INVALID_MESSAGE.messageRes), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    receiptStrip()
                    if (preparingReceipt) PendingReceiptChip()
                    if (receiptError != null) {
                        Text(
                            stringResource(receiptError),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    InputBar(
                        value = input,
                        onValueChange = onInput,
                        focus = inputFocus,
                        canSend = assistantCanSend(blocker, merchantAnswer, state.sending) && !preparingReceipt && (input.text.isNotBlank() || hasReceipt),
                        canDictate = !state.sending,
                        onSend = onSend,
                        onMic = { dictating = true },
                        attachment = attachment,
                        merchantAnswer = merchantAnswer,
                        inputEnabled = !assistantNeedsConsent(blocker),
                    )
                    Text(
                        stringResource(R.string.assistant_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        if (showEmpty) {
            EmptyConversation(
                suggestions = state.suggestions,
                enabled = canInteract,
                onSuggestion = onSuggestion,
                modifier = Modifier.padding(padding),
                consentCard = if (assistantNeedsConsent(blocker)) {
                    { AssistantConsentCard(onActivate = onOpenPrivacy) }
                } else {
                    null
                },
            )
        } else {
            val phrases = remember(state.messages) {
                var lastUser = ""
                state.messages.associate { message ->
                    if (message.role == AssistantRole.USER) lastUser = message.text
                    message.id to lastUser
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.messages, key = { it.id }, contentType = { it.role }) { message ->
                    if (message.role == AssistantRole.USER) {
                        UserBubble(message, isReceiptMessage(message.text, receiptLabel))
                    } else {
                        AssistantMessageView(
                            animateEntrance = !reducedMotion && settledIds?.contains(message.id) == false,
                            message = message,
                            proposals = state.proposals,
                            phrase = phrases[message.id].orEmpty(),
                            enabled = !state.sending,
                            followUpsEnabled = canInteract,
                            onOpenRoute = onOpenRoute,
                            onFollowUp = onFollowUp,
                            onConfirm = onConfirm,
                            onEdit = onEdit,
                            onSplit = onSplit,
                            activeFollowUp = state.activeFollowUp?.first,
                            onProposalAnswer = onProposalAnswer,
                            onBudgetSuggestion = onBudgetSuggestion,
                        )
                    }
                }
                if (state.sending) item(key = "progress") { ProgressRow(state.progress, readingReceipt, reducedMotion) }
                if (showTurnError) {
                    item(key = "turn_error") {
                        TurnError(
                            error = turnError,
                            canRetry = failedTurn && blocker == null && !failedReceipt,
                            canResume = state.canResumeTurn,
                            failedReceipt = failedReceipt && !hasReceipt,
                            onRetry = onRetry,
                        )
                    }
                }
            }
        }
    }

    if (dictating) {
        VoiceMovementSheet(
            onTranscript = { text, _ ->
                dictating = false
                val merged = listOf(input.text.trim(), text.trim()).filter(String::isNotEmpty).joinToString(" ")
                onInput(TextFieldValue(merged, TextRange(merged.length)))
                runCatching { inputFocus.requestFocus() }
            },
            onWrite = {
                dictating = false
                runCatching { inputFocus.requestFocus() }
            },
            onCancel = { dictating = false },
        )
    }

    if (showHistory) {
        HistorySheet(
            conversations = state.history,
            currentId = state.conversationId,
            onDismiss = { showHistory = false },
            onOpen = {
                showHistory = false
                onOpenConversation(it)
            },
            onNew = {
                showHistory = false
                onNewConversation()
            },
            onDelete = onDeleteConversation,
            onDeleteAll = onDeleteAll,
        )
    }
}

// ---------------------------------------------------------------- header and empty state

@Composable
private fun AssistantHeader(canStartNew: Boolean, onBack: () -> Unit, onHistory: () -> Unit, onNew: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(color = colors.background) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.assistant_back), tint = colors.primaryText)
                }
                AssistantLogoTile(size = 44.dp, logoSize = 34.dp)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        stringResource(R.string.assistant_name), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.assistant_role), style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onHistory, modifier = Modifier.size(48.dp).testTag("assistant_history")) {
                    Icon(Icons.Outlined.History, stringResource(R.string.assistant_history), tint = colors.primaryText)
                }
                IconButton(onClick = onNew, enabled = canStartNew, modifier = Modifier.size(48.dp).testTag("assistant_new")) {
                    Icon(
                        Icons.Outlined.Edit, stringResource(R.string.assistant_new_conversation),
                        tint = if (canStartNew) colors.primaryText else colors.secondaryMuted.copy(alpha = 0.5f),
                    )
                }
            }
            HorizontalDivider(color = colors.borderSubtle)
        }
    }
}

private fun suggestionIcon(key: String): ImageVector = when (key) {
    "wallet" -> Icons.Rounded.AccountBalanceWallet
    "pie_chart" -> Icons.Rounded.PieChart
    "calendar" -> Icons.Rounded.CalendarMonth
    "add" -> Icons.Rounded.Add
    "search" -> Icons.Rounded.Search
    "flag" -> Icons.Rounded.Flag
    "compare" -> Icons.AutoMirrored.Rounded.CompareArrows
    "savings" -> Icons.Rounded.Savings
    "repeat" -> Icons.Rounded.Autorenew
    else -> Icons.Rounded.BarChart
}

@Composable
private fun EmptyConversation(
    suggestions: List<AssistantSuggestion>,
    enabled: Boolean,
    onSuggestion: (AssistantSuggestion) -> Unit,
    modifier: Modifier = Modifier,
    consentCard: (@Composable () -> Unit)? = null,
) {
    val colors = rememberCalmEmeraldColors()
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!compact) AssistantLogoTile(size = 88.dp, logoSize = 68.dp, corner = 28.dp)
        Text(
            stringResource(R.string.assistant_empty_title),
            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, color = colors.primaryText, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.assistant_empty_subtitle), style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryMuted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(4.dp))
        consentCard?.invoke()
        suggestions.forEach { suggestion ->
            Surface(
                onClick = { onSuggestion(suggestion) },
                enabled = enabled,
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                // Visibly unavailable (not only untappable) while the chat cannot send.
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).alpha(if (enabled) 1f else 0.5f),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(44.dp).background(colors.incomeBg, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(suggestionIcon(suggestion.iconKey), contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(suggestion.titleRes), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                        Text(stringResource(suggestion.subtitleRes), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.secondaryMuted)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- messages

@Composable
private fun UserBubble(message: AssistantMessage, receipt: Boolean) {
    val colors = rememberCalmEmeraldColors()
    val text = assistantDisplayText(message.text)
    val description = stringResource(R.string.assistant_you_said, text)
    val receiptLabel = text.substringBefore(" · ")
    val available by produceState(emptyList(), message.attachments) {
        value = withContext(Dispatchers.IO) {
            message.attachments.withIndex().filter { it.value.isAvailable() }
        }
    }
    var selected by rememberSaveable(message.id) { mutableStateOf<Int?>(null) }
    val openPreview = stringResource(R.string.assistant_receipt_open_preview)
    val first = available.firstOrNull()
    val semantics = if (first == null) Modifier.clearAndSetSemantics { contentDescription = description }
    else Modifier.clickable(onClickLabel = openPreview) {
        if (first.value.isAvailable()) selected = first.index
        else selected = available.firstOrNull { it.value.isAvailable() }?.index
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
        Box(Modifier.fillMaxWidth(0.85f), contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                color = colors.primaryDeep,
                contentColor = colors.onPrimaryDeep,
                modifier = semantics,
            ) {
                if (receipt) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.size(40.dp).background(colors.onPrimaryDeep.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(22.dp))
                            }
                            Text(receiptLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        if (available.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                available.forEach { (index, attachment) ->
                                    key(attachment) {
                                        val label = stringResource(R.string.assistant_receipt_preview_number, index + 1)
                                        ReceiptAttachmentThumbnail(attachment, label,
                                            Modifier.size(40.dp).clickable(onClickLabel = label) {
                                                if (attachment.isAvailable()) selected = index
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        text.removePrefix(receiptLabel).removePrefix(" · ").takeIf(String::isNotBlank)?.let {
                            Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                    }
                } else {
                    Text(
                        text, style = MaterialTheme.typography.bodyLarge, color = colors.onPrimaryDeep,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
    val index = selected
    val attachment = index?.let(message.attachments::getOrNull)
    if (index != null && attachment != null) {
        ReceiptAttachmentPreview(attachment, index + 1) { selected = null }
    }
}

@Composable
private fun AssistantMessageView(
    animateEntrance: Boolean,
    message: AssistantMessage,
    proposals: Map<AssistantProposalId, AssistantProposalState>,
    phrase: String,
    enabled: Boolean,
    followUpsEnabled: Boolean,
    onOpenRoute: (String) -> Unit,
    onFollowUp: (String) -> Unit,
    onConfirm: (AssistantProposalId) -> Unit,
    onEdit: (AssistantProposalId) -> Unit,
    onSplit: (AssistantProposalId) -> Unit,
    activeFollowUp: AssistantProposalId?,
    onProposalAnswer: (AssistantProposalId, String) -> Unit,
    onBudgetSuggestion: (AssistantProposalId, AssistantInsightBudget) -> Unit,
) {
    // Saved per item, so a reply scrolled away and back does not animate twice.
    var entered by rememberSaveable(message.id) { mutableStateOf(!animateEntrance) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(if (entered) 1f else 0f, tween(320, easing = FastOutSlowInEasing), label = "reply")
    val lift = with(LocalDensity.current) { 12.dp.toPx() }
    Row(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * lift
        },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AssistantLogoTile(size = 36.dp, logoSize = 28.dp, corner = 18.dp)
        Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val blocks = message.blocks.ifEmpty {
                listOf(AssistantBlock.Text(message.text.ifBlank { stringResource(R.string.assistant_empty_reply) }))
            }
            blocks.forEachIndexed { index, block ->
                val id = AssistantProposalId(message.id, index)
                AssistantBlockView(
                    block = block,
                    proposalState = proposals[id],
                    phrase = phrase,
                    enabled = if (block is AssistantBlock.Suggestions) followUpsEnabled else enabled,
                    onOpenRoute = onOpenRoute,
                    onSuggestion = onFollowUp,
                    onConfirm = { onConfirm(id) },
                    onEdit = { onEdit(id) },
                    onSplit = { onSplit(id) },
                    canAnswer = enabled && activeFollowUp == id,
                    onProposalAnswer = { onProposalAnswer(id, it) },
                    budgetActions = { entry ->
                        val draftId = AssistantProposalId(entry.proposalId(message.id), 0)
                        InlineBudgetActions(
                            state = proposals[draftId],
                            enabled = enabled,
                            onPropose = { onBudgetSuggestion(id, entry) },
                            onEdit = { onEdit(draftId) },
                            onConfirm = { onConfirm(draftId) },
                            onView = { onOpenRoute("budgets/${draftId.messageId}") },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ProgressRow(progress: AssistantProgress, receipt: Boolean, reducedMotion: Boolean) {
    val colors = rememberCalmEmeraldColors()
    val phrases = stringArrayResource(
        when {
            receipt -> R.array.assistant_progress_receipt
            progress == AssistantProgress.QUERYING -> R.array.assistant_progress_querying
            progress == AssistantProgress.CONTINUING -> R.array.assistant_progress_continuing
            else -> R.array.assistant_progress_thinking
        },
    )
    var index by remember(phrases.first()) { mutableIntStateOf(0) }
    LaunchedEffect(phrases.first()) {
        while (phrases.size > 1) {
            delay(2_200)
            index = (index + 1) % phrases.size
        }
    }
    // A slow nod of the robot; still when the system asks for fewer animations.
    val bob = if (reducedMotion) 0f else {
        val transition = rememberInfiniteTransition(label = "thinking")
        val value by transition.animateFloat(
            initialValue = -1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bob",
        )
        value
    }
    val lift = with(LocalDensity.current) { 2.dp.toPx() }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistantLogoTile(
            size = 36.dp, logoSize = 28.dp, corner = 18.dp,
            modifier = Modifier.graphicsLayer { translationY = bob * lift },
        )
        Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceCard, border = BorderStroke(1.dp, colors.borderSubtle)) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.primaryDeep)
                AnimatedContent(
                    targetState = phrases[index % phrases.size],
                    transitionSpec = {
                        if (reducedMotion) EnterTransition.None togetherWith ExitTransition.None
                        else (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(160))
                    },
                    label = "thinking_text",
                ) { phrase ->
                    Text(phrase, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
                }
            }
        }
    }
}

/** Photo waiting in the composer, so the clip button's "remove" state has a visible subject. */
@Composable
private fun PendingReceiptChip() {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.incomeBg,
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(36.dp).background(colors.surfaceCard, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.primaryDeep)
            }
            Column {
                Text(
                    stringResource(R.string.assistant_receipt_preparing),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText,
                )
            }
        }
    }
}

@Composable
private fun TurnError(error: AssistantError?, canRetry: Boolean, canResume: Boolean, failedReceipt: Boolean, onRetry: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = scheme.error, modifier = Modifier.size(20.dp))
            val message = error?.let { stringResource(it.messageRes) }
            Text(
                if (failedReceipt) {
                    listOfNotNull(message, stringResource(R.string.assistant_receipt_reattach)).joinToString(" ")
                } else message ?: stringResource(R.string.assistant_not_sent),
                style = MaterialTheme.typography.bodyMedium, color = colors.primaryText,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            if (canRetry) {
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(if (canResume) R.string.assistant_resume_turn else R.string.assistant_new_attempt),
                        color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- input and availability

@Composable
private fun InputBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    focus: FocusRequester,
    canSend: Boolean,
    canDictate: Boolean,
    onSend: () -> Unit,
    onMic: () -> Unit,
    attachment: @Composable () -> Unit,
    merchantAnswer: Boolean,
    inputEnabled: Boolean = true,
) {
    val colors = rememberCalmEmeraldColors()
    val label = stringResource(R.string.assistant_input_label)
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.primaryText)
    val length = value.text.codePointCount(0, value.text.length)
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().alpha(if (inputEnabled) 1f else 0.5f),
    ) {
        Row(
            Modifier.padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = inputEnabled,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label }
                        .testTag("assistant_input"),
                    textStyle = style,
                    cursorBrush = SolidColor(colors.primaryDeep),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    decorationBox = { field ->
                        Box {
                            if (value.text.isEmpty()) {
                                Text(
                                    stringResource(if (merchantAnswer) R.string.assistant_follow_up_merchant_hint else R.string.assistant_input_hint),
                                    style = style, color = colors.secondaryMuted,
                                    modifier = Modifier.clearAndSetSemantics { },
                                )
                            }
                            field()
                        }
                    },
                )
                if (length > 1000) {
                    Text(
                        stringResource(R.string.assistant_char_count, length), style = MaterialTheme.typography.labelSmall,
                        color = if (length > 1200) MaterialTheme.colorScheme.error else colors.secondaryMuted,
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }
            attachment()
            IconButton(onClick = onMic, enabled = canDictate, modifier = Modifier.size(48.dp).testTag("assistant_mic")) {
                Icon(Icons.Rounded.Mic, stringResource(R.string.assistant_dictate), tint = colors.primaryDeep)
            }
            IconButton(onClick = onSend, enabled = canSend, modifier = Modifier.size(48.dp).testTag("assistant_send")) {
                Box(
                    Modifier.size(40.dp).background(
                        if (canSend) colors.primaryDeep else colors.pillTrack, CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ArrowUpward, stringResource(R.string.assistant_send),
                        tint = if (canSend) colors.onPrimaryDeep else colors.secondaryMuted, modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

private val resetFormat = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-PE"))

private fun resetLabel(quota: AssistantQuota?): String? =
    quota?.reset_on?.let { runCatching { resetFormat.format(LocalDate.parse(it.take(10))) }.getOrNull() }

@Composable
private fun QuotaHint(quota: AssistantQuota?) {
    if (quota == null || quota.limit <= 0) return
    val remaining = quota.remaining
    if (remaining > maxOf(3, quota.limit / 5)) return
    val colors = rememberCalmEmeraldColors()
    val reset = resetLabel(quota)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.size(16.dp))
        Text(
            listOfNotNull(
                pluralStringResource(R.plurals.assistant_quota_low, remaining, remaining),
                reset?.let { stringResource(R.string.assistant_quota_reset, it) },
            ).joinToString(" "),
            style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted,
        )
    }
}

/** First thing in an empty chat without AI consent: what is authorized and how to turn Camayoc on. */
@Composable
internal fun AssistantConsentCard(onActivate: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("assistant_consent_card"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.assistant_consent_card_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.primaryText,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.assistant_consent_card_body, stringResource(R.string.text_movement_ai_consent_title)),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryMuted,
            )
            Button(
                onClick = onActivate,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("assistant_consent_activate"),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
            ) { Text(stringResource(R.string.assistant_consent_card_action), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun AvailabilityNotice(error: AssistantError, quota: AssistantQuota?, onOpenPrivacy: () -> Unit, onOpenPlans: () -> Unit) {
    if (error == AssistantError.OFFLINE) {
        Text(stringResource(R.string.assistant_offline), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        return
    }
    val colors = rememberCalmEmeraldColors()
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = colors.warningBg,
        contentColor = colors.warningText,
        border = BorderStroke(1.dp, colors.warningBorder),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp).padding(top = 2.dp))
                Column(Modifier.weight(1f).padding(end = 6.dp, bottom = 6.dp)) {
                    Text(stringResource(error.messageRes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (error == AssistantError.QUOTA) {
                        resetLabel(quota)?.let {
                            Text(stringResource(R.string.assistant_quota_reset, it), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(stringResource(R.string.assistant_read_only), style = MaterialTheme.typography.bodySmall)
                }
            }
            when (error) {
                AssistantError.CONSENT -> TextButton(onClick = onOpenPrivacy, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.assistant_open_privacy), color = colors.warningText, fontWeight = FontWeight.Bold)
                }
                AssistantError.QUOTA -> TextButton(onClick = onOpenPlans, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.assistant_see_plans), color = colors.warningText, fontWeight = FontWeight.Bold)
                }
                else -> Unit
            }
        }
    }
}

// ---------------------------------------------------------------- history

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(
    conversations: List<AssistantConversation>,
    currentId: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    var deleteTarget by remember { mutableStateOf<AssistantConversation?>(null) }
    var deleteAll by remember { mutableStateOf(false) }
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        header = {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.assistant_history_title), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = colors.primaryText,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (conversations.isNotEmpty()) {
                    TextButton(onClick = { deleteAll = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.assistant_history_delete_all), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        footer = {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Surface(
                    onClick = onNew,
                    shape = RoundedCornerShape(16.dp),
                    color = colors.primaryDeep,
                    contentColor = colors.onPrimaryDeep,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.assistant_new_conversation), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
    ) {
        if (conversations.isEmpty()) {
            Text(
                stringResource(R.string.assistant_history_empty), style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryMuted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        } else {
            val now = remember { Instant.now() }
            LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(conversations, key = { it.id }) { conversation ->
                    val current = conversation.id == currentId
                    val currentLabel = stringResource(R.string.assistant_history_current)
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (current) colors.incomeBg else colors.surfaceCard, RoundedCornerShape(14.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = { onOpen(conversation.id) },
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp).semantics {
                                selected = current
                                if (current) stateDescription = currentLabel
                            },
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    assistantDisplayText(conversation.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    relativeReceivedLabel(Instant.ofEpochMilli(conversation.updatedAt), now),
                                    style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted,
                                )
                            }
                        }
                        IconButton(onClick = { deleteTarget = conversation }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                stringResource(R.string.assistant_history_delete, assistantDisplayText(conversation.title)),
                                tint = colors.secondaryMuted,
                            )
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.assistant_history_delete_title),
            body = stringResource(R.string.assistant_history_delete_body),
            onConfirm = {
                deleteTarget = null
                onDelete(target.id)
            },
            onDismiss = { deleteTarget = null },
        )
    }
    if (deleteAll) {
        ConfirmDialog(
            title = stringResource(R.string.assistant_history_delete_all_title),
            body = stringResource(R.string.assistant_history_delete_all_body),
            confirmLabel = stringResource(R.string.assistant_history_delete_all),
            onConfirm = {
                deleteAll = false
                onDeleteAll()
            },
            onDismiss = { deleteAll = false },
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = stringResource(R.string.assistant_delete),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.assistant_cancel))
            }
        },
    )
}
