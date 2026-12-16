package com.snapspend.app.wallet

import com.snapspend.app.AppContainer
import com.snapspend.app.data.WalletDuplicate
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.encodeStringList
import com.snapspend.app.data.findWalletDuplicates
import com.snapspend.app.data.parseStringList
import com.snapspend.app.data.parseStringSet
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.core.money.formatFt
import com.snapspend.core.wallet.MatchableExpense
import com.snapspend.core.wallet.describeWalletMatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

const val MAX_DUPLICATE_CHOICES = 3

suspend fun keepBothPairs(prefs: AppPreferences): Set<String> = parseStringSet(prefs.getString(PrefKeys.WALLET_KEEP_BOTH))

/** "Keep both": these are different purchases; stop asking about this pair (this phone only). */
suspend fun rememberKeepBoth(
    prefs: AppPreferences,
    walletId: String,
    receiptIds: List<String>,
) {
    val pairs = LinkedHashSet(parseStringList(prefs.getString(PrefKeys.WALLET_KEEP_BOTH)))
    for (receiptId in receiptIds) pairs.add("$walletId|$receiptId")
    prefs.setString(PrefKeys.WALLET_KEEP_BOTH, encodeStringList(pairs))
}

/** Wallet payments that look like a receipt already saved, minus the "Keep both" ones. */
suspend fun listWalletDuplicates(
    db: SnapSpendDatabase,
    prefs: AppPreferences,
): List<WalletDuplicate> {
    val skip = parseStringSet(prefs.getString(PrefKeys.WALLET_KEEP_BOTH))
    return try {
        findWalletDuplicates(db, skip)
    } catch (_: Exception) {
        emptyList()
    }
}

private fun line(w: WalletExpense): String =
    describeWalletMatch(
        MatchableExpense(w.id, w.store, w.date, w.time, w.total),
        ::formatFt,
    )

private fun shortLabel(e: MatchableExpense): String {
    val parts = e.date.split('-')
    val month = parts.getOrNull(1) ?: ""
    val day = parts.getOrNull(2) ?: ""
    val time = e.time?.let { " $it" } ?: ""
    return "$day/$month$time, ${e.store}"
}

private sealed interface ReviewChoice {
    data class Merge(
        val receiptId: String,
    ) : ReviewChoice

    data object KeepBoth : ReviewChoice

    data object Stop : ReviewChoice
}

/**
 * Asks about each duplicate in turn: Merge (keeps the receipt, marks it paid with Google Wallet,
 * removes the Wallet-only copy) or Keep both. Closing a popup stops the review; nothing changes.
 */
fun reviewWalletDuplicates(
    container: AppContainer,
    scope: CoroutineScope,
    onDone: (Int) -> Unit = {},
) {
    scope.launch {
        val db = container.database
        val prefs = container.preferences
        val duplicates =
            withContext(Dispatchers.IO) {
                try {
                    listWalletDuplicates(db, prefs)
                } catch (_: Exception) {
                    emptyList()
                }
            }
        var merged = 0
        for (dup in duplicates) {
            val choice =
                suspendCancellableCoroutine<ReviewChoice> { continuation ->
                    fun choose(value: ReviewChoice) {
                        if (continuation.isActive) continuation.resume(value)
                    }
                    val keepBoth =
                        AlertButton("Keep both", AlertButtonStyle.SECONDARY) {
                            choose(ReviewChoice.KeepBoth)
                        }
                    if (dup.receipts.size == 1) {
                        val r = dup.receipts[0]
                        Dialogs.showAlert(
                            title = "Same purchase?",
                            message =
                                "Google Wallet payment\n${line(dup.wallet)}\n\nSaved expense\n" +
                                    "${describeWalletMatch(r, ::formatFt)}\n\n" +
                                    "Merge them so it's counted once? The expense stays and is marked paid with Google Wallet.",
                            buttons =
                                listOf(
                                    keepBoth,
                                    AlertButton("Merge") { choose(ReviewChoice.Merge(r.id)) },
                                ),
                            cancelable = true,
                            onDismiss = { choose(ReviewChoice.Stop) },
                        )
                    } else {
                        val receiptButtons =
                            dup.receipts.take(MAX_DUPLICATE_CHOICES).map { r ->
                                AlertButton(shortLabel(r)) { choose(ReviewChoice.Merge(r.id)) }
                            }
                        Dialogs.showAlert(
                            title = "Which expense is this payment?",
                            message =
                                "Google Wallet payment\n${line(dup.wallet)}\n\n" +
                                    "${dup.receipts.size} saved expenses have the same amount. Merge the payment with one of them?",
                            buttons = receiptButtons + keepBoth,
                            cancelable = true,
                            onDismiss = { choose(ReviewChoice.Stop) },
                        )
                    }
                }
            when (choice) {
                is ReviewChoice.Merge -> {
                    val ok =
                        withContext(Dispatchers.IO) {
                            com.snapspend.app.data
                                .mergeWalletIntoReceipt(db, dup.wallet.id, choice.receiptId)
                        }
                    if (ok) merged += 1
                }
                ReviewChoice.KeepBoth -> {
                    withContext(Dispatchers.IO) { rememberKeepBoth(prefs, dup.wallet.id, dup.receipts.map { it.id }) }
                }
                ReviewChoice.Stop -> break
            }
        }
        onDone(merged)
    }
}
