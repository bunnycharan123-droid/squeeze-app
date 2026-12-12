package com.charan.squeeze

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Overnight squeeze: once a day, only while the phone is charging and the battery isn't low,
 * new camera photos/videos and WhatsApp/Telegram media are squeezed at the chosen level.
 * Originals still go to the backup (if backups are on), and one summary notification is shown.
 */
object AutoSqueeze {
    private const val WORK = "squeeze-auto"
    private const val CHANNEL = "auto"

    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) { wm.cancelUniqueWork(WORK); return }
        val prefs = context.getSharedPreferences("squeeze", Context.MODE_PRIVATE)
        // Only media from now on – the person squeezes older files by hand when they choose.
        if (prefs.getLong("auto_since", 0L) == 0L) prefs.edit().putLong("auto_since", System.currentTimeMillis() - 24 * 3600_000L).apply()
        val req = PeriodicWorkRequestBuilder<Worker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresCharging(true)
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Folders the overnight job looks at: camera, screenshots, and messaging-app media. */
    private fun watched(path: String): Boolean {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val rel = path.removePrefix(root).lowercase()
        return rel.startsWith("/dcim/") || rel.startsWith("/pictures/") || rel.startsWith("/movies/") ||
            rel.contains("/whatsapp/media/") || rel.contains("/telegram/")
    }

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val ctx = applicationContext
            if (!Environment.isExternalStorageManager()) return Result.success()
            val prefs = ctx.getSharedPreferences("squeeze", Context.MODE_PRIVATE)
            val settings = readSettings(prefs)
            if (!settings.auto) return Result.success()
            val since = prefs.getLong("auto_since", System.currentTimeMillis())
            val startedAt = System.currentTimeMillis()

            val files = Scanner(ctx).scanAll().values.flatten()
                .filter { it.modified >= since && watched(it.path) && it.saving(settings.quality, settings.heic) > 0 }
                .sortedByDescending { it.size }
            var saved = 0L
            var count = 0
            val engine = Engine(ctx, settings)
            for (f in files) {
                if (isStopped) break
                val out = engine.process(f.file)
                if (out.saved > 0) { saved += out.saved; count++ }
            }
            if (!isStopped) prefs.edit().putLong("auto_since", startedAt).apply()
            if (count > 0) notify(ctx, saved, count)
            return Result.success()
        }
    }

    private fun notify(ctx: Context, saved: Long, count: Int) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Overnight squeeze", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Squeeze freed ${formatSize(saved)} overnight")
            .setContentText("$count new photos and videos made smaller. Tap to compare.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(7, n) } catch (_: SecurityException) { }
    }
}
