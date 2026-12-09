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

/** Nombre minimal de sessions pour qu'un chargeur compte dans le classement. */
private const val MIN_SESSIONS = 2

/** Écart minimal (relatif) entre les deux premiers pour désigner un gagnant. */
private const val MIN_GAP = 0.10f

private data class Group(
    val title: String,
    val plug: String,
    val count: Int,
    val bestPeak: Float,
    val avgPeak: Float,
    val avgW: Float,
)

private fun plugOf(r: SessionRecord): String = Format.plug(r.plug).ifEmpty { "secteur" }

@Composable
fun CompareScreen(sessions: List<SessionRecord>) {
    val cs = MaterialTheme.colorScheme
    val named = sessions.filter { it.label.isNotEmpty() }
    val unnamed = sessions.filter { it.label.isEmpty() }

    // Les sessions sont séparées par nom ET par type de branchement (secteur, USB, sans fil).
    val plugKindsPerLabel = named.groupBy { it.label }.mapValues { (_, l) -> l.map { plugOf(it) }.toSet().size }
    val groups = named
        .groupBy { it.label to plugOf(it) }
        .map { (key, list) ->
            Group(
                title = if ((plugKindsPerLabel[key.first] ?: 1) > 1) "${key.first} · ${key.second}" else key.first,
                plug = key.second,
                count = list.size,
                bestPeak = list.maxOf { it.peakW },
                avgPeak = list.map { it.peakW }.average().toFloat(),
                avgW = list.map { it.avgW }.average().toFloat(),
            )
        }
        .sortedByDescending { it.avgPeak }

    val eligible = groups.filter { it.count >= MIN_SESSIONS }
    val gap = if (eligible.size >= 2 && eligible[0].avgPeak > 0f) (eligible[0].avgPeak - eligible[1].avgPeak) / eligible[0].avgPeak else 0f
    val winner = if (eligible.size >= 2 && gap >= MIN_GAP) eligible[0] else null
    val message = when {
        eligible.size < 2 -> "Pas encore assez de données pour comparer : il faut au moins deux chargeurs nommés, avec deux sessions chacun."
        winner == null -> "Écart inférieur à 10 % : aucun chargeur ne se détache vraiment pour l'instant."
        else -> null
    }
    val top = max(1f, groups.maxOfOrNull { it.avgPeak } ?: 1f)

    ScreenFrame("Chargeurs et câbles") {
        if (sessions.isEmpty()) {
            InfoCard(
                "Nomme ton chargeur et ton câble sur l'écran Charge, ou touche une session de l'historique : " +
                    "tu pourras ensuite comparer leurs performances ici."
            )
            return@ScreenFrame
        }

        if (message != null) {
            InfoCard(message)
            Spacer(Modifier.height(12.dp))
        }

        groups.forEach { g ->
            val isWinner = g === winner
            Surface(
                color = if (isWinner) cs.secondaryContainer else cs.surfaceContainer,
                contentColor = if (isWinner) cs.onSecondaryContainer else cs.onSurface,
                shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        Text(g.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${Format.watts(g.avgPeak)} W", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(cs.background)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((g.avgPeak / top).coerceIn(0.02f, 1f)).clip(CircleShape).background(cs.primary))
                    }
                    Spacer(Modifier.height(8.dp))
                    val sessionsText = if (g.count > 1) "${g.count} sessions" else "1 session"
                    Text(
                        "$sessionsText · ${g.plug} · pic moyen ${Format.watts(g.avgPeak)} W · meilleur ${Format.watts(g.bestPeak)} W · moyenne ${Format.watts(g.avgW)} W",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (g.count < MIN_SESSIONS) {
                        Text("Encore peu fiable : une seule session", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (isWinner) {
                        Text("Le plus rapide", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Text(
            "Puissances mesurées côté batterie : elles sont inférieures à celles du chargeur.",
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(Modifier.height(12.dp))

        if (unnamed.isNotEmpty()) {
            val lo = unnamed.minOf { it.peakW }
            val hi = unnamed.maxOf { it.peakW }
            val sessionsText = if (unnamed.size > 1) "${unnamed.size} sessions" else "1 session"
            InfoCard(
                title = "Sessions non nommées",
                text = "$sessionsText, pic entre ${Format.watts(lo)} et ${Format.watts(hi)} W. " +
                    "Elles ne sont pas comparées : touche-les dans l'Historique pour leur donner un nom."
            )
        }
    }
}

@Composable
private fun InfoCard(text: String, title: String? = null) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}
