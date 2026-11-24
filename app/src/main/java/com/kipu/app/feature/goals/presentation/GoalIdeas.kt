package com.kipu.app.feature.goals.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.kipu.app.ui.component.PlanningIdeaTile
import com.kipu.app.ui.component.PlanningIdeasSection
import com.kipu.app.ui.theme.at
import com.kipu.app.ui.theme.rememberPastelTones

/** Starting points offered when there are no goals yet; each one only prefills the creation form. */
internal enum class GoalIdea(
    val key: String,
    val title: String,
    val subtitle: String,
    /** Name prefilled in the form; blank leaves the person to decide. */
    val goalName: String,
    val iconKey: String,
    val icon: ImageVector,
    private val toneIndex: Int,
) {
    EMERGENCY("emergency", "Fondo de emergencia", "3 meses de gastos", "Fondo de emergencia", "shield", Icons.Default.Shield, 0),
    TRIP("trip", "Viaje", "Vacaciones o escapada", "Viaje", "flight", Icons.Default.Flight, 1),
    TECH("tech", "Tecnología", "Laptop, celular…", "Tecnología", "laptop", Icons.Default.LaptopMac, 3),
    OTHER("other", "Otra meta", "Tú decides", "", "savings", Icons.Default.Add, 5);

    fun tone(tones: List<com.kipu.app.ui.theme.PastelTone>) = tones.at(toneIndex)

    companion object {
        fun fromKey(key: String?): GoalIdea? = entries.firstOrNull { it.key == key }
    }
}

@Composable
internal fun GoalIdeasSection(onPick: (GoalIdea) -> Unit, modifier: Modifier = Modifier) {
    val tones = rememberPastelTones()
    PlanningIdeasSection(
        tiles = GoalIdea.entries.map { idea ->
            val tone = idea.tone(tones)
            PlanningIdeaTile("goal_idea_${idea.key}", idea.icon, idea.title, idea.subtitle, tone.tile, tone.ink) { onPick(idea) }
        },
        modifier = modifier,
        containerTag = "goal_ideas",
    )
}
