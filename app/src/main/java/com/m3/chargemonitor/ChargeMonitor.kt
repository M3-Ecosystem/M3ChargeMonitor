package com.m3.chargemonitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Source unique des mesures. Appelée par le service pendant la charge,
 * et par l'écran quand le service ne tourne pas.
 * Enregistre chaque session dans l'historique au débranchement et apprend la courbe de charge.
 */
object ChargeMonitor {
    private const val WINDOW = 5
    private const val MAX_SAMPLES = 3600
    private const val MIN_SAMPLES_FOR_PEAK = 3
    private const val MIN_SAVE_MS = 60_000L
    private const val MIN_SAVE_SAMPLES = 20
    private const val CURVE_POINTS = 60

    private val _state = MutableStateFlow(ChargeState())
    val state: StateFlow<ChargeState> = _state.asStateFlow()

    @Volatile var serviceRunning = false

    private val currentWindow = ArrayDeque<Float>()
    private val voltageWindow = ArrayDeque<Int>()
    private val samples = ArrayList<Sample>()
    private var wasCharging = false
    private var peak = 0f
    private var peakTime = 0L
    private var sessionStart = 0L
    private var capacityEma = 0f

    // Suivi de la session pour l'historique et l'apprentissage
    private var startLevel = 0
    private var lastLevel = 0
    private var lastTime = 0L
    private var plugType = 0
    private var sessionLabel = ""
    private var sumW = 0.0
    private var countW = 0
    private val bucketSum = FloatArray(ChargeMath.BUCKETS)
    private val bucketCnt = IntArray(ChargeMath.BUCKETS)
    private var profile: FloatArray? = null
    private var profileSessions = 0

    @Synchronized
    fun sample(context: Context) {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return
        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val now = System.currentTimeMillis()

        if (!charging) {
            val ended = wasCharging
            if (ended) finishSession(context)
            wasCharging = false
            _state.value = ChargeState(charging = false, level = level)
            if (ended) ChargeWidget.update(context)
            return
        }

        val started = !wasCharging
        if (started) startSession(context, now, level, plugged)

        val rawCurrent = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = ChargeMath.normalizeCurrentMa(rawCurrent)
        currentWindow.addLast(currentMa); if (currentWindow.size > WINDOW) currentWindow.removeFirst()
        voltageWindow.addLast(voltageMv); if (voltageWindow.size > WINDOW) voltageWindow.removeFirst()
        val avgMa = currentWindow.average().toFloat()
        val avgMv = voltageWindow.average().toInt()
        val watts = ChargeMath.watts(avgMa, avgMv)

        samples.add(Sample(now, watts))
        if (samples.size > MAX_SAMPLES) samples.removeAt(0)
        if (samples.size >= MIN_SAMPLES_FOR_PEAK && watts > peak) { peak = watts; peakTime = now }

        // Statistiques de session et apprentissage par tranche de 5 %
        sumW += watts; countW++
        lastLevel = level; lastTime = now
        if (avgMa >= 50f) {
            val b = ChargeMath.bucketOf(level)
            bucketSum[b] += avgMa; bucketCnt[b]++
        }

        val capNow = ChargeMath.capacityMah(
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER), level
        )
        capacityEma = if (capacityEma == 0f) capNow else capacityEma * 0.9f + capNow * 0.1f
        val androidEta = bm.computeChargeTimeRemaining().takeIf { it > 0 }

        val learned = profile?.let { ChargeMath.etaFromProfile(level, capacityEma, avgMa, it) }
        val eta = learned ?: ChargeMath.etaMs(level, capacityEma, avgMa)

        _state.value = ChargeState(
            charging = true,
            level = level,
            watts = watts,
            peakWatts = peak,
            peakTimeMs = peakTime,
            speedPercentPerHour = ChargeMath.speedPercentPerHour(avgMa, capacityEma),
            speedMahPerMin = avgMa / 60f,
            capacityMah = capacityEma.toInt(),
            chargedMah = (capacityEma * level / 100f).toInt(),
            etaMs = eta,
            androidEtaMs = androidEta,
            etaLearned = learned != null,
            learnedSessions = if (learned != null) profileSessions else 0,
            samples = samples.toList(),
            sessionStartMs = sessionStart,
        )
        // --- DIAGNOSTIC TEMPORAIRE (à retirer avec Diagnostic.kt) ---
        if (Diagnostic.recording) {
            Diagnostic.record(
                context,
                DiagRow(
                    tMs = now,
                    screenOn = context.getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: false,
                    plugged = plugged,
                    status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1,
                    tempTenthsC = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1,
                    levelIntent = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1,
                    levelProp = level,
                    voltageMv = voltageMv,
                    currentNowRaw = rawCurrent,
                    currentAvgRaw = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE),
                    chargeCounterUah = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
                    energyCounterNwh = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER),
                    maxChargingCurrentUa = intent?.getIntExtra("max_charging_current", -1) ?: -1,
                    maxChargingVoltageUv = intent?.getIntExtra("max_charging_voltage", -1) ?: -1,
                    androidEtaMs = androidEta ?: -1L,
                    appCurrentMa = currentMa,
                    appSmoothedMa = avgMa,
                    appWatts = watts,
                    appPeakW = peak,
                    appCapacityMah = capacityEma,
                    appEtaMs = eta ?: -1L,
                    appEtaLearned = learned != null,
                    serviceRunning = serviceRunning,
                )
            )
        }
        // --- fin du bloc diagnostic ---
        if (started) ChargeWidget.update(context)
    }

    private fun startSession(context: Context, now: Long, level: Int, plugged: Int) {
        currentWindow.clear(); voltageWindow.clear(); samples.clear()
        peak = 0f; peakTime = 0L; sessionStart = now; capacityEma = 0f
        startLevel = level; lastLevel = level; lastTime = now; plugType = plugged
        sumW = 0.0; countW = 0
        bucketSum.fill(0f); bucketCnt.fill(0)
        sessionLabel = Prefs.label(context)
        val loaded = runCatching { SessionStore.get(context).profile(sessionLabel) }.getOrNull()
        profile = loaded?.first
        profileSessions = loaded?.second ?: 0
        wasCharging = true
    }

    private fun finishSession(context: Context) {
        val duration = lastTime - sessionStart
        if (duration < MIN_SAVE_MS || countW < MIN_SAVE_SAMPLES) return
        val buckets = List(ChargeMath.BUCKETS) { if (bucketCnt[it] >= 3) bucketSum[it] / bucketCnt[it] else 0f }
        val record = SessionRecord(
            startMs = sessionStart,
            endMs = lastTime,
            startLevel = startLevel,
            endLevel = lastLevel,
            peakW = peak,
            avgW = if (countW > 0) (sumW / countW).toFloat() else 0f,
            label = sessionLabel,
            plug = plugType,
            buckets = buckets,
            curve = downsample(samples.map { it.watts }, CURVE_POINTS),
        )
        runCatching { SessionStore.get(context).insert(record) }
    }

    private fun downsample(values: List<Float>, n: Int): List<Float> {
        if (values.size <= n) return values
        return List(n) { i -> values[(i.toLong() * (values.size - 1) / (n - 1)).toInt()] }
    }
}
