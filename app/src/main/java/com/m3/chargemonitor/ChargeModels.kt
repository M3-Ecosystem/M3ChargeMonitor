package com.m3.chargemonitor

/** Un point de la courbe de puissance (watts lissés). */
data class Sample(val timeMs: Long, val watts: Float)

/** Tout ce que l'écran, la notification et le widget ont besoin d'afficher. */
data class ChargeState(
    val charging: Boolean = false,
    /** Une source est branchée (même si la batterie ne charge pas : protection, batterie pleine…). */
    val plugged: Boolean = false,
    val full: Boolean = false,
    /** La charge est quasi arrêtée alors que le statut dit « en charge » (chaleur, source qui limite…). */
    val paused: Boolean = false,
    /** Limite de charge utilisée pour l'estimation (100 sauf limite apprise). */
    val chargeLimit: Int = 100,
    /** Le chargeur annonce une charge haute tension (charge rapide). */
    val fastCharge: Boolean = false,
    /** Température de la batterie rapportée par Android, en dixièmes de °C. */
    val tempC10: Int = 0,
    val level: Int = 0,
    val watts: Float = 0f,
    val peakWatts: Float = 0f,
    val peakTimeMs: Long = 0L,
    val speedPercentPerHour: Float = 0f,
    val speedMahPerMin: Float = 0f,
    val capacityMah: Int = 0,
    val chargedMah: Int = 0,
    /** Temps restant estimé par l'app (modèle appris ou modèle en deux phases), en ms. */
    val etaMs: Long? = null,
    /** Temps restant si le courant actuel reste constant (borne basse « sans ralentissement »). */
    val etaMinMs: Long? = null,
    /** Temps restant estimé par Android (computeChargeTimeRemaining), en ms. */
    val androidEtaMs: Long? = null,
    /** Vrai si l'estimation s'appuie sur les sessions précédentes. */
    val etaLearned: Boolean = false,
    val learnedSessions: Int = 0,
    val samples: List<Sample> = emptyList(),
    val sessionStartMs: Long = 0L,
) {
    /** L'estimation d'Android est affichée en principal tant que le modèle de l'app n'est pas validé sur des charges complètes. */
    val displayEtaMs: Long? get() = androidEtaMs ?: etaMs
    val displayEtaFromAndroid: Boolean get() = androidEtaMs != null
}

/** Une session de charge enregistrée dans l'historique. */
data class SessionRecord(
    val id: Long = 0L,
    val startMs: Long,
    val endMs: Long,
    val startLevel: Int,
    val endLevel: Int,
    val peakW: Float,
    val avgW: Float,
    val label: String,
    val plug: Int,
    /** Courant moyen (mA) par tranche de 5 % de batterie ; 0 si la tranche n'a pas été couverte. */
    val buckets: List<Float>,
    /** Courbe de puissance réduite (≈ 60 points, en watts). */
    val curve: List<Float>,
    /** Minutes passées à chaque niveau de 80 % à 99 % (0 si inconnu). */
    val tail: List<Float> = emptyList(),
) {
    val durationMs get() = endMs - startMs
}
