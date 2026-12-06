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
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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
import com.personal.shelf.model.countdown
import com.personal.shelf.model.parseDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Runs once a day: refreshes release dates / next episodes for saved items
 * and notifies when something you are waiting for comes out today.
 */
class ReleaseCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val library = container.library
        val now = LocalDate.now()
        val all = library.allOnce()

        // A few requests at a time instead of one by one: much quicker with a big library,
        // without hammering the APIs.
        all.filter { it.statusValue != Status.DONE }.forEachConcurrently { item ->
            runCatching { container.media.releaseInfo(item.mediaType, item.sourceId) }
                .getOrNull()
                ?.let { library.updateRelease(item.id, it) }
        }

        // Finished series you asked to follow: a newly announced episode brings them back to Watching.
        all.filter { it.statusValue == Status.DONE && it.followNewEpisodes && it.mediaType == MediaType.SERIES }
            .forEachConcurrently { item ->
                val info = runCatching { container.media.releaseInfo(MediaType.SERIES, item.sourceId) }.getOrNull()
                    ?: return@forEachConcurrently
                library.updateRelease(item.id, info)
                val next = parseDate(info.nextEpisodeDate)
                if (next == null || next.isBefore(now)) return@forEachConcurrently
                library.setStatus(item.id, Status.IN_PROGRESS)
                // Airing today gets the usual "New episode today" below instead.
                if (next != now) {
                    val label = info.nextEpisodeLabel?.let { " ($it)" }.orEmpty()
                    Notifier.notify(applicationContext, item.id, item.title, "New episode announced$label · ${countdown(next, now)}")
                    library.markNotified(item.id, "announced|${info.nextEpisodeDate}")
                }
            }

        // Android may skip or delay a day's run (battery saving, no network), so anything that came out
        // in the last few days and hasn't been announced yet is still announced, once.
        library.allOnce()
            .filter { it.statusValue != Status.DONE }
            .forEach { item ->
                val episode = parseDate(item.nextEpisodeDate)?.takeIf { it.isRecent(now) }
                val release = parseDate(item.releaseDate)?.takeIf { it.isRecent(now) }
                val (tag, message) = when {
                    episode != null -> "episode|$episode" to
                        (if (episode == now) "New episode today" else "New episode out") +
                        (item.nextEpisodeLabel?.let { ": $it" } ?: "")
                    release != null -> "release|$release" to when {
                        release != now -> "Out now"
                        item.mediaType == MediaType.SERIES -> "Premieres today"
                        item.mediaType == MediaType.GAME -> "Out today — time to play"
                        else -> "Out today"
                    }
                    else -> return@forEach
                }
                if (item.notifiedFor != tag) {
                    Notifier.notify(applicationContext, item.id, item.title, message)
                    library.markNotified(item.id, tag)
                }
            }

        library.refreshWidget()
        // Have fresh "For you" picks ready for the next time Discover opens.
        container.recommender.refreshIfStale()
        container.cache.trim(maxAgeMillis = 30L * 24 * 3600 * 1000)
        return Result.success()
    }

    companion object {
        /** The old schedule ran at whatever time the app was first installed; it's replaced by this one. */
        private const val OLD_WORK_NAME = "release-check"
        private const val WORK_NAME = "release-check-morning"
        private const val CHECK_NOW_NAME = "release-check-now"
        private const val CHECK_HOUR = 9

        private val networkConstraint =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Once a day, around [CHECK_HOUR] in the morning (Android picks the exact minute). */
        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(CHECK_HOUR, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val request = PeriodicWorkRequestBuilder<ReleaseCheckWorker>(1, TimeUnit.DAYS, 1, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .setConstraints(networkConstraint)
                .build()
            val work = WorkManager.getInstance(context)
            work.cancelUniqueWork(OLD_WORK_NAME)
            work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Runs the check right away (from the Library menu), as soon as there's a network. */
        fun checkNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReleaseCheckWorker>()
                .setConstraints(networkConstraint)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(CHECK_NOW_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/** Today or up to two days ago: recent enough to still announce if a daily check was missed. */
private fun LocalDate.isRecent(today: LocalDate) = !isAfter(today) && !isBefore(today.minusDays(2))

object Notifier {
    private const val CHANNEL_ID = "releases"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Release reminders", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "New releases and episodes from your list" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Whether Shelf may show notifications at all (the permission, and not switched off in Settings). */
    fun enabled(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(NotificationManager::class.java)
        val channelOn = manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled() && channelOn
    }

    /** A sample notification, to check that they get through. */
    fun test(context: Context) = notify(context, "test", "Play Next", "Notifications work. You'll hear about releases from your list.")

    fun notify(context: Context, itemId: String, title: String, text: String) {
        if (!enabled(context)) return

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

/** Runs [block] for every item, at most [parallel] at once, and returns when all are done. */
private suspend fun <T> List<T>.forEachConcurrently(parallel: Int = 4, block: suspend (T) -> Unit) = coroutineScope {
    val permits = Semaphore(parallel)
    forEach { item -> launch { permits.withPermit { block(item) } } }
}
