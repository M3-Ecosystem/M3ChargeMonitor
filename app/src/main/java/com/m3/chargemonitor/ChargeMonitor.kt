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
 *
 * Les lectures invalides (zéro, négatif, sentinelle, tension absente) n'entrent jamais dans le lissage,
 * le pic, l'estimation ni l'apprentissage : on garde la dernière valeur fiable.
 */
object ChargeMonitor {
    private const val WINDOW = 5
    private const val MAX_SAMPLES = 3600
    private const val MIN_SAMPLES_FOR_PEAK = 3
    private const val MIN_SAVE_MS = 60_000L
    private const val MIN_SAVE_SAMPLES = 20
    private const val CURVE_POINTS = 60

    /** Au-delà de ce nombre de lectures invalides d'affilée (≈ 20 s), une anomalie (hors sentinelle) est jugée réelle. */
    private const val MAX_HOLD_SAMPLES = 10

    /** Un statut « pas en charge » plus court que cela (source toujours branchée) n'interrompt pas la session. */
    private const val NOT_CHARGING_GRACE_MS = 30_000L

    /** Temps pendant lequel la batterie doit rester « branchée sans charger » à un niveau élevé pour y voir une limite choisie. */
    private const val LIMIT_CONFIRM_MS = 180_000L

    /** Nombre d'échantillons après le branchement avant de considérer un courant négatif comme une vraie pause. */
    private const val WARMUP_SAMPLES = 3

    /** Fenêtre du plafond du chargeur : 90 échantillons ≈ 3 minutes. */
    private const val PLATEAU_SAMPLES = 90

    /** Un courant inférieur à cette part du pic de la session est vu comme une pause, pas comme le plafond du chargeur. */
    private const val PLATEAU_FLOOR = 0.4f

    /** Nombre minimal de sessions pour utiliser le profil appris. */
    private const val MIN_PROFILE_SESSIONS = 2

    private val _state = MutableStateFlow(ChargeState())
    val state: StateFlow<ChargeState> = _state.asStateFlow()

    @Volatile var serviceRunning = false

    private val currentWindow = ArrayDeque<Float>()
    private val voltageWindow = ArrayDeque<Int>()
    private val samples = ArrayList<Sample>()
    private var wasCharging = false
    private var notChargingSince = 0L
    private var peak = 0f
    private var peakTime = 0L
    private var peakMa = 0f
    private var sessionStart = 0L
    private var capacityEma = 0f
    private var invalidStreak = 0
    private var rejectedTotal = 0
    private var sinceStart = 0
    private var limitSince = 0L
    private val plateauWindow = ArrayDeque<Float>()
    private var capacitySaved = false
    private var lowStreak = 0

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
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isPlugged = plugged != 0
        // « Branché » et « en charge » sont deux informations différentes : seul le statut CHARGING compte.
        val charging = isPlugged && status == BatteryManager.BATTERY_STATUS_CHARGING
        val full = isPlugged && status == BatteryManager.BATTERY_STATUS_FULL
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val now = System.currentTimeMillis()

        if (!charging) {
            if (wasCharging && isPlugged) {
                // Bascule brève du statut avec la source toujours branchée : on garde la session et l'état.
                if (notChargingSince == 0L) notChargingSince = now
                if (now - notChargingSince < NOT_CHARGING_GRACE_MS) return
            }
            notChargingSince = 0L
            val ended = wasCharging
            if (ended) finishSession(context)
            wasCharging = false
            learnLimit(context, isPlugged, full, level, now)
            _state.value = ChargeState(
                charging = false, plugged = isPlugged, full = full, level = level,
                chargeLimit = Prefs.chargeLimit(context),
            )
            if (ended) ChargeWidget.update(context)
            return
        }
        notChargingSince = 0L
        limitSince = 0L

        val started = !wasCharging
        if (started) startSession(context, now, level, plugged)

        // --- Validation de la lecture du courant ---
        val rawCurrent = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        sinceStart++
        val reading = ChargeMath.classifyCurrent(rawCurrent, voltageMv, warmedUp = sinceStart > WARMUP_SAMPLES)
        var accepted = reading == CurrentReading.VALID || reading == CurrentReading.PAUSED
        if (accepted) {
            invalidStreak = 0
        } else {
            invalidStreak++
            rejectedTotal++
            if (reading != CurrentReading.SENTINEL && invalidStreak > MAX_HOLD_SAMPLES) accepted = true
        }

        if (accepted) {
            currentWindow.addLast(ChargeMath.normalizeCurrentMa(rawCurrent)); if (currentWindow.size > WINDOW) currentWindow.removeFirst()
            voltageWindow.addLast(voltageMv); if (voltageWindow.size > WINDOW) voltageWindow.removeFirst()
        }
        val avgMa = if (currentWindow.isEmpty()) 0f else currentWindow.average().toFloat()
        val avgMv = if (voltageWindow.isEmpty()) voltageMv else voltageWindow.average().toInt()
        val watts = ChargeMath.watts(avgMa, avgMv)
        val paused = accepted && avgMa < 100f
        val screenOn = context.getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: false
        // Plafond du chargeur : courant stable observé (médiane sur ≈ 3 minutes), insensible aux creux brefs.
        if (accepted && avgMa >= 100f) {
            if (peakMa == 0f || avgMa >= PLATEAU_FLOOR * peakMa) {
                plateauWindow.addLast(avgMa); if (plateauWindow.size > PLATEAU_SAMPLES) plateauWindow.removeFirst()
                lowStreak = 0
            } else if (++lowStreak > PLATEAU_SAMPLES) {
                // Le courant reste bas depuis plus de 3 minutes : nouveau régime (autre chargeur), on se recale.
                plateauWindow.clear(); plateauWindow.addLast(avgMa); lowStreak = 0
            }
        }
        val plateau = if (plateauWindow.size >= 10) plateauWindow.sorted()[plateauWindow.size / 2] else avgMa

        lastLevel = level; lastTime = now
        if (accepted) {
            samples.add(Sample(now, watts))
            if (samples.size > MAX_SAMPLES) samples.removeAt(0)
            if (samples.size >= MIN_SAMPLES_FOR_PEAK) {
                if (watts > peak) { peak = watts; peakTime = now }
                if (avgMa > peakMa) peakMa = avgMa
            }
            // Statistiques de session et apprentissage par tranche de 5 %
            sumW += watts; countW++
            // On n'apprend ni pendant une pause ni écran allumé : ces courants ne reflètent pas ce que la batterie accepte.
            if (!screenOn && avgMa >= 300f) {
                val b = ChargeMath.bucketOf(level)
                bucketSum[b] += avgMa; bucketCnt[b]++
            }
        }

        val capNow = ChargeMath.capacityMah(
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER), level, Prefs.capacityMah(context)
        )
        capacityEma = if (capacityEma == 0f) capNow else capacityEma * 0.9f + capNow * 0.1f
        if (!capacitySaved && level >= 30 && capacityEma > 0f) {
            Prefs.setCapacityMah(context, capacityEma); capacitySaved = true
        }
        val androidEta = bm.computeChargeTimeRemaining().takeIf { it > 0 }

        // --- Estimation de fin : modèle appris (si assez de sessions) ou modèle générique ---
        val limit = Prefs.chargeLimit(context)
        val learned = if (profileSessions >= MIN_PROFILE_SESSIONS) {
            profile?.let { ChargeMath.etaFromProfile(level, capacityEma, plateau, it, limit) }
        } else null
        var eta = learned ?: ChargeMath.etaMs(level, capacityEma, avgMa, limit)
        val remainingMah = capacityEma * (limit - level).coerceAtLeast(0) / 100f
        // Borne physique : on ne peut pas finir plus vite qu'au courant maximal déjà observé pendant cette session.
        val floor = if (peakMa >= 100f && level < 100) (remainingMah / peakMa * 3_600_000f).toLong() else null
        if (eta != null && floor != null && eta < floor) eta = floor
        // Borne « sans ralentissement » : si le courant actuel restait constant.
        val etaMin = if (avgMa >= 100f && level < 100) {
            (remainingMah / avgMa * 3_600_000f).toLong().coerceAtMost(eta ?: Long.MAX_VALUE)
        } else null

        _state.value = ChargeState(
            charging = true,
            plugged = true,
            paused = paused,
            chargeLimit = limit,
            fastCharge = intent?.getBooleanExtra("hv_charger", false) ?: false,
            tempC10 = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0,
            level = level,
            watts = watts,
            peakWatts = peak,
            peakTimeMs = peakTime,
            speedPercentPerHour = ChargeMath.speedPercentPerHour(avgMa, capacityEma),
            speedMahPerMin = avgMa / 60f,
            capacityMah = capacityEma.toInt(),
            chargedMah = (capacityEma * level / 100f).toInt(),
            etaMs = eta,
            etaMinMs = etaMin,
            androidEtaMs = androidEta,
            etaLearned = learned != null,
            learnedSessions = if (learned != null) profileSessions else 0,
            samples = samples.toList(),
            sessionStartMs = sessionStart,
        )

        // --- DIAGNOSTIC TEMPORAIRE (à retirer avec Diagnostic.kt) ---
        if (Diagnostic.isRecording(context)) {
            Diagnostic.record(
                context,
                DiagRow(
                    tMs = now,
                    screenOn = screenOn,
                    plugged = plugged,
                    status = status,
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
                    appCurrentMa = ChargeMath.normalizeCurrentMa(rawCurrent),
                    appSmoothedMa = avgMa,
                    appWatts = watts,
                    appPeakW = peak,
                    appCapacityMah = capacityEma,
                    appEtaMs = eta ?: -1L,
                    appEtaLearned = learned != null,
                    serviceRunning = serviceRunning,
                    sampleValid = reading == CurrentReading.VALID || reading == CurrentReading.PAUSED,
                    sampleUsed = accepted,
                    rejectReason = reading.name.lowercase(),
                    rejectedTotal = rejectedTotal,
                    chargeType = intent?.getIntExtra("charge_type", -1) ?: -1,
                    hvCharger = intent?.getBooleanExtra("hv_charger", false) ?: false,
                    chargerType = intent?.getIntExtra("charger_type", -1) ?: -1,
                    protection = intent?.getIntExtra("protection", -1) ?: -1,
                    currentEvent = intent?.getIntExtra("current_event", -1) ?: -1,
                    miscEvent = intent?.getIntExtra("misc_event", -1) ?: -1,
                    powerSharing = intent?.getBooleanExtra("power_sharing", false) ?: false,
                    plateauMa = plateau,
                )
            )
        }
        // --- fin du bloc diagnostic ---
        if (started) ChargeWidget.update(context)
    }

    /**
     * Apprend la limite de charge choisie par l'utilisateur (ex. 95 %) : si la batterie reste branchée sans charger
     * pendant 3 minutes à un niveau élevé, ce niveau (arrondi à 5 %) devient la cible des estimations.
     */
    private fun learnLimit(context: Context, isPlugged: Boolean, full: Boolean, level: Int, now: Long) {
        if (isPlugged && full && level >= 99) {
            Prefs.setChargeLimit(context, 100); limitSince = 0L; return
        }
        if (isPlugged && level >= 80) {
            if (limitSince == 0L) limitSince = now
            else if (now - limitSince >= LIMIT_CONFIRM_MS) {
                Prefs.setChargeLimit(context, ((level + 4) / 5 * 5).coerceAtMost(100))
            }
        } else {
            limitSince = 0L
        }
    }

    private fun startSession(context: Context, now: Long, level: Int, plugged: Int) {
        sinceStart = 0
        capacitySaved = false
        lowStreak = 0
        plateauWindow.clear()
        currentWindow.clear(); voltageWindow.clear(); samples.clear()
        peak = 0f; peakTime = 0L; peakMa = 0f; sessionStart = now; capacityEma = 0f
        invalidStreak = 0; rejectedTotal = 0; notChargingSince = 0L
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
        if (capacityEma > 0f && lastLevel >= 30) Prefs.setCapacityMah(context, capacityEma)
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
