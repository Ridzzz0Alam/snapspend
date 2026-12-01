package com.snapspend.dailytotal

import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.util.Calendar

/** JS side: `modules/daily-total/src/index.ts`. */
class DailyTotalModule : Module() {
  private val context
    get() = requireNotNull(appContext.reactContext) { "No React context" }

  private fun settingsMap(): Map<String, Any> {
    val s = DailyTotalScheduler.read(context)
    return mapOf(
      "enabled" to s.enabled,
      "hour" to s.hour,
      "minute" to s.minute,
      "nextAt" to DailyTotalScheduler.nextAt(context).toDouble(),
    )
  }

  override fun definition() = ModuleDefinition {
    Name("DailyTotal")

    Function("getSettings") { settingsMap() }

    /** Saves the switch and time and sets the alarm to match. */
    Function("setSettings") { enabled: Boolean, hour: Int, minute: Int ->
      DailyTotalScheduler.write(context, DailyTotalScheduler.Settings(enabled, hour, minute))
      DailyTotalScheduler.schedule(context)
      settingsMap()
    }

    /** Called at app start: makes sure the alarm is set (e.g. after a fresh install). */
    Function("ensureScheduled") {
      DailyTotalScheduler.schedule(context)
      settingsMap()
    }

    /** Posts today's notification now (Settings → Send a test now). */
    Function("showNow") {
      val day = DailyTotalNotifier.post(
        context,
        DailyTotalNotifier.isoDate(Calendar.getInstance()),
      )
      mapOf("count" to day.count, "total" to day.total.toDouble())
    }

    Function("notificationsAllowed") {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    Function("exactAlarmsAllowed") { DailyTotalScheduler.exactAllowed(context) }

    /** Opens Snap Spend's notification settings. */
    Function("openNotificationSettings") {
      val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
    }
  }
}
