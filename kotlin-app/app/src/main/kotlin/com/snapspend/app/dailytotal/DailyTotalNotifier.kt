package com.snapspend.app.dailytotal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.snapspend.app.R
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceExpense
import com.snapspend.core.balance.FIRST_DEFAULT_CARD
import com.snapspend.core.balance.MainBalance
import com.snapspend.core.balance.SavedCard
import com.snapspend.core.balance.balanceCards
import com.snapspend.core.balance.balanceKindOf
import com.snapspend.core.balance.computeCardBalances
import com.snapspend.core.balance.latestSet
import com.snapspend.core.balance.mainBalance
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMoney
import com.snapspend.core.totals.otherTotalsText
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
     * The channel carries the cash register "bell and coins" (`res/raw/snapspend_cash_coins.wav`,
     * made by `scripts/make-tone.py`, D127). Android fixes a channel's sound once it exists, so a
     * new sound needs a new id; old ids are deleted. `daily_total_ka_ching` was made by the old app
     * and points at a resource number the Kotlin build doesn't have, so it was silent (D126).
     */
    internal const val CHANNEL_ID = "daily_total_coins"
    internal val OLD_CHANNEL_IDS = listOf("daily_total", "daily_total_ka_ching", "daily_total_sound")
    private const val NOTIFICATION_ID = 2330

    /**
     * Same rule as `receiptTotal` in `src/lib/totals.ts` (D13): a scanned receipt counts its
     * computed total, a total-only or manual expense its printed total. Deleted rows don't count,
     * and neither do transfers (D113): they lower the balance but aren't spending. Only HUF
     * expenses count (D117); EUR / USD ones are kept apart.
     */
    private const val DAY_TOTAL_SQL =
        "SELECT COUNT(*), COALESCE(SUM(CASE WHEN kind = 'scanned' THEN computed_total " +
            "ELSE printed_total END), 0) FROM receipts WHERE date = ? AND deleted_at IS NULL " +
            "AND kind <> 'transfer'"

    /**
     * `AND currency = 'HUF'` once the app has added the column (migration 0010, D117). Until the app
     * is opened after an update the column may be missing, and then every expense is HUF anyway.
     */
    private fun hufOnly(db: SQLiteDatabase): String =
        db.rawQuery("PRAGMA table_info(receipts)", null).use { c ->
            while (c.moveToNext()) if (c.getString(1) == "currency") return " AND currency = 'HUF'"
            ""
        }

    /** Amounts in Wallet notifications: `HUF 958.00`, `1 799,00 Ft`, `€4.50`. */
    private val WALLET_AMOUNT = Regex("""(HUF|Ft|EUR|€|USD|\$|GBP|£)""", RegexOption.IGNORE_CASE)

    data class DayTotal(
        val count: Int,
        val total: Long,
    )

    fun isoDate(c: Calendar): String =
        String.format(
            Locale.US,
            "%04d-%02d-%02d",
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
        )

    /** `3540` → `3,540 Ft` (the app's amount format). */
    fun formatFt(total: Long): String = String.format(Locale.US, "%,d Ft", total)

    private fun openDb(context: Context): SQLiteDatabase? {
        val file = context.getDatabasePath("snapspend-room.db")
        if (!file.exists()) return null
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    }

    fun dayTotal(
        context: Context,
        iso: String,
    ): DayTotal {
        val db = openDb(context) ?: return DayTotal(0, 0)
        db.use {
            it.rawQuery(DAY_TOTAL_SQL + hufOnly(it), arrayOf(iso)).use { c ->
                return if (c.moveToFirst()) DayTotal(c.getInt(0), c.getLong(1)) else DayTotal(0, 0)
            }
        }
    }

    /** Text of a column that an older database may not have yet, or null. */
    private fun Cursor.textOrNull(name: String): String? {
        val index = getColumnIndex(name)
        return if (index < 0 || isNull(index)) null else getString(index)
    }

    /** The owner's own cards (D134); none in a database from before them. */
    private fun savedCards(db: SQLiteDatabase): List<SavedCard> {
        val exists =
            db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'cards'", null).use { it.moveToFirst() }
        if (!exists) return emptyList()
        return db.rawQuery("SELECT id, name, color, numbers, removed_at, created_at FROM cards", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        SavedCard(
                            id = c.getString(0),
                            name = c.textOrNull("name"),
                            color = c.textOrNull("color"),
                            numbers = c.textOrNull("numbers"),
                            removedAt = if (c.isNull(4)) null else c.getLong(4),
                            createdAt = c.getLong(5),
                        ),
                    )
                }
            }
        }
    }

    /**
     * The main balance (D105), all cards together (D142), with the app's own rules
     * (`computeCardBalances`). Null when it was never set. A database the updated app hasn't opened
     * yet has no card columns; then everything is Erste's, as it was.
     */
    fun mainBalance(context: Context): MainBalance? {
        val db = openDb(context) ?: return null
        db.use {
            val entries =
                it.rawQuery("SELECT * FROM balance_entries WHERE deleted_at IS NULL ORDER BY at DESC, created_at DESC", null).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                BalanceEntry(
                                    id = c.textOrNull("id") ?: "",
                                    kind = balanceKindOf(c.textOrNull("kind")),
                                    amount = c.getLong(c.getColumnIndexOrThrow("amount")),
                                    note = null,
                                    at = c.getLong(c.getColumnIndexOrThrow("at")),
                                    deletedAt = null,
                                    card = c.textOrNull("card") ?: FIRST_DEFAULT_CARD,
                                    currency = currencyOf(c.textOrNull("currency")),
                                ),
                            )
                        }
                    }
                }
            val cards = balanceCards(savedCards(it))
            // From the day the first of the cards got its balance; each one counts from its own moment.
            val since = entries.groupBy { e -> e.card }.mapNotNull { (_, own) -> latestSet(own)?.at }.minOrNull() ?: return null
            val day = isoDate(Calendar.getInstance().apply { timeInMillis = since })
            val expenses =
                it
                    .rawQuery(
                        "SELECT *, CASE WHEN kind = 'scanned' THEN computed_total ELSE printed_total END " +
                            "AS counted FROM receipts WHERE deleted_at IS NULL AND date >= ?",
                        arrayOf(day),
                    ).use { c ->
                        buildList {
                            while (c.moveToNext()) {
                                add(
                                    BalanceExpense(
                                        date = c.textOrNull("date") ?: "",
                                        time = c.textOrNull("time"),
                                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                                        total = c.getLong(c.getColumnIndexOrThrow("counted")),
                                        cardLast4 = c.textOrNull("card_last4"),
                                        currency = currencyOf(c.textOrNull("currency")),
                                        transfer = c.textOrNull("kind") == "transfer",
                                    ),
                                )
                            }
                        }
                    }
            return mainBalance(computeCardBalances(entries, expenses, cards))
        }
    }

    /**
     * Passes whose last valid day is `iso` (D113), by name, for the reminder the evening before.
     * Empty if the database predates passes.
     */
    fun passesEnding(
        context: Context,
        iso: String,
    ): List<String> {
        val db = openDb(context) ?: return emptyList()
        return try {
            db.use {
                it
                    .rawQuery(
                        "SELECT DISTINCT store FROM receipts WHERE deleted_at IS NULL AND valid_until = ? " +
                            "ORDER BY store",
                        arrayOf(iso),
                    ).use { c ->
                        val names = mutableListOf<String>()
                        while (c.moveToNext()) names.add(c.getString(0))
                        names
                    }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Local midnight of an ISO date. */
    private fun isoMillis(iso: String): Long {
        val d = iso.split("-").map { p -> p.toInt() }
        return Calendar
            .getInstance()
            .apply {
                set(d[0], d[1] - 1, d[2], 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }

    /**
     * Google Wallet payments of that day still waiting in the listener's queue: the app adds them
     * the next time it opens, so they aren't in the database (or the total) yet.
     */
    fun pendingWalletPayments(
        context: Context,
        iso: String,
    ): Int {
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

    internal fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        OLD_CHANNEL_IDS.forEach { nm.deleteNotificationChannel(it) }
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                "Daily total",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        channel.description = "The day's total spending, once a day"
        channel.setSound(
            soundUri(context),
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        nm.createNotificationChannel(channel)
    }

    /**
     * By name, not by `R.raw` number: the number changes between builds, and a channel keeps the
     * URI it was made with (D126).
     */
    internal fun soundUri(context: Context): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/snapspend_cash_coins")

    private fun balanceLine(b: MainBalance): String {
        val text = if (b.currency == Currency.HUF) formatFt(b.total) else formatMoney(b.total, b.currency)
        val others = if (b.others.isEmpty()) "" else " + ${otherTotalsText(b.others)}"
        return "Your current balance is $text$others"
    }

    /** Posts the notification for `iso`; returns the total it showed. */
    fun post(
        context: Context,
        iso: String,
    ): DayTotal {
        val day = dayTotal(context, iso)
        val pending = pendingWalletPayments(context, iso)
        ensureChannel(context)

        val title = "Today's total expense is ${formatFt(day.total)}"
        val balance =
            try {
                mainBalance(context)
            } catch (_: Exception) {
                null // e.g. the app hasn't run the balance migration yet
            }
        val walletNote =
            when (pending) {
                0 -> null
                1 -> "1 Google Wallet payment isn't counted yet. Open Snap Spend to add it."
                else -> "$pending Google Wallet payments aren't counted yet. Open Snap Spend to add them."
            }
        val tomorrow =
            Calendar.getInstance().apply {
                timeInMillis = isoMillis(iso)
                add(Calendar.DAY_OF_MONTH, 1)
            }
        val passes = passesEnding(context, isoDate(tomorrow))
        val passNote =
            when (passes.size) {
                0 -> null
                1 -> "Your ${passes[0]} ends tomorrow."
                else -> "These passes end tomorrow: ${passes.joinToString(", ")}."
            }
        val text =
            listOfNotNull(
                balance?.let(::balanceLine),
                walletNote,
                passNote,
            ).joinToString("\n").ifEmpty { null }

        // Tapping opens Home on that day (`app/(tabs)/index.tsx` reads `?day=`).
        val open =
            Intent(Intent.ACTION_VIEW, Uri.parse("snapspend:///?day=$iso"))
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val tap =
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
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
