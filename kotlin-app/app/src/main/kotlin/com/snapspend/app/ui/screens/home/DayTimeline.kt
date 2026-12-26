package com.snapspend.app.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.ui.components.Glow
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.Pop
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.totals.HomeDay
import com.snapspend.core.totals.HomeReceiptLine
import com.snapspend.core.totals.HomeWeek
import com.snapspend.core.totals.dayHeadline
import com.snapspend.core.totals.dayName
import com.snapspend.core.totals.dayTotalLines
import com.snapspend.core.totals.distinctStores
import com.snapspend.core.totals.groupWeeks
import com.snapspend.core.totals.lineTotalText
import com.snapspend.core.totals.weekHeadline
import com.snapspend.core.totals.weekName
import com.snapspend.core.totals.weekRange
import com.snapspend.core.totals.weekdayShort

private val ROW_PADDING = 14.dp
private val BADGE = 44.dp
private val BAR_HEIGHT = 30.dp
private const val MAX_LOGOS = 4

/** The month's days (D158): a card per week with its bars, and a line that joins its days. */
@Composable
internal fun DayTimeline(
    days: List<HomeDay<StoredReceipt>>,
    today: String,
    monthTotal: Long,
    openDate: String?,
    fresh: FreshDay?,
    copied: String?,
    onToggleDay: (String) -> Unit,
    onOpenReceipt: (String) -> Unit,
    onCopyDay: (HomeDay<StoredReceipt>) -> Unit,
    onDayLayout: (String, LayoutCoordinates) -> Unit,
) {
    val c = LocalSnapPalette.current
    val weeks = remember(days) { groupWeeks(days) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        weeks.forEach { week ->
            key(week.start) {
                Column(modifier = Modifier.fillMaxWidth().cardSurface(c, RoundedCornerShape(20.dp)).padding(bottom = 6.dp)) {
                    WeekHeader(week, today, openDate)
                    week.days.forEachIndexed { index, day ->
                        key(day.date) {
                            DayEntry(
                                day = day,
                                today = today,
                                monthTotal = monthTotal,
                                open = openDate == day.date,
                                fresh = fresh?.takeIf { it.date == day.date },
                                copied = copied == day.date,
                                lineAbove = index > 0,
                                lineBelow = index < week.days.lastIndex,
                                onToggle = { onToggleDay(day.date) },
                                onOpenReceipt = onOpenReceipt,
                                onCopy = { onCopyDay(day) },
                                onLayout = { onDayLayout(day.date, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekHeader(
    week: HomeWeek<StoredReceipt>,
    today: String,
    openDate: String?,
) {
    val c = LocalSnapPalette.current
    val name = weekName(week, today)
    val range = weekRange(week)
    val headline = weekHeadline(week)
    val count = week.days.sumOf { it.receipts.size }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SnapText(text = name ?: range, color = c.text, fontSize = 15f, fontWeight = 700, lineHeight = 20f, maxLines = 1)
            SnapText(
                text = if (name != null) range else "$count ${if (count == 1) "expense" else "expenses"}",
                color = c.muted,
                fontSize = 12.5f,
                lineHeight = 16f,
                maxLines = 1,
            )
        }
        WeekBars(week, openDate)
        Column(modifier = Modifier.defaultMinSize(minWidth = 100.dp), horizontalAlignment = Alignment.End) {
            SnapText(text = headline.main, color = c.link, fontSize = 15f, fontWeight = 700, lineHeight = 20f)
            if (headline.sub.isNotEmpty()) SnapText(text = headline.sub, color = c.muted, fontSize = 12.5f, lineHeight = 16f)
        }
    }
}

/** Monday to Sunday, each in the colour of its day; a day without expenses is a dot. */
@Composable
private fun WeekBars(
    week: HomeWeek<StoredReceipt>,
    openDate: String?,
) {
    val c = LocalSnapPalette.current
    val anyOpen = week.days.any { it.date == openDate }
    Row(
        modifier = Modifier.height(BAR_HEIGHT),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        week.bars.forEach { bar ->
            val color = if (bar.spent) dateBadgeColors(bar.date, c.dark).fg else c.inputBorder
            val height = if (bar.spent) maxOf(6.dp, BAR_HEIGHT * bar.height) else 5.dp
            Box(
                modifier =
                    Modifier
                        .width(5.dp)
                        .height(height)
                        .clip(CircleShape)
                        .background(if (anyOpen && bar.date != openDate) color.copy(alpha = color.alpha * 0.35f) else color),
            )
        }
    }
}

@Composable
private fun DayEntry(
    day: HomeDay<StoredReceipt>,
    today: String,
    monthTotal: Long,
    open: Boolean,
    fresh: FreshDay?,
    copied: Boolean,
    lineAbove: Boolean,
    lineBelow: Boolean,
    onToggle: () -> Unit,
    onOpenReceipt: (String) -> Unit,
    onCopy: () -> Unit,
    onLayout: (LayoutCoordinates) -> Unit,
) {
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(16.dp)
    val headline = dayHeadline(day, monthTotal)
    val enter =
        fresh != null &&
            day.receipts
                .singleOrNull()
                ?.receipt
                ?.id == fresh.id
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Pop(
        trigger = fresh?.at,
        modifier = Modifier.fillMaxWidth().then(if (fresh != null) Modifier.border(1.5.dp, c.warn, shape) else Modifier),
        enter = enter,
        onLayout = onLayout,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth().clip(shape).background(if (pressed) c.field else Color.Transparent).drawBehind {
                    val x = (ROW_PADDING + BADGE / 2).toPx()
                    val middle = 32.dp.toPx()
                    val from = if (lineAbove) 0f else middle
                    val to = if (lineBelow || open) size.height else middle
                    drawLine(c.inputBorder, Offset(x, from), Offset(x, to), 1.5.dp.toPx())
                },
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onToggle)
                        .semantics {
                            contentDescription =
                                "${dayName(
                                    day.date,
                                    today,
                                )}, ${formatLogDate(day.date)}, ${headline.main}, ${day.stores.joinToString(", ")}"
                        }.defaultMinSize(minHeight = 64.dp)
                        .padding(horizontal = ROW_PADDING, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DayBadge(day.date, open)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SnapText(
                        text = dayName(day.date, today),
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 600,
                        lineHeight = 20f,
                        maxLines = 1,
                    )
                    DayStores(day.stores)
                }
                Column(horizontalAlignment = Alignment.End) {
                    SnapText(text = headline.main, color = c.text, fontSize = 15f, fontWeight = 600, lineHeight = 20f)
                    if (headline.sub.isNotEmpty() && (open || day.others.isNotEmpty())) {
                        SnapText(text = headline.sub, color = c.muted, fontSize = 12.5f, lineHeight = 16f)
                    }
                }
                MaterialSymbol(name = if (open) "expand_less" else "expand_more", tint = c.muted, size = 18.dp)
            }
            AnimatedVisibility(visible = open, enter = fadeIn(tween(180)), exit = ExitTransition.None) {
                DayExpenses(day, fresh, copied, onOpenReceipt, onCopy)
            }
        }
    }
}

/** A page of a tear-off calendar (D159): the weekday on a strip in the colour of its day, gold when open. */
@Composable
private fun DayBadge(
    date: String,
    open: Boolean,
) {
    val c = LocalSnapPalette.current
    val colors = dateBadgeColors(date, c.dark)
    val strip = if (open) c.primary else colors.fg
    val shape = RoundedCornerShape(11.dp)
    Column(
        modifier =
            Modifier
                .size(BADGE)
                .drawWithContent {
                    drawContent()
                    val pin = Size(3.dp.toPx(), 6.dp.toPx())
                    for (x in listOf(0.2f, 0.8f)) {
                        val corner = Offset(size.width * x - pin.width / 2, -3.dp.toPx())
                        drawRoundRect(c.muted, corner, pin, CornerRadius(pin.width / 2))
                    }
                }.clip(shape)
                // The tint is see-through: the card's own colour under it hides the line between the days.
                .background(c.card)
                .background(if (open) c.primarySoft else colors.bg)
                .border(1.dp, strip.copy(alpha = 0.45f), shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(16.dp).background(strip), contentAlignment = Alignment.Center) {
            SnapText(
                text = weekdayShort(date).uppercase(),
                color = if (open) c.onPrimary else c.card,
                fontSize = 9.5f,
                fontWeight = 700,
                lineHeight = 12f,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            SnapText(text = date.drop(8), color = c.text, fontSize = 18f, fontWeight = 700, lineHeight = 22f)
        }
    }
}

/** One store with its name, or the logos of several, each over the edge of the one before. */
@Composable
private fun DayStores(names: List<String>) {
    val c = LocalSnapPalette.current
    val stores = remember(names) { distinctStores(names) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
            stores.take(MAX_LOGOS).forEach { store ->
                Box(modifier = Modifier.background(c.card, CircleShape).padding(1.5.dp)) { StoreAvatar(store = store, size = 20) }
            }
        }
        SnapText(
            text =
                when {
                    stores.size == 1 -> stores.first()
                    stores.size > MAX_LOGOS -> "+${stores.size - MAX_LOGOS}"
                    // Four logos leave no room for words beside a long amount.
                    stores.size == MAX_LOGOS -> ""
                    else -> "${stores.size} stores"
                },
            color = c.muted,
            fontSize = 12.5f,
            lineHeight = 16f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DayExpenses(
    day: HomeDay<StoredReceipt>,
    fresh: FreshDay?,
    copied: Boolean,
    onOpenReceipt: (String) -> Unit,
    onCopy: () -> Unit,
) {
    val c = LocalSnapPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(start = ROW_PADDING + BADGE / 2 + 10.dp, end = ROW_PADDING, bottom = 10.dp)) {
        day.receipts.forEach { line ->
            val active = fresh?.id == line.receipt.id
            key(line.receipt.id, if (active) fresh.at else 0) {
                Glow(active = active, color = c.warnBg, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))) {
                    ExpenseLine(line, onClick = { onOpenReceipt(line.receipt.id) })
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SnapText(text = dayTotalLines(day).joinToString("\n"), color = c.text, fontSize = 14f, fontWeight = 700)
            SnapText(
                text = if (copied) "Copied" else "Copy day",
                modifier = Modifier.clickable(role = Role.Button, onClick = onCopy).padding(4.dp),
                color = c.link,
                fontSize = 14f,
                fontWeight = 600,
            )
        }
    }
}

@Composable
private fun ExpenseLine(
    line: HomeReceiptLine<StoredReceipt>,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (pressed) c.field else Color.Transparent)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "${line.receipt.store}, ${lineTotalText(line.total, line.currency)}. Open expense" }
                .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StoreAvatar(store = line.receipt.store, size = 24)
        SnapText(
            text = receiptLineText(line, c),
            modifier = Modifier.weight(1f).padding(top = 2.dp),
            color = c.text,
            fontSize = 14f,
            lineHeight = 20f,
        )
    }
}
