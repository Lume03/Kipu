package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.FakeFinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.analytics.data.AnalyticsDao
import com.kipu.app.feature.analytics.data.AnalyticsExpenseEntity
import com.kipu.app.feature.analytics.data.AnalyticsIncomeEntity
import com.kipu.app.feature.analytics.data.AnalyticsMerchantRow
import com.kipu.app.feature.analytics.data.AnalyticsRepository
import com.kipu.app.feature.analytics.domain.AnalyticsCalculator
import com.kipu.app.feature.analytics.domain.AnalyticsFilterOption
import com.kipu.app.feature.analytics.domain.AnalyticsFilterOptions
import com.kipu.app.feature.analytics.domain.AnalyticsFilters
import com.kipu.app.feature.analytics.domain.AnalyticsPeriod
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.assistant.domain.AssistantToolExecutor
import com.kipu.app.feature.budgets.domain.BudgetConsumptionReader
import com.kipu.app.feature.budgets.domain.BudgetInterval
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetPeriod
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetSchedule
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.BudgetStatus
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.home.domain.NetWorthSummary
import com.kipu.app.feature.home.domain.ObserveNetWorthSummary
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.Goal
import com.kipu.app.feature.goals.domain.model.GoalEvent
import com.kipu.app.feature.goals.domain.model.GoalEventType
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import com.kipu.app.feature.recurrences.domain.model.RecurrenceSyncState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantToolExecutorTest {
    private val today = LocalDate.of(2026, 11, 30)
    private val zone = ZoneId.of("America/Lima")

    @Test fun subscriptionsUseOwnerRulesAndScheduledDatesWithMonthlyTotalsPerCurrency() = runTest {
        fun rule(id: String, amount: Long, currency: String, frequency: String, type: String = "EXPENSE"): RecurrenceRule {
            val date = today.minusMonths(1)
            val draft = buildRecurrenceDraft(
                id, type, amount, currency, "visa", null, null, null, null,
                "FIXED", frequency, 1, "MONTH", date, date, 0,
            )
            return RecurrenceRule(
                id, "owner", draft.templateTransaction, "FIXED", frequency, 1, null,
                date, null, date, 0, RecurrenceStatus.ACTIVE, 1,
                RecurrenceSyncState.SYNCED, Instant.EPOCH, Instant.EPOCH,
            )
        }
        val monthly = rule("Spotify", 2540, "PEN", "MONTHLY")
        val annual = rule("Anual", 12000, "USD", "ANNUALLY")
        val weekly = rule("Semanal", 700, "PEN", "WEEKLY").copy(amountMode = "APPROXIMATE")
        val recurrences = mockk<RecurrenceRepository>()
        every { recurrences.observeAll("owner") } returns flowOf(listOf(
            monthly, annual, weekly,
            monthly.copy(id = "pausado", status = RecurrenceStatus.PAUSED),
            monthly.copy(id = "vencido", endDate = today.minusDays(1)),
            monthly.copy(id = "ajeno", userId = "other"),
            rule("Ingreso", 2000, "PEN", "MONTHLY", type = "INCOME"),
        ))
        val payments = mockk<ExpectedPaymentStore>()
        every { payments.observeByOwner("owner") } returns flowOf(listOf(
            ExpectedPayment("spotify-nov", "owner", monthly.id, today, 2540, "PEN",
                ExpectedPaymentStatus.ATTENDED, null, null, 0, 0),
        ))
        val analytics = mockk<AnalyticsRepository>()
        every { analytics.observeFilterOptions("owner") } returns flowOf(AnalyticsFilterOptions(
            cards = listOf(AnalyticsFilterOption("visa", "Visa •••• 1234")),
        ))
        val catalog = mockk<CategoriesRepository>()
        every { catalog.observeMerchantCatalog() } returns flowOf(emptyList())
        val executor = AssistantToolExecutor(analytics, mockk(), mockk(), mockk(), mockk(), payments,
            recurrences, mockk(), mockk(), mockk(), catalog, mockk())
        val call = AgentCall("call", "suscripciones", ToolArguments())
        val snapshot = executor.execute("owner", call, today, zone)
        val data = snapshot.data as AssistantToolData.Subscriptions
        assertEquals(listOf("Semanal", "Spotify", "Anual"), data.recurrencias.map { it.nombre })
        assertEquals(listOf("Semanal", "Mensual", "Anual"), data.recurrencias.map { it.frecuencia })
        assertEquals(listOf("2026-12-04", "2026-12-30", "2027-10-30"), data.recurrencias.map { it.fecha })
        assertEquals("Visa •••• 1234", data.recurrencias.first().cuenta)
        assertEquals(true, data.recurrencias.first().aproximado)
        assertEquals(listOf(CurrencyAmount("PEN", AssistantMoney(5582)), CurrencyAmount("USD", AssistantMoney(1000))), data.totales)
        assertEquals(JsonPrimitive(3), snapshot.wireResult().datos["total_recurrencias"])
    }

    @Test fun subscriptionsReturnEmptyWhenThereAreNoRules() = runTest {
        val recurrences = mockk<RecurrenceRepository>()
        every { recurrences.observeAll("owner") } returns flowOf(emptyList())
        val executor = AssistantToolExecutor(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
            recurrences, mockk(), mockk(), mockk(), mockk(), mockk())
        val snapshot = executor.execute("owner", AgentCall("call", "suscripciones", ToolArguments()), today, zone)
        assertEquals(AssistantToolData.Subscriptions(emptyList(), emptyList()), snapshot.data)
        assertEquals(JsonPrimitive(0), snapshot.wireResult().datos["total_recurrencias"])
    }

    @Test fun expensesAndCashFlowMatchAnalysisWithRefundsAndBothCurrencies() = runTest {
        val period = AnalyticsPeriod(today.withDayOfMonth(1), today, zone)
        val expense = AnalyticsExpenseEntity("EXPENSE", "ACTIVE", "SYNCED", "STANDARD", null,
            1600, 110, "PEN", "food", "cash", null, null, period.fromMillis)
        val dao = mockk<AnalyticsDao>()
        every { dao.observeExpenses("owner", period.fromMillis, period.toExclusiveMillis) } returns flowOf(listOf(
            expense,
            expense.copy(currency = "USD", amountMinor = 501, refundedMinor = 0),
            expense.copy(status = "VOIDED"),
            expense.copy(type = "TRANSFER"),
            expense.copy(operationKind = "CARD_PAYMENT"),
        ))
        every { dao.observeCategoryOptions("owner") } returns flowOf(emptyList())
        every { dao.observeAccountOptions("owner") } returns flowOf(emptyList())
        every { dao.observeCardOptions("owner") } returns flowOf(emptyList())
        every { dao.observeMerchantOptions("owner") } returns flowOf(emptyList())
        every { dao.observeIncomes("owner", period.fromMillis, period.toExclusiveMillis) } returns flowOf(listOf(
            AnalyticsIncomeEntity("INCOME", "ACTIVE", "SYNCED", 2500L, "PEN", "cash", period.fromMillis),
        ))
        val analytics = AnalyticsRepository(dao)
        val executor = AssistantToolExecutor(analytics, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk())
        val screen = AnalyticsCalculator.calculate(period, today, AnalyticsFilters(),
            analytics.observe("owner", period).first(), analytics.observeIncomes("owner", period).first())
        val dateRange = AgentPeriod(period.start.toString(), today.toString())
        val result = executor.execute("owner", AgentCall("call", "resumen_gastos", ToolArguments(
            periodo = dateRange, agrupar_por = "categoria",
        )), today, zone).data as AssistantToolData.Expenses
        val totals = result.totales.associate { it.moneda to it.total.minorUnits }
        assertEquals(mapOf("PEN" to 1490L, "USD" to 501L), totals)
        assertEquals(screen.totals.mapKeys { it.key.name }.mapValues { it.value.minorUnits }, totals)
        val cashFlow = executor.execute("owner", AgentCall("call", "flujo", ToolArguments(periodo = dateRange)),
            today, zone).data as AssistantToolData.CashFlow
        assertEquals(listOf(FlowTotal("PEN", AssistantMoney(2500), AssistantMoney(1490), AssistantMoney(1010)),
            FlowTotal("USD", AssistantMoney(0), AssistantMoney(501), AssistantMoney(-501))), cashFlow.totales)
    }

    @Test fun balancesMatchOwnMoneyAndExcludeArchivedAndAffiliatedAccounts() = runTest {
        val userId = UserId.generate()
        val bank = Account(AccountId.generate(), userId, "Banco", AccountType.SAVINGS, Currency.PEN,
            initialBalance = Money.zero(Currency.PEN), openedAt = Instant.EPOCH)
        val affiliated = bank.copy(id = AccountId.generate(), alias = "Yape", type = AccountType.DIGITAL_WALLET,
            preset = AccountPreset.YAPE, linkedAccountId = bank.id)
        val archived = bank.copy(id = AccountId.generate(), alias = "Archivada", isArchived = true)
        val dollar = bank.copy(id = AccountId.generate(), alias = "Dólares", currency = Currency.USD,
            initialBalance = Money.zero(Currency.USD))
        val otherOwner = bank.copy(id = AccountId.generate(), userId = UserId.generate())
        val additionalAccounts = List(20) { bank.copy(id = AccountId.generate(), alias = "Cuenta ${it + 1}") }
        val balances = mapOf(bank.id to Money(64521, Currency.PEN), dollar.id to Money(-507, Currency.USD))
        val repo = object : FakeFinancialInstrumentsRepository() {
            override fun observeAccounts(activeOnly: Boolean) =
                flowOf(listOf(bank, affiliated, archived, otherOwner) + additionalAccounts + dollar)
            override fun observeAccountBalance(accountId: AccountId) =
                flowOf(balances[accountId] ?: Money(333, Currency.PEN))
        }
        val dashboard = ObserveFinancialDashboard(repo)
        val worth = mockk<ObserveNetWorthSummary>()
        every { worth(userId.value) } returns flowOf(NetWorthSummary.NoData)
        val executor = AssistantToolExecutor(mockk(), mockk(), dashboard, worth, mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk())
        val result = executor.execute(userId.value, AgentCall("call", "saldos", ToolArguments()), today, zone)
            .data as AssistantToolData.Balances
        assertEquals(AccountBalance(bank.id.value, bank.alias, "PEN", AssistantMoney(64521), tipo = "ahorro", afiliadas = listOf("Yape")), result.cuentas.first())
        assertEquals(false, result.cuentas.any { it.id == affiliated.id.value })
        assertEquals(20, result.cuentas.size)
        assertEquals(listOf(CurrencyAmount("PEN", AssistantMoney(71181)), CurrencyAmount("USD", AssistantMoney(-507))),
            result.disponible)
        val usd = executor.execute(userId.value, AgentCall("call", "saldos", ToolArguments(moneda = "USD")), today, zone)
            .data as AssistantToolData.Balances
        assertEquals(listOf(CurrencyAmount("USD", AssistantMoney(-507))), usd.disponible)
    }

    @Test fun budgetUsesSamePeriodSnapshotAndConsumptionAsPlanning() = runTest {
        val dateRange = BudgetInterval(today.withDayOfMonth(1), today.plusDays(1))
        val periodScope = BudgetScope.Category("food")
        val budget = com.kipu.app.feature.budgets.domain.Budget("budget", "owner", "Comida", BudgetScope.Total,
            7500, "USD", BudgetSchedule.Recurring(BudgetPeriodType.MONTHLY), createdOn = dateRange.start)
        val period = BudgetPeriod("period", budget.id, budget.ownerId, dateRange, 5000, periodScope)
        val repo = mockk<BudgetRepository>()
        coEvery { repo.listBudgets("owner") } returns listOf(budget.copy(id = "old", name = "QA Comida",
            status = BudgetStatus.FINISHED), budget.copy(name = "QA IA Comida"))
        coEvery { repo.getBudget("owner", budget.id) } returns budget
        coEvery { repo.listPeriods("owner", budget.id) } returns listOf(period)
        val reader = mockk<BudgetConsumptionReader>()
        coEvery { reader.consumedMinor("owner", periodScope, "USD", dateRange, zone) } returns 2200
        val consumption = GetBudgetConsumption(repo, reader)
        val executor = AssistantToolExecutor(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), repo, consumption, mockk(), mockk())
        val result = executor.execute("owner", AgentCall("call", "presupuestos", ToolArguments(texto = "qa ia comida")), today, zone)
            .data as AssistantToolData.Budgets
        val screen = consumption.current("owner", budget.id, today, zone) as BudgetOutcome.Success
        assertEquals(5000L, result.presupuestos.single().limite.minorUnits)
        assertEquals(screen.value.consumption.consumedMinor, result.presupuestos.single().consumido.minorUnits)
        assertEquals("QA IA Comida", result.presupuestos.single().nombre)
        val activeOnly = executor.execute("owner", AgentCall("all", "presupuestos", ToolArguments()), today, zone)
            .data as AssistantToolData.Budgets
        assertEquals(listOf("budget"), activeOnly.presupuestos.map { it.id })
    }

    @Test fun merchantRankingIncludesProvisionalNamesAndKeepsOnlyUnnamedAmountsOutOfRanking() = runTest {
        val period = AnalyticsPeriod(today.withDayOfMonth(1), today, zone)
        val expense = AnalyticsExpenseEntity("EXPENSE", "ACTIVE", "SYNCED", "STANDARD", null,
            4500, 0, "PEN", "food", "cash", null, "tambo", period.fromMillis)
        val dao = mockk<AnalyticsDao>()
        every { dao.observeExpenses("owner", period.fromMillis, period.toExclusiveMillis) } returns flowOf(listOf(
            expense, expense.copy(amountMinor = 9900, merchantId = null),
            expense.copy(amountMinor = 1200, merchantId = "starbucks"),
            expense.copy(amountMinor = 1650, merchantId = null, merchantProvisionalText = "Chífa Central"),
            expense.copy(amountMinor = 1950, merchantId = null, merchantProvisionalText = "CHIFA  CENTRAL"),
        ))
        every { dao.observeCategoryOptions("owner") } returns flowOf(emptyList())
        every { dao.observeAccountOptions("owner") } returns flowOf(emptyList())
        every { dao.observeCardOptions("owner") } returns flowOf(emptyList())
        every { dao.observeMerchantOptions("owner") } returns flowOf(listOf(
            AnalyticsMerchantRow("starbucks", "Starbucks", "starbucks", null, null, null),
            AnalyticsMerchantRow("tambo", "Tambo", "tambo", null, null, null),
        ))
        val executor = AssistantToolExecutor(AnalyticsRepository(dao), mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
        val snapshot = executor.execute("owner", AgentCall("call", "resumen_gastos", ToolArguments(
            periodo = AgentPeriod(period.start.toString(), today.toString()), agrupar_por = "comercio", limite = 2,
        )), today, zone)
        val ranking = snapshot.data as AssistantToolData.Expenses
        assertEquals(listOf("Tambo", "CHIFA CENTRAL"), ranking.filas.map { it.nombre })
        assertEquals("tambo", ranking.filas.first().avatar?.logoKey)
        assertEquals(9900L, ranking.sin_comercio.single().total.minorUnits)
        assertEquals(8100L, ranking.totales.single().total.minorUnits)
        assertEquals(19200L, ranking.total_periodo.single().total.minorUnits)
        assertEquals(false, "avatar" in snapshot.wireResult().datos.toString())

        every { dao.observeExpenses("owner", period.fromMillis, period.toExclusiveMillis) } returns flowOf(listOf(
            expense.copy(amountMinor = 9540, categoryId = "convenience"),
            expense.copy(amountMinor = 2500, categoryId = "home"),
            expense.copy(amountMinor = 10000, categoryId = "home", merchantId = "starbucks"),
        ))
        val merchant = executor.execute("owner", AgentCall("merchant", "resumen_gastos", ToolArguments(
            periodo = AgentPeriod(period.start.toString(), today.toString()), agrupar_por = "comercio", comercio_id = "tambo",
        )), today, zone).data as AssistantToolData.Expenses
        assertEquals(listOf("convenience", "home"), merchant.categorias_comercio)
        assertEquals(12040L, merchant.totales.single().total.minorUnits)
    }

    @Test fun goalRemainingFindsPartialAccentlessNameAndUsesEffectiveReserves() = runTest {
        val repo = mockk<GoalRepository>()
        val trip = Goal("trip", "owner", "Viaje Cúsco 2027", Money(300_000, Currency.PEN),
            createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        every { repo.observeGoals("owner") } returns flowOf(listOf(
            trip.copy(id = "beach", name = "Viaje a la playa"),
            trip,
        ))
        val deposit = GoalEvent("event", "owner", "trip", GoalEventType.DIRECT_DEPOSIT, Money(10_700, Currency.PEN),
            backingAccountId = null, operationId = null, occurredAt = Instant.EPOCH)
        every { repo.observeEvents("owner", "trip") } returns flowOf(listOf(
            deposit, deposit.copy(id = "voided", transactionVoided = true),
        ))
        val executor = AssistantToolExecutor(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
            repo, mockk(), mockk(), mockk(), mockk())
        val args = ToolArguments(texto = "viaje cusco", solo_faltante = true)
        val snapshot = executor.execute("owner", AgentCall("goal", "metas", args), today, zone)
        val goal = (snapshot.data as AssistantToolData.Goals).metas.single()
        assertEquals("trip", goal.id)
        assertEquals(289_300L, goal.faltante?.minorUnits)
        val missing = executor.execute("owner", AgentCall("missing", "metas", args.copy(texto = "montaña")), today, zone)
        assertEquals(emptyList<Goal>(), (missing.data as AssistantToolData.Goals).metas)
    }

    @Test fun expenseRankingDefaultsToSixWithOthersAndHonorsAnExplicitLimit() = runTest {
        val period = AnalyticsPeriod(today, today, zone)
        val ids = (1..8).map { "merchant-$it" }
        val dao = mockk<AnalyticsDao>()
        every { dao.observeExpenses("owner", period.fromMillis, period.toExclusiveMillis) } returns flowOf(
            ids.mapIndexed { index, id ->
                AnalyticsExpenseEntity("EXPENSE", "ACTIVE", "SYNCED", "STANDARD", null,
                    (index + 1) * 100L, 0, "PEN", "food", "cash", null, id, period.fromMillis)
            },
        )
        every { dao.observeCategoryOptions("owner") } returns flowOf(emptyList())
        every { dao.observeAccountOptions("owner") } returns flowOf(emptyList())
        every { dao.observeCardOptions("owner") } returns flowOf(emptyList())
        every { dao.observeMerchantOptions("owner") } returns flowOf(ids.map {
            AnalyticsMerchantRow(it, it, null, null, null, null)
        })
        val executor = AssistantToolExecutor(AnalyticsRepository(dao), mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
        val args = ToolArguments(periodo = AgentPeriod(today.toString(), today.toString()), agrupar_por = "comercio")
        for ((limit, expectedRows) in listOf(null to 6, 20 to 8, 3 to 3)) {
            val result = executor.execute("owner", AgentCall("call", "resumen_gastos", args.copy(limite = limit)),
                today, zone).data as AssistantToolData.Expenses
            assertEquals(ids.reversed().take(expectedRows), result.filas.map { it.id })
            assertEquals(if (limit == 3) 2100L else 3600L, result.totales.single().total.minorUnits)
            assertEquals(if (limit == null) 300L else null, result.otros.singleOrNull()?.total?.minorUnits)
        }
    }

    @Test fun movementSearchFiltersChannelAndCreditAndCountsBeforeLimiting() = runTest {
        val date = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val purchase = Transaction("purchase", "owner", MovementType.EXPENSE, 6350, "PEN",
            sourceAccountId = "bcp", categoryId = "food", occurredAt = date, paymentChannel = "YAPE")
        val transfer = Transaction("transfer", "owner", MovementType.TRANSFER, 2000, "PEN",
            sourceAccountId = "bcp", destinationAccountId = "lemon", occurredAt = date + 1, paymentChannel = "YAPE")
        val income = Transaction("income", "owner", MovementType.INCOME, 15600, "USD",
            sourceAccountId = "bcp", occurredAt = date + 2, paymentChannel = "YAPE")
        val credit = purchase.copy(id = "credit", sourceAccountId = null, cardId = "visa",
            operationKind = "CARD_PURCHASE", installmentCount = 1, paymentChannel = null)
        val movements = mockk<MovementRepository>()
        every { movements.observeTransactions("owner") } returns flowOf(listOf(
            TransactionItem(transfer, sourceAccountAlias = "BCP", destinationAccountAlias = "Lemon Cash"),
            TransactionItem(income, sourceAccountAlias = "BCP", categoryName = "Otros ingresos"),
            TransactionItem(purchase.copy(id = "plin", paymentChannel = "PLIN"), sourceAccountAlias = "BCP"),
            TransactionItem(purchase.copy(id = "last-month", occurredAt = date - 1L)),
            TransactionItem(credit, merchantName = "Tambo", merchantLogoKey = "tambo", cardAlias = "Visa Clásica Qore"),
        ) + (1..20).map {
            TransactionItem(purchase.copy(id = "yape-$it"), sourceAccountAlias = "BCP", categoryName = "Comida", categoryIcon = "restaurant")
        })
        val executor = AssistantToolExecutor(mockk(), movements, mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk())
        val args = ToolArguments(periodo = AgentPeriod(today.toString(), today.toString()), tipo = "todos", limite = 20)
        suspend fun search(filters: ToolArguments) =
            executor.execute("owner", AgentCall("call", "buscar_movimientos", filters), today, zone).data as AssistantToolData.Movements

        val yape = search(args.copy(canal_pago = "yape"))
        assertEquals(22, yape.total_movimientos)
        assertEquals(20, yape.movimientos.size)
        assertEquals(mapOf("ingreso" to (1 to 15600L), "transferencia" to (1 to 2000L), "gasto" to (20 to 127000L)),
            yape.totales_por_tipo.associate { it.tipo to (it.cantidad to it.total.minorUnits) })
        assertEquals("USD", yape.totales_por_tipo.single { it.tipo == "ingreso" }.moneda)
        assertEquals("BCP → Lemon Cash", yape.movimientos[1].nombre)
        assertEquals("Yape · BCP", yape.movimientos[1].subtitle)
        assertEquals("restaurant", yape.movimientos[2].avatar?.categoryIcon)
        assertEquals("Comida", yape.movimientos[2].nombre)
        assertEquals("movements/history?paymentChannel=YAPE&fromInclusive=$date&toExclusive=${date + 86_400_000}", yape.historyRoute)
        assertEquals(1, search(args.copy(canal_pago = "yape", tipo = "ingreso")).total_movimientos)

        val card = search(args.copy(instrumento = "tarjeta_credito"))
        assertEquals(1, card.total_movimientos)
        assertEquals("Visa Clásica Qore", card.instrumento_nombre)
        assertEquals("Visa Clásica Qore", card.movimientos.single().subtitle)
        assertEquals("Tambo", card.movimientos.single().nombre)
        assertEquals("tambo", card.movimientos.single().avatar?.logoKey)
    }

    @Test fun largestExpenseOrdersBeforeLimitingAndKeepsOneCurrency() = runTest {
        val date = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val older = Transaction("older", "owner", MovementType.EXPENSE, 4800, "PEN",
            sourceAccountId = "bank", categoryId = "food", merchantId = "tambo", occurredAt = date)
        val movements = mockk<MovementRepository>()
        every { movements.observeTransactions("owner") } returns flowOf(listOf(
            TransactionItem(older.copy(id = "newer", occurredAt = date + 1, amountMinor = 2400)),
            TransactionItem(older.copy(id = "usd", currency = "USD", amountMinor = 8200)),
            TransactionItem(older, merchantName = "Tambo", merchantLogoKey = "tambo"),
        ))
        val executor = AssistantToolExecutor(mockk(), movements, mockk(), mockk(), mockk(), mockk(), mockk(),
            mockk(), mockk(), mockk(), mockk(), mockk())
        val snapshot = executor.execute("owner", AgentCall("call", "buscar_movimientos", ToolArguments(
            tipo = "gasto", moneda = "PEN", limite = 1, orden = "monto_desc",
        )), today, zone)
        val result = snapshot.data as AssistantToolData.Movements
        assertEquals("older", result.movimientos.single().id)
        assertEquals("tambo", result.movimientos.single().avatar?.logoKey)
        assertEquals("monto_desc", snapshot.wireResult().datos.string("orden"))
    }
}
