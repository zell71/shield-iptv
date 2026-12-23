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
import io.github.zell71.shieldiptv.data.db.ReminderEntity

/**
 * Wakes the app a couple of minutes before a show you asked to be reminded about. Inside the app a
 * banner offers to switch to the channel; outside it, a notification does, where the TV shows them.
 */
class ReminderScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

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

    private fun pending(r: ReminderEntity): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(EXTRA_TITLE, r.title)
            .putExtra(EXTRA_CHANNEL, r.channelName)
        return PendingIntent.getBroadcast(context, requestCode(r), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val LEAD_MS = 2 * 60 * 1000L
        const val EXTRA_TITLE = "title"
        const val EXTRA_CHANNEL = "channel"
        const val CHANNEL_ID = "reminders"

        fun requestCode(r: ReminderEntity) = "${r.sourceId}|${r.channelKey}|${r.start}".hashCode()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: return
        val channel = intent.getStringExtra(ReminderScheduler.EXTRA_CHANNEL) ?: ""
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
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
            .setContentTitle("$title starts soon")
            .setContentText(if (channel.isBlank()) "Starting in about 2 minutes" else "On $channel in about 2 minutes")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(title.hashCode(), notification) }
    }
}
