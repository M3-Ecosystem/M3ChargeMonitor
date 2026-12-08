package com.m3.chargemonitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Démarrage automatique au branchement : un job Android ne s'exécute que lorsque le téléphone est en charge.
 * Il lance alors le service de mesure. Le service reprogramme le job à la fin de la charge.
 * Si Android refuse de lancer le service depuis l'arrière-plan, une notification propose de démarrer la mesure d'un geste.
 * Chaque étape est notée dans un journal affiché dans l'app.
 */
object AutoStart {
    private const val JOB_ID = 4201
    private const val DETECT_CHANNEL = "detect"
    private const val DETECT_ID = 2

    fun log(context: Context, message: String) {
        Prefs.setAutoLog(context, "${Format.clock(System.currentTimeMillis())} · $message")
    }

    fun schedule(context: Context, delayMs: Long = 0L, reason: String = "programmé") {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val builder = JobInfo.Builder(JOB_ID, ComponentName(context, ChargeJobService::class.java))
            .setRequiresCharging(true)
            .setPersisted(true)
        if (delayMs > 0) builder.setMinimumLatency(delayMs)
        scheduler.schedule(builder.build())
        log(context, "$reason (attend le prochain branchement)")
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        Prefs.setAutoLog(context, "")
    }

    /** À appeler à l'ouverture de l'app : (re)programme le job si l'option est activée. */
    fun ensureScheduled(context: Context) {
        if (!Prefs.autoStart(context)) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) == null) schedule(context, reason = "reprogrammé à l'ouverture")
    }

    /** Solution de repli : notification « Charge détectée », un toucher ouvre l'app et lance la mesure. */
    fun notifyDetected(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(DETECT_CHANNEL, "Charge détectée", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(
            DETECT_ID,
            Notification.Builder(context, DETECT_CHANNEL)
                .setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle("Charge détectée")
                .setContentText("Touche pour lancer la mesure")
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
        )
    }

    fun clearDetected(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(DETECT_ID)
    }
}

class ChargeJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!Prefs.autoStart(this)) return false
        try {
            ChargeMonitor.sample(this)
            when {
                !ChargeMonitor.state.value.charging -> AutoStart.log(this, "déclenché, mais pas en charge")
                ChargeMonitor.serviceRunning -> AutoStart.log(this, "déclenché, mesure déjà active")
                else -> {
                    startForegroundService(Intent(this, ChargeService::class.java))
                    AutoStart.log(this, "déclenché, mesure lancée")
                }
            }
        } catch (e: Exception) {
            AutoStart.log(this, "démarrage refusé par Android (${e.javaClass.simpleName})")
            AutoStart.notifyDetected(this)
            AutoStart.schedule(this, 15 * 60_000L, reason = "nouvel essai dans 15 min")
        }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
