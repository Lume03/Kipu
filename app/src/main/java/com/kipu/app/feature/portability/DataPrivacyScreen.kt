package com.kipu.app.feature.portability

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPrivacyScreen(
    viewModel: PortabilityViewModel,
    onNavigateBack: () -> Unit,
    accountDeletion: @Composable (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val movementAiEnabled by viewModel.movementAiEnabled.collectAsStateWithLifecycle(initialValue = false)
    var confirmation by remember { mutableStateOf<String?>(null) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let { uri -> viewModel.export(uri, false) }
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let { uri -> viewModel.export(uri, true) }
    }
    val colors = rememberCalmEmeraldColors()
    val ready = !state.busy && state.pending != null
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Datos y privacidad", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PrivacyHero(state.pending, state.busy, onRefresh = viewModel::refresh)

            ActionGroup {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(movementAiEnabled, role = Role.Switch, onValueChange = viewModel::setMovementAiEnabled)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.text_movement_ai_consent_title),
                            style = MaterialTheme.typography.titleSmall, color = colors.primaryText)
                        Text(stringResource(R.string.text_movement_ai_consent_description),
                            style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                    }
                    Switch(checked = movementAiEnabled, onCheckedChange = null)
                }
            }

            SectionLabel("Exportar")
            ActionGroup {
                PrivacyAction(Icons.Outlined.TableChart, "Movimientos en CSV", "Para abrir en Excel o Google Sheets", ready) { confirmation = "csv" }
                ActionDivider()
                PrivacyAction(Icons.Outlined.DataObject, "Todos mis datos en JSON", "Copia completa de tu cuenta", ready) { confirmation = "json" }
            }

            SectionLabel("Recuperar")
            ActionGroup {
                PrivacyAction(Icons.Outlined.CloudDownload, "Restaurar mis datos", "Trae lo sincronizado en tu cuenta. Necesita Internet.", ready) { confirmation = "restore" }
            }
            state.restore?.let { result ->
                ActionGroup {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        result.modules.forEach { (name, success) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (success) colors.incomeText else colors.expenseText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    "${restoreModuleName(name)}: ${if (success) "completado" else "no se pudo restaurar; puedes reintentar"}",
                                    style = MaterialTheme.typography.bodyMedium,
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
                    shape = RoundedCornerShape(16.dp),
                    color = if (error) colors.expenseBg else colors.incomeBg,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (error) colors.expenseText else colors.incomeText,
                        )
                        Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.primaryText)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Text(
                    "Tu suscripción Premium se gestiona en Google Play; restaurar datos no la cambia.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }

            // Integration slot for HU-06 part B; account deletion has its own confirmation and reauthentication.
            accountDeletion?.let { deletion ->
                SectionLabel("Zona de riesgo")
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.expenseBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Borra tu cuenta y todos tus datos de Kipu. No se puede deshacer.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondaryMuted,
                        )
                        deletion()
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    confirmation?.let { action ->
        AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(if (action == "restore") "Restaurar mis datos" else "Exportar mis datos") },
            text = { Text("Hay ${state.pending?.total ?: 0} cambios locales sin sincronizar. No están en el servidor. La restauración recupera únicamente datos sincronizados; los cambios locales pendientes se conservan.") },
            confirmButton = { TextButton(onClick = {
                confirmation = null
                when (action) { "csv" -> csv.launch("kipu-movimientos.csv"); "json" -> json.launch("kipu-datos.json"); else -> viewModel.restore() }
            }) { Text("Continuar") } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancelar") } },
        )
    }
}

/** Brand header: what the screen is for, plus the live sync status that gates export and restore. */
@Composable
private fun PrivacyHero(pending: PendingLocalSummary?, busy: Boolean, onRefresh: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(colors.heroGradientStart, colors.heroGradientEnd)))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(48.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Tus datos son tuyos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Llévatelos o recupéralos cuando quieras.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            }
        }
        val total = pending?.total
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(if (total == null || total == 0) Color(0xFF6EE7B7) else Color(0xFFFCD34D), CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    busy -> "Procesando…"
                    total == null -> "Revisando cambios…"
                    total == 0 -> "Todo sincronizado"
                    total == 1 -> "1 cambio sin sincronizar"
                    else -> "$total cambios sin sincronizar"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (busy) {
                CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onRefresh) { Icon(Icons.Outlined.Refresh, "Actualizar pendientes", tint = Color.White) }
            }
        }
        pending?.byModule?.filterValues { it > 0 }?.takeIf { it.isNotEmpty() }?.let { modules ->
            Text(
                modules.entries.joinToString(" · ") { (module, count) -> "${pendingModuleName(module)}: $count" } +
                    ". Aún no están en el servidor.",
                style = MaterialTheme.typography.bodySmall,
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
        modifier = Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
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
    HorizontalDivider(Modifier.padding(start = 72.dp), color = rememberCalmEmeraldColors().borderSubtle)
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
        Box(Modifier.size(42.dp).background(colors.incomeBg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.secondaryMuted)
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
