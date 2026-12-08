package com.m3.chargemonitor

/** Un point de la courbe de puissance (watts lissés). */
data class Sample(val timeMs: Long, val watts: Float)

/** Tout ce que l'écran et la notification ont besoin d'afficher. */
data class ChargeState(
    val charging: Boolean = false,
    val level: Int = 0,
    val watts: Float = 0f,
    val peakWatts: Float = 0f,
    val peakTimeMs: Long = 0L,
    val speedPercentPerHour: Float = 0f,
    val speedMahPerMin: Float = 0f,
    val capacityMah: Int = 0,
    val chargedMah: Int = 0,
    /** Estimation de l'app (modèle en deux phases), en ms restantes. */
    val etaMs: Long? = null,
    /** Estimation d'Android (computeChargeTimeRemaining), en ms restantes. */
    val androidEtaMs: Long? = null,
    val samples: List<Sample> = emptyList(),
    val sessionStartMs: Long = 0L,
)
