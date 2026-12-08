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

    fun autoStart(c: Context): Boolean = sp(c).getBoolean("auto_start", false)
    fun setAutoStart(c: Context, v: Boolean) = sp(c).edit().putBoolean("auto_start", v).apply()
}
