package com.kipu.app.feature.assistant.domain

import com.kipu.app.core.finance.domain.CreditCalculations
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.accounts.domain.usecase.availableMoneyByCurrency
import com.kipu.app.feature.analytics.data.AnalyticsRepository
import com.kipu.app.feature.analytics.domain.AnalyticsCalculator
import com.kipu.app.feature.analytics.domain.AnalyticsFilterOptions
import com.kipu.app.feature.analytics.domain.AnalyticsFilters
import com.kipu.app.feature.analytics.domain.AnalyticsPeriod
import com.kipu.app.feature.analytics.domain.MerchantVisual
import com.kipu.app.feature.analytics.domain.freeMerchantNames
import com.kipu.app.feature.analytics.domain.OperatingExpenseClassification
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetStatus
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.model.InitialCategoryCatalog
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DueOrigin
import com.kipu.app.feature.debts.domain.model.DueStatus
import com.kipu.app.feature.debts.domain.usecase.ObserveUpcomingDues
import com.kipu.app.feature.goals.domain.GoalProgressCalculator
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.home.domain.NetWorthSummary
import com.kipu.app.feature.home.domain.ObserveNetWorthSummary
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.movements.domain.model.rowSubtitle
import com.kipu.app.feature.movements.domain.model.rowTitle
import com.kipu.app.navigation.movementHistoryRoute
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.feature.recurrences.domain.recurrenceFrequencyLabel
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private val systemCategories = InitialCategoryCatalog.allEntries.associateBy { it.id }

class AssistantToolExecutor @Inject constructor(
    private val analytics: AnalyticsRepository,
    private val movements: MovementRepository,
    private val dashboard: ObserveFinancialDashboard,
    private val worth: ObserveNetWorthSummary,
    private val dues: ObserveUpcomingDues,
    private val expectedPayments: ExpectedPaymentStore,
    private val recurrences: RecurrenceRepository,
    private val goals: GoalRepository,
    private val budgets: BudgetRepository,
    private val consumption: GetBudgetConsumption,
    private val catalog: CategoriesRepository,
    private val database: com.kipu.app.core.database.KipuDatabase,
) {
    private val insights = AssistantInsightQueries(analytics, catalog, budgets, recurrences)

    internal suspend fun execute(owner: String, call: AgentCall, today: LocalDate, zone: ZoneId): ToolSnapshot {
        val arguments = call.argumentos
        val data = try {
            withTimeoutOrNull(5_000) {
                when (call.herramienta) {
                    GOAL_PROJECTION -> goals.projectGoals(owner, arguments, today)
                    "resumen_gastos" -> expenses(owner, arguments, zone)
                    "productos" -> products(owner, arguments)
                    "buscar_movimientos" -> search(owner, arguments, zone)
                    "saldos" -> balances(owner, arguments)
                    "proximos_pagos" -> payments(owner, today, arguments)
                    "suscripciones" -> subscriptions(owner, today)
                    "metas" -> goals(owner, arguments)
                    "presupuestos" -> budgets(owner, arguments, today, zone)
                    "deudas" -> debts(owner, arguments.direccion, arguments.texto)
                    "flujo" -> cashFlow(owner, requireNotNull(arguments.periodo).inZone(zone), today)
                    SPENDING_INSIGHT, SAVINGS_INSIGHT, BUDGET_INSIGHT, PACE_INSIGHT, TREND_INSIGHT ->
                        insights.execute(owner, call.herramienta, arguments.moneda, today, zone)
                    else -> AssistantToolData.Unavailable()
                }
            } ?: AssistantToolData.Unavailable()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            AssistantToolData.Unavailable()
        }
        val snapshot = ToolSnapshot(call.id_llamada, call.herramienta, data)
        return try {
            snapshot.wireResult()
            snapshot
        } catch (_: IllegalArgumentException) {
            snapshot.copy(data = AssistantToolData.Unavailable())
        }
    }

    private suspend fun expenses(owner: String, args: ToolArguments, zone: ZoneId): AssistantToolData.Expenses {
        val period = requireNotNull(args.periodo).inZone(zone)
        val options = analytics.observeFilterOptions(owner).first()
        val labels = when (args.agrupar_por) {
            "categoria" -> options.categories
            "comercio" -> options.merchants
            else -> options.accounts + options.cards
        }.associateBy { it.id }
        val parents = if (args.agrupar_por == "categoria" && args.subcategorias) {
            catalog.observeCategories(UserId(owner)).first().mapNotNull {
                it.parentId?.let { parent -> it.id.value to parent.value }
            }.toMap()
        } else emptyMap()
        val rows = analytics.observe(owner, period).first().filter {
            (args.moneda == null || it.currency == args.moneda) &&
                (args.categoria_id == null || it.categoryId == args.categoria_id ||
                    parents[it.categoryId] == args.categoria_id) &&
                (args.comercio_id == null || it.merchantId == args.comercio_id) &&
                (args.instrumento != "tarjeta_credito" || it.cardId != null) &&
                (args.cuenta_id == null || args.cuenta_id == (it.cardId ?: it.accountId))
        }
        val byMerchant = args.agrupar_por == "comercio"
        val freeMerchants = if (byMerchant) freeMerchantNames(rows, labels.keys) else emptyMap()
        fun expense(id: String?, currency: String, amount: Long): Expense {
            val option = labels[id]
            val system = if (args.agrupar_por == "categoria") systemCategories[id] else null
            return Expense(
                id?.takeIf(::validAgentId) ?: "sin_asignar",
                safeAgentLabel(option?.name ?: system?.name ?: freeMerchants[id],
                    if (!byMerchant) "Sin asignar" else if (id == null) "Sin comercio" else "Comercio"),
                option?.color?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) } ?: system?.color,
                currency, amount.minor(), option?.icon?.takeIf(String::isNotBlank) ?: system?.iconKey,
                option?.merchant?.avatar(),
            )
        }
        val order = compareByDescending<Expense> { it.monto.minorUnits }.thenBy { it.nombre }.thenBy { it.id }
        val totals = rows.groupBy { it.currency }.mapNotNull { (currency, items) ->
            val amount = items.sumOf { netExpense(it.amountMinor, it.refundedMinor) }
            if (amount > 0) ExpenseTotal(currency, amount.minor()) else null
        }
        val grouped = rows.groupBy {
            val id = when (args.agrupar_por) {
                "categoria" -> parents[it.categoryId] ?: it.categoryId
                "comercio" -> it.merchantGroupId(labels.keys)
                else -> it.cardId ?: it.accountId
            }
            it.currency to id
        }.mapNotNull { (key, items) ->
            val (currency, id) = key
            val amount = items.sumOf { netExpense(it.amountMinor, it.refundedMinor) }
            if (amount == 0L) return@mapNotNull null
            val children = items.filter { parents.containsKey(it.categoryId) }
                .groupBy { it.categoryId }.mapNotNull { (childId, entries) ->
                    val childAmount = entries.sumOf { netExpense(it.amountMinor, it.refundedMinor) }
                    if (childAmount > 0) expense(childId, currency, childAmount) else null
                }.sortedWith(order)
            expense(id, currency, amount).copy(subcategorias = children)
        }.sortedWith(order)
        val missingMerchants = if (byMerchant) grouped.filter { it.id == "sin_asignar" }
            .groupBy { it.moneda }.map { (currency, entries) ->
                ExpenseTotal(currency, entries.sumOf { it.monto.minorUnits }.minor())
            } else emptyList()
        val ranked = if (byMerchant) grouped.filter { it.id != "sin_asignar" } else grouped
        val rowsForCard = ranked.take(args.limite ?: 6)
        val othersByCurrency = if (args.limite == null) ranked.drop(rowsForCard.size).groupBy { it.moneda }
            else emptyMap()
        val others = othersByCurrency.map { (currency, entries) ->
            ExpenseTotal(currency, entries.sumOf { it.monto.minorUnits }.minor())
        }
        val displayed = rowsForCard.groupBy { it.moneda }.map { (currency, entries) ->
            ExpenseTotal(currency, (entries.sumOf { it.monto.minorUnits } +
                (others.firstOrNull { it.moneda == currency }?.total?.minorUnits ?: 0L)).minor())
        }
        val merchantCategories = if (args.comercio_id != null) {
            val currency = args.moneda ?: totals.firstOrNull { it.moneda == "PEN" }?.moneda
                ?: totals.firstOrNull()?.moneda
            rows.filter { it.currency == currency && it.categoryId?.let(::validAgentId) == true }
                .groupBy { requireNotNull(it.categoryId) }
                .mapValues { (_, items) -> items.sumOf { netExpense(it.amountMinor, it.refundedMinor) } }
                .filterValues { it > 0 }
                .entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
                .take(2).map { it.key }
        } else emptyList()
        return AssistantToolData.Expenses(
            displayed, rowsForCard, args.agrupar_por, missingMerchants, args.limite, totals, others, merchantCategories,
            args.instrumento,
        )
    }

    private suspend fun products(owner: String, args: ToolArguments): AssistantToolData.Products {
        val transactions = movements.observeTransactions(owner).first().filter { item ->
            val tx = item.transaction
            OperatingExpenseClassification.includes(tx.type.name, tx.status.name, tx.syncStatus.name, tx.operationKind, tx.legacyKind)
        }.associateBy { it.transaction.id }
        val rows = database.movementLineItemDao().listOwnerItems(owner).mapNotNull { row ->
            val parent = transactions[row.transactionId] ?: return@mapNotNull null
            if (row.amountMinor <= 0) return@mapNotNull null
            val merchant = parent.merchantName ?: parent.transaction.merchantProvisionalText ?: "Sin comercio identificado"
            ProductPurchase(row.description, merchant, row.currency, row.quantity, row.amountMinor, parent.avatar())
        }
        return productReport(rows, requireNotNull(args.texto), requireNotNull(args.modo))
    }

    private suspend fun search(owner: String, args: ToolArguments, zone: ZoneId): AssistantToolData.Movements {
        val period = args.periodo?.inZone(zone)
        val channel = args.canal_pago?.uppercase(java.util.Locale.ROOT)
        val instrumentAccounts = when (args.instrumento) {
            "efectivo" -> database.accountDao().observeAll(owner).first()
                .filter { it.type == AccountType.CASH.name }.map { it.id }.toSet()
            // Debit payments use the linked account as their ledger source.
            "tarjeta_debito" -> database.cardDao().observeAll(owner).first()
                .filter { it.type == "DEBIT" }.mapNotNull { it.accountId }.toSet()
            else -> emptySet()
        }
        val largest = args.orden == "monto_desc"
        val byDate = compareByDescending<TransactionItem> { it.transaction.occurredAt }.thenBy { it.transaction.id }
        val order = if (largest) compareByDescending<TransactionItem> { it.transaction.amountMinor }.then(byDate) else byDate
        val rows = movements.observeTransactions(owner).first().asSequence().filter { item ->
            val tx = item.transaction
            tx.status != TransactionStatus.VOIDED && tx.status != TransactionStatus.FAILED && validAgentId(tx.id) &&
                (period == null || tx.occurredAt in period.fromMillis until period.toExclusiveMillis) &&
                (args.moneda == null || tx.currency == args.moneda) &&
                (!largest || OperatingExpenseClassification.includes(
                    tx.type.name, tx.status.name, tx.syncStatus.name, tx.operationKind, tx.legacyKind,
                )) &&
                (args.tipo == null || args.tipo == "todos" || tx.type.wireType() == args.tipo) &&
                (channel == null || channel.equals(tx.paymentChannel, ignoreCase = true)) &&
                when (args.instrumento) {
                    "tarjeta_credito" -> tx.cardId != null && tx.type != MovementType.TRANSFER
                    "tarjeta_debito" -> tx.type == MovementType.EXPENSE && tx.cardId == null &&
                        tx.paymentChannel == null && tx.sourceAccountId in instrumentAccounts
                    "efectivo" -> tx.sourceAccountId in instrumentAccounts || tx.destinationAccountId in instrumentAccounts
                    else -> true
                } &&
                (args.categoria_id == null || tx.categoryId == args.categoria_id) &&
                (args.comercio_id == null || tx.merchantId == args.comercio_id) &&
                (args.cuenta_id == null || args.cuenta_id in listOf(tx.sourceAccountId, tx.destinationAccountId, tx.cardId)) &&
                (args.texto == null || listOf(item.merchantName, item.categoryName, item.sourceAccountAlias,
                    item.destinationAccountAlias, item.cardAlias, tx.merchantProvisionalText, tx.note)
                    .any { it?.contains(args.texto, ignoreCase = true) == true })
        }.toList()
        val visible = rows.sortedWith(order).take(requireNotNull(args.limite)).map { item ->
            val tx = item.transaction
            val date = Instant.ofEpochMilli(tx.occurredAt).atZone(zone).toLocalDate()
            Movement(tx.id, item.rowTitle, date.toString(), tx.type.wireType(),
                tx.currency, tx.amountMinor.minor(), item.avatar(), item.rowSubtitle)
        }
        val totals = rows.groupBy { it.transaction.type to it.transaction.currency }.map { (key, items) ->
            MovementTotal(key.first.wireType(), key.second, items.size, items.sumOf { it.transaction.amountMinor }.minor())
        }
        val cardName = if (args.instrumento == "tarjeta_credito" &&
            rows.map { it.transaction.cardId }.distinct().size == 1
        ) rows.firstNotNullOfOrNull { it.cardAlias?.trim()?.takeIf { name -> validAgentText(name, 120) } } else null
        val historyRoute = if (!largest && args.instrumento == null && args.comercio_id == null && args.texto == null &&
            (args.tipo == null || args.tipo == "todos") && (channel == null || args.cuenta_id == null) &&
            rows.none { args.cuenta_id != null && it.transaction.cardId == args.cuenta_id }
        ) movementHistoryRoute(
            accountId = args.cuenta_id, categoryId = args.categoria_id, paymentChannel = channel,
            fromInclusive = period?.fromMillis, toExclusive = period?.toExclusiveMillis, currency = args.moneda,
        ) else null
        return AssistantToolData.Movements(visible, args.orden, rows.size, totals, cardName, historyRoute)
    }

    private suspend fun balances(owner: String, args: ToolArguments): AssistantToolData.Balances {
        val currency = args.moneda
        fun Money.matches() = currency == null || this.currency.name == currency
        val current = dashboard().first()
        val ownedAccounts = current.liquidAccounts.filter { it.account.userId.value == owner }
        val requestedAccountId = ownedAccounts.firstOrNull { it.account.id.value == args.cuenta_id }
            ?.account?.linkedAccountId?.value ?: args.cuenta_id
        val accountRows = ownedAccounts.filter {
            it.account.linkedAccountId == null && !it.account.isArchived &&
                it.balance.matches() && validAgentId(it.account.id.value) && !args.solo_tarjetas &&
                (requestedAccountId == null || it.account.id.value == requestedAccountId)
        }
        val accounts = accountRows.take(20).map {
            val account = it.account
            val debit = it.linkedDebitCards.firstOrNull { card -> !card.isArchived }
            val type = when (account.type) {
                AccountType.CASH -> "efectivo"
                AccountType.BANK -> "banco"
                AccountType.SAVINGS -> "ahorro"
                AccountType.DIGITAL_WALLET -> "billetera"
                AccountType.CREDIT_LIABILITY -> "tarjeta_credito"
                AccountType.TRANSPORT_CARD -> "transporte"
            }
            AccountBalance(account.id.value, safeAgentLabel(account.alias, "Cuenta"),
                it.balance.currency.name, it.balance.minor(), type,
                debit?.issuer ?: account.preset?.defaultName, account.preset?.name,
                ownedAccounts.filter { !it.account.isArchived && it.account.linkedAccountId == account.id }
                    .map { safeAgentLabel(it.account.preset?.defaultName ?: it.account.alias, "Billetera") })
        }
        val cardRows = current.creditCards.filter {
            it.card.userId.value == owner && !it.card.isArchived && it.debt.matches() && validAgentId(it.card.id.value) &&
                (args.cuenta_id == null || it.card.id.value == args.cuenta_id)
        }
        val cards = cardRows.take(20).map {
            CardBalance(it.card.id.value, safeAgentLabel(it.card.label(), "Tarjeta"), it.debt.currency.name,
                it.availableCredit.minor(), it.debt.minor(), "tarjeta_credito", it.card.issuer, it.card.preset?.name)
        }
        if (args.cuenta_id != null || args.solo_tarjetas) {
            return AssistantToolData.Balances(accounts, cards, emptyList(), total_tarjetas = cardRows.size)
        }
        val summary = worth(owner).first() as? NetWorthSummary.Available
        val netWorth = summary?.byCurrency.orEmpty().filter { it.netWorth.matches() }
            .map { CurrencyAmount(it.currency.name, it.netWorth.minor()) }
        val available = availableMoneyByCurrency(ownedAccounts)
            .filterKeys { currency == null || it.name == currency }
            .map { (unit, amount) -> CurrencyAmount(unit.name, amount.minor()) }
        return AssistantToolData.Balances(accounts, cards, netWorth, available, accountRows.size, cardRows.size)
    }

    private suspend fun payments(owner: String, today: LocalDate, args: ToolArguments): AssistantToolData.Payments {
        val onlyInstallments = args.tipo == "cuota"
        val horizon = args.periodo?.let { LocalDate.parse(it.desde)..LocalDate.parse(it.hasta) }
            ?: (today..today.plusDays(requireNotNull(args.dias)))
        val dueRows = if (args.texto != null) emptyList() else dues(owner).first().rows.filter {
            it.status != DueStatus.PAID && it.obligationType == DebtObligationType.PAYABLE && it.dueDate in horizon &&
                (!onlyInstallments || (it.installmentNumber != null && it.installmentCount > 1))
        }
        val purchases = if (dueRows.any { it.purchaseId != null }) {
            movements.observeTransactions(owner).first().associateBy { it.transaction.id }
        } else emptyMap()
        val installments = dueRows.map {
            Payment(it.id, safeAgentLabel(it.title, "Vencimiento"), it.outstanding.currency.name,
                if (it.origin == DueOrigin.CARD || it.installmentNumber != null) "cuota" else "deuda",
                it.dueDate.toString(), it.outstanding.minor(), purchases[it.purchaseId]?.avatar(),
                it.installmentNumber, it.installmentCount.takeIf { count -> count > 0 })
        }
        if (onlyInstallments) return AssistantToolData.Payments(
            installments.filter { validAgentId(it.id) }.sortedBy { it.fecha }.take(20),
            solo_cuotas = true,
        )
        val rules = recurrences.observeAll(owner).first().filter { it.status == RecurrenceStatus.ACTIVE }.associateBy { it.id }
        val pending = expectedPayments.observeByOwner(owner).first().filter {
            it.status == ExpectedPaymentStatus.EXPECTED && it.dueDate in horizon && it.recurrenceId in rules
        }
        val options = if (pending.isEmpty()) AnalyticsFilterOptions() else analytics.observeFilterOptions(owner).first()
        val merchants = if (pending.isEmpty()) emptyMap() else catalog.observeMerchantCatalog().first().associateBy { it.id.value }
        val categories = options.categories.associateBy { it.id }
        val expected = pending.map {
            val template = rules.getValue(it.recurrenceId).templateTransaction
            val category = categories[template.paymentTemplateValue("category_id")]
            val merchantId = template.paymentTemplateValue("merchant_id")
            val merchant = merchants[merchantId]
            val avatar = AssistantAvatar(
                merchantId = merchantId,
                merchantName = merchant?.name ?: template.paymentTemplateValue("merchant_provisional_text"),
                logoKey = merchant?.logoKey, logoUrl = merchant?.logoUrl,
                logoDarkUrl = merchant?.logoDarkUrl, brandColor = merchant?.brandColor,
                categoryId = category?.id, categoryIcon = category?.icon,
            )
            Payment(it.id, safeAgentLabel(template.paymentTemplateValue("concept"), "Pago esperado"),
                it.currency, "pago_esperado", it.dueDate.toString(), it.expectedAmountMinor?.minor(), avatar)
        }.filter { args.texto == null || " ${agentEntityKey(it.nombre)} ".contains(" ${agentEntityKey(args.texto)} ") }
        val cards = if (args.texto != null) emptyList() else dashboard().first().creditCards.filter {
            it.card.userId.value == owner && !it.card.isArchived && it.debt.minorUnits > 0
        }.mapNotNull {
            val date = CreditCalculations.calculateNextDate(it.card.dueDay, today)
            if (date !in horizon) null else Payment(it.card.id.value, safeAgentLabel(it.card.label(), "Tarjeta"),
                it.debt.currency.name, "tarjeta", date.toString(), null)
        }
        return AssistantToolData.Payments((installments + expected + cards).filter { validAgentId(it.id) }.sortedBy { it.fecha }.take(20))
    }

    private suspend fun subscriptions(owner: String, today: LocalDate): AssistantToolData.Subscriptions {
        val rules = recurrences.observeAll(owner).first().filter {
            it.userId == owner && it.status == RecurrenceStatus.ACTIVE && validAgentId(it.id) &&
                it.endDate?.let { end -> end < maxOf(today, it.nextDueDate) } != true &&
                it.templateTransaction.paymentTemplateValue("type") != "INCOME"
        }
        if (rules.isEmpty()) return AssistantToolData.Subscriptions(emptyList(), emptyList())

        val settled = expectedPayments.observeByOwner(owner).first()
            .filter { it.status != ExpectedPaymentStatus.EXPECTED }
            .groupBy({ it.recurrenceId }, { it.dueDate })
            .mapValues { (_, dates) -> dates.toHashSet() }
        val options = analytics.observeFilterOptions(owner).first()
        val accounts = (options.accounts + options.cards).associateBy { it.id }
        val categories = options.categories.associateBy { it.id }
        val merchants = catalog.observeMerchantCatalog().first().associateBy { it.id.value }
        val monthly = sortedMapOf<String, Long>()
        val subscriptions = rules.mapNotNull { rule ->
            val template = rule.templateTransaction
            val currency = template.paymentTemplateValue("currency_code")
                ?.takeIf { code -> Currency.entries.any { it.name == code } } ?: return@mapNotNull null
            var from = maxOf(today, rule.nextDueDate)
            val settledDates = settled[rule.id].orEmpty()
            var date = RecurrenceScheduleCalculator.nextOccurrence(
                rule.startDate, rule.frequency, rule.intervalCount, rule.customIntervalUnit, true, rule.endDate, from,
            )
            while (date != null && date in settledDates) {
                from = date.plusDays(1)
                date = RecurrenceScheduleCalculator.nextOccurrence(
                    rule.startDate, rule.frequency, rule.intervalCount, rule.customIntervalUnit, true, rule.endDate, from,
                )
            }
            if (date == null) return@mapNotNull null

            val merchantId = template.paymentTemplateValue("merchant_id")
            val merchant = merchants[merchantId]
            val merchantName = merchant?.name ?: template.paymentTemplateValue("merchant_provisional_text")?.takeIf { it.isNotBlank() }
            val category = categories[template.paymentTemplateValue("category_id")]
            val account = accounts[template.paymentTemplateValue("source_account_id")]
            val amount = template.paymentTemplateValue("amount_minor")?.toLongOrNull()?.takeIf { it >= 0 }
            if (amount != null) {
                val estimate = recurrenceMonthlyAmount(amount, rule.frequency, rule.intervalCount, rule.customIntervalUnit) ?: 0
                monthly.merge(currency, estimate, Math::addExact)
            }
            val kind = when (template.paymentTemplateValue("type")) {
                "EXPENSE" -> "gasto"
                "TRANSFER" -> "transferencia"
                else -> null
            }
            Subscription(
                id = rule.id,
                nombre = safeAgentLabel(merchantName ?: template.paymentTemplateValue("concept"), "Pago recurrente"),
                moneda = currency,
                tipo = kind,
                frecuencia = recurrenceFrequencyLabel(rule),
                fecha = date.toString(),
                monto = amount?.minor(),
                cuenta = account?.name?.let { safeAgentLabel(it, "Cuenta") },
                aproximado = rule.amountMode == "APPROXIMATE",
                avatar = AssistantAvatar(
                    merchantId = merchantId, merchantName = merchantName,
                    logoKey = merchant?.logoKey, logoUrl = merchant?.logoUrl,
                    logoDarkUrl = merchant?.logoDarkUrl, brandColor = merchant?.brandColor,
                    categoryId = category?.id, categoryIcon = category?.icon,
                ),
            )
        }
        return AssistantToolData.Subscriptions(
            subscriptions.sortedBy { it.fecha },
            monthly.map { (currency, amount) -> CurrencyAmount(currency, amount.minor()) },
        )
    }

    private suspend fun goals(owner: String, args: ToolArguments): AssistantToolData.Goals {
        val eligible = goals.observeGoals(owner).first().filter {
            it.userId == owner && it.syncState.name != "DELETE_PENDING" && validAgentId(it.id) &&
                (args.estado == null || it.status.wireState() == args.estado)
        }
        val exact = eligible.filter { matchesEntity(it.name, args.texto) }
        val matches = if (args.solo_faltante) {
            val name = args.texto?.let(::agentEntityKey)?.takeIf { it.isNotBlank() }
                ?: return AssistantToolData.Goals(emptyList())
            exact.ifEmpty { eligible.filter { agentEntityKey(it.name).contains(name) } }.take(2)
        } else exact.take(20)
        return AssistantToolData.Goals(matches.map {
            val progress = GoalProgressCalculator.calculate(it, goals.observeEvents(owner, it.id).first())
            val remaining = if (args.solo_faltante) {
                (progress.target.minorUnits - progress.reserved.minorUnits).coerceAtLeast(0).minor()
            } else null
            Goal(it.id, safeAgentLabel(it.name, "Meta"), it.currency.name, progress.status.wireState(),
                progress.reserved.minor(), progress.target.minor(), remaining)
        })
    }

    private suspend fun budgets(owner: String, args: ToolArguments, today: LocalDate, zone: ZoneId): AssistantToolData.Budgets {
        val rows = mutableListOf<Budget>()
        val dates = args.periodo?.inZone(zone)
        for (budget in budgets.listBudgets(owner).filter {
            validAgentId(it.id) && matchesEntity(it.name, args.texto) &&
                (args.finalizados || dates?.endInclusive?.isBefore(today) == true || it.status == BudgetStatus.ACTIVE)
        }) {
            val periods = if (dates == null) {
                listOfNotNull((consumption.current(owner, budget.id, today, zone) as? BudgetOutcome.Success)?.value)
            } else budgets.listPeriods(owner, budget.id).asReversed()
                .filter { it.interval.start <= dates.endInclusive && it.interval.lastDay >= dates.start }
                .take(20 - rows.size).map { consumption.forPeriod(budget.currency, it, zone) }
            for (result in periods) {
                rows += Budget(budget.id, safeAgentLabel(budget.name, "Presupuesto"), budget.currency,
                    result.consumption.consumedMinor.minor(), result.consumption.limitMinor.minor(),
                    result.period.interval.start.toString(), result.period.interval.lastDay.toString())
            }
            if (rows.size >= 20) break
        }
        return AssistantToolData.Budgets(rows)
    }

    private suspend fun debts(owner: String, direction: String?, name: String?): AssistantToolData.Debts {
        val snapshot = dues(owner).first()
        val upcoming = snapshot.rows.filter { it.origin == DueOrigin.DEBT && it.status != DueStatus.PAID }
            .groupBy { it.destinationId }
        return AssistantToolData.Debts(snapshot.debts.filter {
            it.status == DebtLifecycleStatus.ACTIVE && validAgentId(it.debtId) &&
                (direction == null || direction == it.obligationType.wireDirection()) && matchesEntity(it.counterpartyName, name)
        }.take(20).map {
            val next = upcoming[it.debtId]?.minByOrNull { due -> due.dueDate }
            Debt(it.debtId, safeAgentLabel(it.counterpartyName, "Deuda"), it.currencyCode,
                it.obligationType.wireDirection(), it.remainingPrincipalMinor.coerceAtLeast(0).minor(),
                next?.dueDate?.toString(), next?.outstanding?.minor())
        })
    }

    private suspend fun cashFlow(owner: String, period: AnalyticsPeriod, today: LocalDate): AssistantToolData.CashFlow {
        val result = AnalyticsCalculator.calculate(period, today, AnalyticsFilters(),
            analytics.observe(owner, period).first(), analytics.observeIncomes(owner, period).first())
        return AssistantToolData.CashFlow((result.totals.keys + result.incomeTotals.keys).map {
            val income = result.incomeTotals[it]?.minorUnits ?: 0
            val expense = result.totals[it]?.minorUnits ?: 0
            FlowTotal(it.name, income.minor(), expense.minor(), (income - expense).minor())
        })
    }
}

internal fun MerchantVisual.avatar() = AssistantAvatar(
    merchantId = id, merchantName = name, logoKey = logoKey, logoUrl = logoUrl,
    logoDarkUrl = logoDarkUrl, brandColor = brandColor,
)

private fun TransactionItem.avatar() = AssistantAvatar(
    merchantId = transaction.merchantId, merchantName = merchantName, logoKey = merchantLogoKey,
    logoUrl = merchantLogoUrl, logoDarkUrl = merchantLogoDarkUrl, brandColor = merchantBrandColor,
    categoryId = transaction.categoryId, categoryIcon = categoryIcon, paymentChannel = transaction.paymentChannel,
)

private fun AgentPeriod.inZone(zone: ZoneId) = AnalyticsPeriod(LocalDate.parse(desde), LocalDate.parse(hasta), zone)
private fun Long.minor() = AssistantMoney(this)
internal fun agentEntityKey(value: String) = MerchantAliasRules.normalize(value).replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
private fun matchesEntity(value: String, name: String?) = name == null || agentEntityKey(value) == agentEntityKey(name)
private fun Money.minor() = minorUnits.minor()
private fun netExpense(amount: Long, refunded: Long) = (amount - refunded.coerceAtMost(amount)).coerceAtLeast(0)
private fun CreditCard.label() = alias ?: "$issuer ${network.name}"
private fun DebtObligationType.wireDirection() = if (this == DebtObligationType.PAYABLE) "debo" else "me_deben"
private fun GoalStatus.wireState() = when (this) {
    GoalStatus.ACTIVE -> "activa"
    GoalStatus.COMPLETED -> "completada"
    GoalStatus.ARCHIVED -> "archivada"
    GoalStatus.LOCKED_BY_PLAN -> "bloqueada"
}
private fun MovementType.wireType() = when (this) {
    MovementType.EXPENSE -> "gasto"
    MovementType.INCOME -> "ingreso"
    MovementType.TRANSFER -> "transferencia"
}
