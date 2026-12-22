package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.MoneyRecord
import com.snapspend.core.balance.mainBalance
import com.snapspend.core.balance.mainBreakdown
import com.snapspend.core.money.formatMoney

/** How many records show before "Show all". */
private const val FIRST_RECORDS = 6

/** The main balance and how it came about, below the closed stack (D145). */
@Composable
internal fun MainBalanceDetails(
    cards: List<CardBalance>,
    records: List<MoneyRecord>,
) {
    val main = mainBalance(cards) ?: return
    val breakdown = mainBreakdown(cards) ?: return
    val c = LocalSnapPalette.current
    val currency = main.currency
    Column(
        modifier = Modifier.fillMaxWidth().background(c.card, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SnapText(text = "Main balance", color = c.muted, fontSize = 13f)
        SnapText(
            text = formatMoney(main.total, currency),
            color = c.text,
            fontSize = 26f,
            fontWeight = 700,
            maxLines = 1,
            autoShrink = true,
        )
        main.others.forEach {
            SnapText(text = "+ ${formatMoney(it.total, it.currency)}", color = c.muted, fontSize = 13f)
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(0.5.dp)
                    .background(c.border),
        )
        BreakdownLine(label = "Balances you set", value = formatMoney(breakdown.set, currency))
        BreakdownLine(label = "Money added since", value = "+ ${formatMoney(breakdown.added, currency)}")
        BreakdownLine(label = "Spent and sent since", value = "- ${formatMoney(breakdown.spent, currency)}")
        records.firstOrNull { it.entry.kind == BalanceKind.ADD }?.let {
            BreakdownLine(
                label = "Last money added, ${whenText(it.entry.at)}",
                value = "+ ${formatMoney(it.entry.amount, it.entry.currency)}",
            )
        }
        records.firstOrNull { it.entry.kind == BalanceKind.SET }?.let {
            BreakdownLine(label = "Last balance set, ${whenText(it.entry.at)}", value = it.card.title)
        }
    }
}

/** Money added and balances set on all cards, newest first (D145). */
@Composable
internal fun MoneyRecords(
    records: List<MoneyRecord>,
    onDelete: (String) -> Unit,
) {
    var all by rememberSaveable { mutableStateOf(false) }
    if (records.isEmpty()) {
        SettingsGroup(title = "Money records") {
            SettingsRow(
                icon = "account_balance",
                title = "Nothing here yet",
                subtitle = "Balances you set and money you add show up here.",
            )
        }
        return
    }
    SettingsGroup(title = "Money records", footer = "Tap a record to delete it.") {
        (if (all) records else records.take(FIRST_RECORDS)).forEachIndexed { index, record ->
            if (index > 0) SettingsDivider()
            RecordRow(record, onDelete)
        }
        if (!all && records.size > FIRST_RECORDS) {
            SettingsDivider()
            SettingsRow(icon = "expand_more", title = "Show all ${records.size} records", chevron = false, onPress = { all = true })
        }
    }
}

@Composable
private fun RecordRow(
    record: MoneyRecord,
    onDelete: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val entry = record.entry
    val added = entry.kind == BalanceKind.ADD

    fun money(amount: Long) = formatMoney(amount, entry.currency)
    val title = if (added) entry.note ?: "Money added" else "Balance set"
    val amount = if (added) "+ ${money(entry.amount)}" else money(entry.amount)
    // Setting a balance corrects it, so the old amount says more than the new one twice.
    val balance =
        if (added) {
            record.after?.let { "New balance ${money(it)}" }
        } else {
            record.before?.let { "Was ${money(it)}" } ?: "First balance"
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) {
                    askDelete(
                        message = "${record.card.title}: $title, $amount. The balance is worked out again without it.",
                        onDelete = { onDelete(entry.id) },
                    )
                }.semantics(mergeDescendants = true) {
                    contentDescription =
                        listOfNotNull(title, amount, record.card.title, whenText(entry.at), balance).joinToString(". ")
                }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(34.dp).background(if (added) c.okBg else c.primarySoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MaterialSymbol(
                name = if (added) "add_card" else "account_balance",
                tint = if (added) c.ok else c.onPrimarySoft,
                size = 18.dp,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SnapText(
                    text = title,
                    modifier = Modifier.weight(1f),
                    color = c.text,
                    fontSize = 15f,
                    fontWeight = 500,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SnapText(text = amount, color = if (added) c.ok else c.text, fontSize = 15f, fontWeight = 600, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SnapText(
                    text = record.card.title,
                    modifier = Modifier.weight(1f),
                    color = c.muted,
                    fontSize = 12f,
                    lineHeight = 16f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                balance?.let { SnapText(text = it, color = c.muted, fontSize = 12f, lineHeight = 16f, maxLines = 1) }
            }
            SnapText(text = whenText(entry.at), color = c.muted, fontSize = 12f, lineHeight = 16f)
        }
    }
}
