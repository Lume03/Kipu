package com.kipu.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.theme.rememberPlanningColors

/** Shared empty state of the Planificación tabs: icon circle, title, body and a primary hint (no create button). */
@Composable
fun PlanningEmptyCard(icon: ImageVector, title: String, body: String, hint: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = CircleShape, color = rememberPlanningColors().incomeBg, modifier = Modifier.size(80.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text(hint, style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        }
    }
}

/** One starting idea: tinted icon tile, name and a quiet subtitle. */
class PlanningIdeaTile(
    val tag: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val tile: Color,
    val ink: Color,
    val onClick: () -> Unit,
)

/** "Empieza con una idea" heading plus a two-column grid of [PlanningIdeaTile]s, shared by Metas, Presupuestos and Deudas. */
@Composable
fun PlanningIdeasSection(tiles: List<PlanningIdeaTile>, modifier: Modifier = Modifier, containerTag: String? = null) {
    val colors = rememberCalmEmeraldColors()
    Column(
        modifier.fillMaxWidth().then(if (containerTag != null) Modifier.testTag(containerTag) else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Empieza con una idea", fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = colors.secondaryMuted, modifier = Modifier.padding(start = 4.dp, top = 2.dp).semantics { heading() },
        )
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { idea ->
                    Surface(
                        onClick = idea.onClick,
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.5.dp, colors.borderSubtle),
                        modifier = Modifier.weight(1f).fillMaxHeight().testTag(idea.tag),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = idea.tile, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                                Box(contentAlignment = Alignment.Center) { Icon(idea.icon, contentDescription = null, tint = idea.ink, modifier = Modifier.size(20.dp)) }
                            }
                            Column {
                                Text(idea.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.primaryText)
                                Text(idea.subtitle, fontSize = 12.sp, color = colors.secondaryMuted)
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

