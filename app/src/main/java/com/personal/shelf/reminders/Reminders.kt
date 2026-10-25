package com.personal.shelf.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personal.shelf.MainActivity
import com.personal.shelf.R
import com.personal.shelf.appContainer
import com.personal.shelf.data.local.mediaType
import com.personal.shelf.data.local.statusValue
import com.personal.shelf.model.MediaType
import com.personal.shelf.model.Status
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Runs once a day: refreshes release dates / next episodes for saved items
 * and notifies when something you are waiting for comes out today.
 */
class ReleaseCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val library = container.library
        val today = LocalDate.now().toString()

        library.allOnce()
            .filter { it.statusValue != Status.DONE && it.mediaType != MediaType.BOOK }
            .forEach { item ->
                runCatching { container.media.releaseInfo(item.mediaType, item.sourceId) }
                    .getOrNull()
                    ?.let { library.updateRelease(item.id, it) }
            }

        library.allOnce()
            .filter { it.statusValue != Status.DONE }
            .forEach { item ->
                val message = when {
                    item.nextEpisodeDate?.take(10) == today ->
                        "New episode today" + (item.nextEpisodeLabel?.let { ": $it" } ?: "")
                    item.releaseDate?.take(10) == today -> when (item.mediaType) {
                        MediaType.SERIES -> "Premieres today"
                        MediaType.GAME -> "Out today — time to play"
                        else -> "Out today"
                    }
                    else -> null
                }
                if (message != null) {
                    val tag = "$today|$message"
                    if (item.notifiedFor != tag) {
                        Notifier.notify(applicationContext, item.id, item.title, message)
                        library.markNotified(item.id, tag)
                    }
                }
            }

        library.refreshWidget()
        // Have fresh "For you" picks ready for the next time Discover opens.
        container.recommender.refreshIfStale()
        container.cache.trim(maxAgeMillis = 30L * 24 * 3600 * 1000)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "release-check"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReleaseCheckWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

object Notifier {
    private const val CHANNEL_ID = "releases"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Release reminders", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "New releases and episodes from your list" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun notify(context: Context, itemId: String, title: String, text: String) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return

        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ITEM_ID, itemId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pending = PendingIntent.getActivity(
            context, itemId.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(itemId.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }
}
