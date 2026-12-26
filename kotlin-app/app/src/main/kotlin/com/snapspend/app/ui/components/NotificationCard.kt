package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.mergeWalletIntoReceipt
import com.snapspend.app.data.setWalletNoReceipt
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.wallet.rememberKeepBoth
import com.snapspend.core.misc.AppNotification
import com.snapspend.core.misc.NotificationKind
import com.snapspend.core.misc.whenLabel
import com.snapspend.core.money.formatFt
import com.snapspend.core.wallet.MatchableExpense
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun describe(
    e: MatchableExpense,
    today: String,
): String = "${e.store}, ${whenLabel(e.date, e.time, today)}, ${formatFt(e.total)}"

@Composable
fun NotificationCard(
    container: AppContainer,
    notification: AppNotification,
    today: String,
    onOpen: (String) -> Unit,
    onScan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    val scope = rememberCoroutineScope()
    val db = container.database
    val w = notification.wallet
    val warn = notification.kind == NotificationKind.DUPLICATE

    fun merge(receiptId: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                mergeWalletIntoReceipt(db, w.id, receiptId)
            }
        }
    }

    fun keepBoth() {
        scope.launch {
            withContext(Dispatchers.IO) {
                rememberKeepBoth(container.preferences, w.id, notification.receipts.map { it.id })
            }
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .cardSurface(c, RoundedCornerShape(20.dp))
                .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpen(w.id) }
                    .semantics {
                        contentDescription =
                            "${w.store}, ${formatFt(w.total)}, ${whenLabel(w.date, w.time, today)}. Open"
                    }.padding(vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                StoreAvatar(store = w.store, size = 38)
                if (warn) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 4.dp, y = 4.dp)
                                .size(18.dp)
                                .background(c.warnBg.compositeOver(c.card), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        MaterialSymbol(name = "warning", tint = c.warn, size = 12.dp)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SnapText(
                    text = w.store,
                    color = c.text,
                    fontSize = 16f,
                    fontWeight = 700,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SnapText(
                    text = whenLabel(w.date, w.time, today),
                    color = c.muted,
                    fontSize = 13f,
                )
            }
            SnapText(text = formatFt(w.total), color = c.text, fontSize = 16f, fontWeight = 700)
        }

        val message =
            if (notification.kind == NotificationKind.DUPLICATE) {
                if (notification.receipts.size == 1) {
                    "This Wallet payment looks like a saved expense.\n" +
                        "${describe(notification.receipts[0], today)}\n" +
                        "Merge so it's counted once?"
                } else {
                    "This Wallet payment matches ${notification.receipts.size} saved expenses. Merge with one?"
                }
            } else {
                "Waiting for a receipt."
            }
        SnapText(text = message, color = c.text, fontSize = 14f, lineHeight = 20f)

        if (notification.kind == NotificationKind.DUPLICATE) {
            if (notification.receipts.size == 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SnapButton(
                        label = "Merge",
                        size = ButtonSize.SMALL,
                        onClick = { merge(notification.receipts[0].id) },
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Keep both",
                        kind = ButtonKind.SECONDARY,
                        size = ButtonSize.SMALL,
                        onClick = ::keepBoth,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Open",
                        kind = ButtonKind.SECONDARY,
                        size = ButtonSize.SMALL,
                        onClick = { onOpen(w.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    notification.receipts.take(3).forEach { receipt ->
                        SnapButton(
                            label = "Merge with ${describe(receipt, today)}",
                            size = ButtonSize.SMALL,
                            onClick = { merge(receipt.id) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SnapButton(
                            label = "Keep both",
                            kind = ButtonKind.SECONDARY,
                            size = ButtonSize.SMALL,
                            onClick = ::keepBoth,
                            modifier = Modifier.weight(1f),
                        )
                        SnapButton(
                            label = "Open",
                            kind = ButtonKind.SECONDARY,
                            size = ButtonSize.SMALL,
                            onClick = { onOpen(w.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SnapButton(
                    label = "Scan receipt",
                    size = ButtonSize.SMALL,
                    onClick = { onScan(w.id) },
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "No receipt",
                    kind = ButtonKind.SECONDARY,
                    size = ButtonSize.SMALL,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                setWalletNoReceipt(db, w.id, true)
                            }
                            showToast("Marked as no receipt", ToastTone.OK)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "Open",
                    kind = ButtonKind.SECONDARY,
                    size = ButtonSize.SMALL,
                    onClick = { onOpen(w.id) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
