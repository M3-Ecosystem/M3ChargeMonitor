package com.m3.chargemonitor

import kotlin.math.abs
import kotlin.math.max

/** Verdict sur une lecture du courant d'Android. */
enum class CurrentReading { VALID, PAUSED, SENTINEL, NEGATIVE, ZERO, MISSING_VOLTAGE }

/** Calculs purs, sans dépendance Android. */
object ChargeMath {
    /**
     * Une lecture n'est exploitable que si elle est positive (charge), non nulle et accompagnée d'une tension.
     * Un zéro exact pendant que le statut est « en charge » est un défaut de lecture du pilote, pas un arrêt réel.
     */
    fun classifyCurrent(raw: Long, voltageMv: Int, warmedUp: Boolean): CurrentReading = when {
        raw == Long.MIN_VALUE -> CurrentReading.SENTINEL
        voltageMv <= 0 -> CurrentReading.MISSING_VOLTAGE
        // Courant négatif après les premières secondes : la charge est réellement en pause (chaleur, source…).
        // Juste après le branchement, c'est un reste de la décharge précédente : on l'écarte.
        raw < 0L -> if (warmedUp) CurrentReading.PAUSED else CurrentReading.NEGATIVE
        raw == 0L -> CurrentReading.ZERO
        else -> CurrentReading.VALID
    }

    /** Capacité utilisée si Android ne donne pas le compteur de charge (Galaxy A16 : 5 000 mAh). */
    const val FALLBACK_CAPACITY_MAH = 5000f

    /** Niveau à partir duquel la charge ralentit (phase tension constante). Calé sur une charge de 18 à 94 % : ≈ 84 %. */
    const val TAPER_START = 0.84f

    /** Part du courant "rapide" conservée en moyenne entre 80 % et 100 %. À calibrer sur l'A16. */
    const val TAPER_FACTOR = 0.55f

    /** Part du courant observé conservée en moyenne pour finir la charge quand on est déjà au-delà de 80 %. */
    const val TAIL_FACTOR_ABOVE_KNEE = 0.80f

    /** Android renvoie CURRENT_NOW en µA ou en mA selon les appareils : on normalise en mA (valeur absolue). */
    fun normalizeCurrentMa(raw: Long): Float {
        if (raw <= 0L) return 0f // le sens du courant n'est jamais effacé : négatif ou nul = pas de charge
        val a = raw.toFloat()
        return if (a > 20_000f) a / 1000f else a
    }

    fun watts(currentMa: Float, voltageMv: Int): Float = currentMa / 1000f * (voltageMv / 1000f)

    fun speedPercentPerHour(currentMa: Float, capacityMah: Float): Float =
        if (capacityMah <= 0f) 0f else currentMa / capacityMah * 100f

    /** Estimation de la capacité totale à partir du compteur de charge (µAh) et du niveau. */
    fun capacityMah(chargeCounterUah: Long, level: Int, fallback: Float = FALLBACK_CAPACITY_MAH): Float {
        if (chargeCounterUah <= 0L || level < 10) return fallback
        return chargeCounterUah / 1000f / (level / 100f)
    }

    /** Temps restant estimé (ms), ou null si le courant est trop faible pour estimer. */
    fun etaMs(level: Int, capacityMah: Float, rateMa: Float, limit: Int = 100): Long? {
        if (level >= limit) return 0L
        if (rateMa < 100f || capacityMah <= 0f) return null
        val now = capacityMah * level / 100f
        val target = capacityMah * limit / 100f
        val knee = capacityMah * TAPER_START
        val hours = if (now < knee) {
            if (target <= knee) (target - now) / rateMa
            else (knee - now) / rateMa + (target - knee) / (rateMa * TAPER_FACTOR)
        } else {
            (target - now) / (rateMa * TAIL_FACTOR_ABOVE_KNEE)
        }
        return (hours * 3_600_000f).toLong()
    }

    /** Nombre de tranches de 5 % utilisées pour apprendre la courbe de charge. */
    const val BUCKETS = 20

    fun bucketOf(level: Int): Int = (level / 5).coerceIn(0, BUCKETS - 1)

    /** Niveau (%) à partir duquel on utilise les durées apprises par niveau (fin de charge). */
    const val TAIL_START = 80

    /** Rapport par défaut entre mAh intégrés et % gagnés en phase stable, par rapport à capacité/100 (mesuré : 1,03 à 1,13). */
    const val K_DEFAULT_PCT = 1.08f

    /**
     * Minutes passées à chaque niveau de 80 % à 99 %, mesurées sur deux charges complètes (power bank et Samsung 45 W).
     * Au-delà de 93 %, valeurs extrapolées (+15 % par niveau). Remplacées par la médiane des sessions apprises.
     */
    val DEFAULT_TAIL_MIN = floatArrayOf(
        1.52f, 1.41f, 1.45f, 1.59f, 1.69f, 1.76f, 1.79f, 2.01f, 2.10f, 2.12f,
        2.59f, 2.20f, 1.67f, 1.35f, 2.25f, 2.58f, 2.97f, 3.42f, 3.93f, 4.52f,
    )

    /**
     * Estimation en deux parties :
     * 1. phase stable (jusqu'à 80 %) : % restants × mAh par % (calibré sur la session) ÷ plafond du chargeur ;
     * 2. fin de charge : somme des minutes passées à chaque niveau (appris), car le pourcentage affiché avance
     *    plus vite que le courant ne l'explique quand la charge ralentit.
     * [elapsedAtLevelMin] : temps déjà passé au niveau actuel (négatif si inconnu).
     */
    fun etaHybrid(
        level: Int,
        plateauMa: Float,
        mahPerPercent: Float,
        limit: Int,
        tailMin: FloatArray,
        elapsedAtLevelMin: Float,
    ): Long? {
        if (level >= limit) return 0L
        if (plateauMa < 300f || mahPerPercent <= 0f) return null
        var minutes = 0f
        if (level < TAIL_START) {
            minutes += (minOf(limit, TAIL_START) - level) * mahPerPercent / plateauMa * 60f
        }
        for (l in maxOf(level, TAIL_START) until minOf(limit, 100)) {
            var d = tailMin[l - TAIL_START]
            if (l == level && elapsedAtLevelMin >= 0f) d = maxOf(0.2f * d, d - elapsedAtLevelMin)
            minutes += d
        }
        return (minutes * 60_000f).toLong()
    }

    fun clampPositive(v: Float) = max(0f, v)
}
