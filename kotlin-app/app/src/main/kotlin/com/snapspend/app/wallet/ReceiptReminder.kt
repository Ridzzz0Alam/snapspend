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
        val next = pending(context).values.minOrNull() ?: return
        // In steps, because OxygenOS delays alarms (D98).
        val at = DailyTotalScheduler.wakeAt(now, maxOf(next, now))
        if (DailyTotalScheduler.exactAllowed(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    /**
     * Saves the payments that are due with [importPayments] and returns those that still need a
     * receipt. Payments that look like a saved expense are left to the app, which asks to merge them.
     */
    suspend fun takeDue(
        context: Context,
        db: SnapSpendDatabase,
        keepBoth: Set<String>,
        now: Long = System.currentTimeMillis(),
        importPayments: suspend () -> Unit,
    ): List<WalletExpense> {
        val due =
            synchronized(lock) {
                val all = pending(context)
                val due = all.filterValues { it <= now + DailyTotalScheduler.ON_TIME_MS }.keys
                if (due.isNotEmpty()) savePending(context, all - due)
                due
            }
        if (due.isEmpty() || !isEnabled(context)) return emptyList()
        importPayments()
        val ids = due.mapNotNull { db.receiptDao().findByWalletKey(it)?.id }.toSet()
        val duplicates = findWalletDuplicates(db, keepBoth).map { it.wallet.id }.toSet()
        return listNeedsReceipt(db).filter { it.id in ids && it.id !in duplicates }
    }
}
