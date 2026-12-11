package com.m3.chargemonitor

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("m3cm", Context.MODE_PRIVATE)

    /** Nom du chargeur + câble utilisé actuellement (ex. « Chargeur 25 W + câble blanc »). */
    fun label(c: Context): String = sp(c).getString("label", "") ?: ""
    fun setLabel(c: Context, v: String) = sp(c).edit().putString("label", v.trim()).apply()

    /** Dernier événement du démarrage automatique (pour comprendre ce qui se passe en arrière-plan). */
    fun autoLog(c: Context): String = sp(c).getString("auto_log", "") ?: ""
    fun setAutoLog(c: Context, v: String) = sp(c).edit().putString("auto_log", v).apply()

    /** Limite de charge choisie par l'utilisateur (ex. 95 %), apprise automatiquement ; 100 par défaut. */
    fun chargeLimit(c: Context): Int = sp(c).getInt("charge_limit", 100)
    fun setChargeLimit(c: Context, v: Int) = sp(c).edit().putInt("charge_limit", v.coerceIn(50, 100)).apply()

    /** Dernière capacité mesurée (mAh), utilisée à la place de 5 000 mAh quand le niveau est trop bas pour la calculer. */
    fun capacityMah(c: Context): Float = sp(c).getFloat("capacity_mah", ChargeMath.FALLBACK_CAPACITY_MAH)
    fun setCapacityMah(c: Context, v: Float) = sp(c).edit().putFloat("capacity_mah", v.coerceIn(2000f, 8000f)).apply()

    fun autoStart(c: Context): Boolean = sp(c).getBoolean("auto_start", false)
    fun setAutoStart(c: Context, v: Boolean) = sp(c).edit().putBoolean("auto_start", v).apply()
}
