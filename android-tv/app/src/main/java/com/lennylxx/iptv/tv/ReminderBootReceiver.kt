package com.lennylxx.iptv.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lennylxx.iptv.tv.core.database.IptvDataRepository
import com.lennylxx.iptv.tv.feature.reminders.ReminderScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reschedules all pending future program reminders after device reboot (`ACTION_BOOT_COMPLETED`).
 */
@AndroidEntryPoint
class ReminderBootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: IptvDataRepository

    @Inject
    lateinit var reminderScheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                repository.prunePastReminders(now)
                val reminders = repository.getReminders()
                for (rem in reminders) {
                    if (!rem.answered && rem.startMs > now) {
                        reminderScheduler.schedule(rem)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
