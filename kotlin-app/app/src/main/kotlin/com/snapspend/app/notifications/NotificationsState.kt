package com.snapspend.app.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.findWalletDuplicates
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.data.parseStringSet
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.core.misc.AppNotification
import com.snapspend.core.misc.DuplicateCandidate
import com.snapspend.core.misc.buildNotifications
import com.snapspend.core.wallet.MatchableExpense
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun buildWalletNotifications(
    db: SnapSpendDatabase,
    keepBothRaw: String?,
): List<AppNotification> {
    val skip = parseStringSet(keepBothRaw)
    val needs =
        listNeedsReceipt(db).map {
            MatchableExpense(it.id, it.store, it.date, it.time, it.total)
        }
    val duplicates =
        findWalletDuplicates(db, skip).map { duplicate ->
            DuplicateCandidate(
                wallet =
                    MatchableExpense(
                        duplicate.wallet.id,
                        duplicate.wallet.store,
                        duplicate.wallet.date,
                        duplicate.wallet.time,
                        duplicate.wallet.total,
                    ),
                receipts = duplicate.receipts,
            )
        }
    return buildNotifications(needs, duplicates)
}

@Composable
fun rememberWalletNotifications(container: AppContainer): List<AppNotification> {
    val db = container.database
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    val keepBoth by container.preferences
        .stringFlow(PrefKeys.WALLET_KEEP_BOTH)
        .collectAsStateWithLifecycle(initialValue = null)
    val list by
        produceState<List<AppNotification>>(initialValue = emptyList(), version, keepBoth) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        buildWalletNotifications(db, keepBoth)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
        }
    return list
}
