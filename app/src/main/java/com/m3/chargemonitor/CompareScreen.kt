package com.m3.chargemonitor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.m3.designsystem.theme.ReadYouShape
import kotlin.math.max

private data class Group(val label: String, val count: Int, val bestPeak: Float, val avgPeak: Float, val avgW: Float)

@Composable
fun CompareScreen(sessions: List<SessionRecord>) {
    val cs = MaterialTheme.colorScheme
    val groups = sessions
        .groupBy { it.label }
        .map { (label, list) ->
            Group(
                label = if (label.isEmpty()) "Sans nom" else label,
                count = list.size,
                bestPeak = list.maxOf { it.peakW },
                avgPeak = list.map { it.peakW }.average().toFloat(),
                avgW = list.map { it.avgW }.average().toFloat(),
            )
        }
        .sortedByDescending { it.avgPeak }
    val top = max(1f, groups.maxOfOrNull { it.avgPeak } ?: 1f)

    ScreenFrame("Chargeurs et câbles") {
        if (groups.isEmpty()) {
            Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Nomme ton chargeur et ton câble sur l'écran Charge, ou touche une session de l'historique : " +
                        "tu pourras ensuite comparer leurs performances ici.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            groups.forEachIndexed { i, g ->
                Surface(
                    color = if (i == 0 && groups.size > 1) cs.secondaryContainer else cs.surfaceContainer,
                    contentColor = if (i == 0 && groups.size > 1) cs.onSecondaryContainer else cs.onSurface,
                    shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Text(g.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("${Format.watts(g.avgPeak)} W", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(cs.background)) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth((g.avgPeak / top).coerceIn(0.02f, 1f)).clip(CircleShape).background(cs.primary))
                        }
                        Spacer(Modifier.height(8.dp))
                        val sessionsText = if (g.count > 1) "${g.count} sessions" else "1 session"
                        Text(
                            "$sessionsText · pic moyen ${Format.watts(g.avgPeak)} W · meilleur ${Format.watts(g.bestPeak)} W · moyenne ${Format.watts(g.avgW)} W",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (i == 0 && groups.size > 1) {
                            Text("Le plus rapide", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
