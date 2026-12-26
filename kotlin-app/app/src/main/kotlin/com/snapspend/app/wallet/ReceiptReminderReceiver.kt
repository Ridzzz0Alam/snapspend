package com.snapspend.app.wallet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.snapspend.app.SnapSpendApp
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.data.parseStringSet
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.setWalletNoReceipt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The alarm and the "No receipt" button of the receipt reminder (D153). */
class ReceiptReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_NO_RECEIPT = "com.snapspend.app.NO_RECEIPT"
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext as? SnapSpendApp ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ReceiptReminder.ACTION_FIRE -> remind(app)
                    ACTION_NO_RECEIPT -> intent.data?.getQueryParameter("receipt")?.let { noReceipt(app, it) }
                }
            } catch (_: Exception) {
                // Never crash in the background; the payment still waits in the bell.
            } finally {
                // The next one, also after a restart, an app update or a clock change.
                ReceiptReminder.schedule(app)
                result.finish()
            }
        }
    }

    private suspend fun remind(app: SnapSpendApp) {
        val container = app.container
        val keepBoth = parseStringSet(container.preferences.getString(PrefKeys.WALLET_KEEP_BOTH))
        // With the app open the card at the top has told it (D150).
        val post = { payment: WalletExpense ->
            if (!container.walletImport.isForeground) ReceiptReminderNotifier.post(app, payment)
        }
        ReceiptReminder.takeDue(app, container.database, keepBoth, remind = post) {
            check(container.initialize() !is LegacyImportResult.Failed)
            container.walletImport.importNow()
        }
    }

    private suspend fun noReceipt(
        app: SnapSpendApp,
        id: String,
    ) {
        check(app.container.initialize() !is LegacyImportResult.Failed)
        setWalletNoReceipt(app.container.database, id, true)
        ReceiptReminderNotifier.cancel(app, id)
    }
}
