package com.snapspend.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import com.snapspend.core.misc.NotificationSummary
import com.snapspend.core.misc.daysAgo
import com.snapspend.core.misc.whenLabel
import com.snapspend.core.money.formatMoney
import com.snapspend.core.wallet.MatchableExpense
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NotificationCard(
    container: AppContainer,
    notification: AppNotification,
    today: String,
    onOpen: (String) -> Unit,
    onScan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val db = container.database
    val w = notification.wallet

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

    fun noReceipt() {
        scope.launch {
            withContext(Dispatchers.IO) {
                setWalletNoReceipt(db, w.id, true)
            }
            showToast("Marked as no receipt", ToastTone.OK)
        }
    }

    NotificationTicket(
        notification = notification,
        today = today,
        onOpen = { onOpen(w.id) },
        onScan = { onScan(w.id) },
        onNoReceipt = ::noReceipt,
        onMerge = ::merge,
        onKeepBoth = ::keepBoth,
        modifier = modifier,
    )
}

/** A payment as a ticket (D162): the payment, a line to tear along, and below it what can be done. */
@Composable
internal fun NotificationTicket(
    notification: AppNotification,
    today: String,
    onOpen: () -> Unit,
    onScan: () -> Unit,
    onNoReceipt: () -> Unit,
    onMerge: (String) -> Unit,
    onKeepBoth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(20.dp)
    Column(modifier = modifier.fillMaxWidth().cardSurface(c, shape)) {
        TicketHead(notification, today, onOpen)
        TearLine()
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (notification.kind == NotificationKind.NEEDS_RECEIPT) {
                ButtonPair("No receipt", onNoReceipt, "Scan receipt", onScan)
            } else {
                val single = notification.receipts.singleOrNull()
                SnapText(
                    text =
                        if (single != null) {
                            "This looks like an expense you already saved:"
                        } else {
                            "This looks like one of ${notification.receipts.size} saved expenses. Merge it with:"
                        },
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 18f,
                )
                if (single != null) {
                    SavedExpense(single, today)
                    ButtonPair("Keep both", onKeepBoth, "Merge") { onMerge(single.id) }
                } else {
                    notification.receipts.take(3).forEach { receipt ->
                        SavedExpense(receipt, today, onMerge = { onMerge(receipt.id) })
                    }
                    SnapButton(
                        label = "Keep both",
                        kind = ButtonKind.SECONDARY,
                        size = ButtonSize.SMALL,
                        onClick = onKeepBoth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TicketHead(
    notification: AppNotification,
    today: String,
    onOpen: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val w = notification.wallet
    val day = whenLabel(w.date, w.time, today)
    val ago = daysAgo(w.date, today)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { contentDescription = "${w.store}, ${formatMoney(w.total, w.currency)}, $day. Open" }
                .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            StoreAvatar(store = w.store, size = 44)
            if (notification.kind == NotificationKind.DUPLICATE) {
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
                fontSize = 15f,
                fontWeight = 700,
                lineHeight = 20f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnapText(text = day, color = c.muted, fontSize = 12.5f, lineHeight = 16f, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SnapText(text = formatMoney(w.total, w.currency), color = c.text, fontSize = 15f, fontWeight = 700, lineHeight = 20f)
            if (ago.isNotEmpty()) SnapText(text = ago, color = c.warn, fontSize = 12.5f, lineHeight = 16f)
        }
        MaterialSymbol(name = "chevron_right", tint = c.muted, size = 18.dp)
    }
}

/** A dashed line between two notches that let the background through. */
@Composable
private fun TearLine() {
    val c = LocalSnapPalette.current
    Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
        val r = 8.dp.toPx()
        val edge = 0.5.dp.toPx()
        val y = size.height / 2
        drawLine(
            color = c.inputBorder,
            start = Offset(r + 8.dp.toPx(), y),
            end = Offset(size.width - r - 8.dp.toPx(), y),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
        )
        clipRect {
            for (x in listOf(0f, size.width)) {
                drawCircle(c.canvas, r, Offset(x, y))
                drawCircle(c.border, r, Offset(x, y), style = Stroke(edge))
            }
        }
    }
}

@Composable
private fun ButtonPair(
    second: String,
    onSecond: () -> Unit,
    first: String,
    onFirst: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SnapButton(
            label = second,
            kind = ButtonKind.SECONDARY,
            size = ButtonSize.SMALL,
            onClick = onSecond,
            modifier = Modifier.weight(1f),
        )
        SnapButton(label = first, size = ButtonSize.SMALL, onClick = onFirst, modifier = Modifier.weight(1f))
    }
}

/** The expense a payment may be the same as; with [onMerge] when there are several to choose from. */
@Composable
private fun SavedExpense(
    expense: MatchableExpense,
    today: String,
    onMerge: (() -> Unit)? = null,
) {
    val c = LocalSnapPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().background(c.field, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StoreAvatar(store = expense.store, size = 28)
        Column(modifier = Modifier.weight(1f)) {
            SnapText(
                text = expense.store,
                color = c.text,
                fontSize = 13.5f,
                fontWeight = 600,
                lineHeight = 18f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnapText(text = whenLabel(expense.date, expense.time, today), color = c.muted, fontSize = 12f, lineHeight = 16f, maxLines = 1)
        }
        SnapText(text = formatMoney(expense.total, expense.currency), color = c.text, fontSize = 13.5f, fontWeight = 600, lineHeight = 18f)
        if (onMerge != null) SnapButton(label = "Merge", size = ButtonSize.SMALL, onClick = onMerge)
    }
}

/** What waits, in the look of the balance card on Home. */
@Composable
internal fun NotificationSummaryCard(summary: NotificationSummary) {
    val c = LocalSnapPalette.current
    Box(modifier = Modifier.fillMaxWidth().heroSurface(c, RoundedCornerShape(20.dp)).semantics(mergeDescendants = true) {}) {
        BanknoteBackdrop(modifier = Modifier.matchParentSize())
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SnapText(text = summary.label, color = c.heroSub, fontSize = 13f, lineHeight = 18f)
            SnapText(text = summary.main, color = c.heroAccent, fontSize = 26f, fontWeight = 700, lineHeight = 32f)
            SnapText(text = summary.sub, color = c.heroSub, fontSize = 13f, lineHeight = 18f)
        }
    }
}
