package com.snapspend.app.wallet

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.snapspend.app.dailytotal.DailyTotalScheduler
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.findWalletDuplicates
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.core.wallet.RECEIPT_REMINDER_DELAY_MS
import com.snapspend.core.wallet.RawWalletNotification
import com.snapspend.core.wallet.parseWalletNotification
import com.snapspend.core.wallet.wantsReminder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ten minutes after a Google Wallet payment, a notification if it still has no receipt (D153). The
 * listener plans it and an alarm fires it, so it works while the app is closed; the payment is
 * saved as an expense then too.
 */
object ReceiptReminder {
    const val ACTION_FIRE = "com.snapspend.app.RECEIPT_REMINDER"
    private const val PREFS = "snapspend_receipt_reminder"
    private const val KEY_ENABLED = "enabled"

    /** Payment key to the time its reminder is due. */
    private const val KEY_PENDING = "pending"

    /** Payments already planned: the listener sees a notification again each time it connects. */
    private const val KEY_SEEN = "seen"
    private const val MAX_SEEN = 100

    /** Not before this time again, after an import that failed or was cut off. */
    private const val KEY_RETRY_AT = "retry_at"
    private const val RETRY_MS = 10 * 60_000L

    /** A payment that never arrives in the database isn't tried for ever. */
    private const val GIVE_UP_MS = 12 * 3_600_000L
    private val lock = Any()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    internal fun pending(context: Context): Map<String, Long> {
        val json = JSONObject(prefs(context).getString(KEY_PENDING, null) ?: "{}")
        return json.keys().asSequence().associateWith { json.getLong(it) }
    }

    private fun savePending(
        context: Context,
        pending: Map<String, Long>,
    ) {
        prefs(context).edit().putString(KEY_PENDING, JSONObject(pending).toString()).apply()
    }

    fun onWalletNotification(
        context: Context,
        raw: RawWalletNotification,
        now: Long = System.currentTimeMillis(),
    ) {
        if (!isEnabled(context)) return
        val payment = parseWalletNotification(raw) ?: return
        val paidAt = raw.postTime ?: raw.`when`
        if (!wantsReminder(payment, paidAt, now)) return
        synchronized(lock) {
            val stored = JSONArray(prefs(context).getString(KEY_SEEN, null) ?: "[]")
            val seen = (0 until stored.length()).map { stored.getString(it) }
            if (payment.walletKey in seen) return
            prefs(context).edit().putString(KEY_SEEN, JSONArray((seen + payment.walletKey).takeLast(MAX_SEEN)).toString()).apply()
            savePending(context, pending(context) + (payment.walletKey to paidAt + RECEIPT_REMINDER_DELAY_MS))
        }
        schedule(context)
    }

    /** Sets the one alarm for the next reminder; also after a restart or an update of the app. */
    fun schedule(
        context: Context,
        now: Long = System.currentTimeMillis(),
    ) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReceiptReminderReceiver::class.java).setAction(ACTION_FIRE)
        val alarm = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarms.cancel(alarm)
        val first = pending(context).values.minOrNull() ?: return
        val next = maxOf(first, prefs(context).getLong(KEY_RETRY_AT, 0))
        // In steps, because OxygenOS delays alarms (D98).
        val at = DailyTotalScheduler.wakeAt(now, maxOf(next, now))
        if (DailyTotalScheduler.exactAllowed(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    /**
     * Saves the payments that are due with [importPayments], then calls [remind] with those that
     * still need a receipt and returns them. Payments that look like a saved expense are left to the
     * app, which asks to merge them. A payment is forgotten only after that, so when the import fails
     * or Android stops the app meanwhile, it is tried again.
     */
    suspend fun takeDue(
        context: Context,
        db: SnapSpendDatabase,
        keepBoth: Set<String>,
        now: Long = System.currentTimeMillis(),
        remind: (WalletExpense) -> Unit = {},
        importPayments: suspend () -> Unit,
    ): List<WalletExpense> {
        val soon = now + DailyTotalScheduler.ON_TIME_MS
        if (prefs(context).getLong(KEY_RETRY_AT, 0) > soon) return emptyList()
        val due = pending(context).filterValues { it <= soon }
        if (due.isEmpty()) return emptyList()
        if (!isEnabled(context)) {
            forget(context, due.keys)
            return emptyList()
        }
        // Set before the work, so there is an alarm left if Android stops the app during it.
        prefs(context).edit().putLong(KEY_RETRY_AT, now + RETRY_MS).commit()
        schedule(context, now)
        importPayments()
        val saved = due.keys.mapNotNull { key -> db.receiptDao().findByWalletKey(key)?.let { key to it.id } }.toMap()
        val duplicates = findWalletDuplicates(db, keepBoth).map { it.wallet.id }.toSet()
        val waiting = listNeedsReceipt(db).filter { it.id in saved.values && it.id !in duplicates }
        waiting.forEach(remind)
        val tooOld = due.filterValues { now - it > GIVE_UP_MS }.keys
        forget(context, saved.keys + tooOld)
        if ((due.keys - saved.keys - tooOld).isEmpty()) prefs(context).edit().remove(KEY_RETRY_AT).apply()
        return waiting
    }

    private fun forget(
        context: Context,
        keys: Set<String>,
    ) {
        synchronized(lock) { savePending(context, pending(context) - keys) }
    }
}
