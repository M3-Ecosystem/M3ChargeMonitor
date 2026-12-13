package com.m3.chargemonitor

/*
 * MODE DIAGNOSTIC TEMPORAIRE : sert uniquement à vérifier la fiabilité des mesures.
 * POUR LE RETIRER : supprimer Diagnostic.kt et DiagnosticCard.kt, l'appel DiagnosticCard()
 * dans ChargeScreen.kt et le bloc « DIAGNOSTIC TEMPORAIRE » dans ChargeMonitor.kt.
 */

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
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
import java.util.concurrent.Executors

data class DiagState(
    val recording: Boolean = false,
    val rows: Int = 0,
    val startedMs: Long = 0L,
    val file: String = "",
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
    val protection: Int,
    val currentEvent: Int,
    val miscEvent: Int,
    val powerSharing: Boolean,
    val plateauMa: Float,
    val mahPerPercent: Float,
) {
    private fun f(v: Float) = String.format(Locale.US, "%.2f", v)
    private fun b(v: Boolean) = if (v) 1 else 0

    fun csv(): String = listOf(
        tMs, SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tMs)), b(screenOn), plugged, status, tempTenthsC,
        levelIntent, levelProp, voltageMv, currentNowRaw, currentAvgRaw, chargeCounterUah, energyCounterNwh,
        maxChargingCurrentUa, maxChargingVoltageUv, androidEtaMs,
        f(appCurrentMa), f(appSmoothedMa), f(appWatts), f(appPeakW), f(appCapacityMah), appEtaMs, b(appEtaLearned), b(serviceRunning),
        b(sampleValid), b(sampleUsed), rejectReason, rejectedTotal, chargeType, b(hvCharger), chargerType,
        protection, currentEvent, miscEvent, b(powerSharing), f(plateauMa), f(mahPerPercent),
    ).joinToString(",")
}

/**
 * Enregistrements : un fichier par enregistrement (jamais écrasé), copie de sécurité dans Téléchargements
 * toutes les 5 minutes, export final automatique à l'arrêt. L'état d'enregistrement survit à un
 * redémarrage du processus (stocké dans les préférences).
 */
object Diagnostic {
    private const val PREFS = "m3cm_diag"
    private const val BACKUP_EVERY_MS = 5 * 60_000L
    private const val KEEP_FILES = 5

    private val HEADER = listOf(
        "t_ms", "time", "screen_on", "plugged", "status", "temp_c10",
        "level_intent", "level_prop", "voltage_mv", "current_now_raw", "current_avg_raw", "charge_counter_uah", "energy_counter_nwh",
        "max_chg_current_ua", "max_chg_voltage_uv", "android_eta_ms",
        "app_current_ma", "app_current_smooth_ma", "app_watts", "app_peak_w", "app_capacity_mah", "app_eta_ms", "app_eta_learned", "service_running",
        "sample_valid", "sample_used", "reject_reason", "rejected_total", "charge_type", "hv_charger", "charger_type",
        "protection", "current_event", "misc_event", "power_sharing", "plateau_ma", "mah_per_pct",
    ).joinToString(",")

    private val _state = MutableStateFlow(DiagState())
    val state: StateFlow<DiagState> = _state.asStateFlow()

    private val io = Executors.newSingleThreadExecutor()

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private fun currentFile(c: Context): File? =
        sp(c).getString("file", "").orEmpty().takeIf { it.isNotEmpty() }?.let { File(c.filesDir, it) }

    private fun latestFile(c: Context): File? =
        c.filesDir.listFiles { f -> f.name.startsWith("diagnostic-") && f.name.endsWith(".csv") }?.maxByOrNull { it.lastModified() }

    fun isRecording(c: Context): Boolean = sp(c).getString("file", "").orEmpty().isNotEmpty()

    /** Resynchronise l'écran avec l'état réel (par exemple après un redémarrage du processus). */
    @Synchronized
    fun refresh(context: Context) {
        val f = currentFile(context)
        if (f == null || !f.exists()) {
            if (f != null) sp(context).edit().remove("file").apply()
            _state.value = DiagState()
            return
        }
        val rows = (f.useLines { it.count() } - 1).coerceAtLeast(0)
        _state.value = DiagState(true, rows, sp(context).getLong("started", 0L), f.name)
    }

    @Synchronized
    fun start(context: Context) {
        val name = "diagnostic-${stamp()}.csv"
        File(context.filesDir, name).writeText(HEADER + "\n")
        sp(context).edit().putString("file", name).putLong("started", System.currentTimeMillis()).putLong("last_backup", 0L).apply()
        // On garde les derniers enregistrements : jamais d'écrasement.
        context.filesDir.listFiles { f -> f.name.startsWith("diagnostic-") && f.name.endsWith(".csv") }
            ?.sortedByDescending { it.lastModified() }?.drop(KEEP_FILES)?.forEach { it.delete() }
        _state.value = DiagState(true, 0, System.currentTimeMillis(), name)
    }

    /** Arrête l'enregistrement et exporte tout de suite le CSV dans Téléchargements. */
    @Synchronized
    fun stop(context: Context): String {
        val f = currentFile(context)
        sp(context).edit().remove("file").apply()
        _state.value = _state.value.copy(recording = false)
        if (f == null || !f.exists()) return "Aucun enregistrement en cours."
        return "Enregistrement arrêté. " + exportFile(context, f)
    }

    @Synchronized
    fun record(context: Context, row: DiagRow) {
        val f = currentFile(context) ?: return
        f.appendText(row.csv() + "\n")
        _state.value = _state.value.copy(recording = true, rows = _state.value.rows + 1, file = f.name)
        val now = System.currentTimeMillis()
        if (now - sp(context).getLong("last_backup", 0L) >= BACKUP_EVERY_MS) {
            sp(context).edit().putLong("last_backup", now).apply()
            io.execute { runCatching { exportFile(context, f) } }
        }
    }

    /** Exporte le dernier enregistrement (en cours ou terminé) dans Téléchargements. */
    fun exportCsv(context: Context): String {
        val f = currentFile(context) ?: latestFile(context)
            ?: return "Aucun enregistrement à exporter : démarre d'abord l'enregistrement."
        return exportFile(context, f)
    }

    /** Même nom de fichier à chaque export du même enregistrement : la copie de sécurité est remplacée, pas dupliquée. */
    private fun exportFile(context: Context, f: File): String {
        val name = "m3cm-" + f.name.replace("diagnostic-", "diagnostic-")
        return upsertDownload(context, name, "text/csv") { out -> f.inputStream().use { it.copyTo(out) } }
    }

    /** Sonde ce que le système laisse lire (propriétés de la batterie, extras, /sys/class/power_supply) et l'enregistre. */
    fun exportProbe(context: Context): String {
        val report = probeReport(context)
        val name = "m3cm-sondage-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.txt"
        return upsertDownload(context, name, "text/plain") { out -> out.write(report.toByteArray()) }
    }

    private fun upsertDownload(context: Context, name: String, mime: String, write: (OutputStream) -> Unit): String {
        return try {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val existing: Uri? = resolver.query(
                collection, arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf(name, Environment.DIRECTORY_DOWNLOADS + "%"), null
            )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null }
            val uri = existing ?: resolver.insert(
                collection,
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
            ) ?: return "Échec : impossible de créer le fichier."
            resolver.openOutputStream(uri, "wt")?.use { write(it) }
                ?: return "Échec : impossible d'écrire le fichier."
            "Enregistré dans Téléchargements : $name"
        } catch (e: Exception) {
            "Échec de l'enregistrement dans Téléchargements (${e.javaClass.simpleName}). Le fichier reste dans l'app : réessaie « Exporter »."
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

        sb.appendLine("\n## Réglages système liés à la batterie (Settings.Global / System / Secure)")
        val keywords = listOf("protect", "batter", "charg", "limit", "adaptive")
        listOf(
            "global" to android.provider.Settings.Global.CONTENT_URI,
            "system" to android.provider.Settings.System.CONTENT_URI,
            "secure" to android.provider.Settings.Secure.CONTENT_URI,
        ).forEach { (label, uri) ->
            runCatching {
                context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val n = c.getString(0) ?: continue
                        if (keywords.any { n.contains(it, ignoreCase = true) }) sb.appendLine("$label/$n = ${c.getString(1)}")
                    }
                }
            }.onFailure { sb.appendLine("$label : illisible (${it.javaClass.simpleName})") }
        }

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
