package com.kipu.app.feature.assistant.domain

import android.net.Uri
import androidx.annotation.StringRes
import com.kipu.app.R
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.navigation.ActionDraft
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.assistant.data.AssistantAction
import com.kipu.app.feature.assistant.data.CreationKind
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.FinishBudget
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.usecase.UpdateMovementClassification
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.GoalCommandResult
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.data.toProposal
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.PrefilledMovementDraft
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.feature.movements.domain.VoidTransaction
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import com.kipu.app.navigation.budgetCreateDraftRoute
import com.kipu.app.navigation.debtOpeningDraftRoute
import com.kipu.app.navigation.goalCreateDraftRoute
import com.kipu.app.navigation.recurrenceCreateDraftRoute
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

sealed interface AssistantActionResult {
    data object Done : AssistantActionResult
    data class Navigate(val route: String) : AssistantActionResult
    data class Failed(val error: AssistantActionError) : AssistantActionResult
}

enum class AssistantActionError(@StringRes val messageRes: Int) {
    CHANGED(R.string.assistant_action_changed),
    INCOMPLETE(R.string.assistant_action_incomplete),
    DUPLICATE(R.string.assistant_action_duplicate),
    PLAN_LIMIT(R.string.assistant_action_plan_limit),
    INTERRUPTED(R.string.assistant_action_interrupted),
    REJECTED(R.string.assistant_action_rejected),
}

class AssistantActionExecutor @Inject constructor(
    private val session: SessionCoordinator,
    private val drafts: TextMovementStore,
    private val interpretation: MovementInterpretation,
    private val parser: LocalRuleParser,
    private val handoff: ActionDraftHandoff,
    private val movements: MovementRepository,
    private val maintenance: MovementMaintenanceRepository,
    private val void: VoidTransaction,
    private val classify: UpdateMovementClassification,
    private val goals: GoalRepository,
    private val payCard: PayCreditCard,
    private val expected: ExpectedPaymentStore,
    private val resolvePayment: ResolveExpectedPayment,
    private val budgets: BudgetRepository,
    private val finishBudget: FinishBudget,
) {
    fun supports(action: AssistantAction): Boolean = action !is AssistantAction.PauseBudget

    suspend fun confirm(owner: String, action: AssistantAction, phrase: String, operationId: String): AssistantActionResult =
        guarded(owner) {
            when (action) {
                is AssistantAction.Creation -> when (val proposal = creation(owner, action, phrase)) {
                    is ActionProposal.Movements -> {
                        if (proposal.drafts.isEmpty() || proposal.drafts.any {
                                it.blockingField != null || !it.typeIdentified || it.merchantSuggestion != null
                            }) reject(AssistantActionError.INCOMPLETE)
                        requireOwner(owner)
                        drafts.save(owner, proposal.drafts, allowDuplicate = false, MovementSource.TEXT)
                        AssistantActionResult.Done
                    }
                    is ActionProposal.Draft -> AssistantActionResult.Navigate(creationRoute(owner, proposal))
                    else -> reject(AssistantActionError.INCOMPLETE)
                }
                is AssistantAction.VoidMovement -> {
                    movement(owner, action.movementId)
                    val head = maintenance.getRevisionHead(owner, action.movementId) ?: changed()
                    requireOwner(owner)
                    if (void(owner, MovementRevisionCommand.Void(
                            idempotencyKey = operationId, transactionId = action.movementId,
                            expectedRevision = head.commandBaseRevision,
                        )) !is MovementMutationResult.Success) reject()
                    AssistantActionResult.Done
                }
                is AssistantAction.Recategorize -> {
                    val movement = movement(owner, action.movementId)
                    if (drafts.loadContext(owner).categories.none {
                            it.id == action.categoryId && (it.type == null || it.type == movement.type)
                        }) changed()
                    val current = classify(MovementId(movement.id)).first()
                    requireOwner(owner)
                    classify.assignClassification(
                        MovementId(movement.id), CategoryId(action.categoryId), current?.merchantId,
                        current?.merchantProvisionalText,
                    ).getOrThrow()
                    AssistantActionResult.Done
                }
                is AssistantAction.Contribute -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    if (goal.status == GoalStatus.LOCKED_BY_PLAN) reject(AssistantActionError.PLAN_LIMIT)
                    val account = action.accountId ?: goal.linkedAccountId ?: reject(AssistantActionError.INCOMPLETE)
                    if (goals.observeBackingAccounts(owner).first().none { it.id == account && it.currency == goal.currency }) changed()
                    requireOwner(owner)
                    goals.reserveGoalFunds(owner, goal.id, Money(action.amount.minorUnits, goal.currency), account).accepted()
                }
                is AssistantAction.PayCard -> {
                    val card = card(owner, action.cardId)
                    val source = action.accountId ?: return@guarded AssistantActionResult.Navigate(cardRoute(owner, action))
                    val amount = action.amount ?: return@guarded AssistantActionResult.Navigate(cardRoute(owner, action))
                    val context = drafts.loadContext(owner)
                    if (context.accounts.none { it.id == source && !it.isCredit && it.currency == card.currency }) changed()
                    requireOwner(owner)
                    payCard(CardId(card.id), AccountId(source), Money(amount.minorUnits, card.currency),
                        operationId = OperationId(operationId)).getOrThrow()
                    AssistantActionResult.Done
                }
                is AssistantAction.ResolvePayment -> {
                    val payment = expected.get(owner, action.paymentId)?.takeIf { it.status == ExpectedPaymentStatus.EXPECTED }
                        ?: changed()
                    val amount = payment.expectedAmountMinor?.takeIf { it > 0 }
                        ?: reject(AssistantActionError.INCOMPLETE)
                    requireOwner(owner)
                    resolvePayment(owner, payment, amount, minOf(payment.dueDate, LocalDate.now(LIMA_BUSINESS_ZONE)))
                    AssistantActionResult.Done
                }
                is AssistantAction.ArchiveGoal -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    requireOwner(owner)
                    goals.archiveGoal(owner, goal.id, goal.revision).accepted()
                }
                is AssistantAction.DeleteGoal -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    requireOwner(owner)
                    goals.deleteEmptyGoal(owner, goal.id, goal.revision).accepted()
                }
                is AssistantAction.CloseBudget -> {
                    budgets.getBudget(owner, action.budgetId) ?: changed()
                    requireOwner(owner)
                    if (finishBudget(owner, action.budgetId) !is BudgetOutcome.Success) reject()
                    AssistantActionResult.Done
                }
                is AssistantAction.PauseBudget -> reject()
            }
        }

    /** Navigate normally to the returned route. Draft arguments are one-shot, owner-bound handoffs. */
    suspend fun editRoute(owner: String, action: AssistantAction, phrase: String): AssistantActionResult = guarded(owner) {
        val route = when (action) {
            is AssistantAction.Creation -> when (val proposal = creation(owner, action, phrase)) {
                is ActionProposal.Draft -> creationRoute(owner, proposal)
                is ActionProposal.Movements -> {
                    val draft = proposal.drafts.singleOrNull()
                    if (draft == null) "movements/write"
                    else {
                        val context = drafts.loadContext(owner)
                        val isCard = context.accounts.any { it.id == draft.accountId && it.isCredit }
                        draftRoute(owner, PrefilledMovementDraft(draft, isCard), expense = true)
                    }
                }
                else -> reject(AssistantActionError.INCOMPLETE)
            }
            is AssistantAction.VoidMovement -> movementRoute(owner, action.movementId)
            is AssistantAction.Recategorize -> movementRoute(owner, action.movementId)
            is AssistantAction.Contribute -> goalRoute(owner, action.goalId) + "/contribute"
            is AssistantAction.ArchiveGoal -> goalRoute(owner, action.goalId)
            is AssistantAction.DeleteGoal -> goalRoute(owner, action.goalId)
            is AssistantAction.PayCard -> cardRoute(owner, action)
            is AssistantAction.ResolvePayment -> {
                val payment = expected.get(owner, action.paymentId) ?: changed()
                if (payment.status != ExpectedPaymentStatus.EXPECTED) changed()
                "calendar/recurrence/${Uri.encode(payment.recurrenceId)}"
            }
            is AssistantAction.CloseBudget -> budgetRoute(owner, action.budgetId)
            is AssistantAction.PauseBudget -> reject()
        }
        requireOwner(owner)
        AssistantActionResult.Navigate(route)
    }

    private suspend fun creation(owner: String, action: AssistantAction.Creation, phrase: String): ActionProposal? {
        val context = drafts.loadContext(owner)
        val currency = parser.explicitCurrency(phrase) ?: Currency.PEN
        val accounts = context.accounts.filter { it.currency == currency }
        if (action.kind == CreationKind.MOVEMENTS) {
            return ActionProposal.Movements(interpretation.mergeMovementSuggestions(
                phrase, parser.joinSpokenNumbers(phrase), context, accounts, currency,
                emptyList(), action.payload.movimientos.orEmpty(),
            ))
        }
        return action.payload.toProposal(ActionProposal.Unsupported(UnsupportedActionReason.NO_ACTION),
            context, accounts, currency, phrase)
    }

    private fun creationRoute(owner: String, proposal: ActionProposal.Draft): String {
        val draftId = handoff.put(proposal, owner) ?: changed()
        return when (proposal) {
            is ActionProposal.Transfer -> manualRoute(draftId, expense = false)
            is ActionProposal.Goal -> goalCreateDraftRoute(draftId)
            is ActionProposal.Budget -> budgetCreateDraftRoute(draftId)
            is ActionProposal.Debt -> debtOpeningDraftRoute(proposal.direction, draftId)
            is ActionProposal.Subscription -> recurrenceCreateDraftRoute(draftId)
            is ActionProposal.CreditInstallmentPurchase -> manualRoute(draftId, expense = true)
        }
    }

    private suspend fun movement(owner: String, id: String) =
        movements.getTransactionById(owner, id)?.takeUnless {
            it.status == TransactionStatus.VOIDED || it.status == TransactionStatus.FAILED
        } ?: changed()

    private suspend fun movementRoute(owner: String, id: String): String =
        "movements/editor/${Uri.encode(movement(owner, id).id)}"

    private suspend fun goalRoute(owner: String, id: String): String =
        "goals/${Uri.encode((goals.observeGoal(owner, id).first() ?: changed()).id)}"

    private suspend fun budgetRoute(owner: String, id: String): String =
        "budgets/${Uri.encode((budgets.getBudget(owner, id) ?: changed()).id)}"

    private suspend fun card(owner: String, id: String) =
        drafts.loadContext(owner).accounts.singleOrNull { it.id == id && it.isCredit } ?: changed()

    private suspend fun cardRoute(owner: String, action: AssistantAction.PayCard): String {
        val card = card(owner, action.cardId)
        val source = action.accountId?.takeIf { id ->
            drafts.loadContext(owner).accounts.any { it.id == id && !it.isCredit && it.currency == card.currency }
        }
        return draftRoute(owner, ActionProposal.Transfer(card.currency, action.amount?.minorUnits,
            originId = source, destinationId = card.id, destinationIsCard = true), expense = false)
    }

    private fun draftRoute(owner: String, draft: ActionDraft, expense: Boolean): String =
        manualRoute(handoff.put(draft, owner) ?: changed(), expense)

    private fun manualRoute(id: String, expense: Boolean) =
        "movements/new?draft=${Uri.encode(if (expense) "expense-$id" else id)}"

    private fun GoalCommandResult.accepted(): AssistantActionResult = when (this) {
        is GoalCommandResult.Applied, is GoalCommandResult.Duplicate, is GoalCommandResult.Retryable -> AssistantActionResult.Done
        is GoalCommandResult.Conflict -> changed()
        is GoalCommandResult.Rejected -> reject(if ("PLAN" in code || "LIMIT" in code) AssistantActionError.PLAN_LIMIT else AssistantActionError.REJECTED)
    }

    private fun requireOwner(owner: String) {
        if ((session.localAccess.value as? LocalAccess.Available)?.userId != owner ||
            session.currentOwner?.verifiedUserId != owner) changed()
    }

    private suspend fun guarded(owner: String, operation: suspend () -> AssistantActionResult): AssistantActionResult =
        try {
            requireOwner(owner)
            operation()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ActionRejected) {
            AssistantActionResult.Failed(error.error)
        } catch (error: TextMovementWriteException) {
            AssistantActionResult.Failed(if (error.issue == TextMovementWriteIssue.DUPLICATE)
                AssistantActionError.DUPLICATE else AssistantActionError.REJECTED)
        } catch (_: Exception) {
            AssistantActionResult.Failed(AssistantActionError.REJECTED)
        }

    private fun changed(): Nothing = reject(AssistantActionError.CHANGED)
    private fun reject(error: AssistantActionError = AssistantActionError.REJECTED): Nothing = throw ActionRejected(error)
    private class ActionRejected(val error: AssistantActionError) : Exception()
}
