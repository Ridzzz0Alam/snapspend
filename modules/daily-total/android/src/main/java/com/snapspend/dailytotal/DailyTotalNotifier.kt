package com.snapspend.dailytotal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * Builds and posts the daily total notification (D98), reading Snap Spend's own database directly
 * so it works while the app is closed.
 */
object DailyTotalNotifier {
  /**
   * The channel carries the ka-ching sound (`res/raw/snapspend_ka_ching.wav`, made by
   * `modules/daily-total/tools/make_tone.py`). Android fixes a channel's sound once it exists, so a
   * new sound needs a new id; old ids are deleted.
   */
  private const val CHANNEL_ID = "daily_total_ka_ching"
  private val OLD_CHANNEL_IDS = listOf("daily_total")
  private const val NOTIFICATION_ID = 2330

  /**
   * Same rule as `receiptTotal` in `src/lib/totals.ts` (D13): a scanned receipt counts its
   * computed total, a total-only or manual expense its printed total. Deleted rows don't count.
   */
  private const val DAY_TOTAL_SQL =
    "SELECT COUNT(*), COALESCE(SUM(CASE WHEN kind = 'scanned' THEN computed_total " +
      "ELSE printed_total END), 0) FROM receipts WHERE date = ? AND deleted_at IS NULL"

  /** Amounts in Wallet notifications: `HUF 958.00`, `1 799,00 Ft`, `€4.50`. */
  private val WALLET_AMOUNT = Regex("""(HUF|Ft|EUR|€|USD|\$|GBP|£)""", RegexOption.IGNORE_CASE)

  data class DayTotal(val count: Int, val total: Long)

  fun isoDate(c: Calendar): String = String.format(
    Locale.US,
    "%04d-%02d-%02d",
    c.get(Calendar.YEAR),
    c.get(Calendar.MONTH) + 1,
    c.get(Calendar.DAY_OF_MONTH),
  )

  /** `3540` → `3,540 Ft` (the app's amount format). */
  fun formatFt(total: Long): String = String.format(Locale.US, "%,d Ft", total)

  fun dayTotal(context: Context, iso: String): DayTotal {
    val file = File(context.filesDir, "SQLite/snapspend.db")
    if (!file.exists()) return DayTotal(0, 0)
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery(DAY_TOTAL_SQL, arrayOf(iso)).use { c ->
        return if (c.moveToFirst()) DayTotal(c.getInt(0), c.getLong(1)) else DayTotal(0, 0)
      }
    }
  }

  /**
   * Google Wallet payments of that day still waiting in the listener's queue: the app adds them
   * the next time it opens, so they aren't in the database (or the total) yet.
   */
  fun pendingWalletPayments(context: Context, iso: String): Int {
    val file = File(context.filesDir, "wallet_queue.jsonl")
    if (!file.exists()) return 0
    return file.readLines().count { line ->
      try {
        val o = JSONObject(line)
        val day = Calendar.getInstance().apply { timeInMillis = o.optLong("when") }
        isoDate(day) == iso && WALLET_AMOUNT.containsMatchIn(o.optString("text"))
      } catch (_: Exception) {
        false
      }
    }
  }

  private fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    OLD_CHANNEL_IDS.forEach { nm.deleteNotificationChannel(it) }
    if (nm.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(
      CHANNEL_ID,
      "Daily total",
      NotificationManager.IMPORTANCE_DEFAULT,
    )
    channel.description = "The day's total spending, once a day"
    channel.setSound(
      soundUri(context),
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build(),
    )
    nm.createNotificationChannel(channel)
  }

  private fun soundUri(context: Context): Uri = Uri.parse(
    "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.snapspend_ka_ching}",
  )

  /** Posts the notification for `iso`; returns the total it showed. */
  fun post(context: Context, iso: String): DayTotal {
    val day = dayTotal(context, iso)
    val pending = pendingWalletPayments(context, iso)
    ensureChannel(context)

    val title = "Today's total expense is ${formatFt(day.total)}"
    val text = when (pending) {
      0 -> null
      1 -> "1 Google Wallet payment isn't counted yet. Open Snap Spend to add it."
      else -> "$pending Google Wallet payments aren't counted yet. Open Snap Spend to add them."
    }

    // Tapping opens Home on that day (`app/(tabs)/index.tsx` reads `?day=`).
    val open = Intent(Intent.ACTION_VIEW, Uri.parse("snapspend:///?day=$iso"))
      .setPackage(context.packageName)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val tap = PendingIntent.getActivity(
      context,
      NOTIFICATION_ID,
      open,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val builder = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.snapspend_ic_receipt)
      .setColor(0xFF2F6FED.toInt())
      .setContentTitle(title)
      .setContentIntent(tap)
      .setAutoCancel(true)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setSound(soundUri(context)) // Android 7 (no channels); 8+ uses the channel's sound
    if (text != null) {
      builder.setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
    }

    val nm = NotificationManagerCompat.from(context)
    if (nm.areNotificationsEnabled()) {
      try {
        nm.notify(NOTIFICATION_ID, builder.build())
      } catch (_: SecurityException) {
        // Notification permission withdrawn (Android 13+).
      }
    }
    return day
  }
}
