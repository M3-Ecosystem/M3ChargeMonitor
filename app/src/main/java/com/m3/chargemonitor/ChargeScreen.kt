package com.m3.chargemonitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m3.designsystem.components.M3Switch
import com.m3.designsystem.theme.ReadYouShape
import kotlin.math.max

@Composable
fun ChargeScreen(
    s: ChargeState,
    label: String,
    onPickLabel: () -> Unit,
    autoStart: Boolean,
    onAutoStart: (Boolean) -> Unit,
    autoLog: String,
    batteryExempt: Boolean,
    onRequestExemption: () -> Unit,
    onHideNotification: () -> Unit,
) {
    ScreenFrame("M3 Charge Monitor") {
        Hero(s)
        Spacer(Modifier.height(12.dp))
        ChargerCard(label, onPickLabel)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                label = "Pic reçu par la batterie",
                value = if (s.charging && s.peakWatts > 0f) Format.watts(s.peakWatts) else "0,0",
                unit = "W",
                sub = if (s.peakTimeMs > 0L) "à ${Format.clock(s.peakTimeMs)}" + (if (s.fastCharge) " · charge rapide" else "") else " ",
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "Vitesse de charge",
                value = if (s.charging) "%.0f".format(s.speedPercentPerHour) else "0",
                unit = "%/h",
                sub = if (s.charging) "≈ %.0f mAh/min".format(s.speedMahPerMin) else "≈ 0 mAh/min",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))
        EtaCard(s)
        Spacer(Modifier.height(12.dp))
        GraphCard(s)
        Spacer(Modifier.height(12.dp))
        AutoStartCard(autoStart, onAutoStart, autoLog, batteryExempt, onRequestExemption, onHideNotification)
        Spacer(Modifier.height(12.dp))
        DiagnosticCard() // TEMPORAIRE : à retirer après vérification
    }
}

@Composable
private fun ChargerCard(label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = cs.surfaceContainer, contentColor = cs.onSurface,
        shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Chargeur et câble utilisés", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Text(
                    if (label.isEmpty()) "Non défini" else label,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium
                )
            }
            Text("Modifier", style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
    }
}

@Composable
private fun AutoStartCard(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    log: String,
    exempt: Boolean,
    onRequestExemption: () -> Unit,
    onHideNotification: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Démarrage automatique", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        "Détecte le branchement même app fermée. La notification n'apparaît que pendant la charge.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                    )
                }
                M3Switch(checked = checked, onCheckedChange = onChange)
            }
            if (checked) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (exempt) "Batterie : app non restreinte ✓" else "Batterie : app restreinte, le démarrage auto risque d'échouer",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                )
                if (!exempt) {
                    TextButton(onClick = onRequestExemption) { Text("Autoriser en arrière-plan") }
                }
                Text(
                    if (log.isEmpty()) "Dernier événement : aucun" else "Dernier événement : $log",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                )
                TextButton(onClick = onHideNotification) { Text("Masquer la notification de veille") }
                Text(
                    "Android impose une notification tant que l'app surveille le chargeur. Dans la page qui s'ouvre, " +
                        "désactive « Veille » : la surveillance continue et la notification de charge reste visible.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Hero(s: ChargeState) {
    val cs = MaterialTheme.colorScheme
    // Proportions d'une carte bancaire (ISO/IEC 7810 ID-1 : 85,6 × 54 mm ≈ 1,586).
    Surface(
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        shape = ReadYouShape.card,
        modifier = Modifier.fillMaxWidth().aspectRatio(1.586f)
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = ReadYouShape.pill) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    s.charging -> Color(0xFF6CDC84)
                                    s.plugged -> cs.tertiary
                                    else -> cs.outline
                                }
                            )
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        when {
                            s.charging -> "En charge · ${s.level} %"
                            s.full -> "Batterie pleine · ${s.level} %"
                            s.plugged -> "Branché, pas en charge · ${s.level} %"
                            else -> "Non branché · ${s.level} %"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Puissance actuelle", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface.copy(alpha = 0.75f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (s.charging) Format.watts(s.watts) else "0,0",
                        fontSize = 60.sp, lineHeight = 64.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp
                    )
                    Text(" W", fontSize = 24.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(CircleShape)
                        .background(cs.background)
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((s.level / 100f).coerceIn(0f, 1f))
                            .clip(CircleShape)
                            .background(cs.primary)
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    val small = MaterialTheme.typography.bodySmall
                    Text(if (s.capacityMah > 0) "≈ ${s.chargedMah} mAh en batterie" else " ", style = small)
                    Text(if (s.capacityMah > 0) "≈ ${s.capacityMah} mAh" else " ", style = small)
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, unit: String, sub: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                Text(" $unit", fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun EtaCard(s: ChargeState) {
    val cs = MaterialTheme.colorScheme
    val now = System.currentTimeMillis()
    // Android en principal tant que le modèle de l'app n'est pas validé ; l'estimation de l'app prend le relais sinon.
    val eta = s.displayEtaMs
    val fromAndroid = s.displayEtaFromAndroid
    val value = when {
        !s.charging -> "Pas de charge"
        eta != null -> Format.clock(now + eta)
        else -> "…"
    }
    val unit = if (s.charging && eta != null) "dans ${Format.duration(eta)}" else ""
    val sub = when {
        !s.charging && s.full -> "Batterie pleine"
        !s.charging && s.plugged -> "Chargeur branché, mais la batterie ne charge pas (protection de batterie ou batterie pleine ?)"
        !s.charging -> "Branche un chargeur pour démarrer la mesure"
        else -> buildList {
            if (fromAndroid) {
                add("estimation Android")
                s.etaMs?.let { add("app : ${Format.clock(now + it)}") }
            } else if (eta != null) {
                add("estimation de l'app (non validée)")
                val low = s.etaMinMs
                val high = s.etaMs
                if (low != null && high != null && high - low > 10 * 60_000L) {
                    add("entre ${Format.clock(now + low)} et ${Format.clock(now + high)}")
                }
                if (s.etaLearned) add("affinée par ${s.learnedSessions} session" + if (s.learnedSessions > 1) "s" else "")
            }
            if (s.paused) add("charge en pause" + if (s.tempC10 > 0) " (batterie à ${"%.1f".format(s.tempC10 / 10f)} °C)" else "")
            if (s.chargeLimit < 100) add("jusqu'à ta limite de ${s.chargeLimit} %")
        }.joinToString(" · ").ifEmpty { "Calcul en cours" }
    }
    Surface(
        color = cs.secondaryContainer,
        contentColor = cs.onSecondaryContainer,
        shape = ReadYouShape.card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Fin de charge estimée", style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer.copy(alpha = 0.75f))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                if (unit.isNotEmpty()) Text(" $unit", fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun GraphCard(s: ChargeState) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Puissance au fil de la session", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val samples = s.samples
            if (!s.charging || samples.size < 2) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (s.charging) "En attente de mesures…" else "La courbe apparaît pendant la charge",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                    )
                }
            } else {
                PowerChart(s, cs.primary, cs.tertiary, cs.surfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val st = MaterialTheme.typography.labelSmall
                    val t0 = samples.first().timeMs
                    val t1 = samples.last().timeMs
                    Text(Format.clock(t0), style = st, color = cs.onSurfaceVariant)
                    Text(Format.clock((t0 + t1) / 2), style = st, color = cs.onSurfaceVariant)
                    Text("maintenant", style = st, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PowerChart(s: ChargeState, primary: Color, tertiary: Color, grid: Color) {
    val samples = s.samples
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        val w = size.width
        val h = size.height
        val pad = 8.dp.toPx()
        val top = samples.maxOf { it.watts }
        val maxW = max(10f, max(s.peakWatts, top)) * 1.15f
        val t0 = samples.first().timeMs
        val span = max(1L, samples.last().timeMs - t0).toFloat()
        fun pt(x: Sample) = Offset((x.timeMs - t0) / span * w, h - pad - (x.watts / maxW) * (h - 2 * pad))

        for (i in 0..2) {
            val y = pad + (h - 2 * pad) * i / 2f
            drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        val stride = max(1, samples.size / 120)
        val pts = samples.filterIndexed { i, _ -> i % stride == 0 || i == samples.lastIndex }.map { pt(it) }
        val line = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val a = pts[i - 1]; val b = pts[i]; val cx = (a.x + b.x) / 2f
                cubicTo(cx, a.y, cx, b.y, b.x, b.y)
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(pts.last().x, h)
            lineTo(pts.first().x, h)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, primary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

        val peakSample = samples.maxBy { it.watts }
        drawCircle(tertiary, radius = 5.dp.toPx(), center = pt(peakSample))
        drawCircle(primary, radius = 6.dp.toPx(), center = pts.last())
    }
}
