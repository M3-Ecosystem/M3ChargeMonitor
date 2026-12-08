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
 */
object ChargeMonitor {
    private const val WINDOW = 5
    private const val MAX_SAMPLES = 3600
    private const val MIN_SAMPLES_FOR_PEAK = 3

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

    @Synchronized
    fun sample(context: Context) {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return
        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val charging = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val now = System.currentTimeMillis()

        if (!charging) {
            wasCharging = false
            _state.value = ChargeState(charging = false, level = level)
            return
        }

        if (!wasCharging) { // nouveau branchement : on repart de zéro
            currentWindow.clear(); voltageWindow.clear(); samples.clear()
            peak = 0f; peakTime = 0L; sessionStart = now; capacityEma = 0f
            wasCharging = true
        }

        val currentMa = ChargeMath.normalizeCurrentMa(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        currentWindow.addLast(currentMa); if (currentWindow.size > WINDOW) currentWindow.removeFirst()
        voltageWindow.addLast(voltageMv); if (voltageWindow.size > WINDOW) voltageWindow.removeFirst()
        val avgMa = currentWindow.average().toFloat()
        val avgMv = voltageWindow.average().toInt()
        val watts = ChargeMath.watts(avgMa, avgMv)

        samples.add(Sample(now, watts))
        if (samples.size > MAX_SAMPLES) samples.removeAt(0)
        if (samples.size >= MIN_SAMPLES_FOR_PEAK && watts > peak) { peak = watts; peakTime = now }

        val capNow = ChargeMath.capacityMah(
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER), level
        )
        capacityEma = if (capacityEma == 0f) capNow else capacityEma * 0.9f + capNow * 0.1f
        val androidEta = bm.computeChargeTimeRemaining().takeIf { it > 0 }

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
            etaMs = ChargeMath.etaMs(level, capacityEma, avgMa),
            androidEtaMs = androidEta,
            samples = samples.toList(),
            sessionStartMs = sessionStart,
        )
    }
}
