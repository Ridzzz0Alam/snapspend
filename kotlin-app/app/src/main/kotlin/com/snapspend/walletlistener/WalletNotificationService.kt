package com.snapspend.walletlistener

// Keeps the old app's class name on purpose: Android stores notification access by component
// name, so the owner's grant carries over to the Kotlin app only if this name stays the same.

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.snapspend.app.wallet.ReceiptReminder
import com.snapspend.app.wallet.WalletQueue
import com.snapspend.core.wallet.RawWalletNotification
import org.json.JSONObject

/**
 * Listens for Google Wallet notifications only (D78, D94) and queues their title, text and time.
 * Everything else is ignored and never stored. Parsing happens in TypeScript (`src/lib/wallet.ts`).
 */
class WalletNotificationService : NotificationListenerService() {
    companion object {
        const val WALLET_PACKAGE = "com.google.android.apps.walletnfcrel"
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Catch payments that were posted while the listener wasn't bound (e.g. after an update).
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: Exception) {
            // best effort
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName != WALLET_PACKAGE) return
        val n = sbn.notification ?: return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text =
            (
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString() ?: return
        val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) n.channelId ?: "" else ""
        val entry =
            JSONObject()
                .put("key", sbn.key)
                .put("when", if (n.`when` > 0) n.`when` else sbn.postTime)
                .put("postTime", sbn.postTime)
                .put("channel", channel)
                .put("title", title)
                .put("text", text)
        try {
            WalletQueue.append(applicationContext, entry)
        } catch (_: Exception) {
            // Never crash the listener over one notification.
        }
        try {
            ReceiptReminder.onWalletNotification(
                applicationContext,
                RawWalletNotification(
                    key = sbn.key,
                    `when` = entry.getLong("when"),
                    postTime = sbn.postTime,
                    channel = channel,
                    title = title,
                    text = text,
                ),
            )
        } catch (_: Exception) {
            // The payment is queued all the same.
        }
    }
}
