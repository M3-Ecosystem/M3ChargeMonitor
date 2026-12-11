package com.m3.chargemonitor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget d'écran d'accueil : puissance, niveau et fin de charge estimée. */
class ChargeWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        ChargeMonitor.sample(context)
        render(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun update(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ChargeWidget::class.java))
            if (ids.isNotEmpty()) render(context, mgr, ids)
        }

        private fun render(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val s = ChargeMonitor.state.value
            val now = System.currentTimeMillis()
            val v = RemoteViews(context.packageName, R.layout.widget_charge)
            val status = when {
                s.charging -> "En charge"
                s.full -> "Batterie pleine"
                s.plugged -> "Branché, pas en charge"
                else -> "Non branché"
            }
            v.setTextViewText(R.id.w_status, "$status · ${s.level} %")
            v.setTextViewText(R.id.w_power, if (s.charging) "${Format.watts(s.watts)} W" else "0,0 W")
            val sub = when {
                !s.charging -> if (s.plugged) "Aucune charge en cours" else "Branche un chargeur"
                s.displayEtaMs != null -> "Fin à ${Format.clock(now + s.displayEtaMs!!)} · pic ${Format.watts(s.peakWatts)} W"
                else -> "Pic ${Format.watts(s.peakWatts)} W"
            }
            v.setTextViewText(R.id.w_sub, sub)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.w_root, open)
            mgr.updateAppWidget(ids, v)
        }
    }
}
