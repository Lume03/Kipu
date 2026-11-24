package com.kipu.app.feature.budgets.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.ui.component.PlanningIdeaTile
import com.kipu.app.ui.component.PlanningIdeasSection
import com.kipu.app.ui.theme.PastelTone
import com.kipu.app.ui.theme.at
import com.kipu.app.ui.theme.rememberPlanningColors
import com.kipu.app.ui.theme.rememberPastelTones
import java.text.Normalizer
import java.util.Locale

/**
 * Starting points offered when there are no budgets yet. Choosing one only prefills the creation form with a
 * name, a suggested monthly limit and the matching expense category; nothing is saved until the person confirms.
 */
internal enum class BudgetIdea(
    val key: String,
    val title: String,
    val limitMajor: Int,
    val budgetName: String,
    private val categoryKeyword: String,
    val icon: ImageVector,
    private val toneIndex: Int,
) {
    FOOD("food", "Alimentación y supermercado", 500, "Alimentación", "alimenta", Icons.Default.Restaurant, 5),
    TRANSPORT("transport", "Transporte y gasolina", 250, "Transporte", "transporte", Icons.Default.DirectionsCar, 1),
    LEISURE("leisure", "Ocio y salidas", 200, "Ocio", "ocio", Icons.Default.SportsEsports, 3);

    val shortTitle: String get() = if (this == LEISURE) title else budgetName

    val suggestion: String get() = "S/ $limitMajor al mes"

    fun tone(tones: List<PastelTone>) = tones.at(toneIndex)

    /** Prefilled form values; the category is only chosen when one of the person's categories clearly matches. */
    fun toInput(categories: List<BudgetCategoryOption>): BudgetFormInput {
        val match = categories.filter { normalize(it.name).contains(categoryKeyword) }
            .let { found -> found.firstOrNull { it.parentId == null } ?: found.firstOrNull() }
        return BudgetFormInput(
            name = budgetName,
            limitText = limitMajor.toString(),
            scopeKind = if (match != null) BudgetScopeKind.CATEGORY else BudgetScopeKind.TOTAL,
            categoryId = match?.id,
            iconId = match?.iconId,
        )
    }

    companion object {
        fun fromKey(key: String?): BudgetIdea? = entries.firstOrNull { it.key == key }
        private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "").lowercase(Locale.ROOT)
    }
}

@Composable
internal fun BudgetIdeasSection(onPick: (BudgetIdea) -> Unit, onOther: () -> Unit, modifier: Modifier = Modifier) {
    val tones = rememberPastelTones()
    val primaryTile = rememberPlanningColors().incomeBg
    PlanningIdeasSection(
        tiles = BudgetIdea.entries.map { idea ->
            val tone = idea.tone(tones)
            PlanningIdeaTile("budget_idea_${idea.key}", idea.icon, idea.shortTitle, idea.suggestion, tone.tile, tone.ink) { onPick(idea) }
        } + PlanningIdeaTile("budget_idea_other", Icons.Default.Add, "Otro presupuesto", "Tú decides", primaryTile, MaterialTheme.colorScheme.primary, onOther),
        modifier = modifier,
        containerTag = "budget_ideas",
    )
}
