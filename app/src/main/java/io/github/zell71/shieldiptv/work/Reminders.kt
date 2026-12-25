package io.github.zell71.shieldiptv.work

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.zell71.shieldiptv.MainActivity
import io.github.zell71.shieldiptv.R
import io.github.zell71.shieldiptv.ShieldApp
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import kotlinx.coroutines.launch

/**
 * Wakes the app a couple of minutes before a show you asked to be reminded about. Inside the app a
 * banner offers to switch to the channel; outside it, a notification does, where the TV shows them.
 */
class ReminderScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun schedule(r: ReminderEntity) {
        val at = (r.start - LEAD_MS).coerceAtLeast(System.currentTimeMillis() + 1_000)
        if (r.start < System.currentTimeMillis()) return
        // Inexact is fine for a heads-up and needs no special alarm permission.
        alarms?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(r))
    }

    fun cancel(r: ReminderEntity) {
        alarms?.cancel(pending(r))
    }

    fun scheduleAll(list: List<ReminderEntity>) = list.forEach { schedule(it) }

    /** True once, the first time it matters: newer Androids show no notifications until you allow them. */
    fun shouldAskToNotify(): Boolean {
        if (canNotify(context) || prefs.getBoolean(ASKED, false)) return false
        prefs.edit().putBoolean(ASKED, true).apply()
        return true
    }

    private fun pending(r: ReminderEntity): PendingIntent =
        PendingIntent.getBroadcast(context, requestCode(r), intentFor(context, r), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val LEAD_MS = 2 * 60 * 1000L
        /** A reminder that Android delivers later than this after the show started is dropped. */
        const val LATE_MS = 5 * 60 * 1000L
        const val EXTRA_TITLE = "title"
        const val EXTRA_CHANNEL = "channel"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_KEY = "key"
        const val EXTRA_START = "start"
        const val CHANNEL_ID = "reminders"
        private const val ASKED = "asked_to_notify"

        fun requestCode(r: ReminderEntity) = "${r.sourceId}|${r.channelKey}|${r.start}".hashCode()

        fun intentFor(context: Context, r: ReminderEntity): Intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(EXTRA_TITLE, r.title)
            .putExtra(EXTRA_CHANNEL, r.channelName)
            .putExtra(EXTRA_SOURCE, r.sourceId)
            .putExtra(EXTRA_KEY, r.channelKey)
            .putExtra(EXTRA_START, r.start)

        fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? ShieldApp)?.container ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                ReminderNotifier(context) { source, key, start -> container.repository.hasReminder(source, key, start) }
                    .show(intent, System.currentTimeMillis())
            } finally {
                pending.finish()
            }
        }
    }
}

/** Shows a reminder, unless it was removed since the alarm was set or Android delivered it too late. */
class ReminderNotifier(
    private val context: Context,
    private val stillSet: suspend (sourceId: Long, channelKey: String, start: Long) -> Boolean,
) {
    suspend fun show(intent: Intent, now: Long) {
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: return
        val key = intent.getStringExtra(ReminderScheduler.EXTRA_KEY) ?: return
        val source = intent.getLongExtra(ReminderScheduler.EXTRA_SOURCE, -1)
        val start = intent.getLongExtra(ReminderScheduler.EXTRA_START, 0)
        if (!ReminderScheduler.canNotify(context)) return
        val timing = timing(start, now) ?: return
        // The show can be cancelled here, on another TV, or along with its whole playlist.
        if (!stillSet(source, key, start)) return
        val channel = intent.getStringExtra(ReminderScheduler.EXTRA_CHANNEL).orEmpty()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(ReminderScheduler.CHANNEL_ID, "Show reminders", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(if (channel.isBlank()) timing else "$timing on $channel")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify("$source|$key|$start".hashCode(), notification)
        } catch (e: SecurityException) {
            // Notifications were switched off since the check above. The banner in the app still works.
        }
    }

    companion object {
        /** "Starts in 2 minutes", or null when the show started too long ago to be worth a reminder. */
        fun timing(start: Long, now: Long): String? {
            if (now - start > ReminderScheduler.LATE_MS) return null
            val minutes = (start - now + 59_999) / 60_000
            return when {
                minutes > 1 -> "Starts in $minutes minutes"
                minutes == 1L -> "Starts in a minute"
                else -> "Has started"
            }
        }
    }
}
