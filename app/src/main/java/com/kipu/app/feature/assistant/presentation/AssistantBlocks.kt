package com.kipu.app.feature.assistant.presentation

import android.net.Uri
import com.kipu.app.feature.assistant.data.FollowUpField
import com.kipu.app.feature.assistant.data.ProposalQuestion
import com.kipu.app.feature.movements.presentation.MovementLineItemsTable

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.ui.theme.LocalKipuDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.assistant.data.AssistantAction
import com.kipu.app.feature.assistant.data.AssistantAvatar
import com.kipu.app.feature.assistant.data.Expense
import com.kipu.app.feature.assistant.domain.confirmBlocker
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantInsightData
import com.kipu.app.feature.assistant.data.AssistantToolData
import com.kipu.app.feature.assistant.data.GoalProjections
import com.kipu.app.feature.assistant.data.CardKind
import com.kipu.app.feature.assistant.data.CreationKind
import com.kipu.app.feature.assistant.domain.AssistantActionError
import com.kipu.app.feature.categories.presentation.parseHexColor
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.feature.budgets.domain.BudgetConsumption
import com.kipu.app.feature.goals.domain.GoalProgressCalculator
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.presentation.MovementRowAvatar
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.UsageLevel
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatMoney
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.at
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.theme.rememberPastelTones
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ---------------------------------------------------------------- shared helpers

internal fun currencySymbolOf(code: String?): String =
    code?.trim()?.takeIf(String::isNotBlank)?.let(::currencySymbol) ?: Currency.PEN.symbol()

private fun Double.toMinor(): Long = BigDecimal.valueOf(this).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-PE"))

/** "Hoy", "Ayer", "Mañana" or a short Spanish date; ISO values the app cannot parse are shown as received. */
@Composable
internal fun relativeDate(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val date = runCatching { LocalDate.parse(iso.take(10)) }.getOrNull() ?: return iso
    val today = LocalDate.now()
    return when (date) {
        today -> stringResource(R.string.assistant_today)
        today.minusDays(1) -> stringResource(R.string.assistant_yesterday)
        today.plusDays(1) -> stringResource(R.string.assistant_tomorrow)
        else -> (if (date.year == today.year) dayMonth else dayMonthYear).format(date).replace(".", "")
    }
}

/** Amount with the movement sign convention of the history (− expense, + income, none for transfers). */
@Composable
internal fun Amount(
    minor: Long,
    currency: String?,
    modifier: Modifier = Modifier,
    color: Color = rememberCalmEmeraldColors().primaryText,
    prefix: String = if (minor < 0) "−" else "",
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
    fontWeight: FontWeight = FontWeight.Bold,
) {
    MoneyText(
        amount = prefix + formatMinorUnits(abs(minor)),
        currencySymbol = currencySymbolOf(currency),
        color = color,
        style = style,
        fontWeight = fontWeight,
        modifier = modifier,
    )
}

@Composable
internal fun plainAmount(minor: Long, currency: String?): String =
    formatMoney(minor, currencySymbolOf(currency), LocalBalanceMasked.current)
        .replace(' ', '\u00A0')

@Composable
internal fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val track = rememberCalmEmeraldColors().pillTrack
    Canvas(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
        drawRect(track)
        val width = size.width * fraction.coerceIn(0f, 1f)
        if (width > 0f) drawRoundRect(color, size = Size(width, size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

@Composable
internal fun IconTile(icon: ImageVector, background: Color, tint: Color, size: Int = 40) {
    Box(Modifier.size(size.dp).background(background, RoundedCornerShape((size * 0.32f).dp)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.52f).dp))
    }
}

@Composable
internal fun ChatAvatar(avatar: AssistantAvatar?, icon: ImageVector, background: Color, tint: Color, size: Int = 36) {
    MovementRowAvatar(
        merchantId = avatar?.merchantId, merchantName = avatar?.merchantName,
        logoKey = avatar?.logoKey, logoUrl = avatar?.logoUrl, logoDarkUrl = avatar?.logoDarkUrl,
        brandColor = avatar?.brandColor, categoryIcon = avatar?.categoryIcon,
        paymentChannel = avatar?.paymentChannel, merchantAvatarAllowed = true,
        fallbackIcon = icon, iconBg = background, iconTint = tint, size = size.dp,
    )
}

/** Human name of a route from the server contract or the action executor, used for "Ver en …" and "Ir a …". */
@Composable
internal fun routeLabel(route: String): String? = when (route.substringBefore('?')) {
    "accounts/dashboard" -> "Mi dinero"
    "movements/history" -> "Movimientos"
    "analysis", "analytics" -> "Análisis"
    "planning" -> "Planificación"
    "goals" -> "Metas"
    "goals/new" -> "Nueva meta"
    "budgets" -> "Presupuestos"
    "budgets/new" -> "Nuevo presupuesto"
    "debts" -> "Deudas"
    "debts/upcoming-dues" -> "Próximos vencimientos"
    "recurrences" -> "Pagos recurrentes"
    "recurrences/new" -> "Nuevo pago recurrente"
    "accounts/create" -> "Nueva cuenta"
    "cards/register" -> "Nueva tarjeta"
    "movements/new" -> "Nuevo movimiento"
    "settings/profile" -> "Ajustes"
    "settings/permissions" -> "Permisos"
    "settings/categories" -> "Categorías"
    "settings/merchant-alias-rules" -> "Nombres de comercios"
    "settings/merchant-category-preferences" -> "Categorías por comercio"
    "settings/data-privacy" -> "Datos y privacidad"
    "settings/plan-preference" -> "Tu plan"
    "billing/purchase" -> "Planes"
    "notifications/center" -> "Notificaciones"
    "calendar" -> "Calendario financiero"
    "import" -> "Importar"
    else -> null
}

@Composable
internal fun RouteLink(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)) {
        Text(assistantDisplayText(label), color = colors.primaryDeep, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------- blocks

@Composable
internal fun AssistantBlockView(
    block: AssistantBlock,
    proposalState: AssistantProposalState?,
    phrase: String,
    enabled: Boolean,
    onOpenRoute: (String) -> Unit,
    onSuggestion: (String) -> Unit,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onSplit: () -> Unit = {},
    canAnswer: Boolean = false,
    onProposalAnswer: (String) -> Unit = {},
    budgetActions: @Composable (AssistantInsightBudget) -> Unit,
) {
    when (block) {
        is AssistantBlock.Text -> CopyableAnswer(assistantDisplayText(block.text))
        is AssistantBlock.Card -> DataCard(block, enabled, onOpenRoute, budgetActions)
        is AssistantBlock.Proposal -> ProposalCard(
            block, proposalState ?: AssistantProposalState.Idle, phrase, enabled, onConfirm, onEdit,
            onOpenRoute, canAnswer, onProposalAnswer, onSplit,
        )
        is AssistantBlock.Help -> HelpCard(block, enabled, onOpenRoute)
        is AssistantBlock.Suggestions -> SuggestionChips(block.options.map { it to it }, enabled, onSuggestion)
        is AssistantBlock.Link -> RouteLink(block.label, enabled, { onOpenRoute(block.route) })
    }
}

@Composable
private fun BlockSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun Overline(text: String) {
    Text(
        assistantDisplayText(text).uppercase(Locale.forLanguageTag("es-PE")),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = rememberCalmEmeraldColors().secondaryMuted,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
internal fun SubHeader(text: String) {
    Text(
        assistantDisplayText(text), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
        color = rememberCalmEmeraldColors().primaryText, modifier = Modifier.semantics { heading() },
    )
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(assistantDisplayText(text), style = MaterialTheme.typography.bodySmall, color = rememberCalmEmeraldColors().secondaryMuted, modifier = modifier)
}

@Composable
internal fun RowName(text: String, modifier: Modifier = Modifier) {
    Text(
        assistantDisplayText(text), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        color = rememberCalmEmeraldColors().primaryText,
        maxLines = if (LocalDensity.current.fontScale >= 1.3f) Int.MAX_VALUE else 2,
        overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

// ---------------------------------------------------------------- data cards

@StringRes
private fun CardKind.defaultTitle(): Int = when (this) {
    CardKind.PRODUCTS -> R.string.assistant_card_products
    CardKind.GOAL_SIMULATION -> R.string.assistant_projection_title
    CardKind.EXPENSES -> R.string.assistant_card_expenses
    CardKind.BALANCES -> R.string.assistant_card_balances
    CardKind.MOVEMENTS -> R.string.assistant_card_movements
    CardKind.PAYMENTS -> R.string.assistant_card_payments
    CardKind.SUBSCRIPTIONS -> R.string.assistant_card_subscriptions
    CardKind.GOALS -> R.string.assistant_card_goals
    CardKind.BUDGETS -> R.string.assistant_card_budgets
    CardKind.DEBTS -> R.string.assistant_card_debts
    CardKind.CASH_FLOW -> R.string.assistant_card_flow
    CardKind.MONTH_COMPARISON -> R.string.assistant_insight_comparison
    CardKind.SAVINGS_OPPORTUNITIES -> R.string.assistant_insight_savings
    CardKind.BUDGET_SUGGESTIONS -> R.string.assistant_insight_budget_suggestions
    CardKind.MONTH_PACE -> R.string.assistant_insight_pace
    CardKind.MONTH_TREND -> R.string.assistant_insight_trend
}

@Composable
private fun DataCard(
    card: AssistantBlock.Card,
    enabled: Boolean,
    onOpenRoute: (String) -> Unit,
    budgetActions: @Composable (AssistantInsightBudget) -> Unit,
) {
    BlockSurface {
        Overline(card.title ?: stringResource(card.kind.defaultTitle()))
        when (val data = card.data) {
            is AssistantToolData.Products -> ProductsContent(data)
            is AssistantToolData.Expenses -> ExpensesContent(data)
            is AssistantToolData.Balances -> BalancesContent(data)
            is AssistantToolData.Movements -> MovementsContent(data)
            is AssistantToolData.Payments -> PaymentsContent(data)
            is AssistantToolData.Subscriptions -> SubscriptionsContent(data)
            is AssistantToolData.Goals -> GoalsContent(data)
            is GoalProjections -> GoalProjectionContent(data, enabled, onOpenRoute)
            is AssistantToolData.Budgets -> BudgetsContent(data)
            is AssistantToolData.Debts -> DebtsContent(data)
            is AssistantToolData.CashFlow -> CashFlowContent(data)
            is AssistantInsightData -> AssistantInsightContent(data, card.kind, budgetActions)
            is AssistantToolData.Unavailable -> Muted(stringResource(R.string.assistant_card_empty))
        }
        card.route?.let { route ->
            val label = when (route) {
                "analysis", "analytics" -> stringResource(R.string.assistant_see_full_analysis)
                else -> routeLabel(route)?.let { stringResource(R.string.assistant_see_in, it) }
                    ?: stringResource(R.string.assistant_open_screen)
            }
            HorizontalDivider(color = rememberCalmEmeraldColors().borderSubtle)
            RouteLink(label, enabled, { onOpenRoute(route) }, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun ProductsContent(data: AssistantToolData.Products) {
    if (data.totales.isEmpty()) return
    val colors = rememberCalmEmeraldColors()
    data.totales.forEach { total ->
        Amount(total.total.minorUnits, total.moneda, style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        for ((title, rows) in listOf(R.string.assistant_card_products to data.productos,
            R.string.assistant_product_merchants to data.comercios)) {
            Overline(stringResource(title))
            rows.filter { it.moneda == total.moneda }.forEachIndexed { index, row ->
                val tone = categoryTone(null, index)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ChatAvatar(row.avatar, Icons.AutoMirrored.Rounded.ReceiptLong, tone.tile, tone.ink)
                    Column(Modifier.weight(1f)) {
                        Text(row.nombre, style = MaterialTheme.typography.bodyMedium, color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold)
                        Muted(stringResource(R.string.assistant_product_prices,
                            row.cantidad.toBigDecimal().stripTrailingZeros().toPlainString(),
                            plainAmount(row.promedio.minorUnits, row.moneda),
                            plainAmount(row.minimo.minorUnits, row.moneda)))
                    }
                    Amount(row.total.minorUnits, row.moneda)
                }
            }
        }
    }
}

@Composable
internal fun EmptyRows() = Muted(stringResource(R.string.assistant_card_empty))

/** Fill, tile and ink derived from a category color: lighter and softer, readable on both themes. */
internal data class CategoryTone(val fill: Color, val tile: Color, val ink: Color)

@Composable
internal fun categoryTone(base: Color?, index: Int): CategoryTone {
    val tones = rememberPastelTones()
    val dark = LocalKipuDarkTheme.current
    val surface = rememberCalmEmeraldColors().surfaceCard
    if (base == null) tones.at(index).let { return CategoryTone(it.fill, it.tile, it.ink) }
    return if (dark) {
        CategoryTone(
            fill = lerp(lerp(base, Color.White, 0.18f), surface, 0.18f),
            tile = lerp(base, surface, 0.78f),
            ink = lerp(base, Color.White, 0.55f),
        )
    } else {
        CategoryTone(
            fill = lerp(base, Color.White, 0.38f),
            tile = lerp(base, Color.White, 0.85f),
            ink = lerp(base, Color.Black, 0.45f),
        )
    }
}

@Composable
private fun ExpensesContent(data: AssistantToolData.Expenses) {
    val colors = rememberCalmEmeraldColors()
    val masked = LocalBalanceMasked.current
    val grouping = data.agrupacion == "categoria"
    val category = grouping && data.rankingLimit == null
    val totals = data.totales.filter { total -> data.filas.any { it.moneda == total.moneda } }
    if (totals.isEmpty()) return EmptyRows()
    totals.forEachIndexed { currencyIndex, total ->
        if (currencyIndex > 0) HorizontalDivider(color = colors.borderSubtle)
        val ranking = data.filas.filter { it.moneda == total.moneda }
        val first = if (category && data.total_periodo.isEmpty()) ranking.take(5) else ranking
        val others = data.otros.firstOrNull { it.moneda == total.moneda }?.total?.minorUnits
            ?: if (category && data.total_periodo.isEmpty()) {
                (total.total.minorUnits - first.sumOf { it.monto.minorUnits }).coerceAtLeast(0)
            } else 0L
        val rows = first.mapIndexed { index, row -> row to categoryTone(row.color?.let(::parseHexColor), index) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Amount(
                total.total.minorUnits, total.moneda,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            )
            // The headline is the sum of the rows shown; the whole period stays as quiet context.
            data.total_periodo.firstOrNull { it.moneda == total.moneda }
                ?.takeIf { it.total.minorUnits != total.total.minorUnits }
                ?.let { Muted(stringResource(R.string.assistant_card_period_total, plainAmount(it.total.minorUnits, it.moneda))) }
        }
        val totalMinor = total.total.minorUnits.coerceAtLeast(1)
        val otherTone = CategoryTone(colors.pillTrack, colors.pillTrack, colors.secondaryMuted)
        if (grouping && !masked && rows.isNotEmpty()) {
            Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                var left = 0f
                rows.forEach { (row, tone) ->
                    val width = size.width * (row.monto.minorUnits.toFloat() / totalMinor)
                    drawRect(tone.fill, topLeft = Offset(left, 0f), size = Size(width, size.height))
                    left += width
                }
                if (others > 0) drawRect(otherTone.fill, topLeft = Offset(left, 0f), size = Size((size.width - left).coerceAtLeast(0f), size.height))
                var boundary = 0f
                rows.forEach { (row, _) ->
                    boundary += size.width * (row.monto.minorUnits.toFloat() / totalMinor)
                    if (boundary < size.width - 1.dp.toPx()) {
                        drawLine(
                            color = colors.surfaceCard,
                            start = Offset(boundary, 0f),
                            end = Offset(boundary, size.height),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                }
            }
        }
        val merchant = data.agrupacion == "comercio"
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { (row, tone) ->
                ExpenseLine(
                    row.nombre, row.monto.minorUnits, row.moneda, row, tone.takeIf { grouping }, totalMinor,
                    merchantTone = tone.takeIf { merchant && row.avatar == null },
                )
            }
            if (others > 0) ExpenseLine(
                stringResource(R.string.assistant_card_other_categories), others, total.moneda, null,
                otherTone.takeIf { grouping }, totalMinor,
            )
        }
        data.sin_comercio.firstOrNull { it.moneda == total.moneda }?.let {
            Muted(stringResource(R.string.assistant_card_unidentified_merchant, plainAmount(it.total.minorUnits, it.moneda)))
        }
    }
}

@Composable
private fun ExpenseLine(
    name: String, minor: Long, currency: String, row: Expense?, tone: CategoryTone?, total: Long,
    merchantTone: CategoryTone? = null,
) {
    val colors = rememberCalmEmeraldColors()
    val masked = LocalBalanceMasked.current
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    val children = row?.subcategorias.orEmpty().filter { it.monto.minorUnits > 0 }
    var expanded by rememberSaveable(row?.id ?: name) { mutableStateOf(false) }
    val shown = stringResource(R.string.assistant_subcategories_shown)
    val hidden = stringResource(R.string.assistant_subcategories_hidden)
    val expandable = if (children.isEmpty()) Modifier.semantics(mergeDescendants = true) {} else Modifier
        .clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.assistant_subcategories_toggle)) { expanded = !expanded }
        .semantics(mergeDescendants = true) { stateDescription = if (expanded) shown else hidden }
        .heightIn(min = 48.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxWidth().then(expandable), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    row?.avatar != null -> ChatAvatar(row.avatar, Icons.Rounded.NorthEast, colors.expenseBg, colors.expenseText)
                    tone != null -> IconTile(
                        row?.icon?.takeIf(String::isNotBlank)?.let(::resolveCategoryIcon) ?: Icons.Rounded.MoreHoriz,
                        tone.tile, tone.ink, size = 36,
                    )
                    merchantTone != null -> IconTile(
                        Icons.Outlined.Storefront,
                        merchantTone.tile, merchantTone.ink, size = 36,
                    )
                    else -> row?.icon?.takeIf(String::isNotBlank)?.let {
                        Icon(resolveCategoryIcon(it), contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.size(18.dp))
                    }
                }
                RowName(name, Modifier.weight(1f))
                if (!largeFont) ExpenseFigure(minor, currency, total.takeIf { tone != null && !masked })
                if (children.isNotEmpty()) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (largeFont) Box(Modifier.align(Alignment.End)) {
                ExpenseFigure(minor, currency, total.takeIf { tone != null && !masked })
            }
        }
        if (children.isNotEmpty()) {
            AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 46.dp).background(tone?.tile?.copy(alpha = 0.5f) ?: colors.pillTrack, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    children.forEach { child ->
                        Row(
                            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            child.icon?.takeIf(String::isNotBlank)?.let {
                                Icon(resolveCategoryIcon(it), contentDescription = null, tint = tone?.ink ?: colors.secondaryMuted, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                assistantDisplayText(child.nombre), style = MaterialTheme.typography.bodyMedium, color = colors.primaryText,
                                modifier = Modifier.weight(1f),
                            )
                            Column(horizontalAlignment = Alignment.End) {
                                Amount(child.monto.minorUnits, child.moneda, fontWeight = FontWeight.Medium)
                                if (!masked && minor > 0) {
                                    // The share alone keeps the name column wide enough; TalkBack still hears the parent.
                                    val share = percentLabel(child.monto.minorUnits, minor)
                                    val spoken = stringResource(R.string.assistant_card_share_of, share, name)
                                    Muted(share, Modifier.semantics { contentDescription = spoken })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun percentLabel(part: Long, whole: Long): String =
    java.text.NumberFormat.getPercentInstance(Locale.forLanguageTag("es-PE"))
        .apply { maximumFractionDigits = 1 }.format(part.toDouble() / whole)

@Composable
private fun ExpenseFigure(minor: Long, currency: String, total: Long?) {
    Column(horizontalAlignment = Alignment.End) {
        Amount(minor, currency, fontWeight = FontWeight.SemiBold)
        if (total != null) Muted(percentLabel(minor, total))
    }
}

private fun accountIcon(type: String?): ImageVector = when (type) {
    "efectivo" -> Icons.Rounded.Payments
    "ahorro" -> Icons.Rounded.Savings
    "billetera" -> Icons.Rounded.AccountBalanceWallet
    "transporte" -> Icons.Rounded.DirectionsBus
    "tarjeta_credito" -> Icons.Rounded.CreditCard
    else -> Icons.Rounded.AccountBalance
}

private fun accountToneIndex(type: String?): Int = when (type) {
    "efectivo" -> 0
    "ahorro" -> 5
    "billetera" -> 3
    "transporte" -> 2
    "tarjeta_credito" -> 4
    else -> 1
}

/** Bank logo when the issuer is a known brand, otherwise a soft tile with the icon of the account type. */
@Composable
private fun AccountMark(type: String?, bank: String?, preset: String?, name: String) {
    val brand = KipuBrand.from(bank) ?: KipuBrand.from(preset)
    if (brand != null) {
        BrandLogo(brand, fallbackName = name, contentDescription = null, size = 36.dp)
    } else {
        val tone = rememberPastelTones().at(accountToneIndex(type))
        IconTile(accountIcon(type), tone.tile, tone.ink, size = 36)
    }
}

@Composable
private fun BalancesContent(data: AssistantToolData.Balances) {
    val colors = rememberCalmEmeraldColors()
    if (data.cuentas.isEmpty() && data.tarjetas.isEmpty() && data.patrimonio.isEmpty() && data.disponible.isEmpty()) {
        return EmptyRows()
    }
    val cardsOnly = data.cuentas.isEmpty() && data.tarjetas.isNotEmpty()
    if (!cardsOnly && data.disponible.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Muted(stringResource(R.string.assistant_card_available_label))
            data.disponible.forEach {
                Amount(it.monto.minorUnits, it.moneda, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (data.cuentas.isNotEmpty()) {
        SubHeader(stringResource(R.string.assistant_card_accounts))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            data.cuentas.forEach { account ->
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AccountMark(account.tipo, account.banco, account.preset, account.nombre)
                    Column(Modifier.weight(1f)) {
                        RowName(account.nombre)
                        account.afiliadas.forEach { Muted(stringResource(R.string.assistant_account_affiliated, it)) }
                    }
                    Amount(account.saldo.minorUnits, account.moneda, fontWeight = FontWeight.SemiBold,
                        color = if (account.saldo.minorUnits < 0) colors.expenseText else colors.primaryText)
                }
            }
        }
    }
    if (data.tarjetas.isNotEmpty()) {
        if (data.cuentas.isNotEmpty()) HorizontalDivider(color = colors.borderSubtle)
        SubHeader(stringResource(R.string.assistant_card_cards))
        if (cardsOnly) {
            // Only cards were asked for: their own summary takes the headline.
            data.tarjetas.groupBy { it.moneda }.forEach { (currency, cards) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Muted(stringResource(R.string.assistant_card_cards_debt))
                    Amount(cards.sumOf { it.deuda.minorUnits }, currency, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    cards.mapNotNull { it.disponible?.minorUnits }.takeIf { it.isNotEmpty() }?.let { lines ->
                        Muted(stringResource(R.string.assistant_card_cards_available, plainAmount(lines.sum(), currency)))
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            data.tarjetas.forEach { card ->
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AccountMark(card.tipo ?: "tarjeta_credito", card.banco, card.preset, card.nombre)
                    Column(Modifier.weight(1f)) {
                        RowName(card.nombre)
                        card.disponible?.let { Muted(stringResource(R.string.assistant_card_available, plainAmount(it.minorUnits, card.moneda))) }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Amount(card.deuda.minorUnits, card.moneda, fontWeight = FontWeight.SemiBold,
                            color = if (card.deuda.minorUnits > 0) colors.expenseText else colors.primaryText)
                        Muted(stringResource(R.string.assistant_payment_debt))
                    }
                }
            }
        }
    }
    if (!cardsOnly && data.patrimonio.isNotEmpty()) {
        HorizontalDivider(color = colors.borderSubtle)
        val worth = data.patrimonio.map { plainAmount(it.monto.minorUnits, it.moneda) }.joinToString(" · ")
        Muted(stringResource(R.string.assistant_card_worth_value, worth))
    }
}

@Composable
private fun CopyableAnswer(text: String) {
    val context = LocalContext.current
    val label = stringResource(R.string.assistant_copy_answer)
    val copy = {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(context, R.string.assistant_answer_copied, Toast.LENGTH_SHORT).show()
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
        color = rememberCalmEmeraldColors().primaryText,
        modifier = Modifier.pointerInput(text, label) {
            detectTapGestures(onLongPress = { copy() })
        }.semantics {
            onLongClick(label) {
                copy()
                true
            }
        },
    )
}

private enum class FlowType { EXPENSE, INCOME, TRANSFER }

private fun flowType(wire: String?) = when (wire) {
    "ingreso" -> FlowType.INCOME
    "transferencia" -> FlowType.TRANSFER
    else -> FlowType.EXPENSE
}

private data class Tone(val background: Color, val tint: Color, val amount: Color)

@Composable
private fun FlowType.tone(): Tone {
    val colors = rememberCalmEmeraldColors()
    return when (this) {
        FlowType.EXPENSE -> Tone(colors.expenseBg, colors.expenseText, colors.expenseText)
        FlowType.INCOME -> Tone(colors.incomeBg, colors.incomeText, colors.incomeText)
        FlowType.TRANSFER -> Tone(colors.transferBg, colors.transferBlue, colors.transferBlue)
    }
}

private fun FlowType.icon() = when (this) {
    FlowType.EXPENSE -> Icons.Rounded.NorthEast
    FlowType.INCOME -> Icons.Rounded.SouthWest
    FlowType.TRANSFER -> Icons.Rounded.SwapHoriz
}

private fun FlowType.prefix() = when (this) {
    FlowType.EXPENSE -> "−"
    FlowType.INCOME -> "+"
    FlowType.TRANSFER -> ""
}

@Composable
private fun MovementsContent(data: AssistantToolData.Movements) {
    if (data.movimientos.isEmpty()) return EmptyRows()
    data.movimientos.forEach { movement ->
        val type = flowType(movement.tipo)
        val tone = type.tone()
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChatAvatar(movement.avatar.takeUnless { type == FlowType.TRANSFER }, type.icon(), tone.background, tone.tint)
            Column(Modifier.weight(1f)) {
                RowName(movement.nombre)
                val details = listOfNotNull(movement.subtitle, relativeDate(movement.fecha))
                if (details.isNotEmpty()) Muted(details.joinToString(" · "))
            }
            Amount(abs(movement.monto.minorUnits), movement.moneda, color = tone.amount, prefix = type.prefix())
        }
    }
}

@Composable
private fun PaymentsContent(data: AssistantToolData.Payments) {
    val colors = rememberCalmEmeraldColors()
    if (data.pagos.isEmpty()) return EmptyRows()
    data.pagos.forEach { payment ->
        val (icon, label) = when (payment.tipo) {
            "tarjeta" -> Icons.Rounded.CreditCard to R.string.assistant_payment_card
            "cuota" -> Icons.AutoMirrored.Rounded.ReceiptLong to R.string.assistant_payment_installment
            "pago_esperado" -> Icons.Rounded.Autorenew to R.string.assistant_payment_expected
            else -> Icons.Rounded.AccountBalance to R.string.assistant_payment_debt
        }
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChatAvatar(payment.avatar, icon, colors.warningBg, colors.warningText)
            Column(Modifier.weight(1f)) {
                RowName(payment.nombre)
                Muted(listOfNotNull(
                    relativeDate(payment.fecha)?.let { stringResource(R.string.assistant_card_due, it.lowercase()) },
                    if (payment.numero_cuota != null && payment.total_cuotas != null) {
                        stringResource(R.string.assistant_payment_installment_position, payment.numero_cuota, payment.total_cuotas)
                    } else stringResource(label),
                ).joinToString(" · "))
            }
            payment.monto?.let { Amount(it.minorUnits, payment.moneda) }
                ?: Muted(stringResource(R.string.assistant_card_amount_pending), Modifier.width(88.dp))
        }
    }
}

@Composable
private fun SubscriptionsContent(data: AssistantToolData.Subscriptions) {
    val colors = rememberCalmEmeraldColors()
    data.recurrencias.forEach { subscription ->
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChatAvatar(subscription.avatar, Icons.Rounded.Autorenew, colors.warningBg, colors.warningText)
            Column(Modifier.weight(1f)) {
                RowName(subscription.nombre)
                Muted(listOfNotNull(
                    subscription.frecuencia,
                    relativeDate(subscription.fecha)?.let { stringResource(R.string.assistant_card_due, it.lowercase()) },
                    subscription.cuenta,
                ).joinToString(" · "))
            }
            subscription.monto?.let {
                Amount(it.minorUnits, subscription.moneda, prefix = if (subscription.aproximado) "≈ " else "")
            } ?: Muted(stringResource(R.string.assistant_card_amount_pending), Modifier.width(88.dp))
        }
    }
}

@Composable
private fun GoalsContent(data: AssistantToolData.Goals) {
    val colors = rememberCalmEmeraldColors()
    val masked = LocalBalanceMasked.current
    if (data.metas.isEmpty()) return EmptyRows()
    data.metas.forEach { goal ->
        val percent = if (goal.objetivo.minorUnits > 0) {
            GoalProgressCalculator.progressPercent(goal.ahorrado.minorUnits.coerceAtLeast(0), goal.objetivo.minorUnits)
        } else java.math.BigDecimal.ZERO
        val status = when (goal.estado) {
            "completada" -> R.string.assistant_goal_completed
            "archivada" -> R.string.assistant_goal_archived
            "bloqueada" -> R.string.assistant_goal_locked
            else -> null
        }
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTile(Icons.Rounded.Flag, colors.incomeBg, colors.primaryDeep, size = 32)
                RowName(goal.nombre, Modifier.weight(1f))
                if (!masked) {
                    Text("${percent.stripTrailingZeros().toPlainString()} %", style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold, color = colors.primaryText)
                }
            }
            if (!masked) ProgressBar(percent.movePointLeft(2).toFloat(), if (goal.estado == "completada") colors.incomeEmerald else colors.primaryDeep)
            Muted(listOfNotNull(
                stringResource(R.string.assistant_card_of, plainAmount(goal.ahorrado.minorUnits, goal.moneda),
                    plainAmount(goal.objetivo.minorUnits, goal.moneda)),
                status?.let { stringResource(it) },
            ).joinToString(" · "))
        }
    }
}

@Composable
private fun BudgetsContent(data: AssistantToolData.Budgets) {
    val colors = rememberCalmEmeraldColors()
    if (data.presupuestos.isEmpty()) return EmptyRows()
    data.presupuestos.forEach { budget ->
        val consumption = BudgetConsumption(budget.limite.minorUnits, budget.consumido.minorUnits)
        val remaining = consumption.remainingMinor
        val fraction = consumption.percentBps / 10_000f
        val usageLevel = UsageLevel.forPercent(consumption.percentBps / 100.0)
        val (barColor, status) = when {
            consumption.isExceeded -> colors.expenseCoral to R.string.assistant_card_over_limit
            remaining == 0L -> colors.expenseCoral to R.string.assistant_card_limit_reached
            usageLevel == UsageLevel.NEAR_LIMIT || usageLevel == UsageLevel.EXCEEDED -> colors.nearLimitOrange to R.string.assistant_card_near_limit
            else -> colors.primaryDeep to null
        }
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTile(Icons.Rounded.PieChart, colors.incomeBg, colors.primaryDeep, size = 32)
                RowName(budget.nombre, Modifier.weight(1f))
                if (!LocalBalanceMasked.current) {
                    Text("${consumption.percentWhole} %", style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold, color = colors.primaryText)
                }
            }
            if (!LocalBalanceMasked.current) ProgressBar(fraction, barColor)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted(
                    stringResource(R.string.assistant_card_of, plainAmount(budget.consumido.minorUnits, budget.moneda),
                        plainAmount(budget.limite.minorUnits, budget.moneda)),
                    Modifier.weight(1f),
                )
                status?.let {
                    // Text label next to the color, so the state never depends on color alone.
                    Text(stringResource(it), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        color = if (consumption.isExceeded) colors.expenseText else colors.warningText)
                }
            }
            Muted(stringResource(
                if (remaining < 0) R.string.assistant_card_budget_exceeded else R.string.assistant_card_budget_remaining,
                plainAmount(abs(remaining), budget.moneda),
            ))
        }
    }
}

@Composable
private fun DebtsContent(data: AssistantToolData.Debts) {
    val colors = rememberCalmEmeraldColors()
    if (data.deudas.isEmpty()) return EmptyRows()
    data.deudas.forEach { debt ->
        val owed = debt.direccion == "me_deben"
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(
                Icons.Rounded.AccountBalance,
                if (owed) colors.incomeBg else colors.expenseBg,
                if (owed) colors.incomeText else colors.expenseText,
            )
            Column(Modifier.weight(1f)) {
                RowName(debt.nombre)
                Muted(stringResource(if (owed) R.string.assistant_card_owed_to_me else R.string.assistant_card_i_owe))
                val next = listOfNotNull(
                    debt.proxima_cuota?.let { plainAmount(it.minorUnits, debt.moneda) },
                    relativeDate(debt.proxima_fecha),
                ).joinToString(" · ")
                if (next.isNotEmpty()) Muted(stringResource(R.string.assistant_card_next_due, next))
            }
            Amount(debt.saldo_pendiente.minorUnits, debt.moneda, color = if (owed) colors.incomeText else colors.expenseText)
        }
    }
}

@Composable
private fun CashFlowContent(data: AssistantToolData.CashFlow) {
    val colors = rememberCalmEmeraldColors()
    val tones = rememberPastelTones()
    val masked = LocalBalanceMasked.current
    if (data.totales.isEmpty()) return EmptyRows()
    data.totales.forEach { total ->
        val maximum = maxOf(total.ingresos.minorUnits, total.gastos.minorUnits, 1L)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(R.string.assistant_card_income, total.ingresos.minorUnits, colors.incomeEmerald),
                Triple(R.string.assistant_card_expense, total.gastos.minorUnits, colors.expenseCoral),
                Triple(R.string.assistant_card_net, total.ahorro_neto.minorUnits, null),
            ).forEach { (label, minor, bar) ->
                Column(
                    Modifier.fillMaxWidth().background(tones.at(1).tile, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                            color = colors.primaryText, modifier = Modifier.weight(1f))
                        Amount(minor, total.moneda, color = if (minor < 0) colors.expenseText else colors.primaryText,
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                    }
                    if (bar != null && !masked) ProgressBar(minor.toFloat() / maximum, bar)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- help, suggestions

@Composable
private fun HelpCard(help: AssistantBlock.Help, enabled: Boolean, onOpenRoute: (String) -> Unit) {
    val colors = rememberCalmEmeraldColors()
    BlockSurface {
        help.steps.forEachIndexed { index, step ->
            Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp).background(colors.incomeBg, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primaryDeep)
                }
                Text(helpStepText(assistantDisplayText(step)), style = MaterialTheme.typography.bodyMedium, color = colors.primaryText,
                    modifier = Modifier.weight(1f).padding(top = 4.dp))
            }
        }
        OutlinedButton(
            onClick = { onOpenRoute(help.route) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.primaryDeep),
        ) {
            Text(
                routeLabel(help.route)?.let { stringResource(R.string.assistant_go_to, it) } ?: stringResource(R.string.assistant_open_screen),
                color = colors.primaryDeep, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
        }
    }
}

private val helpEmphasis = Regex("""\*\*([^*]+)\*\*""")

private fun helpStepText(step: String) = buildAnnotatedString {
    var offset = 0
    for (match in helpEmphasis.findAll(step)) {
        append(step.substring(offset, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
        offset = match.range.last + 1
    }
    append(step.substring(offset))
}

@Composable
private fun SuggestionChips(options: List<Pair<String, String>>, enabled: Boolean, onSuggestion: (String) -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, option) ->
            Surface(
                onClick = { onSuggestion(id) },
                enabled = enabled,
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.primaryDeep.copy(alpha = 0.5f)),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button },
            ) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(assistantDisplayText(option), style = MaterialTheme.typography.labelLarge, color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- proposals

private enum class ProposalTone { EXPENSE, INCOME, TRANSFER, NEUTRAL, DESTRUCTIVE }

private data class ProposalView(
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val tone: ProposalTone,
    val amount: Long? = null,
    val currency: String? = null,
    val rows: List<Pair<String, String>> = emptyList(),
    /** Null when confirming uses the default label and continues in the form. */
    @StringRes val confirmLabel: Int? = R.string.assistant_action_confirm,
    @StringRes val doneLabel: Int = R.string.assistant_done_generic,
    val receiptLines: List<ReceiptLine> = emptyList(),
)

@Composable
private fun proposalView(proposal: AssistantBlock.Proposal, phrase: String): ProposalView {
    val action = proposal.action
    val target = proposal.review
    val parser = remember { LocalRuleParser() }
    val phraseCurrency = remember(phrase) { (parser.explicitCurrency(phrase) ?: Currency.PEN).name }
    val fallbackIcon = remember { resolveCategoryIcon("") }
    fun rows(vararg pairs: Pair<Int, String?>): List<Pair<Int, String>> =
        pairs.mapNotNull { (label, value) -> value?.takeIf(String::isNotBlank)?.let { label to it } }
    @Composable
    fun List<Pair<Int, String>>.labeled() = map { (label, value) -> stringResource(label) to value }
    return when (action) {
        is AssistantAction.Creation -> {
            val payload = action.preview?.payload ?: action.payload
            when (action.kind) {
                CreationKind.MOVEMENTS -> {
                    val movements = payload.movimientos.orEmpty()
                    val single = movements.singleOrNull()
                    if (single != null && action.receipt != null) {
                        val merchant = single.comercio_sugerido ?: single.comercio ?: single.comercio_dicho
                        ProposalView(
                            title = stringResource(R.string.assistant_proposal_receipt),
                            subtitle = merchant,
                            icon = single.categoria?.let(::resolveCategoryIcon)?.takeIf { it != fallbackIcon }
                                ?: Icons.AutoMirrored.Rounded.ReceiptLong,
                            tone = ProposalTone.EXPENSE,
                            amount = single.monto?.toMinor(), currency = action.receipt.moneda.name,
                            rows = rows(
                                R.string.assistant_field_merchant to merchant,
                                R.string.assistant_field_date to (relativeDate(single.fecha) ?: stringResource(R.string.assistant_today)),
                                R.string.assistant_field_account to single.cuenta,
                                R.string.assistant_field_category to single.categoria,
                            ).labeled(),
                            receiptLines = receiptLines(single.nota),
                            doneLabel = R.string.assistant_done_registered,
                        )
                    } else if (single != null) {
                        val income = single.tipo == "ingreso"
                        val categoryIcon = single.categoria?.let(::resolveCategoryIcon)?.takeIf { it != fallbackIcon }
                        ProposalView(
                            title = stringResource(if (income) R.string.assistant_proposal_income else R.string.assistant_proposal_expense),
                            subtitle = single.categoria,
                            icon = categoryIcon ?: if (income) Icons.Rounded.SouthWest else Icons.Rounded.NorthEast,
                            tone = if (income) ProposalTone.INCOME else ProposalTone.EXPENSE,
                            amount = single.monto?.toMinor(), currency = action.receipt?.moneda?.name ?: phraseCurrency,
                            rows = rows(
                                R.string.assistant_field_description to (single.nota ?: single.producto ?: single.comercio_sugerido
                                    ?: single.comercio ?: single.comercio_dicho),
                                R.string.assistant_field_account to single.cuenta,
                                R.string.assistant_field_category to single.categoria,
                                R.string.assistant_field_date to (relativeDate(single.fecha) ?: stringResource(R.string.assistant_today)),
                            ).labeled(),
                            doneLabel = R.string.assistant_done_registered,
                        )
                    } else {
                        ProposalView(
                            title = stringResource(R.string.assistant_proposal_movements, movements.size),
                            subtitle = null,
                            icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                            tone = ProposalTone.NEUTRAL,
                            rows = movements.map { movement ->
                                val name = movement.nota ?: movement.comercio_sugerido ?: movement.comercio ?: movement.categoria
                                    ?: stringResource(if (movement.tipo == "ingreso") R.string.assistant_proposal_income else R.string.assistant_proposal_expense)
                                val sign = if (movement.tipo == "ingreso") "+" else "−"
                                val amount = movement.monto?.let {
                                    formatMoneyTextDisplay(sign + formatMinorUnits(it.toMinor()),
                                        currencySymbolOf(phraseCurrency), LocalBalanceMasked.current)
                                }
                                name to (amount ?: "—")
                            },
                            doneLabel = R.string.assistant_done_registered,
                        )
                    }
                }
                CreationKind.TRANSFER -> {
                    val transfer = payload.transferencia
                    ProposalView(
                        stringResource(R.string.assistant_proposal_transfer), transfer?.nota, Icons.Rounded.SwapHoriz, ProposalTone.TRANSFER,
                        transfer?.monto?.toMinor(), phraseCurrency,
                        rows(
                            R.string.assistant_field_from to transfer?.cuenta_origen,
                            R.string.assistant_field_to to transfer?.cuenta_destino,
                            R.string.assistant_field_date to relativeDate(transfer?.fecha),
                        ).labeled(),
                        confirmLabel = null,
                    )
                }
                CreationKind.GOAL -> {
                    val goal = payload.meta
                    ProposalView(
                        stringResource(R.string.assistant_proposal_goal), goal?.nombre, Icons.Rounded.Flag, ProposalTone.NEUTRAL,
                        goal?.monto_objetivo?.toMinor(), phraseCurrency,
                        rows(
                            R.string.assistant_field_account to goal?.cuenta,
                            R.string.assistant_field_deadline to relativeDate(goal?.fecha_limite),
                        ).labeled(),
                        confirmLabel = null,
                    )
                }
                CreationKind.BUDGET -> {
                    val budget = payload.presupuesto
                    ProposalView(
                        stringResource(R.string.assistant_proposal_budget), budget?.nombre, Icons.Rounded.PieChart, ProposalTone.NEUTRAL,
                        budget?.limite?.toMinor(), action.preview?.insightBudget?.moneda ?: phraseCurrency,
                        rows(
                            R.string.assistant_field_categories to budget?.categorias?.joinToString(", "),
                            R.string.assistant_field_period to budget?.periodo?.replaceFirstChar { it.uppercase() },
                        ).labeled(),
                        confirmLabel = R.string.assistant_action_confirm.takeIf { action.preview?.insightBudget != null },
                    )
                }
                CreationKind.DEBT -> {
                    val debt = payload.deuda
                    val receivable = debt?.direccion == "me_deben"
                    ProposalView(
                        stringResource(if (receivable) R.string.assistant_proposal_debt_receivable else R.string.assistant_proposal_debt_payable),
                        debt?.contraparte, Icons.Rounded.AccountBalance,
                        if (receivable) ProposalTone.INCOME else ProposalTone.EXPENSE,
                        debt?.monto?.toMinor(), phraseCurrency,
                        rows(
                            R.string.assistant_field_installments to debt?.cuotas?.numero?.let { stringResource(R.string.assistant_installments_value, it) },
                            R.string.assistant_field_deadline to relativeDate(debt?.fecha_vencimiento),
                            R.string.assistant_field_account to debt?.cuenta,
                        ).labeled(),
                        confirmLabel = null,
                    )
                }
                CreationKind.SUBSCRIPTION -> {
                    val subscription = payload.suscripcion
                    ProposalView(
                        stringResource(if (subscription?.ingreso == true) R.string.assistant_proposal_recurring_income else R.string.assistant_proposal_subscription),
                        subscription?.comercio_sugerido ?: subscription?.comercio ?: subscription?.comercio_dicho,
                        Icons.Rounded.Autorenew,
                        if (subscription?.ingreso == true) ProposalTone.INCOME else ProposalTone.EXPENSE,
                        subscription?.monto?.toMinor(), phraseCurrency,
                        rows(
                            R.string.assistant_field_frequency to subscription?.frecuencia?.replaceFirstChar { it.uppercase() },
                            R.string.assistant_field_next_date to relativeDate(subscription?.proxima_fecha),
                            R.string.assistant_field_account to subscription?.cuenta,
                            R.string.assistant_field_category to subscription?.categoria,
                        ).labeled(),
                        confirmLabel = null,
                    )
                }
                CreationKind.INSTALLMENTS -> {
                    val purchase = payload.compra_en_cuotas
                    ProposalView(
                        stringResource(R.string.assistant_proposal_installments),
                        purchase?.nota ?: purchase?.producto ?: purchase?.comercio_sugerido ?: purchase?.comercio,
                        Icons.Rounded.CreditCard, ProposalTone.EXPENSE,
                        purchase?.monto?.toMinor(), phraseCurrency,
                        rows(
                            R.string.assistant_field_installments to purchase?.cuotas?.let { stringResource(R.string.assistant_installments_value, it) },
                            R.string.assistant_field_account to purchase?.cuenta,
                            R.string.assistant_field_category to purchase?.categoria,
                            R.string.assistant_field_date to relativeDate(purchase?.fecha),
                        ).labeled(),
                        confirmLabel = null,
                    )
                }
            }
        }
        is AssistantAction.VoidMovement -> ProposalView(
            stringResource(R.string.assistant_proposal_void), target?.name, Icons.Rounded.Block, ProposalTone.DESTRUCTIVE,
            target?.amountMinor?.let(::abs), target?.currency,
            rows(R.string.assistant_field_date to relativeDate(target?.date)).labeled(),
            R.string.assistant_action_void, R.string.assistant_done_voided,
        )
        is AssistantAction.Recategorize -> ProposalView(
            stringResource(R.string.assistant_proposal_recategorize), target?.name, Icons.Outlined.Category, ProposalTone.NEUTRAL,
            target?.amountMinor?.let(::abs), target?.currency,
            rows(
                R.string.assistant_field_category to target?.categoryName,
                R.string.assistant_field_date to relativeDate(target?.date),
            ).labeled(),
        )
        is AssistantAction.Contribute -> ProposalView(
            stringResource(R.string.assistant_proposal_contribute), target?.name, Icons.Rounded.Savings, ProposalTone.INCOME,
            action.amount.minorUnits.takeIf { target != null }, target?.currency,
            rows(
                R.string.assistant_field_account to target?.accountName,
                R.string.assistant_field_deadline to relativeDate(target?.date),
            ).labeled(),
            confirmLabel = R.string.assistant_action_contribute,
        )
        is AssistantAction.PayCard -> ProposalView(
            stringResource(R.string.assistant_proposal_pay_card), target?.name, Icons.Rounded.CreditCard, ProposalTone.TRANSFER,
            action.amount?.minorUnits?.takeIf { target != null }, target?.currency,
            rows(
                R.string.assistant_field_account to target?.accountName,
                R.string.assistant_field_date to relativeDate(target?.effectiveDate),
            ).labeled(),
            confirmLabel = R.string.assistant_action_pay,
        )
        is AssistantAction.ResolvePayment -> ProposalView(
            stringResource(R.string.assistant_proposal_resolve), target?.name, Icons.Rounded.EventAvailable, ProposalTone.NEUTRAL,
            target?.amountMinor, target?.currency,
            rows(
                R.string.assistant_field_deadline to relativeDate(target?.date),
                R.string.assistant_field_date to relativeDate(target?.effectiveDate),
            ).labeled(),
            R.string.assistant_action_resolve,
        )
        is AssistantAction.ArchiveGoal -> ProposalView(
            stringResource(R.string.assistant_proposal_archive_goal), target?.name, Icons.Rounded.Archive,
            ProposalTone.DESTRUCTIVE, confirmLabel = R.string.assistant_action_archive, doneLabel = R.string.assistant_done_archived,
        )
        is AssistantAction.DeleteGoal -> ProposalView(
            stringResource(R.string.assistant_proposal_delete_goal), target?.name, Icons.Rounded.DeleteOutline,
            ProposalTone.DESTRUCTIVE, confirmLabel = R.string.assistant_action_delete, doneLabel = R.string.assistant_done_deleted,
        )
        is AssistantAction.CloseBudget -> ProposalView(
            stringResource(R.string.assistant_proposal_close_budget), target?.name, Icons.Rounded.TaskAlt,
            ProposalTone.DESTRUCTIVE, target?.amountMinor, target?.currency,
            rows(R.string.assistant_field_deadline to relativeDate(target?.date)).labeled(),
            confirmLabel = R.string.assistant_action_close, doneLabel = R.string.assistant_done_closed,
        )
    }
}

@Composable
private fun ProposalCard(
    proposal: AssistantBlock.Proposal,
    state: AssistantProposalState,
    phrase: String,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onOpenRoute: (String) -> Unit,
    canAnswer: Boolean,
    onAnswer: (String) -> Unit,
    onSplit: () -> Unit,
) {
    val creation = proposal.action as? AssistantAction.Creation
    val question = creation?.preview?.guidance?.question
    if (state == AssistantProposalState.Followed) {
        question?.let { CopyableAnswer(stringResource(it.labelRes())) }
        return
    }
    val colors = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val view = proposalView(proposal, creation?.preview?.guidance?.originalPhrase ?: phrase)
    val blocker = proposal.confirmBlocker(phrase)
    val tone = when (view.tone) {
        ProposalTone.EXPENSE -> Tone(colors.expenseBg, colors.expenseText, colors.expenseText)
        ProposalTone.INCOME -> Tone(colors.incomeBg, colors.incomeText, colors.incomeText)
        ProposalTone.TRANSFER -> Tone(colors.transferBg, colors.transferBlue, colors.transferBlue)
        ProposalTone.NEUTRAL -> Tone(colors.incomeBg, colors.primaryDeep, colors.primaryText)
        ProposalTone.DESTRUCTIVE -> Tone(scheme.errorContainer, scheme.onErrorContainer, colors.primaryText)
    }
    val prefix = when (view.tone) {
        ProposalTone.EXPENSE -> "−"
        ProposalTone.INCOME -> "+"
        else -> ""
    }
    val destructive = view.tone == ProposalTone.DESTRUCTIVE
    val avatar = creation?.preview?.avatar ?: proposal.review?.avatar
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    BlockSurface {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (avatar == null) IconTile(view.icon, tone.background, tone.tint, size = 48)
            else ChatAvatar(avatar, view.icon, tone.background, tone.tint, size = 48)
            Column(Modifier.weight(1f)) {
                Text(assistantDisplayText(view.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.primaryText,
                    modifier = Modifier.semantics { heading() })
                view.subtitle?.let { Muted(it) }
            }
            if (!largeFont) view.amount?.let {
                Amount(it, view.currency, color = tone.amount, prefix = prefix,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        if (largeFont) view.amount?.let {
            Amount(it, view.currency, modifier = Modifier.align(Alignment.End), color = tone.amount, prefix = prefix,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (view.rows.isNotEmpty()) {
            HorizontalDivider(color = colors.borderSubtle)
            view.rows.forEach { (label, value) ->
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
                    Text(assistantDisplayText(value), style = MaterialTheme.typography.bodyMedium, color = colors.primaryText, textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f))
                }
            }
        }
        val receipt = creation?.receipt
        val duplicate = creation?.preview?.duplicateMovementId
        if (duplicate != null) {
            RouteLink(stringResource(R.string.assistant_receipt_possible_duplicate), enabled,
                { onOpenRoute("movements/history?transactionId=${Uri.encode(duplicate)}") })
        } else if (creation?.preview?.duplicateReceipt == true) {
            Muted(stringResource(R.string.assistant_receipt_duplicate))
        }
        if (receipt != null && receipt.items.isNotEmpty()) {
            MovementLineItemsTable(receipt.items, receipt.moneda.name, initiallyExpanded = true)
        } else if (view.receiptLines.isNotEmpty()) {
            ReceiptItems(view.receiptLines, view.currency)
        }
        if (creation?.preview?.canSplitReceipt == true &&
            (state == AssistantProposalState.Idle || state is AssistantProposalState.Failed)) {
            TextButton(onClick = onSplit, enabled = enabled) {
                Text(stringResource(R.string.assistant_receipt_split))
            }
        }
        when (state) {
            is AssistantProposalState.Registered -> if (creation?.kind == CreationKind.BUDGET) {
                RouteLink(stringResource(R.string.assistant_insight_budget_created), enabled,
                    { onOpenRoute("budgets/${Uri.encode(state.movementId)}") })
            } else RouteLink(
                stringResource(R.string.assistant_registered_movement), enabled,
                { onOpenRoute("movements/history?transactionId=${Uri.encode(state.movementId)}") },
            )
            AssistantProposalState.Done -> Row(
                Modifier.fillMaxWidth().background(colors.incomeBg, RoundedCornerShape(12.dp)).padding(12.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.incomeText, modifier = Modifier.size(20.dp))
                Text(stringResource(view.doneLabel), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = colors.incomeText)
            }
            is AssistantProposalState.Failed -> {
                Text(
                    stringResource(state.error.messageRes), style = MaterialTheme.typography.bodyMedium, color = scheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                val canRetry = blocker == null && state.error !in setOf(
                    AssistantActionError.INTERRUPTED, AssistantActionError.CHANGED, AssistantActionError.INCOMPLETE,
                    AssistantActionError.CURRENCY,
                )
                ProposalButtons(
                    secondary = if (blocker == null) R.string.assistant_action_edit else null,
                    primary = if (blocker == null) view.confirmLabel ?: R.string.assistant_action_confirm else R.string.assistant_action_edit,
                    destructive = destructive && canRetry,
                    confirming = false, enabled = enabled,
                    onSecondary = onEdit, onPrimary = if (canRetry) onConfirm else onEdit,
                    primaryEnabled = canRetry || blocker != null,
                )
            }
            else -> {
                val confirming = state == AssistantProposalState.Confirming
                if (destructive && !confirming && blocker == null) Muted(stringResource(R.string.assistant_destructive_hint))
                if (blocker != null) {
                    val message = when (creation?.preview?.missingMovementField) {
                        "TYPE" -> R.string.assistant_missing_movement_type
                        "AMOUNT" -> R.string.assistant_missing_movement_amount
                        "CATEGORY" -> R.string.assistant_missing_movement_category
                        "ACCOUNT" -> R.string.assistant_missing_movement_account
                        "MERCHANT" -> R.string.assistant_follow_up_merchant_hint
                        else -> if (proposal.review == null) R.string.assistant_action_target_missing else blocker.messageRes
                    }
                    if (question == null) Muted(stringResource(message))
                    else {
                        Text(stringResource(question.labelRes()), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                        if (question.options.isNotEmpty()) {
                            SuggestionChips(question.options.map { it.id to it.label }, canAnswer, onAnswer)
                        }
                    }
                    ProposalButtons(null, R.string.assistant_action_edit, false, confirming, enabled, onEdit, onEdit)
                } else {
                    ProposalButtons(R.string.assistant_action_edit, view.confirmLabel ?: R.string.assistant_action_confirm,
                        destructive, confirming, enabled, onEdit, onConfirm)
                }
            }
        }
    }
}

private fun ProposalQuestion.labelRes(): Int = when {
    field == FollowUpField.MERCHANT -> R.string.assistant_follow_up_merchant
    income -> R.string.assistant_follow_up_income_account
    else -> R.string.assistant_follow_up_account
}

/** One printed line of a receipt as the server writes it in the note: "2× Leche gloria PEN 5.40". */
private data class ReceiptLine(val quantity: String, val description: String, val minor: Long?)

private val receiptLinePattern = Regex("""^(\S+)× (.+?)(?: [A-Z]{3} (-?\d+(?:\.\d{1,2})?))?$""")

private fun receiptLines(note: String?): List<ReceiptLine> =
    note?.removeSuffix(" …")?.split("; ").orEmpty().mapNotNull { line ->
        receiptLinePattern.matchEntire(line.trim())?.destructured?.let { (quantity, description, amount) ->
            ReceiptLine(quantity, description, amount.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong())
        }
    }

private const val RECEIPT_PREVIEW_LINES = 4

@Composable
private fun ReceiptItems(lines: List<ReceiptLine>, currency: String?) {
    val colors = rememberCalmEmeraldColors()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val visible = if (expanded) lines else lines.take(RECEIPT_PREVIEW_LINES)
    Column(
        Modifier.fillMaxWidth().background(colors.pillTrack, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.size(16.dp))
            Text(
                pluralStringResource(R.plurals.assistant_receipt_items, lines.size, lines.size),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText,
                modifier = Modifier.semantics { heading() },
            )
        }
        visible.forEach { line ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "${line.quantity}×", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted,
                    modifier = Modifier.widthIn(min = 28.dp),
                )
                Text(
                    assistantDisplayText(line.description), style = MaterialTheme.typography.bodyMedium, color = colors.primaryText,
                    modifier = Modifier.weight(1f),
                )
                line.minor?.let { Amount(it, currency, fontWeight = FontWeight.Medium) }
            }
        }
        if (lines.size > RECEIPT_PREVIEW_LINES) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    if (expanded) stringResource(R.string.assistant_receipt_items_less)
                    else pluralStringResource(R.plurals.assistant_receipt_items_more, lines.size - RECEIPT_PREVIEW_LINES, lines.size - RECEIPT_PREVIEW_LINES),
                    color = colors.primaryDeep, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(4.dp))
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null,
                    tint = colors.primaryDeep, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun ProposalButtons(
    @StringRes secondary: Int?,
    @StringRes primary: Int,
    destructive: Boolean,
    confirming: Boolean,
    enabled: Boolean,
    onSecondary: () -> Unit,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean = true,
) {
    val colors = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val stacked = LocalConfiguration.current.screenWidthDp < 400 || LocalDensity.current.fontScale >= 1.3f
    val buttons: @Composable (Modifier) -> Unit = { width ->
        if (secondary != null) {
            OutlinedButton(
                onClick = onSecondary,
                enabled = enabled && !confirming,
                modifier = width.heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (enabled && !confirming) colors.primaryDeep else colors.borderSubtle),
            ) {
                Text(stringResource(secondary), color = colors.primaryDeep, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
        Button(
            onClick = onPrimary,
            enabled = enabled && !confirming && primaryEnabled,
            modifier = width.heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = if (destructive) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
            else ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
        ) {
            if (confirming) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.secondaryMuted)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.assistant_action_confirming), textAlign = TextAlign.Center)
            } else {
                Text(stringResource(primary), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
    if (stacked) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            buttons(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            buttons(Modifier.weight(1f))
        }
    }
}
