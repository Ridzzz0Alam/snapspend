package com.snapspend.app.ui.screens.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.TransferFilter
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.ui.components.EmptyStateGraphic
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.TransferLike
import com.snapspend.core.balance.summarizeTransfers
import com.snapspend.core.balance.transferDetail
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatFt
import com.snapspend.core.money.formatMoney
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.shiftMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private fun StoredReceipt.toTransferLike(): TransferLike =
    TransferLike(
        printedTotal = printedTotal,
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
    )

@Composable
fun TransfersScreen(
    container: AppContainer,
    initialMonth: String?,
    onBack: () -> Unit,
    onOpenReceipt: (String) -> Unit,
    onAddTransfer: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val thisMonth = LocalDate.now().toString().take(7)
    var month by remember {
        mutableStateOf(
            if (initialMonth != null && Regex("^\\d{4}-\\d{2}$").matches(initialMonth)) {
                initialMonth
            } else {
                thisMonth
            },
        )
    }
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    var list by remember { mutableStateOf<List<StoredReceipt>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(month, version) {
        list =
            withContext(Dispatchers.IO) {
                listByDateRange(
                    db,
                    "$month-01",
                    "$month-31",
                    transfers = TransferFilter.ONLY,
                ).reversed()
            }
    }
    val rows = list ?: emptyList()
    val summary = remember(rows) { summarizeTransfers(rows.map { it.toTransferLike() }) }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Transfers", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
                    .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Arrow(
                        icon = "chevron_left",
                        label = "Previous month",
                        enabled = true,
                        onClick = { month = shiftMonth(month, -1) },
                    )
                    SnapText(
                        text = monthLabel(month),
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 600,
                    )
                    Arrow(
                        icon = "chevron_right",
                        label = "Next month",
                        enabled = month < thisMonth,
                        onClick = {
                            if (month < thisMonth) month = shiftMonth(month, 1)
                        },
                    )
                }
                SnapText(
                    text = formatFt(summary.total),
                    modifier = Modifier.padding(top = 4.dp),
                    color = c.text,
                    fontSize = 28f,
                    fontWeight = 700,
                    textAlign = TextAlign.Center,
                )
                SnapText(
                    text =
                        if (summary.count == 0) {
                            "No transfers this month"
                        } else {
                            "${summary.count} transfer${if (summary.count == 1) "" else "s"}" +
                                (if (summary.fees > 0) ", ${formatFt(summary.fees)} fees" else "")
                        },
                    color = c.muted,
                    fontSize = 13f,
                    textAlign = TextAlign.Center,
                )
                SnapText(
                    text = "Transfers lower your balance but aren't spending.",
                    color = c.muted,
                    fontSize = 12f,
                    textAlign = TextAlign.Center,
                )
            }
            SnapButton(
                label = "Add transfer",
                onClick = onAddTransfer,
                modifier = Modifier.fillMaxWidth(),
            )
            if (rows.isEmpty()) {
                EmptyStateGraphic(kind = "receipts", title = "No transfers in this month")
            } else {
                SettingsGroup(title = "Transfers", footer = "Tap a transfer to see or edit it.") {
                    rows.forEachIndexed { index, transfer ->
                        if (index > 0) SettingsDivider()
                        SettingsRow(
                            icon = "send_money",
                            title = "${transfer.store}, ${formatMoney(transfer.printedTotal, currencyOf(transfer.currency))}",
                            subtitle =
                                "${formatLogDate(transfer.date)}${transfer.time?.let { " at $it" } ?: ""}. " +
                                    transferDetail(transfer.toTransferLike(), currencyOf(transfer.currency)),
                            onPress = { onOpenReceipt(transfer.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Arrow(
    icon: String,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .alpha(if (enabled) 1f else 0.3f)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        MaterialSymbol(name = icon, tint = c.text, size = 26.dp)
    }
}
