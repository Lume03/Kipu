package com.kipu.app.feature.movements.data

import androidx.room.withTransaction
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CardPreset
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.MovementAccountSource
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.presentation.components.CardStylePresets
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.MerchantAliasEvaluation
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.MerchantCategoryPreferenceRules
import com.kipu.app.feature.categories.domain.MerchantPreferenceResolution
import com.kipu.app.feature.categories.domain.MerchantTextMatcher
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.DraftMerchant
import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftMerchantPhrase
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.VoidTransaction
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

enum class TextMovementWriteIssue { DUPLICATE, SAVE_FAILED, UNDO_FAILED }
class TextMovementWriteException(val issue: TextMovementWriteIssue) : IllegalStateException()

class TextMovementStore @Inject constructor(
    private val instruments: ObserveInstruments,
    private val observeCategories: ObserveCategories,
    private val categories: CategoriesRepository,
    private val database: KipuDatabase,
    private val registerTransaction: RegisterTransaction,
    private val confirmCreditPurchase: ConfirmCreditPurchase,
    private val maintenance: MovementMaintenanceRepository,
    private val voidTransaction: VoidTransaction,
    private val syncScheduler: MovementSyncScheduler,
    private val displayPreferences: MovementDisplayPreferences,
    private val lineItems: MovementLineItemStore? = null,
) {
    suspend fun loadContext(owner: String): MovementDraftContext = withContext(Dispatchers.Default) {
        val user = UserId(owner)
        val categoryItems = async { observeCategories(user).first() }
        val activeAccounts = async { instruments.observeAccounts(activeOnly = true).first() }
        val activeCards = async { instruments.observeCards(activeOnly = true).first() }
        val catalogItems = async { categories.observeMerchantCatalog().first() }
        val merchantAliases = async { categories.observeMerchantAliasRules(user).first() }
        val merchantPreferences = async { categories.observeMerchantCategoryPreferences(user).first() }

        val eligible = categoryItems.await().flatMap { root ->
            (listOf(root) + root.subcategories).filter { item ->
                !root.category.isPlanLocked && !item.category.isPlanLocked &&
                    CategoryRules.isEligibleForAssignment(item.category, root.category)
            }.map { item -> item to root.takeIf { it !== item } }
        }
        val availableCategories = eligible.map { it.first }
        val assignments = eligible.map { (item, parent) ->
            DraftCategory(
                item.category.id.value, item.displayName,
                when (item.category.categoryType) {
                    CategoryType.EXPENSE -> MovementType.EXPENSE
                    CategoryType.INCOME -> MovementType.INCOME
                    CategoryType.GENERAL -> null
                },
                icon = item.icon,
                color = item.color,
                parentId = parent?.category?.id?.value,
                parentName = parent?.displayName,
            )
        }
        val accounts = activeAccounts.await()
            .filter { it.userId == user && !it.isPlanLocked && !it.isArchived && it.type != AccountType.CREDIT_LIABILITY }
            .map { account ->
                val preset = account.preset?.takeUnless { it == AccountPreset.GENERIC }
                val aliases = if (account.type == AccountType.CASH) listOf("efectivo", "cash", "sencillo")
                    else listOfNotNull(preset?.defaultName, preset?.name?.replace('_', ' '))
                DraftAccount(account.id.value, account.alias, account.currency, aliases, accountType = account.type)
            }
        val cards = activeCards.await().filterIsInstance<CreditCard>()
            .filter { it.userId == user && !it.isPlanLocked && !it.isArchived }
            .map { card ->
                val product = CardStylePresets.byId(card.stylePresetId)?.takeUnless { it.institutionCode == "KIPU" }
                val preset = card.preset?.takeUnless { it == CardPreset.GENERIC }
                DraftAccount(
                    card.id.value, card.alias ?: listOf(card.issuer, card.network.name).joinToString(" "), card.currency,
                    listOfNotNull(product?.productName, product?.familyLabel, preset?.defaultName) +
                        product?.aliases.orEmpty(),
                    isCredit = true, issuer = card.issuer, network = card.network.name, lastFour = card.lastFourDigits,
                )
            }
        val catalog = catalogItems.await()
        val aliasRules = merchantAliases.await()
        val preferences = merchantPreferences.await()
        val merchantsById = catalog.filter { it.isActive }.associateBy { it.id }
        val classificationCategories = availableCategories.map { it.category }
        val activeAliases = aliasRules.filter {
            it.ownerId == user && it.deletedAt == null && it.merchantId in merchantsById
        }.map { it.normalizedPattern }
        MovementDraftContext(
            LocalDate.now(com.kipu.app.core.di.LIMA_BUSINESS_ZONE), assignments, accounts + cards, catalog,
            merchantAliases = activeAliases,
        ) { text, type ->
            val alias = DraftMerchantPhrase.aliasCandidates(text)
                .map { MerchantAliasRules.evaluate(user, it, aliasRules, merchantsById.keys) }
                .firstOrNull { it != MerchantAliasEvaluation.NoMatch } ?: MerchantAliasEvaluation.NoMatch
            val merchant = when (alias) {
                is MerchantAliasEvaluation.Match -> merchantsById[alias.merchantId]
                is MerchantAliasEvaluation.NeedsReview -> null
                MerchantAliasEvaluation.NoMatch -> {
                    val candidate = DraftMerchantPhrase.location(text)
                        ?: if (type == MovementType.EXPENSE) DraftMerchantPhrase.payment(text) else null
                    MerchantTextMatcher.suggestForMovement(text, candidate, catalog)
                        ?: candidate?.let { MerchantTextMatcher.suggestForMovement(text, null, catalog) }
                }
            }
            merchant?.let {
                val classification = MerchantCategoryPreferenceRules.resolve(
                    user, it.id, preferences, classificationCategories, type, it.defaultCategoryId,
                )
                val category = when (classification) {
                    is MerchantPreferenceResolution.Preferred -> classification.categoryId
                    is MerchantPreferenceResolution.Suggested -> classification.categoryId
                    else -> null
                }
                // The merchant is always proposed (with its logo) because the review shows it and it can be changed there.
                DraftMerchant(it.id.value, it.name, category?.value, classification is MerchantPreferenceResolution.Preferred)
            }
        }
    }

    suspend fun save(
        owner: String, drafts: List<MovementDraft>, allowDuplicate: Boolean, captureSource: MovementSource,
        assistantProposalId: String? = null,
    ): List<String> {
        require(captureSource.isPhraseEntry || captureSource == MovementSource.OCR)
        require(drafts.all { draft ->
            draft.blockingField == null && draft.merchantSuggestion == null &&
                draft.merchantDiscovery != DraftMerchantDiscovery.Searching &&
                draft.merchantDiscovery !is DraftMerchantDiscovery.Choices
        })
        val context = loadContext(owner)
        val zone = com.kipu.app.core.di.LIMA_BUSINESS_ZONE
        val now = ZonedDateTime.now(zone)
        val dao = database.movementDao()
        val register: suspend () -> List<String> = {
            drafts.map { draft ->
                require(draft.date <= now.toLocalDate())
                val account = context.accounts.single { it.id == draft.accountId }
                require(!account.isCredit || draft.type == MovementType.EXPENSE)
                require(draft.currency == null || draft.currency == account.currency)
                val amount = requireNotNull(draft.amountMinor)
                val category = requireNotNull(draft.categoryId)
                require(context.categories.any { it.id == category && (it.type == null || it.type == draft.type) })
                val start = draft.date.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = draft.date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                if (!allowDuplicate && dao.hasTextMovementDuplicate(owner, draft.type.name, amount, account.currency.name, category, start, end)) {
                    throw TextMovementWriteException(TextMovementWriteIssue.DUPLICATE)
                }
                val occurredAt = draft.date.atTime(now.toLocalTime()).atZone(zone).toInstant()
                val operation = OperationId.generate()
                val note = draft.note.takeIf(String::isNotBlank)
                if (account.isCredit) {
                    confirmCreditPurchase(
                        cardId = CardId(account.id),
                        amount = Money(amount, account.currency),
                        merchant = draft.merchantProvisionalText ?: note ?: account.name,
                        effectiveAt = occurredAt,
                        operationId = operation,
                        categoryId = category,
                        merchantId = draft.merchantId,
                        note = note,
                    ).getOrThrow()
                    val id = checkNotNull(dao.getReceipt(owner, operation.value)?.transactionId)
                    dao.setCaptureSource(owner, id, captureSource.name)
                    id
                } else {
                    val selected = checkNotNull(database.accountDao().getById(owner, account.id))
                    require(!selected.isArchived)
                    val source = MovementAccountSource.of(
                        selected.id, selected.linkedAccountId, AccountPreset.fromId(selected.presetId)?.name,
                    )
                    when (val result = registerTransaction(
                        RegisterTransactionCommand(
                            idempotencyKey = operation.value,
                            userId = owner,
                            type = draft.type,
                            amountMinor = amount,
                            currency = account.currency.name,
                            sourceAccountId = source.accountId,
                            categoryId = category,
                            merchantId = draft.merchantId,
                            merchantProvisionalText = draft.merchantProvisionalText,
                            occurredAt = occurredAt.toEpochMilli(),
                            note = note,
                            ignoreSimilarityWarning = allowDuplicate,
                            captureSource = captureSource,
                            paymentChannel = source.paymentChannel,
                        ),
                    )) {
                        is RegisterTransactionResult.Success -> result.transaction.id
                        is RegisterTransactionResult.SimilarTransactionWarning ->
                            throw TextMovementWriteException(TextMovementWriteIssue.DUPLICATE)
                        else -> throw TextMovementWriteException(TextMovementWriteIssue.SAVE_FAILED)
                    }
                }
            }
        }
        if (assistantProposalId != null || drafts.any { it.lineItems.isNotEmpty() }) {
            val store = checkNotNull(lineItems)
            return store.register(owner, assistantProposalId, emptyList(), register, drafts.map { it.receiptKey }) { ids ->
                ids.zip(drafts) { id, draft -> id to draft.lineItems }
            }
        }
        val ids = database.withTransaction { register() }
        // The existing registration paths also enqueue work; this enqueue observes the complete batch.
        runCatching { syncScheduler.scheduleSync(owner) }
        return ids
    }

    suspend fun undo(owner: String, transactionIds: List<String>, reason: String) {
        database.withTransaction {
            transactionIds.forEach { id ->
                val head = checkNotNull(maintenance.getRevisionHead(owner, id))
                val result = voidTransaction(owner, MovementRevisionCommand.Void(
                    idempotencyKey = UUID.randomUUID().toString(),
                    transactionId = id,
                    expectedRevision = head.commandBaseRevision,
                    reason = reason,
                ))
                if (result !is MovementMutationResult.Success) {
                    throw TextMovementWriteException(TextMovementWriteIssue.UNDO_FAILED)
                }
            }
        }
        runCatching { syncScheduler.scheduleSync(owner) }
        transactionIds.forEach { id ->
            // Visibility is cosmetic; an error here cannot undo the committed reversal.
            try {
                displayPreferences.hide(owner, id)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                // The audited reversal is still visible in the history.
            }
        }
    }

}
