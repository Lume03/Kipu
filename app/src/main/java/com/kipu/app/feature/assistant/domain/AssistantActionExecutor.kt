package com.kipu.app.feature.assistant.domain

import android.net.Uri
import androidx.annotation.StringRes
import com.kipu.app.R
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.navigation.ActionDraft
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetError
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetPeriodCalculator
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetSchedule
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.CreateBudget
import com.kipu.app.feature.budgets.domain.CreateBudgetCommand
import com.kipu.app.feature.budgets.domain.FinishBudget
import com.kipu.app.feature.budgets.presentation.BudgetCategoryOptionsSource
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.goals.domain.GoalProgressCalculator
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.goals.domain.model.GoalCommandResult
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.data.toProposal
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.AssistantFinancialDraft
import com.kipu.app.feature.movements.domain.AssistantMovementBatch
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.LocalActionExtractor
import com.kipu.app.feature.movements.domain.LocalIntent
import com.kipu.app.feature.movements.domain.LocalIntentClassifier
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.DraftAccountMatcher
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.PrefilledMovementDraft
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.feature.movements.domain.VoidTransaction
import com.kipu.app.feature.movements.domain.ReviseTransaction
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementRevisionHead
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import com.kipu.app.navigation.budgetCreateDraftRoute
import com.kipu.app.navigation.debtOpeningDraftRoute
import com.kipu.app.navigation.goalCreateDraftRoute
import com.kipu.app.navigation.recurrenceCreateDraftRoute
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

sealed interface AssistantActionResult {
    data object Done : AssistantActionResult
    data class Registered(val movementId: String) : AssistantActionResult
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
    CURRENCY(R.string.assistant_action_currency),
}

internal fun AssistantAction.targetTool(): String? = when (this) {
    is AssistantAction.Creation -> null
    is AssistantAction.VoidMovement, is AssistantAction.Recategorize -> "buscar_movimientos"
    is AssistantAction.Contribute, is AssistantAction.ArchiveGoal, is AssistantAction.DeleteGoal -> "metas"
    is AssistantAction.PayCard -> "saldos"
    is AssistantAction.ResolvePayment -> "proximos_pagos"
    is AssistantAction.CloseBudget -> "presupuestos"
}

internal fun AssistantBlock.Proposal.confirmBlocker(phrase: String): AssistantActionError? {
    if (action is AssistantAction.Creation) {
        return AssistantActionError.INCOMPLETE.takeIf { action.preview?.missingMovementField != null }
    }
    val target = review ?: return AssistantActionError.INCOMPLETE
    if (action is AssistantAction.Contribute || action is AssistantAction.PayCard) {
        if (LocalRuleParser().explicitCurrency(phrase)?.name?.let { it != target.currency } == true) {
            return AssistantActionError.CURRENCY
        }
        if (target.accountId == null || action is AssistantAction.PayCard && action.amount == null) {
            return AssistantActionError.INCOMPLETE
        }
    }
    if (action is AssistantAction.ResolvePayment && (target.amountMinor ?: 0) <= 0) return AssistantActionError.INCOMPLETE
    return null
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
    private val revise: ReviseTransaction,
    private val goals: GoalRepository,
    private val payCard: PayCreditCard,
    private val expected: ExpectedPaymentStore,
    private val resolvePayment: ResolveExpectedPayment,
    private val budgets: BudgetRepository,
    private val finishBudget: FinishBudget,
    private val dashboard: ObserveFinancialDashboard,
    private val budgetCategories: BudgetCategoryOptionsSource,
    private val createBudget: CreateBudget,
    private val history: AssistantHistory,
    private val lineItems: com.kipu.app.feature.movements.data.MovementLineItemStore,
) {
    internal suspend fun prepareCreation(
        owner: String, action: AssistantAction.Creation, phrase: String,
        guidance: ProposalGuidance = ProposalGuidance(phrase),
    ): CreationPreview? {
        return try {
            requireOwner(owner)
            val context = creationContext(owner, action.kind)
            val payload = action.payload
            when (val draft = creation(owner, action, phrase, context, guidance)) {
                is ActionProposal.Movements -> CreationPreview(
                    payload.copy(movimientos = payload.movimientos.orEmpty().zip(draft.drafts).map { (suggestion, movement) ->
                        suggestion.copy(
                            categoria = context.categories.firstOrNull { it.id == movement.categoryId }?.name,
                            cuenta = context.accounts.firstOrNull { it.id == movement.accountId }?.name,
                            comercio = context.merchantCatalog.firstOrNull { it.id.value == movement.merchantId }?.name
                                ?: movement.merchantProvisionalText,
                            comercio_sugerido = movement.merchantSuggestion?.name,
                            nota = movement.note.ifBlank { null }, fecha = movement.date.toString(),
                        )
                    }), draft.drafts.map { it.categoryId },
                    missingMovementField = draft.drafts.firstNotNullOfOrNull { movement ->
                        if (!movement.typeIdentified) DraftField.TYPE.name
                        else movement.blockingField?.name ?: "MERCHANT".takeIf { movement.needsMerchant() }
                    },
                    avatar = draft.drafts.firstOrNull()?.let {
                        context.avatar(it.merchantId, it.merchantProvisionalText, it.categoryId)
                    },
                    guidance = guidance.copy(question = nextProposalQuestion(
                        draft.drafts, context.accounts, action.receipt?.moneda ?: Currency.PEN, guidance,
                    )),
                    duplicateReceipt = action.receipt?.comprobante?.let { lineItems.hasReceipt(owner, it) } == true,
                    duplicateMovementId = action.receipt?.let {
                        draft.drafts.singleOrNull()?.let { movement ->
                            val merchant = context.merchantCatalog.firstOrNull { it.id.value == movement.merchantId }?.name
                                ?: movement.merchantProvisionalText ?: payload.movimientos?.singleOrNull()?.comercio
                            findReceiptDuplicate(movement, merchant, movements.observeTransactions(owner).first())
                        }
                    },
                    canSplitReceipt = action.receipt?.let { receipt ->
                        draft.drafts.singleOrNull()?.let { movement ->
                            splitReceipt(movement, receipt, context.expenseCategoryIds()).isNotEmpty() &&
                                !movement.needsMerchant() && movement.merchantSuggestion == null
                        }
                    } == true,
                )
                is ActionProposal.Budget -> CreationPreview(payload.copy(presupuesto = payload.presupuesto?.copy(
                    nombre = draft.name, categorias = draft.categoryIds.mapNotNull { id -> context.categories.firstOrNull { it.id == id }?.name },
                )))
                is ActionProposal.Subscription -> CreationPreview(payload.copy(suscripcion = payload.suscripcion?.copy(
                    comercio = draft.concept ?: draft.merchant?.name, comercio_sugerido = null,
                    categoria = context.categories.firstOrNull { it.id == draft.categoryId }?.name,
                )), avatar = context.avatar(draft.merchant?.id, draft.merchant?.name, draft.categoryId))
                is ActionProposal.CreditInstallmentPurchase -> CreationPreview(payload.copy(compra_en_cuotas = payload.compra_en_cuotas?.copy(
                    nota = draft.note, categoria = context.categories.firstOrNull { it.id == draft.categoryId }?.name,
                    cuenta = context.accounts.firstOrNull { it.id == draft.cardId }?.name,
                )), avatar = context.avatar(draft.merchant?.id, draft.merchant?.name, draft.categoryId))
                else -> null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }
    internal suspend fun prepareReview(
        owner: String,
        action: AssistantAction,
        snapshots: List<ToolSnapshot>,
    ): ProposalReview? {
        val data = snapshots.map { it.data }
        return try {
            requireOwner(owner)
            when (action) {
                is AssistantAction.Creation -> null
                is AssistantAction.VoidMovement -> movementReview(owner, action.movementId, data)
                is AssistantAction.Recategorize -> {
                    val category = drafts.loadContext(owner).categories.singleOrNull { it.id == action.categoryId }
                    movementReview(owner, action.movementId, data)?.copy(categoryName = category?.name)
                        ?.takeIf { category != null }
                }
                is AssistantAction.Contribute -> goalReview(owner, action.goalId, action.accountId, data)
                is AssistantAction.ArchiveGoal -> goalReview(owner, action.goalId, null, data)
                is AssistantAction.DeleteGoal -> goalReview(owner, action.goalId, null, data)
                is AssistantAction.PayCard -> {
                    val card = data.filterIsInstance<AssistantToolData.Balances>().flatMap { it.tarjetas }
                        .filter { it.id == action.cardId }.distinct().singleOrNull() ?: return null
                    val current = dashboard().first().creditCards.singleOrNull {
                        it.card.id.value == card.id && it.card.userId.value == owner && !it.card.isArchived
                    } ?: return null
                    if (current.debt.minorUnits != card.deuda.minorUnits || current.debt.currency.name != card.moneda) return null
                    val account = action.accountId?.let { id -> drafts.loadContext(owner).accounts.singleOrNull { it.id == id } }
                    ProposalReview(card.nombre, card.moneda, card.deuda.minorUnits, accountId = account?.id,
                        accountName = account?.name, effectiveDate = LocalDate.now(LIMA_BUSINESS_ZONE).toString())
                }
                is AssistantAction.ResolvePayment -> {
                    val row = data.filterIsInstance<AssistantToolData.Payments>().flatMap { it.pagos }
                        .filter { it.id == action.paymentId && it.tipo == "pago_esperado" }.distinct().singleOrNull() ?: return null
                    val payment = expected.get(owner, row.id)?.takeIf { it.status == ExpectedPaymentStatus.EXPECTED } ?: return null
                    if (row.monto?.minorUnits != payment.expectedAmountMinor || row.moneda != payment.currency ||
                        row.fecha != payment.dueDate.toString()) return null
                    ProposalReview(row.nombre, row.moneda, row.monto?.minorUnits, row.fecha,
                        effectiveDate = minOf(payment.dueDate, LocalDate.now(LIMA_BUSINESS_ZONE)).toString(), avatar = row.avatar)
                }
                is AssistantAction.CloseBudget -> {
                    val row = data.filterIsInstance<AssistantToolData.Budgets>().flatMap { it.presupuestos }
                        .filter { it.id == action.budgetId }.distinct().singleOrNull() ?: return null
                    val budget = budgets.getBudget(owner, action.budgetId)?.takeIf { it.isActive } ?: return null
                    val (limit, endDate) = budgetReviewState(owner, budget)
                    if (limit != row.limite.minorUnits || budget.currency != row.moneda || endDate != row.hasta) return null
                    ProposalReview(row.nombre, row.moneda, row.limite.minorUnits, row.hasta, revision = budget.revision)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun movementReview(owner: String, id: String, data: List<AssistantToolData>): ProposalReview? {
        val row = data.filterIsInstance<AssistantToolData.Movements>().flatMap { it.movimientos }
            .filter { it.id == id }.distinct().singleOrNull() ?: return null
        val head = maintenance.getRevisionHead(owner, id) ?: return null
        return ProposalReview(row.nombre, row.moneda, row.monto.minorUnits, row.fecha, head.commandBaseRevision, avatar = row.avatar)
            .takeIf { head.matches(it) }
    }

    private fun MovementRevisionHead.matches(review: ProposalReview): Boolean {
        val day = Instant.ofEpochMilli(payload.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate()
        return commandBaseRevision == review.revision && payload.amountMinor == review.amountMinor &&
            payload.currency == review.currency && day.toString() == review.date
    }

    private suspend fun goalReview(owner: String, id: String, accountId: String?, data: List<AssistantToolData>): ProposalReview? {
        val row = data.filterIsInstance<AssistantToolData.Goals>().flatMap { it.metas }
            .filter { it.id == id }.distinct().singleOrNull() ?: return null
        val goal = goals.observeGoal(owner, id).first() ?: return null
        val progress = GoalProgressCalculator.calculate(goal, goals.observeEvents(owner, id).first())
        if (progress.target.minorUnits != row.objetivo.minorUnits || goal.currency.name != row.moneda ||
            progress.reserved.minorUnits != row.ahorrado.minorUnits) return null
        val source = accountId ?: goal.linkedAccountId
        val account = source?.let { goals.observeBackingAccounts(owner).first().singleOrNull { it.id == source } }
        return ProposalReview(row.nombre, row.moneda, goal.target.minorUnits, goal.targetDate?.toString(), goal.revision,
            accountId = account?.id, accountName = account?.name, progressMinor = progress.reserved.minorUnits)
    }

    suspend fun confirm(
        owner: String, action: AssistantAction, phrase: String, operationId: String, review: ProposalReview?,
    ): AssistantActionResult =
        guarded(owner) {
            if (action !is AssistantAction.Creation && review == null) reject(AssistantActionError.INCOMPLETE)
            when (action) {
                is AssistantAction.Creation -> when (val proposal = creation(owner, action, phrase)) {
                    is ActionProposal.Movements -> {
                        if (proposal.drafts.isEmpty() || proposal.drafts.any {
                                it.blockingField != null || !it.typeIdentified || it.needsMerchant()
                            }) reject(AssistantActionError.INCOMPLETE)
                        requireOwner(owner)
                        val ids = drafts.save(owner, proposal.drafts, allowDuplicate = false, if (action.receipt != null) MovementSource.OCR else MovementSource.TEXT, operationId)
                        AssistantActionResult.Registered(ids.firstOrNull() ?: changed())
                    }
                    is ActionProposal.Draft -> if (proposal is ActionProposal.Budget && action.preview?.insightBudget != null) {
                        saveSuggestedBudget(owner, operationId, proposal)
                    } else {
                        AssistantActionResult.Navigate(creationRoute(owner, proposal, operationId))
                    }
                    else -> reject(AssistantActionError.INCOMPLETE)
                }
                is AssistantAction.VoidMovement -> {
                    movement(owner, action.movementId)
                    val head = maintenance.getRevisionHead(owner, action.movementId) ?: changed()
                    if (review == null || !head.matches(review)) changed()
                    requireOwner(owner)
                    void(owner, MovementRevisionCommand.Void(
                            idempotencyKey = operationId, transactionId = action.movementId,
                            expectedRevision = head.commandBaseRevision,
                        )).accepted()
                }
                is AssistantAction.Recategorize -> {
                    val movement = movement(owner, action.movementId)
                    if (drafts.loadContext(owner).categories.none {
                            it.id == action.categoryId && (it.type == null || it.type == movement.type)
                        }) changed()
                    val head = maintenance.getRevisionHead(owner, movement.id) ?: changed()
                    if (review == null || !head.matches(review) || head.payload.categoryId == action.categoryId) changed()
                    requireOwner(owner)
                    val result = revise(owner, MovementRevisionCommand.Revise(
                        operationId, movement.id, head.commandBaseRevision, head.payload.copy(categoryId = action.categoryId),
                    ))
                    if (result is MovementMutationResult.Success && result.head.payload.categoryId != action.categoryId) reject()
                    result.accepted()
                }
                is AssistantAction.Contribute -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    if (goal.status == GoalStatus.LOCKED_BY_PLAN) reject(AssistantActionError.PLAN_LIMIT)
                    requireCurrency(phrase, goal.currency)
                    val account = action.accountId ?: goal.linkedAccountId ?: reject(AssistantActionError.INCOMPLETE)
                    val progress = GoalProgressCalculator.calculate(goal, goals.observeEvents(owner, goal.id).first())
                    if (review == null || goal.revision != review.revision || goal.currency.name != review.currency ||
                        goal.target.minorUnits != review.amountMinor || goal.targetDate?.toString() != review.date ||
                        progress.reserved.minorUnits != review.progressMinor || account != review.accountId) changed()
                    if (goals.observeBackingAccounts(owner).first().none { it.id == account && it.currency == goal.currency }) changed()
                    requireOwner(owner)
                    goals.reserveGoalFunds(owner, goal.id, Money(action.amount.minorUnits, goal.currency), account).accepted()
                }
                is AssistantAction.PayCard -> {
                    val card = card(owner, action.cardId)
                    requireCurrency(phrase, card.currency)
                    val source = action.accountId ?: return@guarded AssistantActionResult.Navigate(cardRoute(owner, action, operationId))
                    val amount = action.amount ?: return@guarded AssistantActionResult.Navigate(cardRoute(owner, action, operationId))
                    val context = drafts.loadContext(owner)
                    if (context.accounts.none { it.id == source && !it.isCredit && it.currency == card.currency }) changed()
                    val debt = dashboard().first().creditCards.singleOrNull {
                        it.card.id.value == card.id && it.card.userId.value == owner && !it.card.isArchived
                    }?.debt ?: changed()
                    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
                    if (review == null || debt.minorUnits != review.amountMinor || card.currency.name != review.currency ||
                        source != review.accountId || today.toString() != review.effectiveDate) changed()
                    requireOwner(owner)
                    payCard(CardId(card.id), AccountId(source), Money(amount.minorUnits, card.currency),
                        operationId = OperationId(operationId)).getOrThrow()
                    AssistantActionResult.Done
                }
                is AssistantAction.ResolvePayment -> {
                    val payment = expected.get(owner, action.paymentId)?.takeIf { it.status == ExpectedPaymentStatus.EXPECTED }
                        ?: changed()
                    if (review == null || payment.expectedAmountMinor != review.amountMinor || payment.currency != review.currency ||
                        payment.dueDate.toString() != review.date) changed()
                    val amount = payment.expectedAmountMinor?.takeIf { it > 0 }
                        ?: reject(AssistantActionError.INCOMPLETE)
                    val date = review.effectiveDate?.let(LocalDate::parse) ?: changed()
                    requireOwner(owner)
                    resolvePayment(owner, payment, amount, date)
                    AssistantActionResult.Done
                }
                is AssistantAction.ArchiveGoal -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    if (goal.revision != review?.revision) changed()
                    requireOwner(owner)
                    goals.archiveGoal(owner, goal.id, goal.revision).accepted()
                }
                is AssistantAction.DeleteGoal -> {
                    val goal = goals.observeGoal(owner, action.goalId).first() ?: changed()
                    if (goal.revision != review?.revision) changed()
                    requireOwner(owner)
                    goals.deleteEmptyGoal(owner, goal.id, goal.revision).accepted()
                }
                is AssistantAction.CloseBudget -> {
                    val budget = budgets.getBudget(owner, action.budgetId) ?: changed()
                    requireOwner(owner)
                    if (!budget.isActive) changed()
                    val (limit, endDate) = budgetReviewState(owner, budget)
                    if (review == null || limit != review.amountMinor || budget.currency != review.currency ||
                        endDate != review.date || (review.revision != null && budget.revision != review.revision)) changed()
                    requireOwner(owner)
                    if (finishBudget(owner, action.budgetId) !is BudgetOutcome.Success) reject()
                    AssistantActionResult.Done
                }
            }
        }

    /** Navigate normally to the returned route. Draft arguments are one-shot, owner-bound handoffs. */
    suspend fun editRoute(
        owner: String, action: AssistantAction, phrase: String, proposalId: String, split: Boolean = false,
    ): AssistantActionResult = guarded(owner) {
        val route = when (action) {
            is AssistantAction.Creation -> when (val proposal = creation(owner, action, phrase)) {
                is ActionProposal.Draft -> if (proposal is ActionProposal.Budget && action.preview?.insightBudget != null) {
                    val draftId = handoff.put(AssistantFinancialDraft(proposal, proposalId), owner) ?: changed()
                    budgetCreateDraftRoute(draftId)
                } else {
                    creationRoute(owner, proposal, proposalId)
                }
                is ActionProposal.Movements -> {
                    val draft = proposal.drafts.singleOrNull()
                    if (draft == null || split) {
                        val batch = if (split) {
                            val source = draft ?: changed()
                            if (source.needsMerchant() || source.merchantSuggestion != null) changed()
                            val receipt = action.receipt ?: changed()
                            splitReceipt(source, receipt, drafts.loadContext(owner).expenseCategoryIds()).ifEmpty { changed() }
                        } else proposal.drafts
                        val id = handoff.put(AssistantMovementBatch(batch, proposalId, phrase, split, action.receipt != null,
                            (action.preview?.duplicateReceipt == true ||
                                action.receipt?.comprobante?.let { lineItems.hasReceipt(owner, it) } == true)), owner) ?: changed()
                        "movements/write?draft=${Uri.encode(id)}"
                    }
                    else {
                        val context = drafts.loadContext(owner)
                        val isCard = context.accounts.any { it.id == draft.accountId && it.isCredit }
                        val merchantName = context.merchantCatalog.firstOrNull { it.id.value == draft.merchantId }?.name
                        draftRoute(owner, PrefilledMovementDraft(draft, isCard, merchantName, proposalId, action.receipt != null,
                            (action.preview?.duplicateReceipt == true ||
                                action.receipt?.comprobante?.let { lineItems.hasReceipt(owner, it) } == true)), expense = true)
                    }
                }
                else -> reject(AssistantActionError.INCOMPLETE)
            }
            is AssistantAction.VoidMovement -> movementRoute(owner, action.movementId)
            is AssistantAction.Recategorize -> movementRoute(owner, action.movementId)
            is AssistantAction.Contribute -> goalRoute(owner, action.goalId) + "/contribute"
            is AssistantAction.ArchiveGoal -> goalRoute(owner, action.goalId)
            is AssistantAction.DeleteGoal -> goalRoute(owner, action.goalId)
            is AssistantAction.PayCard -> cardRoute(owner, action, proposalId)
            is AssistantAction.ResolvePayment -> {
                val payment = expected.get(owner, action.paymentId) ?: changed()
                if (payment.status != ExpectedPaymentStatus.EXPECTED) changed()
                "calendar/recurrence/${Uri.encode(payment.recurrenceId)}"
            }
            is AssistantAction.CloseBudget -> budgetRoute(owner, action.budgetId)
        }
        requireOwner(owner)
        AssistantActionResult.Navigate(route)
    }

    private suspend fun saveSuggestedBudget(owner: String, id: String, draft: ActionProposal.Budget): AssistantActionResult {
        val today = LocalDate.now(LIMA_BUSINESS_ZONE)
        val command = CreateBudgetCommand(
            id = id,
            ownerId = owner,
            name = requireNotNull(draft.name),
            scope = BudgetScope.Category(draft.categoryIds.single()),
            limitMinor = requireNotNull(draft.amountMinor),
            currency = draft.currency.name,
            schedule = BudgetSchedule.Recurring(BudgetPeriodType.MONTHLY),
            today = today,
        )
        return when (val result = history.createSuggestedBudget(owner, id) { createBudget(command) }) {
            is BudgetOutcome.Success -> AssistantActionResult.Done
            is BudgetOutcome.Rejected -> when {
                result.errors.any { it is BudgetError.FreeQuotaExceeded } -> reject(AssistantActionError.PLAN_LIMIT)
                BudgetError.AlreadyExists in result.errors -> changed()
                else -> reject()
            }
        }
    }

    private suspend fun creationContext(owner: String, kind: CreationKind): MovementDraftContext {
        val movementContext = drafts.loadContext(owner)
        return if (kind == CreationKind.BUDGET) {
            movementContext.copy(categories = budgetCategories.observe(owner).first().map {
                DraftCategory(it.id, it.name, parentId = it.parentId, parentName = it.parentName)
            })
        } else movementContext
    }

    private suspend fun creation(
        owner: String,
        action: AssistantAction.Creation,
        phrase: String,
        preparedContext: MovementDraftContext? = null,
        guidance: ProposalGuidance? = action.preview?.guidance,
    ): ActionProposal? {
        val context = preparedContext ?: creationContext(owner, action.kind)
        action.preview?.insightBudget?.let { suggestion ->
            val covered = budgets.listBudgets(owner).flatMap { it.insightScopes(context.today) }.toSet()
            return suggestion.toDraft(context.categories, covered) ?: changed()
        }
        val receipt = action.receipt
        val currency = receipt?.moneda
            ?: parser.explicitCurrency(phrase, context.takeIf { action.kind == CreationKind.MOVEMENTS }) ?: Currency.PEN
        val accounts = context.accounts.filter { it.currency == currency }
        if (action.kind == CreationKind.MOVEMENTS) {
            val suggestions = action.payload.movimientos.orEmpty().let { movements ->
                if (receipt == null) movements else {
                    val payment = receipt.medio_pago?.let {
                        DraftAccountMatcher.find(
                            MerchantAliasRules.normalize("con $it"), accounts, MovementType.EXPENSE, currency,
                        ).selected
                    }
                    movements.map { it.copy(cuenta = payment?.name) }
                }
            }
            val movementPhrase = if (receipt == null) phrase else ""
            val local = if (receipt == null && suggestions.size == 1) {
                val type = if (suggestions.single().tipo == "ingreso") MovementType.INCOME else MovementType.EXPENSE
                parser.parse(phrase, context.copy(accounts = accounts.filter { it.accepts(type) }))
                    .singleOrNull()?.let {
                        MovementDraft(
                            type = type,
                            date = it.date,
                            accountId = it.accountId,
                            accountAlternatives = it.accountAlternatives,
                            merchantId = it.merchantId.takeIf { type == MovementType.EXPENSE },
                            merchantProvisionalText = it.merchantProvisionalText.takeIf { type == MovementType.EXPENSE },
                            typeIdentified = false,
                            currency = currency,
                        )
                    }
            } else null
            val inferred = interpretation.mergeMovementSuggestions(
                movementPhrase, parser.joinSpokenNumbers(movementPhrase), context, accounts, currency,
                listOfNotNull(local), suggestions, keepIncomplete = true,
            )
            val pinned = action.preview?.movementCategoryIds
            if (pinned != null && pinned.size != inferred.size) changed()
            val movements = inferred.mapIndexed { index, movement ->
                val categories = context.categories.filter { it.type == null || it.type == movement.type }
                val mentioned = mentionedCategories(movementPhrase, categories)
                val selected = if (pinned != null) {
                    pinned[index].also { id -> if (id != null && categories.none { it.id == id }) changed() }
                } else {
                    val stated = mentioned.singleOrNull { it.name == suggestions.getOrNull(index)?.categoria }
                        ?: mentioned.singleOrNull().takeIf { inferred.size == 1 }
                    stated?.id ?: movement.categoryId
                }
                val answers = guidance?.answers.orEmpty().filter { it.index == index }
                val accountAnswer = answers.findLast { it.field == FollowUpField.ACCOUNT }
                val merchantAnswer = answers.findLast { it.field == FollowUpField.MERCHANT }
                val account = accountAnswer?.let { answer -> accounts.singleOrNull { it.id == answer.value && it.accepts(movement.type) } }
                val merchant = merchantAnswer?.let { context.resolveMerchant(it.value, movement.type) }
                movement.copy(
                    categoryId = selected ?: merchant?.categoryId?.takeIf { id -> categories.any { it.id == id } },
                    accountId = if (accountAnswer == null) movement.accountId else account?.id,
                    accountAlternatives = if (accountAnswer == null) movement.accountAlternatives else emptyList(),
                    merchantId = if (merchantAnswer == null) movement.merchantId else merchant?.id,
                    merchantProvisionalText = if (merchantAnswer == null) movement.merchantProvisionalText
                        else merchantAnswer.value.takeIf { merchant?.id == null },
                    merchantSuggestion = movement.merchantSuggestion.takeIf { merchantAnswer == null },
                    lineItems = receipt?.items.orEmpty().takeIf { inferred.size == 1 }.orEmpty(),
                    receiptKey = receipt?.comprobante,
                )
            }
            return ActionProposal.Movements(movements)
        }
        val local = when (action.kind) {
            CreationKind.BUDGET -> LocalActionExtractor.extract(LocalIntent.PRESUPUESTO, phrase, context, parser, currency)
            CreationKind.SUBSCRIPTION -> LocalActionExtractor.extract(LocalIntent.SUSCRIPCION, phrase, context, parser, currency)
            CreationKind.INSTALLMENTS -> LocalActionExtractor.extract(LocalIntent.COMPRA_EN_CUOTAS, phrase, context, parser, currency)
            CreationKind.DEBT -> LocalActionExtractor.extract(LocalIntent.DEUDA, phrase, context, parser, currency)
            else -> ActionProposal.Unsupported(UnsupportedActionReason.NO_ACTION)
        }
        val draftCurrency = (local as? ActionProposal.Draft)?.currency ?: currency
        val proposal = action.payload.toProposal(local, context, context.accounts.filter { it.currency == draftCurrency }, draftCurrency, phrase)
        return if (proposal is ActionProposal.CreditInstallmentPurchase) {
            val category = mentionedCategories(phrase, context.categories.filter { it.type == null || it.type == MovementType.EXPENSE })
                .singleOrNull()
            proposal.copy(categoryId = category?.id ?: proposal.categoryId)
        } else proposal
    }

    private fun mentionedCategories(phrase: String, categories: List<DraftCategory>): List<DraftCategory> {
        val beforeNote = LocalIntentClassifier.actionNote.find(phrase)?.range?.first ?: phrase.length
        val body = " ${agentEntityKey(phrase.take(beforeNote))} "
        return categories.filter { " ${agentEntityKey(it.name)} " in body }
    }

    private fun creationRoute(owner: String, proposal: ActionProposal.Draft, proposalId: String): String {
        val draft = when (proposal) {
            is ActionProposal.Transfer, is ActionProposal.CreditInstallmentPurchase, is ActionProposal.Budget -> AssistantFinancialDraft(proposal, proposalId)
            else -> proposal
        }
        val draftId = handoff.put(draft, owner) ?: changed()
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

    private suspend fun cardRoute(owner: String, action: AssistantAction.PayCard, proposalId: String): String {
        val card = card(owner, action.cardId)
        val source = action.accountId?.takeIf { id ->
            drafts.loadContext(owner).accounts.any { it.id == id && !it.isCredit && it.currency == card.currency }
        }
        val draft = ActionProposal.Transfer(card.currency, action.amount?.minorUnits,
            originId = source, destinationId = card.id, destinationIsCard = true)
        return draftRoute(owner, AssistantFinancialDraft(draft, proposalId), expense = false)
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

    private fun MovementMutationResult.accepted(): AssistantActionResult = when (this) {
        is MovementMutationResult.Success -> AssistantActionResult.Done
        is MovementMutationResult.Conflict -> changed()
        is MovementMutationResult.Rejected -> reject()
    }

    private fun requireCurrency(phrase: String, currency: Currency) {
        if (parser.explicitCurrency(phrase)?.let { it != currency } == true) reject(AssistantActionError.CURRENCY)
    }

    private fun requireOwner(owner: String) {
        if ((session.localAccess.value as? LocalAccess.Available)?.userId != owner ||
            session.currentOwner?.verifiedUserId != owner) changed()
    }

    private suspend fun budgetReviewState(owner: String, budget: Budget): Pair<Long, String?> {
        val today = LocalDate.now(LIMA_BUSINESS_ZONE)
        val periods = budgets.listPeriods(owner, budget.id)
        val current = periods.firstOrNull { today in it.interval } ?: periods.lastOrNull()
        val limit = current?.limitMinor ?: budget.limitMinor
        val endDate = current?.interval?.lastDay?.toString()
            ?: BudgetPeriodCalculator.periodContaining(budget.schedule, today)?.lastDay?.toString()
            ?: (budget.schedule as? BudgetSchedule.CustomRange)?.end?.toString()
        return limit to endDate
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

private fun MovementDraftContext.expenseCategoryIds(): Set<String> =
    categories.filter { it.type == null || it.type == MovementType.EXPENSE }.map { it.id }.toSet()

private fun MovementDraftContext.avatar(merchantId: String?, provisional: String?, categoryId: String?): AssistantAvatar {
    val merchant = merchantCatalog.firstOrNull { it.id.value == merchantId }
    return AssistantAvatar(
        merchantId = merchantId, merchantName = merchant?.name ?: provisional,
        logoKey = merchant?.logoKey, logoUrl = merchant?.logoUrl,
        logoDarkUrl = merchant?.logoDarkUrl, brandColor = merchant?.brandColor,
        categoryId = categoryId, categoryIcon = categories.firstOrNull { it.id == categoryId }?.icon,
    )
}
