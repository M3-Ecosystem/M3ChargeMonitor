package com.m3.chargemonitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.m3.designsystem.theme.ReadYouShape

@Composable
fun HistoryScreen(sessions: List<SessionRecord>, onSelect: (SessionRecord) -> Unit) {
    val cs = MaterialTheme.colorScheme
    ScreenFrame("Historique") {
        if (sessions.isEmpty()) {
            Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Aucune session enregistrée. Chaque charge d'au moins une minute apparaît ici après le débranchement.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            sessions.forEach { r ->
                SessionCard(r) { onSelect(r) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SessionCard(r: SessionRecord, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = cs.surfaceContainer, contentColor = cs.onSurface,
        shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (r.label.isEmpty()) "Sans nom" else r.label,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text("${Format.watts(r.peakW)} W", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
            Text(Format.date(r.startMs), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Sparkline(r.curve, cs.primary)
            Spacer(Modifier.height(8.dp))
            val plug = Format.plug(r.plug).let { if (it.isEmpty()) "" else " · $it" }
            Text(
                "${r.startLevel} % → ${r.endLevel} % · ${Format.duration(r.durationMs)} · moy. ${Format.watts(r.avgW)} W$plug",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
            )
        }
    }
}
