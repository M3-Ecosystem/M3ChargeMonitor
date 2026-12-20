package com.m3.chargemonitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Démarrage automatique : un service de veille (ChargeService) reste actif avec une notification discrète
 * et détecte lui-même le branchement du chargeur. Les récepteurs du système et les jobs ne sont pas fiables
 * pour une app fermée sur Samsung ; un service au premier plan l'est.
 * Chaque étape est notée dans un journal affiché dans l'app.
 */
object AutoStart {
    /** Canal de la notification de veille : discret par défaut, l'utilisateur peut le désactiver depuis les réglages Android. */
    const val WATCH_CHANNEL = "watch_quiet"

    fun log(context: Context, message: String) {
        Prefs.setAutoLog(context, "${Format.clock(System.currentTimeMillis())} · $message")
    }

    fun startWatcher(context: Context) {
        context.startForegroundService(Intent(context, ChargeService::class.java))
    }

    fun stopWatcher(context: Context) {
        context.stopService(Intent(context, ChargeService::class.java))
        Prefs.setAutoLog(context, "")
    }
}

/** Relance la veille au démarrage du téléphone et après une mise à jour de l'app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs.autoStart(context)) return
        try {
            AutoStart.startWatcher(context)
            AutoStart.log(context, "veille relancée (${if (intent.action == Intent.ACTION_BOOT_COMPLETED) "démarrage du téléphone" else "mise à jour de l'app"})")
        } catch (e: Exception) {
            AutoStart.log(context, "relance refusée par Android (${e.javaClass.simpleName})")
        }
    }
}
