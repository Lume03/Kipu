package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.categories.domain.MerchantSearchCandidate
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.core.navigation.ActionDraft
import java.time.LocalDate

enum class DraftField { TYPE, AMOUNT, CATEGORY, ACCOUNT, DATE, NOTE }
enum class DraftStatus { OK, REVIEW, MISSING }

sealed interface DraftMerchantDiscovery {
    data object Searching : DraftMerchantDiscovery
    data class Choices(val candidates: List<MerchantSearchCandidate>) : DraftMerchantDiscovery
    data class Selected(val candidate: MerchantSearchCandidate) : DraftMerchantDiscovery
    data object Private : DraftMerchantDiscovery
}

data class DraftCategory(
    val id: String,
    val name: String,
    val type: MovementType? = null,
    val icon: String = "",
    val color: String? = null,
    val parentId: String? = null,
    val parentName: String? = null,
)
data class DraftAccount(
    val id: String,
    val name: String,
    val currency: Currency,
    val aliases: List<String> = emptyList(),
    val isCredit: Boolean = false,
    val accountType: AccountType? = null,
    val issuer: String? = null,
    val network: String? = null,
    val lastFour: String? = null,
) {
    internal fun accepts(type: MovementType): Boolean =
        (type == MovementType.EXPENSE || !isCredit) &&
            (type != MovementType.INCOME || accountType != AccountType.TRANSPORT_CARD)
}

data class DraftMerchant(
    val id: String?, val name: String, val categoryId: String?, val categoryPreferred: Boolean = false,
)

data class DraftMerchantSuggestion(
    val spoken: String,
    val name: String,
    val catalogEntry: MerchantCatalogEntry? = null,
    val candidate: MerchantSearchCandidate? = null,
) {
    val verified: Boolean get() = catalogEntry != null || candidate != null
}

data class MovementDraft(
    val type: MovementType = MovementType.EXPENSE,
    val amountMinor: Long? = null,
    val categoryId: String? = null,
    val accountId: String? = null,
    val currency: Currency? = null,
    val date: LocalDate,
    val note: String = "",
    val merchantId: String? = null,
    val categoryAlternatives: List<String> = emptyList(),
    val accountAlternatives: List<String> = emptyList(),
    val typeIdentified: Boolean = true,
    val merchantProvisionalText: String? = null,
    val rememberCategory: Boolean = false,
    val merchantDiscovery: DraftMerchantDiscovery? = null,
    val merchantSuggestion: DraftMerchantSuggestion? = null,
    val confirmedMerchantAlias: String? = null,
    val merchantSuggestedDomain: String? = null,
    val amountAlternativeMinor: Long? = null,
    val lineItems: List<MovementLineItem> = emptyList(),
    val receiptKey: String? = null,
) {
    fun status(field: DraftField): DraftStatus = when (field) {
        DraftField.TYPE -> if (typeIdentified) DraftStatus.OK else DraftStatus.MISSING
        DraftField.AMOUNT -> when {
            amountMinor == null -> DraftStatus.MISSING
            amountAlternativeMinor != null -> DraftStatus.REVIEW
            else -> DraftStatus.OK
        }
        DraftField.CATEGORY -> when {
            categoryAlternatives.size > 1 -> DraftStatus.REVIEW
            categoryId == null -> DraftStatus.MISSING
            else -> DraftStatus.OK
        }
        DraftField.ACCOUNT -> when {
            accountAlternatives.isNotEmpty() -> DraftStatus.REVIEW
            accountId == null -> DraftStatus.MISSING
            else -> DraftStatus.OK
        }
        else -> DraftStatus.OK
    }

    val blockingField: DraftField?
        get() = listOf(DraftField.AMOUNT, DraftField.CATEGORY, DraftField.ACCOUNT)
            .firstOrNull { status(it) != DraftStatus.OK }
}

internal data class PrefilledMovementDraft(
    val draft: MovementDraft,
    val isCard: Boolean,
    val merchantName: String? = null,
    val assistantProposalId: String? = null,
    val hasReceipt: Boolean = false,
    val duplicateReceipt: Boolean = false,
) :
    ActionDraft

internal data class AssistantFinancialDraft(val draft: ActionProposal.Draft, val proposalId: String) : ActionDraft

internal data class AssistantMovementBatch(
    val drafts: List<MovementDraft>, val proposalId: String, val phrase: String, val receiptSplit: Boolean = false,
    val hasReceipt: Boolean = false, val duplicateReceipt: Boolean = false,
) : ActionDraft

data class MovementDraftContext(
    val today: LocalDate,
    val categories: List<DraftCategory>,
    val accounts: List<DraftAccount>,
    val merchantCatalog: List<MerchantCatalogEntry> = emptyList(),
    val merchantAliases: List<String> = emptyList(),
    val resolveMerchant: (String, MovementType) -> DraftMerchant? = { _, _ -> null },
)

interface MovementDraftParser {
    fun parse(text: String, context: MovementDraftContext): List<MovementDraft>
    fun correct(text: String, draft: MovementDraft, context: MovementDraftContext): MovementDraft
}
