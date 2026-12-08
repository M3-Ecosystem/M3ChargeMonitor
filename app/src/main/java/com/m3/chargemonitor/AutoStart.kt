package com.m3.chargemonitor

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
 * Android peut refuser le démarrage d'un service depuis l'arrière-plan : l'exemption d'optimisation de batterie aide.
 */
object AutoStart {
    private const val JOB_ID = 4201

    fun schedule(context: Context, delayMs: Long = 0L) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val builder = JobInfo.Builder(JOB_ID, ComponentName(context, ChargeJobService::class.java))
            .setRequiresCharging(true)
            .setPersisted(true)
        if (delayMs > 0) builder.setMinimumLatency(delayMs)
        scheduler.schedule(builder.build())
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }

    /** À appeler à l'ouverture de l'app : (re)programme le job si l'option est activée. */
    fun ensureScheduled(context: Context) {
        if (!Prefs.autoStart(context)) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) == null) schedule(context)
    }
}

class ChargeJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (Prefs.autoStart(this)) {
            try {
                ChargeMonitor.sample(this)
                if (ChargeMonitor.state.value.charging && !ChargeMonitor.serviceRunning) {
                    startForegroundService(Intent(this, ChargeService::class.java))
                }
            } catch (e: Exception) {
                // Démarrage refusé par Android : on réessaie plus tard.
                AutoStart.schedule(this, 15 * 60_000L)
            }
        }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
