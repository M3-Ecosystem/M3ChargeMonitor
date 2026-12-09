package com.m3.chargemonitor

/*
 * MODE DIAGNOSTIC TEMPORAIRE : sert uniquement à vérifier la fiabilité des mesures.
 * POUR LE RETIRER : supprimer Diagnostic.kt et DiagnosticCard.kt, l'appel DiagnosticCard()
 * dans ChargeScreen.kt et le bloc « DIAGNOSTIC TEMPORAIRE » dans ChargeMonitor.kt.
 */

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagState(
    val recording: Boolean = false,
    val rows: Int = 0,
    val startedMs: Long = 0L,
)

/** Une ligne du CSV : valeurs brutes d'Android + valeurs calculées par l'app. */
class DiagRow(
    val tMs: Long,
    val screenOn: Boolean,
    val plugged: Int,
    val status: Int,
    val tempTenthsC: Int,
    val levelIntent: Int,
    val levelProp: Int,
    val voltageMv: Int,
    val currentNowRaw: Long,
    val currentAvgRaw: Long,
    val chargeCounterUah: Long,
    val energyCounterNwh: Long,
    val maxChargingCurrentUa: Int,
    val maxChargingVoltageUv: Int,
    val androidEtaMs: Long,
    val appCurrentMa: Float,
    val appSmoothedMa: Float,
    val appWatts: Float,
    val appPeakW: Float,
    val appCapacityMah: Float,
    val appEtaMs: Long,
    val appEtaLearned: Boolean,
    val serviceRunning: Boolean,
    val sampleValid: Boolean,
    val sampleUsed: Boolean,
    val rejectReason: String,
    val rejectedTotal: Int,
    val chargeType: Int,
    val hvCharger: Boolean,
    val chargerType: Int,
) {
    private fun f(v: Float) = String.format(Locale.US, "%.2f", v)
    private fun b(v: Boolean) = if (v) 1 else 0

    fun csv(): String = listOf(
        tMs, SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tMs)), b(screenOn), plugged, status, tempTenthsC,
        levelIntent, levelProp, voltageMv, currentNowRaw, currentAvgRaw, chargeCounterUah, energyCounterNwh,
        maxChargingCurrentUa, maxChargingVoltageUv, androidEtaMs,
        f(appCurrentMa), f(appSmoothedMa), f(appWatts), f(appPeakW), f(appCapacityMah), appEtaMs, b(appEtaLearned), b(serviceRunning),
        b(sampleValid), b(sampleUsed), rejectReason, rejectedTotal, chargeType, b(hvCharger), chargerType,
    ).joinToString(",")
}

object Diagnostic {
    private const val CSV_FILE = "diagnostic.csv"
    private const val PROBE_FILE = "sondage.txt"

    private val HEADER = listOf(
        "t_ms", "time", "screen_on", "plugged", "status", "temp_c10",
        "level_intent", "level_prop", "voltage_mv", "current_now_raw", "current_avg_raw", "charge_counter_uah", "energy_counter_nwh",
        "max_chg_current_ua", "max_chg_voltage_uv", "android_eta_ms",
        "app_current_ma", "app_current_smooth_ma", "app_watts", "app_peak_w", "app_capacity_mah", "app_eta_ms", "app_eta_learned", "service_running",
        "sample_valid", "sample_used", "reject_reason", "rejected_total", "charge_type", "hv_charger", "charger_type",
    ).joinToString(",")

    private val _state = MutableStateFlow(DiagState())
    val state: StateFlow<DiagState> = _state.asStateFlow()

    @Volatile var recording = false
        private set

    @Synchronized
    fun start(context: Context) {
        File(context.filesDir, CSV_FILE).writeText(HEADER + "\n")
        recording = true
        _state.value = DiagState(recording = true, rows = 0, startedMs = System.currentTimeMillis())
    }

    @Synchronized
    fun stop() {
        recording = false
        _state.value = _state.value.copy(recording = false)
    }

    @Synchronized
    fun record(context: Context, row: DiagRow) {
        if (!recording) return
        File(context.filesDir, CSV_FILE).appendText(row.csv() + "\n")
        _state.value = _state.value.copy(rows = _state.value.rows + 1)
    }

    /** Copie le CSV dans Téléchargements. Retourne un message pour l'utilisateur. */
    fun exportCsv(context: Context): String {
        val src = File(context.filesDir, CSV_FILE)
        if (!src.exists()) return "Aucun enregistrement à exporter : démarre d'abord l'enregistrement."
        val name = "m3cm-diagnostic-${stamp()}.csv"
        return saveToDownloads(context, name, "text/csv") { out -> src.inputStream().use { it.copyTo(out) } }
    }

    /** Sonde ce que le système laisse lire (propriétés de la batterie, extras, /sys/class/power_supply) et l'enregistre. */
    fun exportProbe(context: Context): String {
        val report = probeReport(context)
        File(context.filesDir, PROBE_FILE).writeText(report)
        val name = "m3cm-sondage-${stamp()}.txt"
        return saveToDownloads(context, name, "text/plain") { out -> out.write(report.toByteArray()) }
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    private fun saveToDownloads(context: Context, name: String, mime: String, write: (OutputStream) -> Unit): String {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return "Échec : impossible de créer le fichier."
            context.contentResolver.openOutputStream(uri)?.use { write(it) }
                ?: return "Échec : impossible d'écrire le fichier."
            "Enregistré dans Téléchargements : $name"
        } catch (e: Exception) {
            "Échec de l'enregistrement (${e.javaClass.simpleName})"
        }
    }

    @Suppress("DEPRECATION")
    private fun probeReport(context: Context): String {
        val sb = StringBuilder()
        sb.appendLine("# Sondage M3 Charge Monitor")
        sb.appendLine("Appareil : ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ${Build.DISPLAY}")
        sb.appendLine("Date : ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")

        sb.appendLine("\n## BatteryManager (API officielle)")
        val bm = context.getSystemService(BatteryManager::class.java)
        listOf(
            "CAPACITY" to BatteryManager.BATTERY_PROPERTY_CAPACITY,
            "CHARGE_COUNTER (µAh)" to BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER,
            "CURRENT_NOW" to BatteryManager.BATTERY_PROPERTY_CURRENT_NOW,
            "CURRENT_AVERAGE" to BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE,
            "ENERGY_COUNTER (nWh)" to BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER,
            "STATUS" to BatteryManager.BATTERY_PROPERTY_STATUS,
        ).forEach { (n, id) ->
            sb.appendLine("$n = ${runCatching { bm?.getLongProperty(id) }.getOrNull()}")
        }
        sb.appendLine("computeChargeTimeRemaining (ms) = ${runCatching { bm?.computeChargeTimeRemaining() }.getOrNull()}")

        sb.appendLine("\n## Extras de ACTION_BATTERY_CHANGED")
        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val extras = intent?.extras
        if (extras == null) sb.appendLine("(aucun)")
        else extras.keySet().sorted().forEach { k -> sb.appendLine("$k = ${extras.get(k)}") }

        sb.appendLine("\n## /sys/class/power_supply (ce que l'app a le droit de lire)")
        val supplies = File("/sys/class/power_supply").listFiles()?.sortedBy { it.name }
        if (supplies == null) {
            sb.appendLine("(dossier illisible)")
        } else {
            supplies.forEach { s ->
                sb.appendLine("\n[${s.name}]")
                s.listFiles()?.sortedBy { it.name }?.forEach { f ->
                    val v = if (!f.isFile) "(dossier)" else runCatching {
                        f.bufferedReader().use { it.readLine()?.take(120) ?: "(vide)" }
                    }.getOrElse { "illisible (${it.javaClass.simpleName})" }
                    sb.appendLine("${f.name} = $v")
                } ?: sb.appendLine("(contenu illisible)")
            }
        }
        return sb.toString()
    }
}
