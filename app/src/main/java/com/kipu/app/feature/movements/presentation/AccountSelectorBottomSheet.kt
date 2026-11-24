package com.kipu.app.feature.movements.presentation

import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.rememberKipuColors

// Design tokens per docs/design/KIPU_UI_PASTEL_PROMPTS_AND_REFERENCE.md Reference A R3
// and the "Selector de cuenta (global)" board of the live canvas.
private val AndeanTealPrimary: Color @Composable get() = rememberKipuColors().primary
private val SurfaceRow: Color @Composable get() = rememberKipuColors().surface
private val SurfaceSelectedMint: Color @Composable get() = rememberKipuColors().selectedSurface
private val BorderNeutralSlate: Color @Composable get() = rememberKipuColors().border
private val TextPrimarySlate: Color @Composable get() = rememberKipuColors().inkPrimary
private val TextSecondarySlate: Color @Composable get() = rememberKipuColors().inkSecondary
private val TextPillInactive: Color @Composable get() = rememberKipuColors().inkSecondary
private val DragHandleSlate: Color @Composable get() = rememberKipuColors().dragHandle
private val MintBadgeContent: Color @Composable get() = rememberKipuColors().positive
private val CoralDebtText: Color @Composable get() = rememberKipuColors().debt

/**
 * What the selector is choosing. It never replaces the caller's own filtering (currency,
 * "different from the source"), it only enforces the instrument rules every flow shares:
 * income never lands on a credit card and a card picked as transfer destination is a card payment.
 */
enum class AccountSelectorPurpose {
    /** Legacy behavior: [AccountSelectorBottomSheet]'s `allowCreditCards` decides. */
    GENERIC,

    /** Expense: accounts, cash and credit cards. */
    EXPENSE_SOURCE,

    /** Income: accounts and cash only; credit cards are never offered. */
    INCOME_DESTINATION,

    /** Transfer origin: own money only (accounts and cash). */
    TRANSFER_SOURCE,

    /** Source of a credit-card payment: liquid accounts only. */
    CARD_PAYMENT,

    /** Transfer destination: accounts, cash and credit cards (registered as a card payment). */
    TRANSFER_DESTINATION,

    /** Premium history filter: multi-select over accounts and cards, no "+ Nueva cuenta". */
    FILTER,
}

/** Copy and card rules per [AccountSelectorPurpose], so every caller shows the same wording. */
object AccountSelectorDefaults {
    fun title(purpose: AccountSelectorPurpose): String = when (purpose) {
        AccountSelectorPurpose.EXPENSE_SOURCE,
        AccountSelectorPurpose.TRANSFER_SOURCE,
        AccountSelectorPurpose.CARD_PAYMENT -> "Seleccionar cuenta de origen"
        AccountSelectorPurpose.INCOME_DESTINATION,
        AccountSelectorPurpose.TRANSFER_DESTINATION -> "Seleccionar cuenta destino"
        AccountSelectorPurpose.FILTER -> "Filtrar por cuenta o tarjeta"
        AccountSelectorPurpose.GENERIC -> "Seleccionar cuenta"
    }

    fun subtitle(purpose: AccountSelectorPurpose): String = when (purpose) {
        AccountSelectorPurpose.EXPENSE_SOURCE -> "Elige de dónde se descuenta el gasto"
        AccountSelectorPurpose.INCOME_DESTINATION -> "Elige dónde recibir el ingreso"
        AccountSelectorPurpose.TRANSFER_SOURCE -> "Elige desde dónde sale el dinero"
        AccountSelectorPurpose.CARD_PAYMENT -> "Elige la cuenta de origen del pago de tarjeta"
        AccountSelectorPurpose.TRANSFER_DESTINATION -> "Elige a dónde llega el dinero"
        AccountSelectorPurpose.FILTER -> "Puedes elegir varias"
        AccountSelectorPurpose.GENERIC -> "Selecciona la cuenta para este gasto"
    }

    /** Whether credit cards may appear for [purpose]; GENERIC defers to the caller's flag. */
    fun allowsCreditCards(purpose: AccountSelectorPurpose, callerAllows: Boolean): Boolean = when (purpose) {
        AccountSelectorPurpose.GENERIC -> callerAllows
        AccountSelectorPurpose.INCOME_DESTINATION,
        AccountSelectorPurpose.CARD_PAYMENT,
        AccountSelectorPurpose.TRANSFER_SOURCE -> false
        AccountSelectorPurpose.EXPENSE_SOURCE,
        AccountSelectorPurpose.TRANSFER_DESTINATION,
        AccountSelectorPurpose.FILTER -> callerAllows
    }
}

private enum class InstrumentFilter {
    ALL,
    ACCOUNTS,
    CARDS,
    CASH,
    WALLETS,
}

private sealed interface SelectorItem {
    data class AccountItem(val account: Account) : SelectorItem
    data class CardItem(val card: CreditCard) : SelectorItem
    data class DebitCardItem(val card: DebitCard) : SelectorItem
    data class FilterReference(val id: String, val label: String, val group: InstrumentFilter) : SelectorItem
}

/**
 * Global account/card selector shared by Registrar movimiento, Editar movimiento and the Premium
 * history filters.
 *
 * Filters Todas / Cuentas / Tarjetas / Efectivo with live counts (the Tarjetas pill disappears when
 * cards are not allowed), brand logo rows with balance (masked through [LocalBalanceMasked]; a
 * missing balance is never shown as S/ 0.00), affiliated Yape/Plin wallets labelled as sharing the
 * linked account balance, and a temporary selection confirmed with "Listo".
 *
 * Context:
 * - [purpose] enforces card rules (income never offers cards; transfer destination presents cards
 *   as a card payment) and, with [AccountSelectorDefaults], gives the copy per flow.
 * - [multiSelect] (or [AccountSelectorPurpose.FILTER]) toggles rows and reports both id sets
 *   through [onSelectionConfirmed]; "Listo" stays enabled so an empty set clears the filter.
 * - [balancesLoaded] tells a balance that is still loading ("Consultando saldo") apart from one
 *   that is not available ("Saldo no disponible").
 * - [debitCards] are listed only by callers that choose the debit card itself (statement import);
 *   they share the Tarjetas filter and report through [onDebitCardSelected].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSelectorBottomSheet(
    onDismissRequest: () -> Unit,
    accounts: List<Account>,
    modifier: Modifier = Modifier,
    creditCards: List<CreditCard> = emptyList(),
    selectedAccountId: String? = null,
    selectedCardId: String? = null,
    allowCreditCards: Boolean = true,
    mostUsedAccountId: String? = null,
    accountBalances: Map<String, Money> = emptyMap(),
    cardDebts: Map<String, Money> = emptyMap(),
    cardAvailableCredits: Map<String, Money> = emptyMap(),
    title: String = "Seleccionar cuenta",
    subtitle: String = "Selecciona la cuenta para este gasto",
    onAccountSelected: (Account) -> Unit = {},
    onCardSelected: (CreditCard) -> Unit = {},
    onAccountIdSelected: ((String) -> Unit)? = null,
    onCardIdSelected: ((String) -> Unit)? = null,
    onNewAccountClick: () -> Unit = {},
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    purpose: AccountSelectorPurpose = AccountSelectorPurpose.GENERIC,
    multiSelect: Boolean = purpose == AccountSelectorPurpose.FILTER,
    selectedAccountIds: Set<String> = emptySet(),
    selectedCardIds: Set<String> = emptySet(),
    onSelectionConfirmed: ((accountIds: Set<String>, cardIds: Set<String>) -> Unit)? = null,
    balancesLoaded: Boolean = false,
    showNewAccountAction: Boolean = purpose != AccountSelectorPurpose.FILTER,
    confirmLabel: String = "Listo",
    debitCards: List<DebitCard> = emptyList(),
    onDebitCardSelected: (DebitCard) -> Unit = {},
    historyAccountOptions: List<MovementReferenceOption> = emptyList(),
    historyCardOptions: List<MovementReferenceOption> = emptyList(),
    historyWalletOptions: List<MovementReferenceOption> = emptyList(),
) {
    var tempSelectedAccountId by remember(selectedAccountId) { mutableStateOf(selectedAccountId) }
    var tempSelectedCardId by remember(selectedCardId) { mutableStateOf(selectedCardId) }
    var tempAccountIds by remember(selectedAccountIds) { mutableStateOf(selectedAccountIds) }
    var tempCardIds by remember(selectedCardIds) { mutableStateOf(selectedCardIds) }
    var activeFilter by remember { mutableStateOf(InstrumentFilter.ALL) }
    val cardsAllowed = AccountSelectorDefaults.allowsCreditCards(purpose, allowCreditCards)
    val forHistory = purpose == AccountSelectorPurpose.FILTER
    val cardsArePaymentTargets = purpose == AccountSelectorPurpose.TRANSFER_DESTINATION

    // Derive counts directly from live data
    val validAccounts = remember(accounts, purpose) {
        accounts.filter {
            it.type != AccountType.CREDIT_LIABILITY &&
                (purpose != AccountSelectorPurpose.INCOME_DESTINATION || it.type != AccountType.TRANSPORT_CARD)
        }
    }
    val accountsById = remember(accounts) { accounts.associateBy { it.id.value } }
    val accountsOnly = remember(validAccounts) {
        validAccounts.filter { it.type != AccountType.CASH }
    }
    val cashAccounts = remember(validAccounts) {
        validAccounts.filter { it.type == AccountType.CASH }
    }
    val cards = remember(creditCards, cardsAllowed) {
        if (cardsAllowed) creditCards else emptyList()
    }

    val wallets = if (forHistory) accountsOnly.filter { it.type == AccountType.DIGITAL_WALLET } else emptyList()
    val accountItems = (accountsOnly - wallets.toSet()).map { SelectorItem.AccountItem(it) } +
        historyAccountOptions.map { SelectorItem.FilterReference(it.id, it.label, InstrumentFilter.ACCOUNTS) }
    val walletItems = wallets.map { SelectorItem.AccountItem(it) } +
        historyWalletOptions.map { SelectorItem.FilterReference(it.id, it.label, InstrumentFilter.WALLETS) }
    val cardItems = cards.map { SelectorItem.CardItem(it) } + debitCards.map { SelectorItem.DebitCardItem(it) } +
        historyCardOptions.map { SelectorItem.FilterReference(it.id, it.label, InstrumentFilter.CARDS) }
    val selectableCardIds = (cards + debitCards).map { it.id.value }.toSet() + historyCardOptions.map { it.id }
    val cashItems = cashAccounts.map { SelectorItem.AccountItem(it) }
    val accountsCount = accountItems.size
    val cashCount = cashItems.size
    val cardsCount = cardItems.size
    val totalCount = accountsCount + cashCount + cardsCount + walletItems.size

    val displayedItems: List<SelectorItem> = when (activeFilter) {
        InstrumentFilter.ALL -> accountItems + walletItems + cardItems + cashItems
        InstrumentFilter.ACCOUNTS -> accountItems
        InstrumentFilter.WALLETS -> walletItems
        InstrumentFilter.CARDS -> cardItems
        InstrumentFilter.CASH -> cashItems
    }

    ModalBottomSheet(
        properties = kipuBottomSheetProperties(),
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = rememberKipuColors().surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(DragHandleSlate)
                    .testTag("sheet_drag_handle"),
            )
        },
        modifier = modifier.testTag("account_selector_sheet"),
    ) {
        KipuModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
        ) {
            // Header: Title, Subtitle, and Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f).padding(top = 4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimarySlate,
                        ),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextSecondarySlate,
                        ),
                    )
                }

                IconButton(
                    onClick = onDismissRequest,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_close_account_selector"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar",
                        tint = TextSecondarySlate,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Horizontal Filter Pills Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterPill(
                    label = "Todas",
                    count = totalCount,
                    selected = activeFilter == InstrumentFilter.ALL,
                    onClick = { activeFilter = InstrumentFilter.ALL },
                    testTag = "chip_filter_all",
                )

                FilterPill(
                    label = "Cuentas",
                    count = accountsCount,
                    selected = activeFilter == InstrumentFilter.ACCOUNTS,
                    onClick = { activeFilter = InstrumentFilter.ACCOUNTS },
                    testTag = "chip_filter_accounts",
                )

                if (forHistory && walletItems.isNotEmpty()) {
                    FilterPill(
                        label = "Billeteras",
                        count = walletItems.size,
                        selected = activeFilter == InstrumentFilter.WALLETS,
                        onClick = { activeFilter = InstrumentFilter.WALLETS },
                        testTag = "chip_filter_wallets",
                    )
                }

                if (cardsAllowed) {
                    FilterPill(
                        label = "Tarjetas",
                        count = cardsCount,
                        selected = activeFilter == InstrumentFilter.CARDS,
                        onClick = { activeFilter = InstrumentFilter.CARDS },
                        testTag = "chip_filter_cards",
                    )
                }

                FilterPill(
                    label = "Efectivo",
                    count = cashCount,
                    selected = activeFilter == InstrumentFilter.CASH,
                    onClick = { activeFilter = InstrumentFilter.CASH },
                    testTag = "chip_filter_cash",
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Financial Instruments List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("list_selectable_instruments"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (displayedItems.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No hay instrumentos disponibles en esta categoría",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextSecondarySlate,
                                ),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(
                        items = displayedItems,
                        key = { item ->
                            when (item) {
                                is SelectorItem.AccountItem -> "account_${item.account.id.value}"
                                is SelectorItem.CardItem -> "card_${item.card.id.value}"
                                is SelectorItem.DebitCardItem -> "card_${item.card.id.value}"
                                is SelectorItem.FilterReference -> "${item.group}_${item.id}"
                            }
                        },
                    ) { item ->
                        when (item) {
                            is SelectorItem.AccountItem -> {
                                val account = item.account
                                val linkedAccount = account.linkedAccountId?.let { accountsById[it.value] }
                                // An affiliated wallet has no balance of its own: it shows the linked account's.
                                val balance = account.linkedAccountId?.let { accountBalances[it.value] }
                                    ?: accountBalances[account.id.value]
                                val isSelected = if (multiSelect) {
                                    account.id.value in tempAccountIds
                                } else {
                                    tempSelectedAccountId == account.id.value
                                }
                                val isMostUsed = mostUsedAccountId != null && account.id.value == mostUsedAccountId

                                AccountItemRow(
                                    account = account,
                                    linkedAccount = linkedAccount,
                                    balance = balance,
                                    balancesLoaded = balancesLoaded,
                                    showBalance = !forHistory,
                                    isSelected = isSelected,
                                    isMostUsed = isMostUsed,
                                    multiSelect = multiSelect,
                                    onSelect = {
                                        if (multiSelect) {
                                            tempAccountIds = tempAccountIds.toggle(account.id.value)
                                        } else {
                                            tempSelectedAccountId = account.id.value
                                            tempSelectedCardId = null
                                        }
                                    },
                                )
                            }
                            is SelectorItem.CardItem -> {
                                val card = item.card
                                val debt = cardDebts[card.id.value]
                                val availableCredit = cardAvailableCredits[card.id.value]
                                val isSelected = if (multiSelect) {
                                    card.id.value in tempCardIds
                                } else {
                                    tempSelectedCardId == card.id.value
                                }

                                CreditCardItemRow(
                                    card = card,
                                    debt = debt,
                                    availableCredit = availableCredit,
                                    isSelected = isSelected,
                                    multiSelect = multiSelect,
                                    asPaymentTarget = cardsArePaymentTargets,
                                    showBalance = !forHistory,
                                    onSelect = {
                                        if (multiSelect) {
                                            tempCardIds = tempCardIds.toggle(card.id.value)
                                        } else {
                                            tempSelectedAccountId = null
                                            tempSelectedCardId = card.id.value
                                        }
                                    },
                                )
                            }
                            is SelectorItem.FilterReference -> {
                                val isCard = item.group == InstrumentFilter.CARDS
                                SelectableInstrumentSurface(
                                    isSelected = item.id in (if (isCard) tempCardIds else tempAccountIds),
                                    multiSelect = true,
                                    onSelect = {
                                        if (isCard) tempCardIds = tempCardIds.toggle(item.id)
                                        else tempAccountIds = tempAccountIds.toggle(item.id)
                                    },
                                    contentDesc = item.label,
                                    testTag = "reference_option_${item.id}",
                                    modifier = Modifier,
                                ) {
                                    val brand = KipuBrand.from(item.label.substringAfterLast(' '))
                                    BrandLogo(brand = brand, fallbackName = item.label, contentDescription = null, size = 44.dp)
                                    Text(item.label, Modifier.weight(1f).padding(start = 12.dp))
                                }
                            }
                            is SelectorItem.DebitCardItem -> {
                                val card = item.card
                                val isSelected = if (multiSelect) {
                                    card.id.value in tempCardIds
                                } else {
                                    tempSelectedCardId == card.id.value
                                }

                                DebitCardItemRow(
                                    card = card,
                                    isSelected = isSelected,
                                    multiSelect = multiSelect,
                                    onSelect = {
                                        if (multiSelect) {
                                            tempCardIds = tempCardIds.toggle(card.id.value)
                                        } else {
                                            tempSelectedAccountId = null
                                            tempSelectedCardId = card.id.value
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Actions Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showNewAccountAction) {
                    OutlinedButton(
                        onClick = onNewAccountClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("btn_new_account"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, AndeanTealPrimary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = AndeanTealPrimary,
                        ),
                    ) {
                        Text(
                            text = "+ Nueva cuenta",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }

                Button(
                    onClick = {
                        if (multiSelect) {
                            // Drop ids that the current rules hide (e.g. cards when not allowed).
                            onSelectionConfirmed?.invoke(tempAccountIds, tempCardIds intersect selectableCardIds)
                            onDismissRequest()
                            return@Button
                        }
                        val confirmedAccountId = tempSelectedAccountId
                        val confirmedCardId = tempSelectedCardId

                        if (confirmedAccountId != null) {
                            val selectedAcc = accounts.find { it.id.value == confirmedAccountId }
                            if (selectedAcc != null) {
                                onAccountSelected(selectedAcc)
                            }
                            onAccountIdSelected?.invoke(confirmedAccountId)
                            onSelectionConfirmed?.invoke(setOf(confirmedAccountId), emptySet())
                            onDismissRequest()
                        } else if (confirmedCardId != null) {
                            val selectedCrd = creditCards.find { it.id.value == confirmedCardId }
                            if (selectedCrd != null) {
                                onCardSelected(selectedCrd)
                            }
                            debitCards.find { it.id.value == confirmedCardId }?.let(onDebitCardSelected)
                            onCardIdSelected?.invoke(confirmedCardId)
                            onSelectionConfirmed?.invoke(emptySet(), setOf(confirmedCardId))
                            onDismissRequest()
                        }
                    },
                    enabled = multiSelect || tempSelectedAccountId != null || tempSelectedCardId != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("btn_confirm_selection"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AndeanTealPrimary,
                        contentColor = rememberKipuColors().onPrimary,
                        disabledContainerColor = AndeanTealPrimary.copy(alpha = 0.38f),
                        disabledContentColor = rememberKipuColors().onPrimary.copy(alpha = 0.60f),
                    ),
                ) {
                    Text(
                        text = if (multiSelect && (tempAccountIds.size + tempCardIds.size) > 0) {
                            "$confirmLabel (${tempAccountIds.size + (tempCardIds intersect selectableCardIds).size})"
                        } else {
                            confirmLabel
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }
}

private fun Set<String>.toggle(id: String): Set<String> = if (id in this) this - id else this + id

@Composable
private fun FilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
) {
    val background = if (selected) AndeanTealPrimary else SurfaceRow
    val contentColor = if (selected) rememberKipuColors().onPrimary else TextPillInactive
    val border = if (selected) null else BorderStroke(1.5.dp, BorderNeutralSlate)
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .background(background)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$label ($count)",
            color = contentColor,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@Composable
private fun AccountItemRow(
    account: Account,
    linkedAccount: Account?,
    balance: Money?,
    balancesLoaded: Boolean,
    showBalance: Boolean = true,
    isSelected: Boolean,
    isMostUsed: Boolean,
    multiSelect: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val masked = LocalBalanceMasked.current
    val isAffiliated = account.linkedAccountId != null
    val subtitle = formatAccountSubtitle(account, linkedAccount)
    val missingBalanceText = if (balancesLoaded) "Saldo no disponible" else "Consultando saldo"
    val statusText = if (isAffiliated) "Saldo compartido" else "Disponible"

    val contentDesc = buildString {
        append(account.alias)
        append(". ")
        append(subtitle)
        if (!showBalance) Unit
        else if (balance != null) {
            append(if (isAffiliated) ". Saldo compartido con la cuenta afiliada: " else ". Saldo disponible: ")
            if (masked) {
                append("Monto oculto")
            } else {
                append(balance.currency.symbol())
                append(" ")
                append(formatMinorUnits(balance.minorUnits))
            }
        } else {
            append(". ")
            append(missingBalanceText)
        }
        append(if (isSelected) ". Seleccionada" else ". No seleccionada")
    }

    AccountSelectionRow(
        alias = account.alias,
        subtitle = subtitle,
        type = account.type,
        preset = account.preset,
        balance = balance,
        isSelected = isSelected,
        onSelect = onSelect,
        modifier = modifier,
        statusText = statusText,
        statusColor = if (isAffiliated) TextSecondarySlate else MintBadgeContent,
        missingBalanceText = missingBalanceText.takeIf { showBalance },
        multiSelect = multiSelect,
        testTag = "account_item_${account.id.value}",
        contentDescription = contentDesc,
    )
}

@Composable
private fun CreditCardItemRow(
    card: CreditCard,
    debt: Money?,
    availableCredit: Money?,
    isSelected: Boolean,
    multiSelect: Boolean,
    asPaymentTarget: Boolean,
    showBalance: Boolean = true,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val masked = LocalBalanceMasked.current
    val cardTitle = card.alias?.takeIf { it.isNotBlank() } ?: "${card.issuer} ${networkLabel(card.network)}"
    val cardSubtitle = formatCardSubtitle(card, asPaymentTarget)
    fun spoken(money: Money?, missing: String) = when {
        money == null -> missing
        masked -> "Monto oculto"
        else -> "${card.currency.symbol()} ${formatMinorUnits(money.minorUnits)}"
    }

    val contentDesc = buildString {
        append(cardTitle)
        append(". ")
        append(cardSubtitle)
        if (showBalance) {
            append(". Crédito disponible, no es dinero propio: ")
            append(spoken(availableCredit, "no cargado"))
            append(". Deuda: ")
            append(spoken(debt, "no cargada"))
        }
        append(if (isSelected) ". Seleccionada" else ". No seleccionada")
    }

    SelectableInstrumentSurface(
        isSelected = isSelected,
        multiSelect = multiSelect,
        onSelect = onSelect,
        contentDesc = contentDesc,
        testTag = "card_item_${card.id.value}",
        modifier = modifier,
    ) {
        BrandLogo(
            brand = KipuBrand.from(card.issuer) ?: KipuBrand.from(card.preset?.name),
            fallbackName = card.issuer,
            contentDescription = null,
            size = 44.dp,
        )

        Spacer(modifier = Modifier.width(12.dp))

        val isLargeFont = LocalDensity.current.fontScale >= 1.3f

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = cardTitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = TextPrimarySlate,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = cardSubtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextSecondarySlate,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (isLargeFont && showBalance) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Crédito: ",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondarySlate,
                        ),
                    )
                    if (availableCredit != null) {
                        MoneyText(
                            money = availableCredit,
                            color = TextPrimarySlate,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                            ),
                        )
                    } else {
                        Text("No disponible", color = TextSecondarySlate, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Deuda: ",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = CoralDebtText,
                        ),
                    )
                    if (debt != null) {
                        MoneyText(
                            money = debt,
                            color = CoralDebtText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    } else {
                        Text("No disponible", color = CoralDebtText, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (!isLargeFont && showBalance) {
            Spacer(modifier = Modifier.width(8.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Crédito:",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondarySlate,
                        ),
                    )
                    if (availableCredit != null) {
                        MoneyText(
                            money = availableCredit,
                            color = TextPrimarySlate,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                            ),
                        )
                    } else {
                        Text("No disponible", color = TextSecondarySlate, style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Deuda:",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = CoralDebtText,
                        ),
                    )
                    if (debt != null) {
                        MoneyText(
                            money = debt,
                            color = CoralDebtText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    } else {
                        Text("No disponible", color = CoralDebtText, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        SelectionIndicator(selected = isSelected, multiSelect = multiSelect)
    }
}

@Composable
private fun DebitCardItemRow(
    card: DebitCard,
    isSelected: Boolean,
    multiSelect: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardTitle = card.alias?.takeIf { it.isNotBlank() } ?: "${card.issuer} ${networkLabel(card.network)}"
    val cardSubtitle = "Débito · •••• ${card.lastFourDigits} · ${card.currency.name}"

    SelectableInstrumentSurface(
        isSelected = isSelected,
        multiSelect = multiSelect,
        onSelect = onSelect,
        contentDesc = "$cardTitle. $cardSubtitle" + if (isSelected) ". Seleccionada" else ". No seleccionada",
        testTag = "card_item_${card.id.value}",
        modifier = modifier,
    ) {
        BrandLogo(
            brand = KipuBrand.from(card.issuer) ?: KipuBrand.from(card.preset?.name),
            fallbackName = card.issuer,
            contentDescription = null,
            size = 44.dp,
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = cardTitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = TextPrimarySlate,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = cardSubtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextSecondarySlate,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        SelectionIndicator(selected = isSelected, multiSelect = multiSelect)
    }
}

private fun networkLabel(network: CardNetwork): String = when (network) {
    CardNetwork.VISA -> "VISA"
    CardNetwork.MASTERCARD -> "Mastercard"
    CardNetwork.AMEX -> "Amex"
    CardNetwork.DINERS -> "Diners"
    CardNetwork.OTHER -> "Tarjeta"
}

private fun accountTypeLabel(type: AccountType): String = when (type) {
    AccountType.SAVINGS -> "Ahorros"
    AccountType.BANK -> "Cuenta bancaria"
    AccountType.DIGITAL_WALLET -> "Billetera digital"
    AccountType.CASH -> "Efectivo"
    AccountType.TRANSPORT_CARD -> "Tarjeta de transporte"
    AccountType.CREDIT_LIABILITY -> "Pasivo de tarjeta"
}

internal fun formatAccountSubtitle(account: Account, linkedAccount: Account? = null): String {
    if (account.type == AccountType.CASH) {
        return "Billetera física · ${account.currency.name}"
    }
    val institution = account.preset?.defaultName
    if (account.linkedAccountId != null) {
        // Affiliated Yape/Plin: same money as the bank account, never a balance of its own.
        val prefix = institution?.takeIf { it != "Otro" }?.let { "$it · " }.orEmpty()
        return linkedAccount?.let { "${prefix}Comparte saldo con ${it.alias}" }
            ?: "${prefix}Saldo compartido · ${account.currency.name}"
    }
    val subtitle = formatAccountSubtitle(account.type, account.currency.name, account.preset)
    return account.cardLastFour?.let { "$subtitle · •••• $it" } ?: subtitle
}

internal fun formatAccountSubtitle(type: AccountType, currency: String, preset: AccountPreset?): String {
    if (type == AccountType.CASH) return "Billetera física · $currency"
    val institution = preset?.defaultName
    val typeName = accountTypeLabel(type)
    return if (institution != null && institution != "Otro") {
        "$institution · $typeName $currency"
    } else {
        "$typeName · $currency"
    }
}

internal fun formatCardSubtitle(card: CreditCard, asPaymentTarget: Boolean = false): String {
    return if (asPaymentTarget) {
        "Pago de tarjeta · •••• ${card.lastFourDigits}"
    } else {
        "Crédito · •••• ${card.lastFourDigits}"
    }
}
