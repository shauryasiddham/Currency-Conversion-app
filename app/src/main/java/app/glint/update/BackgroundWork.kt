package app.glint.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.glint.GlintApp
import app.glint.MainActivity
import app.glint.R
import app.glint.widget.RateWidget
import java.util.concurrent.TimeUnit

/** Refreshes exchange rates in the background whenever there is internet. */
class RatesWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as GlintApp).container
        val ok = c.rates.refresh()
        if (ok) RateWidget.refreshAll(applicationContext)
        return if (ok) Result.success() else Result.retry()
    }
}

/** Looks for a new Glint release and posts a notification if there is one. */
class UpdateCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as GlintApp).container
        if (!c.settings.current().autoUpdate) return Result.success()
        val info = c.updater.check() ?: return Result.success()
        if (info.versionCode <= c.settings.skippedVersion()) return Result.success()
        notify(info.versionName)
        return Result.success()
    }

    private fun notify(version: String) {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            applicationContext, 0,
            Intent(applicationContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_UPDATE, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            4301,
            NotificationCompat.Builder(applicationContext, "updates")
                .setSmallIcon(R.drawable.ic_stat_glint)
                .setContentTitle("Glint $version is ready")
                .setContentText("Tap to update — takes a few seconds.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}

object BackgroundWork {
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        wm.enqueueUniquePeriodicWork(
            "rates", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RatesWorker>(6, TimeUnit.HOURS).setConstraints(online).build()
        )
        wm.enqueueUniquePeriodicWork(
            "update-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS).setConstraints(online).build()
        )
    }
}
