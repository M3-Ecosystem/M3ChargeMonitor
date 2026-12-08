package com.m3.chargemonitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Service au premier plan : mesure et notification pendant la charge, s'arrête au débranchement. */
class ChargeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification(ChargeMonitor.state.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        ChargeMonitor.serviceRunning = true
        AutoStart.clearDetected(applicationContext)
        if (job == null) {
            job = scope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                while (isActive) {
                    ChargeMonitor.sample(applicationContext)
                    val s = ChargeMonitor.state.value
                    if (!s.charging) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        if (Prefs.autoStart(applicationContext)) AutoStart.schedule(applicationContext, reason = "charge terminée, reprogrammé")
                        stopSelf()
                        break
                    }
                    nm.notify(NOTIFICATION_ID, buildNotification(s))
                    ChargeWidget.update(applicationContext)
                    delay(2000)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ChargeMonitor.serviceRunning = false
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Charge en cours", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(s: ChargeState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (s.charging && s.watts > 0f) "${Format.watts(s.watts)} W · ${s.level} %" else "Mesure en cours…"
        val text = s.etaMs?.let { "Fin estimée à ${Format.clock(System.currentTimeMillis() + it)}" } ?: "Fin estimée : calcul…"
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "charge"
        const val NOTIFICATION_ID = 1
    }
}
