package com.snapspend.app.dailytotal

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.snapspend.dailytotal.DailyTotalReceiver
import java.util.Calendar

/**
 * When the daily total notification fires (D98). Settings live in SharedPreferences so the alarm
 * can be set again after a reboot or an update without starting the app.
 *
 * OxygenOS (the OnePlus) delivers even "exact" alarms inside a window of 75% of the time left,
 * capped at 1 hour, so one alarm set at 15:00 for 23:30 could arrive at 00:30. So the alarm is set
 * in steps: each wake-up is early enough that its worst-case window still ends by the target, and
 * on waking it sets the next, closer step. In the last 90 s the target itself is set (at most about
 * a minute late). That is a handful of tiny wake-ups a day.
 */
object DailyTotalScheduler {
    const val ACTION_FIRE = "com.snapspend.dailytotal.FIRE"
    private const val PREFS = "snapspend_daily_total"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_NEXT_AT = "nextAt"
    private const val MAX_WINDOW_MS = 3600_000L
    private const val FINAL_STEP_MS = 90_000L

    /** A wake-up this close to the target posts the notification. */
    const val ON_TIME_MS = 30_000L

    /** On by default at 23:30 (owner's request 2026-12-01). */
    data class Settings(
        val enabled: Boolean = true,
        val hour: Int = 23,
        val minute: Int = 30,
    )

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(context: Context): Settings {
        val p = prefs(context)
        return Settings(
            enabled = p.getBoolean(KEY_ENABLED, true),
            hour = p.getInt(KEY_HOUR, 23).coerceIn(0, 23),
            minute = p.getInt(KEY_MINUTE, 30).coerceIn(0, 59),
        )
    }

    fun write(
        context: Context,
        settings: Settings,
    ) {
        prefs(context)
            .edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putInt(KEY_HOUR, settings.hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, settings.minute.coerceIn(0, 59))
            .apply()
    }

    /** Epoch ms the next notification is due, or 0 when off. */
    fun nextAt(context: Context): Long = prefs(context).getLong(KEY_NEXT_AT, 0L)

    /** The next time `hour:minute` comes round, strictly after `now`. */
    fun nextTrigger(
        now: Calendar,
        hour: Int,
        minute: Int,
    ): Long {
        val at = now.clone() as Calendar
        at.set(Calendar.HOUR_OF_DAY, hour)
        at.set(Calendar.MINUTE, minute)
        at.set(Calendar.SECOND, 0)
        at.set(Calendar.MILLISECOND, 0)
        if (!at.after(now)) at.add(Calendar.DAY_OF_YEAR, 1)
        return at.timeInMillis
    }

    /**
     * When to wake up on the way to `target`, so that a window of 75% of the delay (max 1 h) still
     * ends by `target`.
     */
    fun wakeAt(
        now: Long,
        target: Long,
    ): Long {
        val left = target - now
        if (left <= FINAL_STEP_MS) return target
        val uncapped = now + (left / 1.75).toLong()
        val capped = target - MAX_WINDOW_MS
        return maxOf(uncapped, capped)
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyTotalReceiver::class.java).setAction(ACTION_FIRE)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun exactAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    /**
     * Sets (or clears) the one pending alarm from the saved settings. Safe to call any time. After a
     * notification was posted, pass `after` = its target so the same minute isn't chosen again.
     */
    fun schedule(
        context: Context,
        after: Long = 0L,
    ) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context)
        am.cancel(pi)
        val s = read(context)
        if (!s.enabled) {
            prefs(context).edit().putLong(KEY_NEXT_AT, 0L).apply()
            return
        }
        val nowCal = Calendar.getInstance()
        val now = nowCal.timeInMillis
        if (after >= now) nowCal.timeInMillis = after
        val target = nextTrigger(nowCal, s.hour, s.minute)
        val at = wakeAt(now, target)
        if (exactAllowed(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            // Without exact-alarm access Android may deliver it a few minutes late.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        prefs(context).edit().putLong(KEY_NEXT_AT, target).apply()
    }
}
