package com.kipu.app.feature.assistant.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.assistant.data.AssistantInsightBudget
import com.kipu.app.feature.assistant.data.CreationPreview
import com.kipu.app.feature.assistant.data.agentJson
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.movements.data.ActionAiBudget
import com.kipu.app.feature.movements.data.ActionAiResponse
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.MAX_ACTION_AMOUNT_MINOR
import java.util.UUID
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal fun AssistantInsightBudget.proposalId(sourceId: String): String =
    UUID.nameUUIDFromBytes("insight-budget:$sourceId:$moneda:$id".toByteArray()).toString()

/** Build the existing proposal block from a stored phone result. The server never supplies the local preview. */
internal fun AssistantInsightBudget.proposalBlock(summary: String) = buildJsonObject {
    val budget = ActionAiBudget(
        nombre = nombre,
        categorias = listOf(nombre),
        limite = sugerido.minorUnits / 100.0,
        periodo = "mensual",
    )
    val payload = ActionAiResponse(accion = "presupuesto", presupuesto = budget)
    put("tipo", "propuesta_accion")
    put("accion", "presupuesto")
    put("resumen", summary)
    put("presupuesto", agentJson.encodeToJsonElement(budget))
    put("borrador_local", agentJson.encodeToJsonElement(CreationPreview(payload, insightBudget = this@proposalBlock)))
}

internal fun AssistantInsightBudget.toDraft(
    categories: List<DraftCategory>,
    covered: Set<Pair<Currency, String>>,
): ActionProposal.Budget? {
    val coin = Currency.entries.firstOrNull { it.name == moneda } ?: return null
    val category = categories.firstOrNull { it.id == id } ?: return null
    if ((coin to id) in covered || (coin to category.parentId) in covered) return null
    if (sugerido.minorUnits !in 1..MAX_ACTION_AMOUNT_MINOR) return null
    return ActionProposal.Budget(
        currency = coin,
        amountMinor = sugerido.minorUnits,
        name = category.name.trim().take(Budget.MAX_NAME_LENGTH),
        categoryIds = listOf(id),
        period = BudgetPeriodType.MONTHLY,
    )
}
