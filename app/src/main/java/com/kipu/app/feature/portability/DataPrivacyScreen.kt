package com.kipu.app.feature.portability

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DataPrivacyScreen(
    viewModel: PortabilityViewModel,
    onNavigateBack: () -> Unit,
    accountDeletion: @Composable (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val movementAiEnabled by viewModel.movementAiEnabled.collectAsStateWithLifecycle(initialValue = false)
    var confirmation by remember { mutableStateOf<String?>(null) }
    var showAiPrivacyInfo by rememberSaveable { mutableStateOf(false) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let { uri -> viewModel.export(uri, false) }
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let { uri -> viewModel.export(uri, true) }
    }
    val colors = rememberCalmEmeraldColors()
    val uriHandler = LocalUriHandler.current
    val ready = !state.busy && state.pending != null

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Datos y privacidad", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrivacyHero(state.pending, state.busy, onRefresh = viewModel::refresh)

            ActionGroup {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .toggleable(movementAiEnabled, role = Role.Switch, onValueChange = viewModel::setMovementAiEnabled)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    KipuIconTile(
                        icon = Icons.Default.AutoAwesome,
                        background = colors.incomeBg,
                        tint = colors.primaryDeep,
                        size = 44.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                stringResource(R.string.text_movement_ai_consent_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryText,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(role = Role.Button) { showAiPrivacyInfo = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("movement_ai_more_info"),
                            ) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = "Más información sobre privacidad de IA",
                                    tint = colors.primaryDeep,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    "Más info",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryDeep,
                                )
                            }
                        }
                        Text(
                            "Envía la frase a Google Gemini si faltan datos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = movementAiEnabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onPrimaryDeep,
                            checkedTrackColor = colors.primaryDeep,
                        ),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Exportar")
                ActionGroup {
                    PrivacyAction(Icons.Outlined.TableChart, "Movimientos en CSV", "Para Excel o Google Sheets", ready) { confirmation = "csv" }
                    ActionDivider()
                    PrivacyAction(Icons.Outlined.DataObject, "Todos mis datos en JSON", "Copia completa de tu cuenta", ready) { confirmation = "json" }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Recuperar")
                ActionGroup {
                    PrivacyAction(Icons.Outlined.CloudDownload, "Restaurar mis datos", "Trae lo sincronizado (requiere Internet)", ready) { confirmation = "restore" }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                    Text(
                        "Restaurar no cambia tu plan Premium en Google Play.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                    )
                }
            }

            state.restore?.let { result ->
                ActionGroup {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        result.modules.forEach { (name, success) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (success) colors.incomeText else colors.expenseText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    "${restoreModuleName(name)}: ${if (success) "completado" else "no se pudo restaurar; puedes reintentar"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primaryText,
                                )
                            }
                        }
                        if (result.status != RestoreStatus.COMPLETED) {
                            TextButton(onClick = { viewModel.restore(true) }, enabled = !state.busy) { Text("Reintentar solo los fallidos") }
                        }
                    }
                }
            }

            state.message?.let { message ->
                val title = when (state.messageKind) {
                    PortabilityMessageKind.SUCCESS -> "Operación completada"
                    PortabilityMessageKind.WARNING -> "Atención"
                    PortabilityMessageKind.ERROR -> "No se pudo completar"
                    null -> "Información"
                }
                val error = state.messageKind == PortabilityMessageKind.ERROR
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (error) colors.expenseBg else colors.incomeBg,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (error) colors.expenseText else colors.incomeText,
                        )
                        Text(message, style = MaterialTheme.typography.bodySmall, color = colors.primaryText)
                    }
                }
            }

            // Integration slot for HU-06 part B; account deletion has its own confirmation and reauthentication.
            accountDeletion?.let { deletion ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionLabel("Zona de riesgo")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.expenseBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "Borra tu cuenta y todos tus datos. No se puede deshacer.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Normal,
                                color = colors.secondaryMuted,
                            )
                            deletion()
                        }
                    }
                }
            }

            // Logo.dev free plan: commercial use requires a visible attribution link.
            Text(
                text = "Logos por Logo.dev",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryMuted,
                textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { uriHandler.openUri("https://logo.dev") }
                    .padding(vertical = 2.dp)
                    .testTag("logo_dev_attribution"),
            )
        }
    }

    if (showAiPrivacyInfo) {
        AlertDialog(
            onDismissRequest = { showAiPrivacyInfo = false },
            title = { Text(stringResource(R.string.text_movement_ai_consent_title)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.text_movement_ai_consent_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primaryText,
                    )
                    Text(
                        "• Qué no se envía: tus saldos, tu historial de movimientos, identificadores ni datos de tu perfil quedan fuera de la solicitud.\n" +
                            "• Sin retención en Kipu: no almacenamos tus frases, sugerencias ni grabaciones de audio, y siempre revisas el borrador antes de guardar.\n" +
                            "• Control local: el consentimiento es específico de esta cuenta y este dispositivo; puedes desactivarlo cuando quieras.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAiPrivacyInfo = false }) { Text("Entendido") }
            },
        )
    }

    confirmation?.let { action ->
        val copy = privacyConfirmationCopy(action, state.pending?.total ?: 0)
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(copy.title) },
            text = { Text(copy.message) },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    when (action) {
                        "csv" -> csv.launch("kipu-movimientos.csv")
                        "json" -> json.launch("kipu-datos.json")
                        else -> viewModel.restore()
                    }
                }) { Text(copy.confirmLabel) }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancelar") } },
        )
    }
}

internal data class PrivacyConfirmationCopy(val title: String, val message: String, val confirmLabel: String)

internal fun privacyConfirmationCopy(action: String, pendingCount: Int): PrivacyConfirmationCopy = when (action) {
    "csv" -> PrivacyConfirmationCopy(
        title = "Exportar movimientos (CSV)",
        message = "Descargarás tus movimientos de Kipu en formato CSV. " +
            "Las fechas usan la hora de Lima (ISO 8601). La columna status indica el estado, incluso para movimientos anulados o fallidos. " +
            "Incluye los cambios guardados en este dispositivo; " +
            "$pendingCount cambios locales aún no se han sincronizado con el servidor.",
        confirmLabel = "Exportar movimientos CSV",
    )
    "json" -> PrivacyConfirmationCopy(
        title = "Exportar todos mis datos (JSON)",
        message = "Descargarás una copia de todos los datos de tu cuenta en formato JSON. Incluye los cambios guardados en este dispositivo; " +
            "$pendingCount cambios locales aún no se han sincronizado con el servidor.",
        confirmLabel = "Exportar todos mis datos",
    )
    else -> PrivacyConfirmationCopy(
        title = "Restaurar datos sincronizados",
        message = "Se recuperarán en este dispositivo los datos de tu cuenta que ya están sincronizados con el servidor. " +
            "Los cambios locales pendientes no se reemplazan.",
        confirmLabel = "Restaurar datos",
    )
}

/** Brand header matching Bloqueo local's hero scale: screen purpose plus live sync status. */
@Composable
private fun PrivacyHero(pending: PendingLocalSummary?, busy: Boolean, onRefresh: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val total = pending?.total
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(colors.heroGradientStart, colors.heroGradientEnd)))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(48.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Tus datos son tuyos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    "Exporta o recupera tu cuenta cuando quieras.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(if (total == null || total == 0) Color(0xFF6EE7B7) else Color(0xFFFCD34D), CircleShape),
            )
            Text(
                when {
                    busy -> "Procesando…"
                    total == null -> "Revisando cambios…"
                    total == 0 -> "Todo sincronizado"
                    total == 1 -> "1 cambio sin sincronizar"
                    else -> "$total cambios sin sincronizar"
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (busy) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                }
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Refresh, "Actualizar pendientes", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        pending?.byModule?.filterValues { it > 0 }?.takeIf { it.isNotEmpty() }?.let { modules ->
            Text(
                modules.entries.joinToString(" · ") { (module, count) -> "${pendingModuleName(module)}: $count" } +
                    ". Aún no están en el servidor.",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = rememberCalmEmeraldColors().secondaryMuted,
        modifier = Modifier.padding(start = 4.dp).semantics { heading() },
    )
}

@Composable
private fun ActionGroup(content: @Composable ColumnScope.() -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

@Composable
private fun ActionDivider() {
    HorizontalDivider(Modifier.padding(start = 74.dp), color = rememberCalmEmeraldColors().borderSubtle)
}

@Composable
private fun PrivacyAction(icon: ImageVector, title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        KipuIconTile(
            icon = icon,
            background = colors.incomeBg,
            tint = colors.primaryDeep,
            size = 44.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.secondaryMuted,
        )
    }
}

private fun restoreModuleName(module: String): String = when (module) {
    "goals" -> "Metas"
    "movements" -> "Movimientos"
    "debts" -> "Deudas"
    "recurrences" -> "Recurrencias"
    "budgets" -> "Presupuestos"
    "categories" -> "Categorías y comercios"
    "profile" -> "Perfil y preferencias"
    "instruments" -> "Cuentas y tarjetas"
    else -> module
}

private fun pendingModuleName(queue: String): String = when (queue) {
    "sync_outbox" -> "Preferencias de plan"
    "profile_preference_outbox" -> "Perfil"
    "instrument_sync_outbox" -> "Cuentas y tarjetas"
    "category_sync_outbox" -> "Categorías y comercios"
    "movement_outbox" -> "Movimientos"
    "debt_command_outbox" -> "Deudas"
    "goal_command_outbox" -> "Metas"
    "budget_sync_outbox" -> "Presupuestos"
    "recurrence_command_outbox" -> "Recurrencias"
    else -> "Notificaciones"
}
