package com.kipu.app.feature.assistant.domain

import androidx.annotation.StringRes
import com.kipu.app.R

enum class AssistantOrigin(val wireName: String) {
    DINERO("dinero"), MOVIMIENTOS("movimientos"), PLANIFICACION("planificacion"), ANALISIS("analisis"), OTHER("otro");

    companion object {
        fun fromWire(value: String?) = entries.firstOrNull { it.wireName == value } ?: OTHER
    }
}

data class AssistantSuggestion(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val iconKey: String,
    val requiresInput: Boolean = false,
)

object AssistantSuggestions {
    fun forOrigin(origin: AssistantOrigin): List<AssistantSuggestion> = when (origin) {
        AssistantOrigin.DINERO -> listOf(
            AssistantSuggestion(R.string.assistant_dinero_1_title, R.string.assistant_dinero_1_subtitle, "wallet"),
            AssistantSuggestion(R.string.assistant_dinero_2_title, R.string.assistant_dinero_2_subtitle, "pie_chart"),
            AssistantSuggestion(R.string.assistant_dinero_3_title, R.string.assistant_dinero_3_subtitle, "calendar"),
            AssistantSuggestion(R.string.assistant_dinero_4_title, R.string.assistant_dinero_4_subtitle, "chart"),
        )
        AssistantOrigin.MOVIMIENTOS -> listOf(
            AssistantSuggestion(R.string.assistant_movimientos_1_title, R.string.assistant_movimientos_1_subtitle, "chart"),
            AssistantSuggestion(R.string.assistant_movimientos_2_title, R.string.assistant_movimientos_2_subtitle, "add"),
            AssistantSuggestion(R.string.assistant_movimientos_3_title, R.string.assistant_movimientos_3_subtitle, "search", requiresInput = true),
            AssistantSuggestion(R.string.assistant_movimientos_4_title, R.string.assistant_movimientos_4_subtitle, "calendar"),
        )
        AssistantOrigin.PLANIFICACION -> listOf(
            AssistantSuggestion(R.string.assistant_planificacion_1_title, R.string.assistant_planificacion_1_subtitle, "flag"),
            AssistantSuggestion(R.string.assistant_planificacion_2_title, R.string.assistant_planificacion_2_subtitle, "chart"),
            AssistantSuggestion(R.string.assistant_planificacion_3_title, R.string.assistant_planificacion_3_subtitle, "wallet"),
            AssistantSuggestion(R.string.assistant_planificacion_4_title, R.string.assistant_planificacion_4_subtitle, "repeat"),
        )
        AssistantOrigin.ANALISIS -> listOf(
            AssistantSuggestion(R.string.assistant_analisis_1_title, R.string.assistant_analisis_1_subtitle, "chart"),
            AssistantSuggestion(R.string.assistant_analisis_2_title, R.string.assistant_analisis_2_subtitle, "compare"),
            AssistantSuggestion(R.string.assistant_analisis_3_title, R.string.assistant_analisis_3_subtitle, "savings"),
            AssistantSuggestion(R.string.assistant_analisis_4_title, R.string.assistant_analisis_4_subtitle, "calendar"),
        )
        AssistantOrigin.OTHER -> forOrigin(AssistantOrigin.DINERO)
    }
}
