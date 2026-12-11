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

    /**
     * Estimation à partir de ce que la batterie accepte à chaque niveau (profil appris) et du plafond du chargeur
     * (courant stable observé) : pour chaque tranche de 5 %, courant prévu = min(plafond, acceptation).
     * Une tranche inconnue en dessous du ralentissement est limitée par le seul plafond ; au-dessus, elle ralentit.
     */
    fun etaFromProfile(level: Int, capacityMah: Float, plateauMa: Float, profile: FloatArray, limit: Int = 100): Long? {
        if (level >= limit) return 0L
        if (plateauMa < 300f || capacityMah <= 0f) return null
        val kneeBucket = (TAPER_START * 100f / 5f).toInt()
        // L'acceptation ne remonte pas avec le niveau : un creux isolé (pause, chaleur) ne doit pas ralentir l'estimation.
        val monotone = FloatArray(BUCKETS)
        var run = 0f
        for (b in BUCKETS - 1 downTo 0) {
            run = maxOf(run, profile[b])
            monotone[b] = run
        }
        val cur = bucketOf(level)
        val lastBucket = (limit / 5).coerceIn(1, BUCKETS)
        var hours = 0f
        var last = plateauMa
        for (b in cur until lastBucket) {
            val known = monotone[b]
            val accept = when {
                known > 0f -> known
                b < kneeBucket -> Float.MAX_VALUE
                else -> last * 0.8f
            }
            val ma = minOf(accept, plateauMa).coerceAtLeast(150f)
            last = ma
            val fraction = if (b == cur) ((b + 1) * 5 - level) / 100f else 0.05f
            hours += capacityMah * fraction / ma
        }
        return (hours * 3_600_000f).toLong()
    }

    fun clampPositive(v: Float) = max(0f, v)
}
