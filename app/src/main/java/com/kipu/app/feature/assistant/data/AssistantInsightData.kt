package com.kipu.app.feature.assistant.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val SPENDING_INSIGHT = "distribucion_gastos"
internal const val SAVINGS_INSIGHT = "oportunidades_ahorro"
internal const val BUDGET_INSIGHT = "presupuestos_sugeridos"
internal const val PACE_INSIGHT = "ritmo_mes"
internal const val TREND_INSIGHT = "tendencia_gastos"

@Serializable
sealed interface AssistantInsightData : AssistantToolData {
    @Serializable
    @SerialName("insight_distribution")
    data class Distribution(
        val cortes: List<AssistantInsightPace>,
        val categorias: List<AssistantInsightComparison>,
        val comercios: List<AssistantInsightComparison>,
        val visuales: Map<String, AssistantInsightVisual>,
        val logos: Map<String, AssistantAvatar> = emptyMap(),
    ) : AssistantInsightData

    @Serializable
    @SerialName("insight_savings")
    data class Savings(
        val oportunidades: List<AssistantInsightOpportunity>,
        val visuales: Map<String, AssistantInsightVisual>,
    ) : AssistantInsightData

    @Serializable
    @SerialName("insight_budgets")
    data class Budgets(
        val sugerencias: List<AssistantInsightBudget>,
        val meses_con_datos: List<AssistantInsightHistory>,
        val visuales: Map<String, AssistantInsightVisual>,
    ) : AssistantInsightData

    @Serializable
    @SerialName("insight_pace")
    data class Pace(
        val cortes: List<AssistantInsightPace>,
        val meses: List<AssistantInsightMonth>,
    ) : AssistantInsightData
}

@Serializable
data class AssistantInsightVisual(val color: String?, val icon: String? = null)

@Serializable
data class AssistantInsightPace(
    val moneda: String,
    val hasta: String,
    val hasta_anterior: String,
    val actual: AssistantMoney,
    val anterior: AssistantMoney?,
    val variacion: AssistantMoney?,
    val proyeccion: AssistantMoney?,
)

@Serializable
data class AssistantInsightComparison(
    val id: String,
    val nombre: String,
    val moneda: String,
    val actual: AssistantMoney,
    val anterior: AssistantMoney?,
    val variacion: AssistantMoney?,
    val participacion_pct: Int?,
)

@Serializable
data class AssistantInsightMonth(val mes: String, val moneda: String, val monto: AssistantMoney?)

@Serializable
data class AssistantInsightOpportunity(
    val tipo: String,
    val nombre: String,
    val moneda: String,
    val monto: AssistantMoney,
    val ahorro_estimado: AssistantMoney?,
    val cantidad: Int?,
    val categoria_id: String?,
)

@Serializable
data class AssistantInsightBudget(
    val id: String,
    val nombre: String,
    val moneda: String,
    val promedio: AssistantMoney,
    val sugerido: AssistantMoney,
)

@Serializable
data class AssistantInsightHistory(val moneda: String, val meses: Int)
