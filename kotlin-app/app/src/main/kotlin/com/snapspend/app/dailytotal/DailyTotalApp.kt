package com.snapspend.app.dailytotal

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

fun getDailyTotalSettings(context: Context): DailyTotalScheduler.Settings = DailyTotalScheduler.read(context)

fun setDailyTotalSettings(
    context: Context,
    enabled: Boolean,
    hour: Int,
    minute: Int,
): DailyTotalScheduler.Settings {
    DailyTotalScheduler.write(context, DailyTotalScheduler.Settings(enabled, hour, minute))
    DailyTotalScheduler.schedule(context)
    return DailyTotalScheduler.read(context)
}

fun notificationsAllowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

fun exactAlarmsAllowed(context: Context): Boolean = DailyTotalScheduler.exactAllowed(context)

fun openNotificationSettings(context: Context) {
    val intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

suspend fun showDailyTotalNow(context: Context): DailyTotalNotifier.DayTotal =
    withContext(Dispatchers.IO) {
        DailyTotalNotifier.post(context, DailyTotalNotifier.isoDate(Calendar.getInstance()), test = true)
    }
