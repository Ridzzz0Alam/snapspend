package com.snapspend.dailytotal

// The old app's class name on purpose: alarms already set by the old app name this receiver.

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.snapspend.app.dailytotal.DailyTotalNotifier
import com.snapspend.app.dailytotal.DailyTotalScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * The daily total alarm (D98): posts the notification, then sets tomorrow's alarm. Also sets the
 * alarm again after a reboot, an app update, or a clock / time zone change.
 */
class DailyTotalReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != DailyTotalScheduler.ACTION_FIRE) {
            DailyTotalScheduler.schedule(context)
            return
        }
        val target = DailyTotalScheduler.nextAt(context)
        val now = System.currentTimeMillis()
        if (target > 0 && now < target - DailyTotalScheduler.ON_TIME_MS) {
            // An early step on the way to the target (see DailyTotalScheduler): set the next one.
            DailyTotalScheduler.schedule(context)
            return
        }
        val app = context.applicationContext
        val day = dayOfAlarm(app)
        // Null when a test calls onReceive itself.
        val result: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                DailyTotalNotifier.post(app, day)
            } catch (_: Exception) {
                // Never crash in the background; tomorrow's alarm is still set below.
            } finally {
                DailyTotalScheduler.schedule(app, after = maxOf(now, target))
                result?.finish()
            }
        }
    }

    /**
     * The day the alarm was meant for. A late delivery just after midnight still reports the day
     * that ended, not the new (empty) one.
     */
    private fun dayOfAlarm(context: Context): String {
        val now = System.currentTimeMillis()
        val planned = DailyTotalScheduler.nextAt(context)
        val at = if (planned in (now - 6 * 3600_000L)..now) planned else now
        return DailyTotalNotifier.isoDate(Calendar.getInstance().apply { timeInMillis = at })
    }
}
