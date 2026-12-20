package com.m3.chargemonitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Service au premier plan.
 * - Sans démarrage automatique : mesure pendant la charge, s'arrête au débranchement.
 * - Avec démarrage automatique : reste en veille (notification minimale) et passe en mesure dès le branchement.
 */
class ChargeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var lastNotificationKey = ""

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Prefs.autoStart(context)) {
                AutoStart.log(
                    context,
                    if (intent.action == Intent.ACTION_POWER_CONNECTED) "branchement détecté, mesure lancée" else "débranché"
                )
            }
            wake.trySend(Unit)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(
            powerReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            },
            Context.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannels()
        val watch = Prefs.autoStart(this)
        startForeground(
            NOTIFICATION_ID,
            buildNotification(ChargeMonitor.state.value, watch),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        ChargeMonitor.serviceRunning = true
        if (watch) AutoStart.log(this, "veille active")
        if (job == null) {
            job = scope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                while (isActive) {
                    ChargeMonitor.sample(applicationContext)
                    val s = ChargeMonitor.state.value
                    val keepWatching = Prefs.autoStart(applicationContext)
                    if (!s.charging && !keepWatching) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                    val notification = buildNotification(s, keepWatching)
                    // Republier une notification que l'utilisateur a balayée la fait réapparaître : on ne le fait que si elle change.
                    val key = "${notification.channelId}|${notification.extras.getCharSequence(Notification.EXTRA_TITLE)}|" +
                        "${notification.extras.getCharSequence(Notification.EXTRA_TEXT)}"
                    if (key != lastNotificationKey) {
                        nm.notify(NOTIFICATION_ID, notification)
                        lastNotificationKey = key
                    }
                    ChargeWidget.update(applicationContext)
                    val waitMs = when {
                        s.charging -> CHARGING_MS
                        s.plugged -> PLUGGED_IDLE_MS // branché mais pas en charge : on surveille la reprise
                        else -> IDLE_MS
                    }
                    val woke = withTimeoutOrNull(waitMs) { wake.receive() } != null
                    if (woke) delay(700) // laisse Android mettre à jour l'état de la batterie
                }
            }
        }
        return if (watch) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        ChargeMonitor.serviceRunning = false
        runCatching { unregisterReceiver(powerReceiver) }
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_CHARGE, "Charge en cours", NotificationManager.IMPORTANCE_LOW))
        nm.deleteNotificationChannel("watch")        // anciens canaux de veille
        nm.deleteNotificationChannel("watch_hidden")
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WATCH, "Veille (en attente du chargeur)", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Android impose une notification tant que l'app surveille le branchement. " +
                    "Désactive cette catégorie pour la masquer : la surveillance continue, et la notification de charge s'affiche toujours."
            }
        )
    }

    private fun buildNotification(s: ChargeState, watch: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val title: String
        val text: String
        if (s.charging) {
            title = if (s.watts > 0f) "${Format.watts(s.watts)} W · ${s.level} %" else "Mesure en cours…"
            text = s.displayEtaMs?.let { "Fin estimée à ${Format.clock(System.currentTimeMillis() + it)}" } ?: "Fin estimée : calcul…"
        } else {
            // Textes fixes : la notification n'est republiée que si son contenu change, donc elle ne « revient » pas toute seule.
            title = when {
                s.full -> "Batterie pleine"
                s.plugged -> "Branché, pas en charge"
                else -> "En attente du chargeur"
            }
            text = when {
                s.full -> "Charge terminée"
                s.plugged -> "La batterie ne charge pas pour le moment"
                else -> if (watch) "Démarrage automatique actif" else "Surveillance de la charge"
            }
        }
        return Notification.Builder(this, if (s.charging) CHANNEL_CHARGE else CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    private companion object {
        const val CHANNEL_CHARGE = "charge"
        const val CHANNEL_WATCH = AutoStart.WATCH_CHANNEL
        const val NOTIFICATION_ID = 1
        const val CHARGING_MS = 2_000L
        const val IDLE_MS = 300_000L
        const val PLUGGED_IDLE_MS = 15_000L
    }
}
