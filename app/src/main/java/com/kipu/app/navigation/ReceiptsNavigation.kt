package com.kipu.app.navigation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kipu.app.feature.receipts.presentation.ReceiptDiscardConfirmationDialog
import com.kipu.app.feature.receipts.presentation.ReceiptSavedContent
import com.kipu.app.feature.receipts.presentation.ReceiptShareGuide
import com.kipu.app.feature.receipts.presentation.ReceiptBatchReadingOverlay
import com.kipu.app.feature.receipts.domain.RECEIPT_BATCH_MAX
import androidx.activity.result.PickVisualMediaRequest
import com.kipu.app.feature.receipts.presentation.ReceiptImportNoticeSheet
import com.kipu.app.feature.receipts.presentation.ReceiptQueuePosition
import com.kipu.app.feature.receipts.presentation.ReceiptQueueSegments
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.*
import androidx.navigation.compose.composable
import com.kipu.app.R
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.presentation.QuickMovementBottomSheet
import com.kipu.app.feature.movements.presentation.QuickMovementViewModel
import com.kipu.app.feature.receipts.domain.ReceiptCandidate
import com.kipu.app.feature.receipts.domain.ReceiptCandidateEdit
import com.kipu.app.feature.receipts.presentation.ReceiptReviewScreen
import com.kipu.app.ui.component.WithKipuPickerLocale
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

const val RECEIPTS_ROUTE = "receipts"
private const val RECEIPT_IMPORT_ROUTE = "receipts?uri={uri}"

fun NavController.navigateToReceiptImport(uri: String) {
    // Each share is a new import; OCR consent is persisted separately for its owner.
    navigate("receipts?uri=${Uri.encode(uri)}")
}

fun NavGraphBuilder.receiptDestinations(navController: NavController) {
    composable(RECEIPT_IMPORT_ROUTE, arguments = listOf(navArgument("uri") {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    })) { entry ->
        ReceiptMovementEditorHost { openMovement ->
            ReceiptFlowScreen(
                sharedUri = entry.arguments?.getString("uri"),
                onBack = { navController.popBackStack() },
                onHistory = { navController.navigate(MOVEMENTS_HISTORY_ROUTE) },
                onMovement = openMovement,
                onNewAccount = { navController.navigateToAccountForm() },
            )
        }
    }
}

/** The receipt screen stays composed; closing/saving the editor does not change the back stack. */
@Composable
internal fun ReceiptMovementEditorHost(
    editor: @Composable (String, () -> Unit) -> Unit = { id, close ->
        com.kipu.app.feature.movements.presentation.MovementEditorRoute(
            transactionId = id,
            viewModel = hiltViewModel(key = "receipt_movement_editor_$id"),
            onDismiss = close,
            onSaved = close,
        )
    },
    content: @Composable ((String) -> Unit) -> Unit,
) {
    var editingMovementId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = editingMovementId != null) { editingMovementId = null }
    content { editingMovementId = it }
    editingMovementId?.let { id ->
        androidx.compose.runtime.key(id) { editor(id) { editingMovementId = null } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceiptFlowScreen(
    sharedUri: String?,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onMovement: (String) -> Unit,
    onNewAccount: () -> Unit,
    viewModel: ReceiptFlowViewModel = hiltViewModel(),
    movementViewModel: QuickMovementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var reviewedType by rememberSaveable { mutableStateOf(MovementType.EXPENSE) }
    var showShareHelp by rememberSaveable { mutableStateOf(false) }
    val palette = rememberCalmEmeraldColors()
    val candidate = state.selected
    val importUri = state.pendingImportUri ?: sharedUri
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var inboxBottomBarHeight by remember { mutableStateOf(0.dp) }
    // Gallery upload reads up to five images together and plays the batch reading animation.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(RECEIPT_BATCH_MAX)) { uris ->
        if (uris.isNotEmpty()) viewModel.importBatch(uris.map(Uri::toString))
    }
    val upload = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    LaunchedEffect(sharedUri) {
        sharedUri?.let(viewModel::requestSharedImport)
    }
    LaunchedEffect(state.addedEventId) {
        val id = state.addedEventId ?: return@LaunchedEffect
        val result = snackbar.showSnackbar("Comprobante agregado", "Ver", duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.select(id)
        }
        viewModel.consumeAddedEvent()
    }
    BackHandler(enabled = candidate != null || state.savedCandidate != null) { viewModel.closeEditor() }
    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom =
            if (candidate == null && state.savedCandidate == null && state.candidates.isNotEmpty()) inboxBottomBarHeight else 0.dp)) },
        topBar = {
            TopAppBar(
                title = { Text(if (candidate != null) "Revisar comprobante" else if (state.savedCandidate != null) "Registrado" else "Comprobantes Yape",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { if (candidate != null || state.savedCandidate != null) viewModel.closeEditor() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
                    }
                },
                actions = {
                    if (candidate != null) {
                        state.queue?.let { queue ->
                            ReceiptQueuePosition(queue)
                        }
                    } else if (state.candidates.isNotEmpty() || state.registered.isNotEmpty()) {
                        IconButton(onClick = { showShareHelp = true }, modifier = Modifier.size(48.dp).testTag("receipt_share_help_top_bar")) {
                            Icon(Icons.Filled.HelpOutline, "Ayuda para compartir desde Yape")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.background,
                    titleContentColor = palette.primaryText, navigationIconContentColor = palette.primaryText),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { message ->
                ReceiptFeedbackBanner(message, warningTitle = state.warningTitle, onDismiss = viewModel::dismissMessage,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).testTag("receipt_feedback"))
            }
            when {
                candidate != null -> {
                    state.queue?.let { queue ->
                        ReceiptQueueSegments(queue)
                    }
                    com.kipu.app.feature.capture.presentation.CaptureMergeSuggestion(candidate.ownerId, "receipt:${candidate.id}", onMerged = viewModel::closeEditor)
                    ReceiptMetadataEditor(candidate, state.busy, onContinue = { edit, type -> reviewedType = type; viewModel.edit(edit) },
                        modifier = Modifier.weight(1f), showNotice = state.message == null,
                        onDiscard = { viewModel.discard(candidate.id); viewModel.closeEditor() })
                }
                state.savedCandidate != null -> {
                    val saved = requireNotNull(state.savedCandidate)
                    ReceiptSavedContent(saved, pendingCount = com.kipu.app.feature.receipts.domain.pendingReceipts(state.candidates).size,
                        onNext = viewModel::reviewNext, onMovement = state.savedMovementId?.let { id -> { onMovement(id) } }, onInbox = viewModel::closeEditor)
                }
                state.pendingBatchUris.isNotEmpty() && state.requiresOcrConsent -> {
                    val count = state.pendingBatchUris.size
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(if (count == 1) "Antes de leer tu imagen" else "Antes de leer tus $count imágenes",
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        ReceiptInfoNotice("Autoriza a Kipu a leer los comprobantes Yape que elijas en tu dispositivo. El OCR local está disponible en Kipu Free. Las imágenes no se subirán ni se conservarán. Puedes revocar este consentimiento en Permisos y Automatización.", prominent = true)
                        Text("La imagen no acredita por sí sola un pago. Revisarás los datos antes de registrar; tu saldo no cambiará durante la lectura.", color = palette.secondaryMuted)
                        Button(onClick = viewModel::authorizeBatch, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("receipt_authorize_ocr")) { Text("Autorizar OCR local de Yape") }
                        OutlinedButton(onClick = viewModel::cancelBatch, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Cancelar") }
                    }
                }
                importUri != null && !state.importConsumed -> {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (state.requiresOcrConsent) {
                            Text("Recibimos una imagen compartida", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            ReceiptInfoNotice("Autoriza a Kipu a leer los comprobantes Yape que elijas en tu dispositivo. El OCR local está disponible en Kipu Free. Las imágenes no se subirán ni se conservarán. Puedes revocar este consentimiento en Permisos y Automatización.", prominent = true)
                            Text("La imagen no acredita por sí sola un pago. Revisarás los datos antes de registrar; tu saldo no cambiará durante la lectura.", color = palette.secondaryMuted)
                            Button(onClick = { viewModel.authorizeImport(importUri) }, enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("receipt_authorize_ocr")) { Text("Autorizar OCR local de Yape") }
                            OutlinedButton(onClick = viewModel::cancelImport, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Cancelar") }
                        } else {
                            Text("Preparando la lectura local del comprobante…", style = MaterialTheme.typography.bodyLarge)
                            if (!state.busy) {
                                OutlinedButton(onClick = { viewModel.import(importUri) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                                    Text("Reintentar lectura")
                                }
                                TextButton(onClick = viewModel::cancelImport, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cancelar") }
                            }
                        }
                    }
                }
                else -> ReceiptReviewScreen(candidates = state.candidates, onReview = viewModel::select,
                    onEdit = viewModel::editCandidate, onDiscard = viewModel::discard,
                    onHowToShare = { showShareHelp = true }, isBusy = state.busy,
                    modifier = Modifier.weight(1f), registered = state.registered, onUpload = upload,
                    onStartReview = viewModel::startReview, onHistory = onHistory, onMovement = onMovement,
                    newCandidateId = state.newCandidateId, onBottomBarHeightChanged = { inboxBottomBarHeight = it })
            }
        }
    }
    if (showShareHelp) Dialog(onDismissRequest = { showShareHelp = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ReceiptShareGuide(onDismiss = { showShareHelp = false })
    }
    state.batch?.let { batch ->
        Dialog(onDismissRequest = viewModel::closeBatch,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            ReceiptBatchReadingOverlay(batch = batch, onReview = viewModel::reviewBatch,
                onPickAgain = { viewModel.closeBatch(); upload() }, onClose = viewModel::closeBatch,
                onRecover = viewModel::recoverFromBatch,
                onOpenMovement = { id -> viewModel.closeBatch(); onMovement(id) })
        }
    }
    state.notice?.let { notice ->
        ReceiptImportNoticeSheet(notice = notice, onDismiss = viewModel::dismissNotice,
            onPickAnother = { viewModel.dismissNotice(); upload() }, onReview = viewModel::reviewDuplicate,
            onMovement = { val id = state.duplicateMovementId; viewModel.dismissNotice(); if (id != null) onMovement(id) else onHistory() },
            onRestore = viewModel::restoreDuplicate, candidate = state.duplicateCandidate,
            fileName = state.fileName, fileSize = state.fileSize, busy = state.busy)
    }
    if (state.readyForMovement && candidate != null) {
        LaunchedEffect(candidate.id) {
            movementViewModel.prepareReceiptDraft(candidateId = candidate.id, amountMinor = candidate.amountMinor,
                occurredAt = candidate.occurredAt, recipient = candidate.recipient, movementType = reviewedType,
                onConfirm = { command -> viewModel.confirm(candidate.id, command) })
        }
        QuickMovementBottomSheet(viewModel = movementViewModel,
            onDismissRequest = { movementViewModel.resetForm(); viewModel.closeMovement() },
            onSaved = { viewModel.movementSaved() }, onMessage = viewModel::message, onNavigateToNewAccount = onNewAccount)
    }
}

@Composable
internal fun ReceiptFeedbackBanner(
    message: String,
    modifier: Modifier = Modifier,
    warningTitle: String? = null,
    onDismiss: () -> Unit = {},
) {
    val palette = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val isSuccess = message.startsWith("Lectura local terminada.")
    val isError = message.contains("no se pudo", ignoreCase = true) || message.contains("desbloquea", ignoreCase = true)
    val background = when {
        warningTitle != null -> palette.warningBg
        isSuccess -> palette.incomeBg
        isError -> scheme.errorContainer
        else -> scheme.secondaryContainer
    }
    val foreground = when {
        warningTitle != null -> palette.warningText
        isSuccess -> palette.incomeText
        isError -> scheme.onErrorContainer
        else -> scheme.onSecondaryContainer
    }
    val title = warningTitle ?: if (isSuccess) "Lectura local terminada" else null
    val body = if (isSuccess) message.substringAfter(". ", message) else message

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = background,
        contentColor = foreground,
        border = BorderStroke(1.dp, if (warningTitle != null) palette.warningBorder else if (isSuccess) palette.incomeBorder else scheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = background) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (warningTitle != null) Icons.Filled.WarningAmber else if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Info,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                title?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Cerrar aviso")
            }
        }
    }
}

@Composable
private fun ReceiptInfoNotice(
    text: String,
    prominent: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val background = if (palette.isDark) scheme.secondaryContainer else palette.incomeBg
    val foreground = if (palette.isDark) scheme.onSecondaryContainer else palette.primaryText
    val border = if (palette.isDark) scheme.outlineVariant else palette.incomeBorder

    if (prominent) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = background,
            contentColor = foreground,
            border = BorderStroke(1.dp, border),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = palette.primaryDeep,
                    modifier = Modifier.padding(top = 2.dp).size(22.dp),
                )
                Text(text, style = MaterialTheme.typography.bodyLarge, color = foreground)
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = palette.primaryDeep,
                modifier = Modifier.padding(top = 2.dp).size(19.dp),
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptMetadataEditor(
    candidate: ReceiptCandidate,
    busy: Boolean,
    onContinue: (ReceiptCandidateEdit, MovementType) -> Unit,
    modifier: Modifier = Modifier,
    showNotice: Boolean = true,
    onDiscard: (() -> Unit)? = null,
) {
    val lima = remember { com.kipu.app.core.di.LIMA_BUSINESS_ZONE }
    val timestamp = candidate.occurredAt?.let { Instant.ofEpochMilli(it).atZone(lima) }
    var amount by rememberSaveable(candidate.id) { mutableStateOf(candidate.amountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var date by rememberSaveable(candidate.id) { mutableStateOf(timestamp?.toLocalDate()?.toString().orEmpty()) }
    var time by rememberSaveable(candidate.id) { mutableStateOf(timestamp?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty()) }
    var recipient by rememberSaveable(candidate.id) { mutableStateOf(candidate.recipient.orEmpty()) }
    var reference by rememberSaveable(candidate.id) { mutableStateOf(candidate.reference.orEmpty()) }
    var type by rememberSaveable(candidate.id) { mutableStateOf(when (candidate.isIncome) {
        true -> MovementType.INCOME
        false -> MovementType.EXPENSE
        null -> null
    }) }
    var error by rememberSaveable(candidate.id) { mutableStateOf<String?>(null) }
    var showDatePicker by rememberSaveable(candidate.id) { mutableStateOf(false) }
    var showTimePicker by rememberSaveable(candidate.id) { mutableStateOf(false) }
    val palette = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme

    var showDiscardConfirm by rememberSaveable(candidate.id) { mutableStateOf(false) }
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    // The amount card takes the movement form's semantic tint once a direction is chosen; neutral until then.
    val (amountBg, amountBorder, amountTone) = when (type) {
        MovementType.INCOME -> Triple(palette.incomeBg, palette.incomeBorder, palette.incomeText)
        MovementType.EXPENSE -> Triple(palette.expenseBg, palette.expenseBorder, palette.expenseText)
        else -> Triple(palette.surfaceCard, palette.borderSubtle, palette.primaryText)
    }
    val submit = {
        val minor = MoneyInputParser.parseMinorUnits(amount)
        val occurredAt = runCatching {
            LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time))
                .atZone(lima).toInstant().toEpochMilli()
        }.getOrNull()
        if (minor == null || minor <= 0 || occurredAt == null || type == null) {
            error = "Elige si enviaste o recibiste e ingresa un monto positivo, fecha y hora válidos."
        } else {
            error = null
            onContinue(
                ReceiptCandidateEdit(
                    minor,
                    occurredAt,
                    recipient.takeIf(String::isNotBlank),
                    reference.takeIf(String::isNotBlank),
                    type == MovementType.INCOME,
                ),
                requireNotNull(type),
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showNotice) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = palette.secondaryMuted, modifier = Modifier.size(16.dp))
                    Text(
                        "Revisa antes de confirmar: tu saldo aún no cambia.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryMuted,
                    )
                }
            }

            ReceiptDirectionSelector(
                selectedType = type,
                onSelect = { type = it },
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = amountBg),
                border = BorderStroke(1.dp, amountBorder),
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text(
                        text = when (type) {
                            MovementType.INCOME -> "MONTO DEL INGRESO"
                            MovementType.EXPENSE -> "MONTO DEL GASTO"
                            else -> "MONTO"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                        color = if (type == null) palette.secondaryMuted else amountTone,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    val sign = when (type) {
                        MovementType.INCOME -> "+ "
                        MovementType.EXPENSE -> "− "
                        else -> ""
                    }
                    val amountStyle = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                    // OutlinedTextField keeps its 16dp inner padding, which aligns the value with the label above.
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        placeholder = { Text("0.00", style = amountStyle, color = palette.secondaryMuted) },
                        prefix = { Text("${sign}S/ ", style = amountStyle, color = amountTone) },
                        textStyle = amountStyle.copy(color = amountTone),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            errorBorderColor = Color.Transparent,
                            cursorColor = amountTone,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("receipt_amount")
                            .semantics { contentDescription = "Monto" },
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = palette.surfaceCard),
                border = BorderStroke(1.dp, palette.borderSubtle),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Datos del comprobante",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (palette.isDark) scheme.secondaryContainer else palette.pillTrack,
                            contentColor = if (palette.isDark) scheme.onSecondaryContainer else palette.primaryDeep,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text("YAPE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))

                    val dateField: @Composable (Modifier) -> Unit = { fieldModifier ->
                        ReceiptCompactField(
                            value = date,
                            onValueChange = { date = it },
                            label = "Fecha",
                            icon = Icons.Filled.CalendarToday,
                            placeholder = "DD/MM/AAAA",
                            onPick = { showDatePicker = true },
                            displayValue = runCatching { LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault(date),
                            modifier = fieldModifier.testTag("receipt_date"),
                        )
                    }
                    val timeField: @Composable (Modifier) -> Unit = { fieldModifier ->
                        ReceiptCompactField(
                            value = time,
                            onValueChange = { time = it },
                            label = "Hora",
                            icon = Icons.Filled.AccessTime,
                            placeholder = "HH:mm",
                            onPick = { showTimePicker = true },
                            modifier = fieldModifier.testTag("receipt_time"),
                        )
                    }
                    if (isLargeFont) {
                        dateField(Modifier.fillMaxWidth())
                        HorizontalDivider(color = palette.borderSubtle)
                        timeField(Modifier.fillMaxWidth())
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            dateField(Modifier.weight(1f))
                            timeField(Modifier.weight(1f))
                        }
                    }
                    HorizontalDivider(color = palette.borderSubtle)
                    ReceiptCompactField(
                        value = recipient,
                        onValueChange = { recipient = it },
                        label = if (type == MovementType.INCOME) "Remitente" else "Destinatario",
                        icon = Icons.Filled.PersonOutline,
                        placeholder = "Nombre de la contraparte",
                        modifier = Modifier.fillMaxWidth().testTag("receipt_counterpart"),
                    )
                    HorizontalDivider(color = palette.borderSubtle)
                    ReceiptCompactField(
                        value = reference,
                        onValueChange = { reference = it },
                        label = "N.º de operación",
                        icon = Icons.Filled.Tag,
                        placeholder = "Ej. 05862147",
                        modifier = Modifier.fillMaxWidth().testTag("receipt_reference"),
                    )
                    Text(
                        "Ayuda a detectar duplicados; montos iguales pueden ser operaciones distintas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryMuted,
                        modifier = Modifier.padding(start = 32.dp),
                    )

                    error?.let { message ->
                        Surface(
                            modifier = Modifier.padding(top = 10.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer,
                        ) {
                            Text(message, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().imePadding(),
            color = palette.surfaceCard,
            contentColor = palette.primaryText,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, palette.borderSubtle),
        ) {
            val paired = onDiscard != null
            val continueButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                Button(
                    onClick = submit,
                    enabled = !busy,
                    modifier = buttonModifier.heightIn(min = 56.dp).testTag("receipt_review_continue"),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryDeep,
                        contentColor = palette.onPrimaryDeep,
                    ),
                ) {
                    Text(
                        "Continuar y elegir cuenta",
                        style = if (paired) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                    if (!paired || isLargeFont) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
            val discardButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                OutlinedButton(
                    onClick = { showDiscardConfirm = true },
                    enabled = !busy,
                    modifier = buttonModifier.heightIn(min = 56.dp).testTag("receipt_review_discard")
                        .semantics { contentDescription = "Descartar comprobante" },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, scheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primaryText),
                ) {
                    Text("Descartar", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            val barModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            when {
                !paired -> Box(barModifier) { continueButton(Modifier.fillMaxWidth()) }
                isLargeFont -> Column(barModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    continueButton(Modifier.fillMaxWidth())
                    discardButton(Modifier.fillMaxWidth())
                }
                else -> Row(barModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    discardButton(Modifier.weight(1f))
                    continueButton(Modifier.weight(2f))
                }
            }
        }
    }

    if (showDiscardConfirm && onDiscard != null) {
        ReceiptDiscardConfirmationDialog(
            candidate = candidate,
            onDismiss = { showDiscardConfirm = false },
            onConfirm = { showDiscardConfirm = false; onDiscard() },
        )
    }

    if (showDatePicker) {
        WithKipuPickerLocale {
            val initial = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now(lima) }
            val picker = rememberDatePickerState(
                initialSelectedDateMillis = initial
                    .takeIf { it.year in DatePickerDefaults.YearRange }
                    ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(
                        enabled = picker.selectedDateMillis != null,
                        onClick = {
                            picker.selectedDateMillis?.let { millis ->
                                date = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate().toString()
                            }
                            showDatePicker = false
                        },
                    ) { Text(stringResource(R.string.optional_date_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) {
                        Text(stringResource(R.string.optional_date_cancel))
                    }
                },
            ) {
                WithKipuPickerLocale {
                    DatePicker(state = picker, showModeToggle = false)
                }
            }
        }
    }

    if (showTimePicker) {
        val prefersTimeInput = LocalDensity.current.fontScale >= 1.3f
        var useTimeInput by rememberSaveable { mutableStateOf(prefersTimeInput) }
        val initial = runCatching { LocalTime.parse(time) }.getOrElse { LocalTime.now(lima) }
        val picker = rememberTimePickerState(
            initialHour = initial.hour,
            initialMinute = initial.minute,
            is24Hour = true,
        )
        TimePickerDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Hora") },
            modeToggleButton = {
                IconButton(onClick = { useTimeInput = !useTimeInput }) {
                    Icon(
                        imageVector = if (useTimeInput) Icons.Filled.AccessTime else Icons.Filled.Keyboard,
                        contentDescription = if (useTimeInput) "Elegir hora con el reloj" else "Introducir hora con el teclado",
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    time = LocalTime.of(picker.hour, picker.minute).format(DateTimeFormatter.ofPattern("HH:mm"))
                    showTimePicker = false
                }) { Text(stringResource(R.string.optional_date_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.optional_date_cancel))
                }
            },
        ) {
            WithKipuPickerLocale {
                if (useTimeInput) {
                    Box(Modifier.widthIn(min = 256.dp), contentAlignment = Alignment.Center) {
                        TimeInput(state = picker)
                    }
                } else {
                    TimePicker(state = picker)
                }
            }
        }
    }
}

@Composable
private fun ReceiptDirectionSelector(
    selectedType: MovementType?,
    onSelect: (MovementType) -> Unit,
) {
    val palette = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f

    if (isLargeFont) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(if (palette.isDark) scheme.surfaceContainer else palette.pillTrack, RoundedCornerShape(16.dp))
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ReceiptDirectionOption(
                label = "Envié · Gasto",
                icon = Icons.Filled.NorthEast,
                selected = selectedType == MovementType.EXPENSE,
                income = false,
                onClick = { onSelect(MovementType.EXPENSE) },
                modifier = Modifier.fillMaxWidth(),
            )
            ReceiptDirectionOption(
                label = "Recibí · Ingreso",
                icon = Icons.Filled.ArrowDownward,
                selected = selectedType == MovementType.INCOME,
                income = true,
                onClick = { onSelect(MovementType.INCOME) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(if (palette.isDark) scheme.surfaceContainer else palette.pillTrack, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ReceiptDirectionOption(
                label = "Envié · Gasto",
                icon = Icons.Filled.NorthEast,
                selected = selectedType == MovementType.EXPENSE,
                income = false,
                onClick = { onSelect(MovementType.EXPENSE) },
                modifier = Modifier.weight(1f),
            )
            ReceiptDirectionOption(
                label = "Recibí · Ingreso",
                icon = Icons.Filled.ArrowDownward,
                selected = selectedType == MovementType.INCOME,
                income = true,
                onClick = { onSelect(MovementType.INCOME) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ReceiptDirectionOption(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    income: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val color = if (!selected) palette.secondaryMuted else if (income) palette.incomeText else palette.expenseText
    val background = if (!selected) Color.Transparent else if (income) palette.incomeBg else palette.expenseBg
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .background(background, RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .semantics { stateDescription = if (selected) "Seleccionado" else "No seleccionado" }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = color,
        )
    }
}

/** One compact "icon · label · value" row; picker rows open their dialog, text rows are the text field themselves. */
@Composable
private fun ReceiptCompactField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    onPick: (() -> Unit)? = null,
    displayValue: String = value,
) {
    val palette = rememberCalmEmeraldColors()
    val valueStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.primaryText, fontWeight = FontWeight.Medium)
    val row: @Composable (@Composable () -> Unit) -> Unit = { valueContent ->
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = palette.secondaryMuted, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = palette.secondaryMuted, maxLines = 1)
                valueContent()
            }
        }
    }
    if (onPick != null) {
        Box(modifier.clickable(role = Role.Button, onClickLabel = "Elegir $label", onClick = onPick)) {
            row {
                Text(
                    displayValue.ifBlank { placeholder },
                    style = valueStyle,
                    color = if (displayValue.isBlank()) palette.secondaryMuted else palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            textStyle = valueStyle,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(palette.primaryDeep),
            decorationBox = { inner ->
                row {
                    Box {
                        if (value.isEmpty()) Text(placeholder, style = valueStyle, color = palette.secondaryMuted, maxLines = 1)
                        inner()
                    }
                }
            },
        )
    }
}
