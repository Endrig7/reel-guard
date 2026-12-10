package com.reelguard.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.app.NotificationCompat

/**
 * Keeps the accessibility service alive.
 *  - Re-enables it by itself when WRITE_SECURE_SETTINGS was granted once over adb.
 *  - Otherwise shows a notification that opens Accessibility settings.
 */
object Watchdog {
    private const val JOB_ID = 4711
    private const val CHANNEL = "reelguard_alerts"
    private const val NOTIF_ID = 77

    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, WatchdogJobService::class.java))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build()
        )
    }

    private val serviceComponent = { ctx: Context -> ComponentName(ctx, ReelGuardService::class.java) }

    fun isServiceEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val me = serviceComponent(ctx)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun canSelfHeal(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Returns true when the service is (now) enabled. */
    fun check(ctx: Context): Boolean {
        if (!Prefs.get(ctx).getBoolean(Prefs.KEY_MASTER_ENABLED, true)) return true
        if (isServiceEnabled(ctx)) {
            cancelNotice(ctx)
            return true
        }
        if (canSelfHeal(ctx)) {
            try {
                val cur = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
                val id = serviceComponent(ctx).flattenToString()
                val next = if (cur.isBlank()) id else "$cur:$id"
                Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)
                Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                if (isServiceEnabled(ctx)) return true
            } catch (_: Throwable) {
            }
        }
        notifyOff(ctx)
        return false
    }

    fun notifyOff(ctx: Context) {
        if (!Prefs.get(ctx).getBoolean(Prefs.KEY_MASTER_ENABLED, true)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "ReelGuard alerts", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("ReelGuard is off")
            .setContentText("Tap to turn it back on in Accessibility settings.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (_: SecurityException) {}
    }

    fun cancelNotice(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
    }
}

class WatchdogJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Watchdog.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Watchdog.schedule(context)
        Watchdog.check(context)
    }
}
