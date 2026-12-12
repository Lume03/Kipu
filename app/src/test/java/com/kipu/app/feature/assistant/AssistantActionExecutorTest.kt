package com.kipu.app.feature.assistant

import android.net.Uri
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.*
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.accounts.domain.model.CreditCardWithSummary
import com.kipu.app.feature.assistant.data.AssistantAction
import com.kipu.app.feature.assistant.data.AssistantHistory
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.feature.assistant.data.AssistantToolData
import com.kipu.app.feature.assistant.data.Movement
import com.kipu.app.feature.assistant.data.ProposalReview
import com.kipu.app.feature.assistant.data.ToolSnapshot
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.agentJson
import com.kipu.app.feature.assistant.data.toBlock
import com.kipu.app.feature.assistant.domain.*
import com.kipu.app.feature.budgets.domain.*
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.budgets.presentation.BudgetCategoryOptionsSource
import com.kipu.app.feature.budgets.presentation.BudgetCategoryOption
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.GoalBackingAccount
import com.kipu.app.feature.goals.domain.model.GoalCommandResult
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.VoidTransaction
import com.kipu.app.feature.movements.domain.ReviseTransaction
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementRevisionHead
import com.kipu.app.feature.movements.domain.model.MovementRevisionPayload
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import io.mockk.*
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantActionExecutorTest {
    private val owner = "00000000-0000-0000-0000-000000000001"
    private val operation = OperationId.generate().value
    private val session = mockk<SessionCoordinator> {
        every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { currentOwner } returns LocalOwner(owner)
    }
    private val drafts = mockk<TextMovementStore>()
    private val interpretation = mockk<MovementInterpretation>()
    private val parser = spyk(LocalRuleParser())
    private val handoff = mockk<ActionDraftHandoff>()
    private val movements = mockk<MovementRepository>()
    private val maintenance = mockk<MovementMaintenanceRepository>()
    private val void = mockk<VoidTransaction>()
    private val revise = mockk<ReviseTransaction>()
    private val goals = mockk<GoalRepository>()
    private val pay = mockk<PayCreditCard>()
    private val expected = mockk<ExpectedPaymentStore>()
    private val resolve = mockk<ResolveExpectedPayment>()
    private val budgets = mockk<BudgetRepository>()
    private val finish = mockk<FinishBudget>()
    private val dashboard = mockk<ObserveFinancialDashboard>()
    private val budgetCategories = mockk<BudgetCategoryOptionsSource> {
        every { observe(owner) } returns flowOf(listOf(BudgetCategoryOption("food", "Alimentación", null, null, "category", null)))
    }
    private val createBudget = mockk<CreateBudget>()
    private val history = mockk<AssistantHistory>()
    private val executor = AssistantActionExecutor(session, drafts, interpretation, parser, handoff, movements, maintenance,
        void, revise, goals, pay, expected, resolve, budgets, finish, dashboard, budgetCategories, createBudget, history,
        mockk<com.kipu.app.feature.movements.data.MovementLineItemStore>())

    @Test fun verifiesMovementHeadAndPassesRevisionAndOperationToVoid() = runTest {
        coEvery { movements.getTransactionById(owner, "movement") } returns mockk {
            every { status } returns TransactionStatus.ACTIVE
        }
        val day = LocalDate.of(2026, 11, 30)
        val payload = MovementRevisionPayload(MovementType.EXPENSE, null, 231, "PEN", "cash",
            occurredAt = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        coEvery { maintenance.getRevisionHead(owner, "movement") } returns
            MovementRevisionHead("movement", owner, payload, MovementFinancialState.CONFIRMED, 3)
        val command = MovementRevisionCommand.Void(operation, "movement", 3L)
        coEvery { void(owner, command) } returns MovementMutationResult.Success(mockk(), false)
        val action = AssistantAction.VoidMovement("movement")
        val review = ProposalReview("QA", "PEN", 231, day.toString(), 3)
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED),
            confirm(action, review.copy(revision = 2)))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED),
            confirm(action, review.copy(amountMinor = 230)))
        assertEquals(AssistantActionResult.Done, confirm(action, review))
        coVerify(exactly = 1) { void(owner, command) }
    }

    @Test fun passesCardCurrencyAndOperationAndRejectsMissingAccount() = runTest {
        val cardId = CardId.generate()
        val accountId = AccountId.generate()
        val card = DraftAccount(cardId.value, "Visa", Currency.PEN, isCredit = true)
        val account = DraftAccount(accountId.value, "Banco", Currency.PEN)
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 11, 30), emptyList(), listOf(card, account))
        val action = AssistantAction.PayCard(card.id, AssistantMoney(1234), account.id)
        val debt = Money(4000, Currency.PEN)
        every { dashboard() } returns flowOf(mockk {
            every { creditCards } returns listOf(CreditCardWithSummary(mockk {
                every { id } returns cardId
                every { userId } returns UserId(owner)
                every { isArchived } returns false
            }, debt, Money.zero(Currency.PEN), 0.0))
        })
        val review = ProposalReview("Visa", "PEN", 4000, accountId = account.id, accountName = account.name,
            effectiveDate = LocalDate.now(LIMA_BUSINESS_ZONE).toString())
        coEvery { pay(cardId, accountId, Money(1234, Currency.PEN), any(), OperationId(operation)) } returns Result.success(Unit)
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CURRENCY), confirm(action, review, "Paga USD 12.34"))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action, review.copy(amountMinor = 3900)))
        assertEquals(AssistantActionResult.Done, confirm(action, review))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action.copy(accountId = "missing"), review))
        coVerify(exactly = 1) { pay(cardId, accountId, Money(1234, Currency.PEN), any(), OperationId(operation)) }
    }

    @Test fun recategorizesTheRevisionUsedByHistoryAndFailsIfTheChangeDoesNotApply() = runTest {
        val movement = "movement"
        val category = "food"
        coEvery { movements.getTransactionById(owner, movement) } returns mockk {
            every { id } returns movement
            every { status } returns TransactionStatus.ACTIVE
            every { type } returns MovementType.EXPENSE
        }
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 11, 30),
            listOf(DraftCategory(category, "Alimentación", MovementType.EXPENSE)), emptyList())
        val date = LocalDate.of(2026, 11, 30)
        val payload = MovementRevisionPayload(MovementType.EXPENSE, null, 231, "PEN", "cash",
            categoryId = "shopping", merchantProvisionalText = "Local QA",
            occurredAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val head = MovementRevisionHead(movement, owner, payload, MovementFinancialState.CONFIRMED, 2)
        coEvery { maintenance.getRevisionHead(owner, movement) } returns head
        val action = AssistantAction.Recategorize(movement, category)
        val snapshot = ToolSnapshot("lookup", "buscar_movimientos", AssistantToolData.Movements(
            listOf(Movement(movement, "QA Recategorizar", date.toString(), "gasto", "PEN", AssistantMoney(231))),
        ))
        val unreviewed = AssistantBlock.Proposal(action, "Cambiar categoría")
        assertEquals(AssistantActionError.INCOMPLETE, unreviewed.confirmBlocker("Cambia la categoría"))
        assertEquals(null, executor.prepareReview(owner, action, emptyList()))
        val review = requireNotNull(executor.prepareReview(owner, action, listOf(snapshot)))
        assertEquals("QA Recategorizar", review.name)
        assertEquals("Alimentación", review.categoryName)
        assertEquals(null, unreviewed.copy(review = review).confirmBlocker("Cambia la categoría"))
        val command = MovementRevisionCommand.Revise(operation, movement, 2, payload.copy(categoryId = category))
        coEvery { revise(owner, command) } returnsMany listOf(
            MovementMutationResult.Success(head, false),
            MovementMutationResult.Success(head.copy(payload = command.payload), false),
        )
        assertEquals(AssistantActionResult.Failed(AssistantActionError.REJECTED), confirm(action, review))
        assertEquals(AssistantActionResult.Done, confirm(action, review))
        coVerify(exactly = 2) { revise(owner, command) }
    }

    @Test fun contributesInGoalCurrencyThroughTheBackingAccount() = runTest {
        val target = Money(50000, Currency.PEN)
        every { goals.observeGoal(owner, "goal") } returns flowOf(
            com.kipu.app.feature.goals.domain.model.Goal("goal", owner, "QA Viaje", target, linkedAccountId = "bank",
                revision = 2, createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH),
        )
        every { goals.observeEvents(owner, "goal") } returns flowOf(emptyList())
        val zero = Money.zero(Currency.PEN)
        every { goals.observeBackingAccounts(owner) } returns flowOf(listOf(
            GoalBackingAccount("bank", "Banco", Currency.PEN, zero, zero, zero, zero),
        ))
        val amount = Money(507, Currency.PEN)
        coEvery { goals.reserveGoalFunds(owner, "goal", amount, "bank") } returns GoalCommandResult.Applied("goal", 3)
        val action = AssistantAction.Contribute("goal", AssistantMoney(507))
        val review = ProposalReview("QA Viaje", "PEN", target.minorUnits, revision = 2, accountId = "bank", progressMinor = 0)
        assertEquals(AssistantActionError.CURRENCY, AssistantBlock.Proposal(action, "Aportar", review).confirmBlocker("Aporta USD 5.07"))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CURRENCY), confirm(action, review, "Aporta USD 5.07"))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action, review.copy(revision = 1)))
        assertEquals(AssistantActionResult.Done, confirm(action, review))
        coVerify(exactly = 1) { goals.reserveGoalFunds(owner, "goal", amount, "bank") }
    }

    @Test fun rejectsChangedExpectedPaymentAndDispatchesAValidOne() = runTest {
        val due = LocalDate.of(2026, 10, 11)
        val payment = ExpectedPayment("payment", owner, "rule", due, 501, "PEN", ExpectedPaymentStatus.EXPECTED,
            null, null, 0, 0)
        val action = AssistantAction.ResolvePayment(payment.id)
        val review = ProposalReview("Pago", "PEN", 501, due.toString(), effectiveDate = due.toString())
        coEvery { expected.get(owner, payment.id) } returnsMany listOf(
            payment.copy(expectedAmountMinor = null), payment.copy(expectedAmountMinor = 502), payment,
        )
        coEvery { resolve(owner, payment, 501L, due) } just Runs
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action, review))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action, review))
        assertEquals(AssistantActionResult.Done, confirm(action, review))
        coVerify(exactly = 1) { resolve(owner, payment, 501L, due) }
    }

    @Test fun handlesPlanLimitAndBlocksMutationIfOwnerSwitchesDuringRead() = runTest {
        every { goals.observeGoal(owner, "goal") } returns flowOf(mockk {
            every { status } returns GoalStatus.LOCKED_BY_PLAN
        })
        assertEquals(AssistantActionResult.Failed(AssistantActionError.PLAN_LIMIT),
            confirm(AssistantAction.Contribute("goal", AssistantMoney(500))))
        coEvery { budgets.getBudget(owner, "budget") } coAnswers {
            every { session.currentOwner } returns LocalOwner("another")
            mockk()
        }
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(AssistantAction.CloseBudget("budget")))
        coVerify(exactly = 0) { finish(any(), any()) }
    }

    @Test fun dispatchesGoalArchiveDeleteAndBudgetClose() = runTest {
        every { goals.observeGoal(owner, "goal") } returns flowOf(mockk {
            every { id } returns "goal"
            every { revision } returns 2L
        })
        coEvery { goals.archiveGoal(owner, "goal", 2L) } returns GoalCommandResult.Applied("goal", 3)
        coEvery { goals.deleteEmptyGoal(owner, "goal", 2L) } returns GoalCommandResult.Applied("goal", 3)
        val budgetEnd = LocalDate.of(2026, 12, 31)
        val budget = Budget(
            id = "budget",
            ownerId = owner,
            name = "Comida",
            scope = BudgetScope.Total,
            limitMinor = 50_000L,
            currency = "PEN",
            schedule = BudgetSchedule.CustomRange(LocalDate.of(2026, 12, 1), budgetEnd),
            revision = 2L,
            createdOn = LocalDate.of(2026, 12, 1),
        )
        val budgetReview = ProposalReview("Comida", "PEN", 50_000L, budgetEnd.toString(), revision = 2L)
        coEvery { budgets.getBudget(owner, "budget") } returns budget
        coEvery { budgets.listPeriods(owner, "budget") } returns emptyList()
        coEvery { finish(owner, "budget") } returns BudgetOutcome.Success(budget)
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.ArchiveGoal("goal")))
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.DeleteGoal("goal")))
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.CloseBudget("budget"), budgetReview))
        coVerify(exactly = 1) { goals.archiveGoal(owner, "goal", 2L) }
        coVerify(exactly = 1) { goals.deleteEmptyGoal(owner, "goal", 2L) }
        coVerify(exactly = 1) { finish(owner, "budget") }
    }

    @Test fun rejectsCloseBudgetWhenLimitOrDateChangedSinceReview() = runTest {
        val reviewedEnd = LocalDate.of(2026, 12, 31)
        val budget = Budget(
            id = "budget",
            ownerId = owner,
            name = "Comida",
            scope = BudgetScope.Total,
            limitMinor = 50_000L,
            currency = "PEN",
            schedule = BudgetSchedule.CustomRange(LocalDate.of(2026, 12, 1), reviewedEnd),
            revision = 2L,
            createdOn = LocalDate.of(2026, 12, 1),
        )
        val review = ProposalReview("Comida", "PEN", 50_000L, reviewedEnd.toString(), revision = 2L)
        coEvery { budgets.listPeriods(owner, "budget") } returns emptyList()
        coEvery { budgets.getBudget(owner, "budget") } returnsMany listOf(
            budget.copy(limitMinor = 60_000L),
            budget.copy(schedule = BudgetSchedule.CustomRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 15))),
        )
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(AssistantAction.CloseBudget("budget"), review))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(AssistantAction.CloseBudget("budget"), review))
        coVerify(exactly = 0) { finish(any(), any()) }
    }

    @Test fun handsEveryNonMovementCreationToItsExistingDraftForm() = runTest {
        mockkStatic(Uri::class)
        try {
            every { Uri.encode(any()) } answers { firstArg() }
            every { parser.explicitCurrency(any()) } returns Currency.PEN
            coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 11, 30),
                emptyList(), emptyList())
            val forwarded = mutableListOf<com.kipu.app.core.navigation.ActionDraft>()
            every { handoff.put(capture(forwarded), owner) } returns "fixture"
            val fixtures = listOf(
                Triple("transferencia", """{"monto":10.25}""", ActionProposal.Transfer::class),
                Triple("meta", """{"nombre":"Viaje","monto_objetivo":10.25}""", ActionProposal.Goal::class),
                Triple("presupuesto", """{"nombre":"Comida","limite":10.25}""", ActionProposal.Budget::class),
                Triple("deuda", """{"direccion":"debo","contraparte":"Ana","monto":10.25}""", ActionProposal.Debt::class),
                Triple("suscripcion", """{"monto":10.25}""", ActionProposal.Subscription::class),
                Triple("compra_en_cuotas", """{"monto":10.25,"cuotas":3}""", ActionProposal.CreditInstallmentPurchase::class),
            )
            for ((type, payload, expected) in fixtures) {
                val raw = agentJson.decodeFromString<JsonObject>(
                    """{"tipo":"propuesta_accion","accion":"$type","resumen":"Confirmar","$type":$payload}"""
                )
                val action = (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action
                val outcome = confirm(action) as AssistantActionResult.Navigate
                val handedOff = forwarded.last()
                val formDraft = (handedOff as? com.kipu.app.feature.movements.domain.AssistantFinancialDraft)?.draft ?: handedOff
                assertEquals(expected, formDraft::class)
                assertEquals("fixture", outcome.route.substringAfter("?draft=").removePrefix("expense-"))
            }
            assertEquals(fixtures.size, forwarded.size)
        } finally {
            unmockkStatic(Uri::class)
        }
    }

    @Test fun savesOnlyCompleteMovementDraftsWithTheTextSource() = runTest {
        val today = LocalDate.of(2026, 11, 30)
        val context = MovementDraftContext(today, emptyList(), emptyList())
        val draft = MovementDraft(amountMinor = 1250L, categoryId = "food", accountId = "cash",
            date = today, merchantProvisionalText = "Chifa")
        val phrase = "Gasté 12.50 en efectivo"
        every { parser.explicitCurrency(phrase) } returns Currency.PEN
        every { parser.joinSpokenNumbers(phrase) } returns phrase
        coEvery { drafts.loadContext(owner) } returns context
        every { interpretation.mergeMovementSuggestions(phrase, phrase, context, emptyList(), Currency.PEN,
            emptyList(), any(), keepIncomplete = true) } returnsMany listOf(listOf(draft.copy(categoryId = null)), listOf(draft))
        coEvery { drafts.save(owner, listOf(draft), false, MovementSource.TEXT, operation) } returns listOf("movement")
        val raw = agentJson.decodeFromString<JsonObject>(
            """{"tipo":"propuesta_accion","accion":"movimientos","resumen":"Confirmar","movimientos":[]}"""
        )
        val action = (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action
        assertEquals(AssistantActionResult.Failed(AssistantActionError.INCOMPLETE),
            executor.confirm(owner, action, phrase, operation, null))
        assertEquals(AssistantActionResult.Registered("movement"), executor.confirm(owner, action, phrase, operation, null))
        coVerify(exactly = 1) { drafts.save(owner, listOf(draft), false, MovementSource.TEXT, operation) }
    }

    @Test fun previewsAndSavesTheSameCategoryWithAndWithoutAnExplicitChoice() = runTest {
        val today = LocalDate.of(2026, 11, 30)
        val account = DraftAccount("cash", "QA IA BBVA", Currency.PEN)
        val context = MovementDraftContext(today, listOf(
            DraftCategory("transport", "Transporte", MovementType.EXPENSE),
            DraftCategory("grocery", "Supermercados", MovementType.EXPENSE),
        ), listOf(account))
        val draft = MovementDraft(amountMinor = 453, categoryId = "grocery", accountId = account.id,
            date = today, merchantProvisionalText = "Metro")
        coEvery { drafts.loadContext(owner) } returns context
        every { interpretation.mergeMovementSuggestions(any(), any(), context, listOf(account), Currency.PEN,
            any(), any(), keepIncomplete = true) } returns listOf(draft)
        coEvery { drafts.save(owner, any(), false, MovementSource.TEXT, operation) } returns listOf("movement")
        val raw = agentJson.decodeFromString<JsonObject>(
            """{"tipo":"propuesta_accion","accion":"movimientos","resumen":"Confirmar",
                "movimientos":[{"tipo":"gasto","monto":4.53,"categoria":"Transporte"}]}"""
        )
        val action = (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action as AssistantAction.Creation
        for ((phrase, category, id) in listOf(
            Triple("Gasté 4.53 en Metro, categoría Transporte", "Transporte", "transport"),
            Triple("Gasté 4.53 en Metro", "Supermercados", "grocery"),
        )) {
            val preview = requireNotNull(executor.prepareCreation(owner, action, phrase))
            assertEquals(category, preview.payload.movimientos?.single()?.categoria)
            val reviewed = AssistantAction.Creation(action.kind, action.payload, preview)
            assertEquals(AssistantActionResult.Registered("movement"), executor.confirm(owner, reviewed, phrase, operation, null))
            coVerify(exactly = 1) { drafts.save(owner, listOf(draft.copy(categoryId = id)), false, MovementSource.TEXT, operation) }
        }
    }

    @Test fun fillsTheBudgetCategoryAndNamedSubscriptionFromTheLocalCatalog() = runTest {
        mockkStatic(Uri::class)
        try {
            every { Uri.encode(any()) } answers { firstArg() }
            val context = MovementDraftContext(LocalDate.of(2026, 11, 30), listOf(
                DraftCategory("telecom", "Telecomunicaciones e internet", MovementType.EXPENSE),
                DraftCategory("shopping", "Compras", MovementType.EXPENSE),
            ), listOf(DraftAccount("bcp", "Cuenta BCP", Currency.PEN), DraftAccount("visa", "QA IA Visa", Currency.PEN, isCredit = true)),
                resolveMerchant = { name, _ ->
                    if ("netflix" in name.lowercase()) com.kipu.app.feature.movements.domain.DraftMerchant("netflix", "Netflix", null)
                    else null
                },
            )
            coEvery { drafts.loadContext(owner) } returns context
            val forwarded = mutableListOf<com.kipu.app.core.navigation.ActionDraft>()
            every { handoff.put(capture(forwarded), owner) } returns "fixture"
            val budget = creation("presupuesto", """{"limite":200,"periodo":"mensual","categorias":[]}""")
            val subscription = creation("suscripcion", """{"comercio_dicho":"QA IA Internet","categoria":"Telecomunicaciones e internet","monto":30,"frecuencia":"mensual"}""")
            val purchase = creation("compra_en_cuotas", """{"producto":"Audífonos","monto":24.68,"cuotas":6}""")
            executor.editRoute(owner, budget, "Crea un presupuesto mensual de 200 soles para comida llamado QA IA Comida", operation)
            executor.editRoute(owner, subscription, "Registra una recurrencia mensual QA IA Internet de 30 soles con Cuenta BCP", operation)
            executor.editRoute(owner, purchase,
                "Compré QA IA Audífonos por 24.68 soles hoy con QA IA Visa en 6 cuotas sin intereses categoría Compras con nota QA IA Audífonos",
                operation)
            val budgetHandoff = forwarded[0] as com.kipu.app.feature.movements.domain.AssistantFinancialDraft
            assertEquals(operation, budgetHandoff.proposalId)
            val budgetDraft = budgetHandoff.draft as ActionProposal.Budget
            assertEquals(listOf("food"), budgetDraft.categoryIds)
            assertEquals("QA IA Comida", budgetDraft.name)
            val recurrence = forwarded[1] as ActionProposal.Subscription
            assertEquals("QA IA Internet", recurrence.concept)
            assertEquals("telecom", recurrence.categoryId)
            assertEquals("bcp", recurrence.accountId)
            val purchaseDraft = (forwarded[2] as com.kipu.app.feature.movements.domain.AssistantFinancialDraft)
                .draft as ActionProposal.CreditInstallmentPurchase
            assertEquals("QA IA Audífonos", purchaseDraft.note)
            assertEquals("shopping", purchaseDraft.categoryId)
            assertEquals("visa", purchaseDraft.cardId)
        } finally {
            unmockkStatic(Uri::class)
        }
    }

    @Test fun spokenTaxiBudgetKeepsTheSubcategoryInTheForm() = runTest {
        val taxi = "Taxi y movilidad por aplicativo"
        every { budgetCategories.observe(owner) } returns flowOf(listOf(
            BudgetCategoryOption("transport", "Transporte", null, null, "category", null),
            BudgetCategoryOption("taxi", taxi, "transport", "Transporte", "category", null),
        ))
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 12, 2), emptyList(), emptyList())
        val forwarded = slot<com.kipu.app.core.navigation.ActionDraft>()
        every { handoff.put(capture(forwarded), owner) } returns "fixture"
        val budget = creation("presupuesto",
            """{"nombre":"$taxi","limite":100,"periodo":"mensual","categorias":["$taxi"]}""")

        mockkStatic(Uri::class)
        try {
            every { Uri.encode(any()) } answers { firstArg() }
            assertEquals(
                AssistantActionResult.Navigate("budgets/new?draft=fixture"),
                executor.editRoute(owner, budget, "No debo gastar más de 100 soles en taxi", operation),
            )
        } finally {
            unmockkStatic(Uri::class)
        }

        val draft = (forwarded.captured as com.kipu.app.feature.movements.domain.AssistantFinancialDraft)
            .draft as ActionProposal.Budget
        assertEquals(listOf("taxi"), draft.categoryIds)
        assertEquals(10_000L, draft.amountMinor)
        assertEquals(BudgetPeriodType.MONTHLY, draft.period)
    }

    @Test fun suggestedBudgetConfirmsDirectlyHandlesQuotaAndDuplicateAndHandsOffProposalOnEdit() = runTest {
        val suggestion = AssistantInsightBudget("food", "Alimentación", "PEN", AssistantMoney(14_000), AssistantMoney(14_500))
        val action = (suggestion.proposalBlock("Alimentación").toBlock(emptyMap()) as AssistantBlock.Proposal).action
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 12, 1), emptyList(), emptyList())
        coEvery { budgets.listBudgets(owner) } returns emptyList()
        val created = mockk<Budget>()
        val commands = mutableListOf<CreateBudgetCommand>()
        coEvery { history.createSuggestedBudget(owner, operation, any()) } coAnswers {
            thirdArg<suspend () -> BudgetOutcome<Budget>>()()
        }
        coEvery { createBudget(capture(commands)) } returnsMany listOf(
            BudgetOutcome.Success(created),
            BudgetOutcome.Rejected(BudgetError.FreeQuotaExceeded(2)),
            BudgetOutcome.Rejected(BudgetError.AlreadyExists),
        )

        assertEquals(AssistantActionResult.Done, confirm(action, review = null, phrase = ""))
        assertEquals(operation, commands.single().id)
        assertEquals(BudgetScope.Category("food"), commands.single().scope)
        assertEquals(14_500L, commands.single().limitMinor)
        assertEquals("PEN", commands.single().currency)
        assertEquals(AssistantActionResult.Failed(AssistantActionError.PLAN_LIMIT), confirm(action, review = null, phrase = ""))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action, review = null, phrase = ""))

        mockkStatic(Uri::class)
        try {
            every { Uri.encode(any()) } answers { firstArg() }
            val forwarded = slot<com.kipu.app.core.navigation.ActionDraft>()
            every { handoff.put(capture(forwarded), owner) } returns "draft-1"
            val editResult = executor.editRoute(owner, action, "", operation)
            assertEquals(AssistantActionResult.Navigate("budgets/new?draft=draft-1"), editResult)
            val handedOff = forwarded.captured as com.kipu.app.feature.movements.domain.AssistantFinancialDraft
            assertEquals(operation, handedOff.proposalId)
            val draft = handedOff.draft as ActionProposal.Budget
            assertEquals(listOf("food"), draft.categoryIds)
            assertEquals(14_500L, draft.amountMinor)
        } finally {
            unmockkStatic(Uri::class)
        }
    }

    private fun creation(kind: String, payload: String): AssistantAction {
        val raw = agentJson.decodeFromString<JsonObject>(
            """{"tipo":"propuesta_accion","accion":"$kind","resumen":"Confirmar","$kind":$payload}""",
        )
        return (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action
    }

    private suspend fun confirm(
        action: AssistantAction,
        review: ProposalReview? = ProposalReview("QA", "PEN", revision = 2),
        phrase: String = "Confirmar",
    ) = executor.confirm(owner, action, phrase, operation, review)
}
