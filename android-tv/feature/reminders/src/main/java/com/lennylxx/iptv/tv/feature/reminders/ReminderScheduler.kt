package com.lennylxx.iptv.tv.feature.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Reminder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

const val ACTION_REMINDER_ALARM = "com.lennylxx.iptv.tv.ACTION_REMINDER_ALARM"
const val EXTRA_REMINDER_CHANNEL_KEY = "reminder_channel_key"
const val EXTRA_REMINDER_CHANNEL_NAME = "reminder_channel_name"
const val EXTRA_REMINDER_TITLE = "reminder_title"
const val EXTRA_REMINDER_START_MS = "reminder_start_ms"
private const val REMINDER_CHANNEL_ID = "iptv_program_reminders"

/**
 * Schedules and cancels Android TV program reminders via [AlarmManager],
 * mirroring `src/services/reminder-service.ts`.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    fun schedule(reminder: Reminder) {
        val am = alarmManager ?: return
        val triggerAt = reminder.startMs
        if (triggerAt <= System.currentTimeMillis()) return

        val pendingIntent = buildPendingIntent(reminder.channelKey, reminder.startMs, reminder)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun cancel(channelKey: String, startMs: Long) {
        val am = alarmManager ?: return
        val pi = buildPendingIntent(channelKey, startMs, null)
        am.cancel(pi)
    }

    private fun buildPendingIntent(channelKey: String, startMs: Long, reminder: Reminder?): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER_ALARM
            putExtra(EXTRA_REMINDER_CHANNEL_KEY, channelKey)
            putExtra(EXTRA_REMINDER_START_MS, startMs)
            if (reminder != null) {
                putExtra(EXTRA_REMINDER_CHANNEL_NAME, reminder.channelName.take(AppConfig.Reminder.CHANNEL_MAX))
                putExtra(EXTRA_REMINDER_TITLE, reminder.title.take(AppConfig.Reminder.TITLE_MAX))
            }
        }
        val reqCode = (channelKey.hashCode() * 31) xor startMs.hashCode()
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REMINDER_ALARM) return
        val channelKey = intent.getStringExtra(EXTRA_REMINDER_CHANNEL_KEY) ?: return
        val startMs = intent.getLongExtra(EXTRA_REMINDER_START_MS, 0L)
        val channelName = intent.getStringExtra(EXTRA_REMINDER_CHANNEL_NAME).orEmpty()
        val title = intent.getStringExtra(EXTRA_REMINDER_TITLE).orEmpty()
        val uniqueNotifId = (channelKey.hashCode() * 31) xor startMs.hashCode()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                REMINDER_CHANNEL_ID,
                "Program Reminders",
                NotificationManager.IMPORTANCE_HIGH,
            )
            nm.createNotificationChannel(ch)
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_REMINDER_CHANNEL_KEY, channelKey)
            putExtra(EXTRA_REMINDER_TITLE, title)
            putExtra(EXTRA_REMINDER_START_MS, startMs)
        }

        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context,
                uniqueNotifId,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title.ifBlank { channelName })
            .setContentText(channelName)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        runCatching { nm.notify(uniqueNotifId, notification) }
    }
}
