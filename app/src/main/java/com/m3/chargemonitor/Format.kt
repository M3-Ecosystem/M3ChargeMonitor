package com.m3.chargemonitor

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    fun watts(v: Float): String = String.format(Locale.getDefault(), "%.1f", v)
    fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

    fun duration(ms: Long): String {
        val min = (ms / 60_000L).toInt()
        return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    }
}

fun Format.date(ms: Long): String =
    SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault()).format(Date(ms))

/** Type de branchement (EXTRA_PLUGGED d'Android). */
fun Format.plug(type: Int): String = when {
    type and 4 != 0 -> "sans fil"
    type and 2 != 0 -> "USB"
    type and 1 != 0 -> "secteur"
    else -> ""
}
