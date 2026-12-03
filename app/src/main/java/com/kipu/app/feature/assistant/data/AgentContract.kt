package com.kipu.app.feature.assistant.data

import com.kipu.app.feature.movements.domain.model.MovementLineItem

import com.kipu.app.feature.movements.data.ActionAiResponse
import com.kipu.app.core.finance.domain.model.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

internal val agentJson = Json { ignoreUnknownKeys = true }

@Serializable
data class AssistantQuota(val used: Int, val limit: Int, val reset_on: String? = null, val code: String? = null) {
    val remaining: Int get() = (limit - used).coerceAtLeast(0)
}

@Serializable
internal data class AgentRequest(
    val conversacion: List<AgentMessage>,
    val pantalla: String,
    val fecha_local: String,
    val zona_horaria: String,
    val catalogos: AgentCatalogs,
    val ronda: AgentRound? = null,
    val adjuntos: List<AgentReceiptImage>? = null,
)

@Serializable
internal data class AgentReceiptImage(val mime: String, val base64: String, val qr: SunatQr? = null)

@Serializable
internal data class AgentMessage(
    val rol: String,
    val texto: String,
    val bloques_resumen: List<String>? = null,
)

@Serializable
internal data class AgentCatalogs(
    val cuentas: List<AgentCatalogEntry>,
    val categorias: List<AgentCatalogEntry>,
    val comercios: List<AgentCatalogEntry>,
    val monedas: List<String>,
    val moneda: String,
)

@Serializable
internal data class AgentCatalogEntry(
    val id: String,
    val nombre: String,
    val tipo: String? = null,
    val categoria_id: String? = null,
    val alias_canal: String? = null,
)

@Serializable
internal data class AgentRound(val turn_token: String, val resultados: List<AgentToolResult>)

@Serializable
internal data class AgentCall(val id_llamada: String, val herramienta: String, val argumentos: ToolArguments)

@Serializable
internal data class AgentToolResult(val id_llamada: String, val herramienta: String, val datos: JsonObject)

@Serializable
internal data class ToolArguments(
    val periodo: AgentPeriod? = null,
    val moneda: String? = null,
    val agrupar_por: String? = null,
    val categoria_id: String? = null,
    val comercio_id: String? = null,
    val cuenta_id: String? = null,
    val canal_pago: String? = null,
    val instrumento: String? = null,
    val texto: String? = null,
    val tipo: String? = null,
    val limite: Int? = null,
    val dias: Long? = null,
    val estado: String? = null,
    val direccion: String? = null,
    val solo_tarjetas: Boolean = false,
    val finalizados: Boolean = false,
    val orden: String? = null,
    val modo: String? = null,
    val subcategorias: Boolean = false,
    val aporte_menor: Long? = null,
    val fecha_objetivo: String? = null,
    val solo_faltante: Boolean = false,
)

@Serializable
internal data class AgentPeriod(val desde: String, val hasta: String)

@Serializable
internal sealed interface AgentReply {
    @Serializable
    data class Tools(val turn_token: String, val llamadas: List<AgentCall>) : AgentReply

    @Serializable
    data class Answer(val bloques: List<JsonObject>, val cuota: AssistantQuota) : AgentReply
}

@Serializable
internal data class AgentStatus(val code: String? = null, val retryable: Boolean = false, val quota: AssistantQuota? = null)

sealed interface AssistantBlock {
    @Serializable
    data class Text(@SerialName("texto") val text: String) : AssistantBlock

    data class Card(val kind: CardKind, val title: String?, val route: String?, val data: AssistantToolData) : AssistantBlock

    data class Proposal(val action: AssistantAction, val summary: String, val review: ProposalReview? = null) : AssistantBlock

    @Serializable
    data class Help(
        @SerialName("articulo_id") val articleId: String,
        @SerialName("pasos") val steps: List<String>,
        @SerialName("ruta_destino") val route: String,
    ) : AssistantBlock

    @Serializable
    data class Suggestions(@SerialName("opciones") val options: List<String>) : AssistantBlock

    @Serializable
    data class Link(@SerialName("ruta") val route: String, @SerialName("etiqueta") val label: String) : AssistantBlock
}

/** A local record of the target shown at review time. Never sent to the agent. */
@Serializable
data class ProposalReview(
    val name: String,
    val currency: String,
    val amountMinor: Long? = null,
    val date: String? = null,
    val revision: Long? = null,
    val categoryName: String? = null,
    val accountId: String? = null,
    val accountName: String? = null,
    val progressMinor: Long? = null,
    val effectiveDate: String? = null,
    val avatar: AssistantAvatar? = null,
)

enum class CardKind(val wireName: String, val tool: String = wireName) {
    GOAL_SIMULATION(GOAL_PROJECTION),
    PRODUCTS("productos"), EXPENSES("resumen_gastos"), BALANCES("saldos"), MOVEMENTS("lista_movimientos", "buscar_movimientos"),
    PAYMENTS("proximos_pagos"), GOALS("metas"), BUDGETS("presupuestos"), DEBTS("deudas"), CASH_FLOW("flujo"),
    SUBSCRIPTIONS("suscripciones"),
    MONTH_COMPARISON("comparacion_mensual", SPENDING_INSIGHT), SAVINGS_OPPORTUNITIES(SAVINGS_INSIGHT),
    BUDGET_SUGGESTIONS(BUDGET_INSIGHT), MONTH_PACE(PACE_INSIGHT), MONTH_TREND("tendencia_mensual", TREND_INSIGHT),
}

@Serializable
private data class CardReference(
    @SerialName("id_llamada") val callId: String,
    @SerialName("titulo") val title: String? = null,
    @SerialName("enlace") val route: String? = null,
)

sealed interface AssistantAction {
    class Creation internal constructor(
        val kind: CreationKind,
        internal val payload: ActionAiResponse,
        internal val preview: CreationPreview? = null,
        internal val receipt: ReceiptDetails? = null,
    ) : AssistantAction

    @Serializable
    data class VoidMovement(@SerialName("movimiento_id") val movementId: String) : AssistantAction

    @Serializable
    data class Recategorize(
        @SerialName("movimiento_id") val movementId: String,
        @SerialName("categoria_id") val categoryId: String,
    ) : AssistantAction

    @Serializable
    data class Contribute(
        @SerialName("meta_id") val goalId: String,
        @SerialName("monto") val amount: AssistantMoney,
        @SerialName("cuenta_id") val accountId: String? = null,
    ) : AssistantAction

    @Serializable
    data class PayCard(
        @SerialName("tarjeta_id") val cardId: String,
        @SerialName("monto") val amount: AssistantMoney? = null,
        @SerialName("cuenta_origen_id") val accountId: String? = null,
    ) : AssistantAction

    @Serializable
    data class ResolvePayment(@SerialName("pago_id") val paymentId: String) : AssistantAction

    @Serializable
    data class ArchiveGoal(@SerialName("meta_id") val goalId: String) : AssistantAction

    @Serializable
    data class DeleteGoal(@SerialName("meta_id") val goalId: String) : AssistantAction

    @Serializable
    data class CloseBudget(@SerialName("presupuesto_id") val budgetId: String) : AssistantAction
}

@Serializable
internal data class CreationPreview(
    val payload: ActionAiResponse,
    val movementCategoryIds: List<String?>? = null,
    val missingMovementField: String? = null,
    val avatar: AssistantAvatar? = null,
    val guidance: ProposalGuidance? = null,
    val insightBudget: AssistantInsightBudget? = null,
    val duplicateReceipt: Boolean = false,
    val duplicateMovementId: String? = null,
    val canSplitReceipt: Boolean = false,
)

enum class CreationKind(val wireName: String) {
    MOVEMENTS("movimientos"), TRANSFER("transferencia"), GOAL("meta"), BUDGET("presupuesto"),
    DEBT("deuda"), SUBSCRIPTION("suscripcion"), INSTALLMENTS("compra_en_cuotas"),
}

internal fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

private inline fun <reified T> JsonObject.decode(): T = agentJson.decodeFromJsonElement(this)

internal fun JsonObject.toBlock(results: Map<String, ToolSnapshot>): AssistantBlock? = runCatching {
    val type = string("tipo")
    when (type) {
        "texto" -> decode<AssistantBlock.Text>()
        "sugerencias" -> decode<AssistantBlock.Suggestions>()
        "pasos_ayuda" -> decode<AssistantBlock.Help>()
        "enlace" -> decode<AssistantBlock.Link>()
        "propuesta_accion" -> proposal()?.let {
            AssistantBlock.Proposal(
                it, requireNotNull(string("resumen")),
                get("revision_local")?.let { review -> agentJson.decodeFromJsonElement<ProposalReview>(review) },
            )
        }
        else -> CardKind.entries.firstOrNull { it.wireName == type }?.let { kind ->
            val reference = decode<CardReference>()
            results[reference.callId]?.takeIf {
                (it.tool == kind.tool || (kind == CardKind.MONTH_TREND && it.tool == PACE_INSIGHT)) &&
                    it.data !is AssistantToolData.Unavailable
            }?.let {
                // T10 used the trend reference for every pace answer.
                val displayKind = if (kind == CardKind.MONTH_TREND && it.tool == PACE_INSIGHT) CardKind.MONTH_PACE else kind
                val route = (it.data as? AssistantToolData.Movements)?.historyRoute ?: reference.route
                AssistantBlock.Card(displayKind, reference.title, route, it.data)
            }
        }
    }
}.getOrNull()

@Serializable
internal data class ReceiptDetails(
    val moneda: Currency,
    val medio_pago: String? = null,
    val items: List<MovementLineItem> = emptyList(),
    val categorias_items: List<String?> = emptyList(),
    val comprobante: String? = null,
) {
    init {
        require(items.size <= MovementLineItem.MAX_ITEMS && items.all { it.isValid })
        require(categorias_items.isEmpty() || categorias_items.size == items.size)
        require(comprobante == null || comprobante.matches(Regex("[0-9]{11}/[BF][A-Z0-9]{3}-[1-9][0-9]{0,7}")))
    }
}

private fun JsonObject.proposal(): AssistantAction? = when (val action = string("accion")) {
    "anular_movimiento" -> decode<AssistantAction.VoidMovement>()
    "recategorizar_movimiento" -> decode<AssistantAction.Recategorize>()
    "aportar_meta" -> decode<AssistantAction.Contribute>()
    "pagar_tarjeta" -> decode<AssistantAction.PayCard>()
    "resolver_pago_esperado" -> decode<AssistantAction.ResolvePayment>()
    "archivar_meta" -> decode<AssistantAction.ArchiveGoal>()
    "eliminar_meta_vacia" -> decode<AssistantAction.DeleteGoal>()
    "pausar_presupuesto" -> null
    "cerrar_presupuesto" -> decode<AssistantAction.CloseBudget>()
    else -> CreationKind.entries.firstOrNull { it.wireName == action }
        ?.let { kind -> AssistantAction.Creation(
            kind, decode<ActionAiResponse>(),
            get("borrador_local")?.let { agentJson.decodeFromJsonElement<CreationPreview>(it) },
            get("boleta")?.let { agentJson.decodeFromJsonElement<ReceiptDetails>(it) },
        ) }
}
