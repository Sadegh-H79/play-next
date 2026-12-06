package com.personal.shelf.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.personal.shelf.appContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Keeps the widgets' countdowns right without opening the app: an alarm just after midnight
 * redraws them (so "Tomorrow" becomes "Today"), and after a reboot or a clock/time zone change
 * the alarm and the daily release check are set up again (Android clears alarms on reboot).
 */
class WidgetRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        ReleaseCheckWorker.schedule(context)
        scheduleMidnight(context)
        // Redrawing reads the database, so it runs off the main thread; goAsync keeps the
        // receiver alive until it's done.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                context.appContainer.library.refreshWidget()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_MIDNIGHT = "com.personal.shelf.MIDNIGHT"

        /** Sets the alarm for one minute past the coming midnight (replacing any earlier one). */
        fun scheduleMidnight(context: Context) {
            val zone = ZoneId.systemDefault()
            val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).plusMinutes(1).toInstant().toEpochMilli()
            val intent = Intent(context, WidgetRefreshReceiver::class.java).setAction(ACTION_MIDNIGHT)
            val pending = PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Not exact (that needs a special permission), but it also fires while the phone is dozing;
            // Android may shift it by a few minutes.
            context.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
}

/**
 * Battery optimisation: Android holds back background work for apps you rarely open (and some
 * phones stop it entirely), which is why the widgets and reminders only caught up when Shelf was
 * opened. Exempting Shelf lets the daily check and the widget refresh run on time.
 */
object BatteryOptimization {

    fun isExempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Shows Android's "Let Play Next run in the background?" prompt. */
    @SuppressLint("BatteryLife") // A personal app, not for Play: asking directly is fine.
    fun request(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(intent) }
            .onFailure { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}
