package com.kipu.app.feature.assistant

import android.net.Uri
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.*
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.assistant.data.AssistantAction
import com.kipu.app.feature.assistant.data.AssistantMoney
import com.kipu.app.feature.assistant.data.AssistantBlock
import com.kipu.app.feature.assistant.data.agentJson
import com.kipu.app.feature.assistant.data.toBlock
import com.kipu.app.feature.assistant.domain.*
import com.kipu.app.feature.budgets.domain.*
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.usecase.UpdateMovementClassification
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
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import io.mockk.*
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantActionExecutorTest {
    private val owner = "owner"
    private val operation = OperationId.generate().value
    private val session = mockk<SessionCoordinator> {
        every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { currentOwner } returns LocalOwner(owner)
    }
    private val drafts = mockk<TextMovementStore>()
    private val interpretation = mockk<MovementInterpretation>()
    private val parser = mockk<LocalRuleParser>()
    private val handoff = mockk<ActionDraftHandoff>()
    private val movements = mockk<MovementRepository>()
    private val maintenance = mockk<MovementMaintenanceRepository>()
    private val void = mockk<VoidTransaction>()
    private val classify = mockk<UpdateMovementClassification>()
    private val goals = mockk<GoalRepository>()
    private val pay = mockk<PayCreditCard>()
    private val expected = mockk<ExpectedPaymentStore>()
    private val resolve = mockk<ResolveExpectedPayment>()
    private val budgets = mockk<BudgetRepository>()
    private val finish = mockk<FinishBudget>()
    private val executor = AssistantActionExecutor(session, drafts, interpretation, parser, handoff, movements, maintenance,
        void, classify, goals, pay, expected, resolve, budgets, finish)

    @Test fun verifiesMovementHeadAndPassesRevisionAndOperationToVoid() = runTest {
        coEvery { movements.getTransactionById(owner, "movement") } returns mockk {
            every { status } returns TransactionStatus.ACTIVE
        }
        coEvery { maintenance.getRevisionHead(owner, "movement") } returns mockk {
            every { commandBaseRevision } returns 3L
        }
        val command = MovementRevisionCommand.Void(operation, "movement", 3L)
        coEvery { void(owner, command) } returns MovementMutationResult.Success(mockk(), false)
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.VoidMovement("movement")))
        coVerify(exactly = 1) { void(owner, command) }
    }

    @Test fun passesCardCurrencyAndOperationAndRejectsMissingAccount() = runTest {
        val cardId = CardId.generate()
        val accountId = AccountId.generate()
        val card = DraftAccount(cardId.value, "Visa", Currency.USD, isCredit = true)
        val account = DraftAccount(accountId.value, "Banco", Currency.USD)
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 11, 30), emptyList(), listOf(card, account))
        val action = AssistantAction.PayCard(card.id, AssistantMoney(1234), account.id)
        coEvery { pay(cardId, accountId, Money(1234, Currency.USD), any(), OperationId(operation)) } returns Result.success(Unit)
        assertEquals(AssistantActionResult.Done, confirm(action))
        assertEquals(AssistantActionResult.Failed(AssistantActionError.CHANGED), confirm(action.copy(accountId = "missing")))
        coVerify(exactly = 1) { pay(cardId, accountId, Money(1234, Currency.USD), any(), OperationId(operation)) }
    }

    @Test fun recategorizesThroughClassificationUseCaseAndPreservesProvisionalMerchant() = runTest {
        val movement = MovementId(java.util.UUID.randomUUID().toString())
        val category = CategoryId(java.util.UUID.randomUUID().toString())
        coEvery { movements.getTransactionById(owner, movement.value) } returns mockk {
            every { id } returns movement.value
            every { status } returns TransactionStatus.ACTIVE
            every { type } returns MovementType.EXPENSE
        }
        coEvery { drafts.loadContext(owner) } returns MovementDraftContext(LocalDate.of(2026, 11, 30),
            listOf(DraftCategory(category.value, "Comida", MovementType.EXPENSE)), emptyList())
        every { classify(movement) } returns flowOf(mockk {
            every { merchantId } returns null
            every { merchantProvisionalText } returns "Local QA"
        })
        coEvery { classify.assignClassification(movement, category, null, "Local QA") } returns Result.success(Unit)
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.Recategorize(movement.value, category.value)))
        coVerify(exactly = 1) { classify.assignClassification(movement, category, null, "Local QA") }
    }

    @Test fun contributesInGoalCurrencyThroughTheBackingAccount() = runTest {
        every { goals.observeGoal(owner, "goal") } returns flowOf(mockk {
            every { id } returns "goal"
            every { status } returns GoalStatus.ACTIVE
            every { currency } returns Currency.USD
            every { linkedAccountId } returns "bank"
        })
        val zero = Money.zero(Currency.USD)
        every { goals.observeBackingAccounts(owner) } returns flowOf(listOf(
            GoalBackingAccount("bank", "Banco", Currency.USD, zero, zero, zero, zero),
        ))
        val amount = Money(507, Currency.USD)
        coEvery { goals.reserveGoalFunds(owner, "goal", amount, "bank") } returns GoalCommandResult.Applied("goal", 3)
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.Contribute("goal", AssistantMoney(507))))
        coVerify(exactly = 1) { goals.reserveGoalFunds(owner, "goal", amount, "bank") }
    }

    @Test fun rejectsVariableExpectedPaymentAndDispatchesAValidOne() = runTest {
        val due = LocalDate.of(2026, 10, 11)
        val payment = ExpectedPayment("payment", owner, "rule", due, 501, "PEN", ExpectedPaymentStatus.EXPECTED,
            null, null, 0, 0)
        val action = AssistantAction.ResolvePayment(payment.id)
        coEvery { expected.get(owner, payment.id) } returnsMany listOf(payment.copy(expectedAmountMinor = null), payment)
        coEvery { resolve(owner, payment, 501L, due) } just Runs
        assertEquals(AssistantActionResult.Failed(AssistantActionError.INCOMPLETE), confirm(action))
        assertEquals(AssistantActionResult.Done, confirm(action))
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
        val budget = mockk<Budget>()
        coEvery { budgets.getBudget(owner, "budget") } returns budget
        coEvery { finish(owner, "budget") } returns BudgetOutcome.Success(budget)
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.ArchiveGoal("goal")))
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.DeleteGoal("goal")))
        assertEquals(AssistantActionResult.Done, confirm(AssistantAction.CloseBudget("budget")))
        coVerify(exactly = 1) { goals.archiveGoal(owner, "goal", 2L) }
        coVerify(exactly = 1) { goals.deleteEmptyGoal(owner, "goal", 2L) }
        coVerify(exactly = 1) { finish(owner, "budget") }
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
                assertEquals(expected, forwarded.last()::class)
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
        val draft = MovementDraft(amountMinor = 1250L, categoryId = "food", accountId = "cash", date = today)
        val phrase = "Gasté 12.50 en efectivo"
        every { parser.explicitCurrency(phrase) } returns Currency.PEN
        every { parser.joinSpokenNumbers(phrase) } returns phrase
        coEvery { drafts.loadContext(owner) } returns context
        every { interpretation.mergeMovementSuggestions(phrase, phrase, context, emptyList(), Currency.PEN,
            emptyList(), any()) } returnsMany listOf(listOf(draft.copy(categoryId = null)), listOf(draft))
        coEvery { drafts.save(owner, listOf(draft), false, MovementSource.TEXT) } returns listOf("movement")
        val raw = agentJson.decodeFromString<JsonObject>(
            """{"tipo":"propuesta_accion","accion":"movimientos","resumen":"Confirmar","movimientos":[]}"""
        )
        val action = (raw.toBlock(emptyMap()) as AssistantBlock.Proposal).action
        assertEquals(AssistantActionResult.Failed(AssistantActionError.INCOMPLETE),
            executor.confirm(owner, action, phrase, operation))
        assertEquals(AssistantActionResult.Done, executor.confirm(owner, action, phrase, operation))
        coVerify(exactly = 1) { drafts.save(owner, listOf(draft), false, MovementSource.TEXT) }
    }

    private suspend fun confirm(action: AssistantAction) = executor.confirm(owner, action, "Confirmar", operation)
}
