package com.kipu.app.feature.assistant.data

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementType
import kotlinx.serialization.Serializable

@Serializable
internal enum class FollowUpField { ACCOUNT, MERCHANT }

@Serializable
internal data class FollowUpOption(val id: String, val label: String)

@Serializable
internal data class ProposalQuestion(
    val field: FollowUpField,
    val index: Int,
    val options: List<FollowUpOption> = emptyList(),
    val income: Boolean = false,
)

@Serializable
internal data class ProposalAnswer(val field: FollowUpField, val index: Int, val value: String)

@Serializable
internal data class ProposalGuidance(
    val originalPhrase: String,
    val answers: List<ProposalAnswer> = emptyList(),
    val question: ProposalQuestion? = null,
) {
    fun answer(value: String): ProposalGuidance? {
        val pending = question ?: return null
        if (answers.size >= MAX_QUESTIONS) return null
        val text = value.trim()
        if (pending.field == FollowUpField.ACCOUNT && pending.options.none { it.id == text }) return null
        if (pending.field == FollowUpField.MERCHANT && !validAgentText(text, 60)) return null
        return copy(answers = answers + ProposalAnswer(pending.field, pending.index, text), question = null)
    }

    companion object {
        const val MAX_QUESTIONS = 2
    }
}

internal fun nextProposalQuestion(
    drafts: List<MovementDraft>, accounts: List<DraftAccount>, currency: Currency, guidance: ProposalGuidance,
): ProposalQuestion? {
    if (guidance.answers.size >= ProposalGuidance.MAX_QUESTIONS) return null
    for ((index, movement) in drafts.withIndex()) {
        if (movement.status(DraftField.ACCOUNT) != DraftStatus.OK) {
            val options = accounts.filter { it.currency == (movement.currency ?: currency) && it.accepts(movement.type) }
                .map { FollowUpOption(it.id, it.name) }
            if (options.isNotEmpty()) return ProposalQuestion(FollowUpField.ACCOUNT, index, options, movement.type == MovementType.INCOME)
        }
        if (movement.needsMerchant()) return ProposalQuestion(FollowUpField.MERCHANT, index)
    }
    return null
}

internal fun MovementDraft.needsMerchant(): Boolean =
    type == MovementType.EXPENSE && (merchantSuggestion != null || merchantId == null && merchantProvisionalText.isNullOrBlank())
