package com.snapspend.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.OtherTotal
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.otherTotalsText

@Composable
fun HomeHero(
    month: String,
    isThisMonth: Boolean,
    atCurrent: Boolean,
    monthTotal: Long,
    monthOthers: List<OtherTotal>,
    todayTotal: Long,
    count: Int,
    dayCount: Int,
    balance: BalanceSummary?,
    hidden: Boolean,
    notifications: Int,
    syncSignedIn: Boolean,
    syncError: String?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit,
    onBackToThisMonth: () -> Unit,
    onToggleHidden: () -> Unit,
    onSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenBalance: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val syncDot =
        if (!syncSignedIn) {
            null
        } else if (syncError != null) {
            c.warn
        } else {
            c.ok
        }
    val others = otherTotalsText(monthOthers)
    val counts =
        "$count expense${if (count == 1) "" else "s"} on $dayCount day${if (dayCount == 1) "" else "s"}" +
            (if (others.isNotEmpty()) ", also $others" else "")
    val density = LocalDensity.current
    var drag by remember { mutableFloatStateOf(0f) }
    Column {
        TopBar(
            title = "Overview",
            right = {
                GhostButton(
                    icon = "search",
                    accessibilityLabel = "Search items",
                    onClick = onSearch,
                )
                GhostButton(
                    icon = "notifications",
                    accessibilityLabel =
                        if (notifications > 0) {
                            "$notifications notification${if (notifications == 1) "" else "s"}. Open"
                        } else {
                            "No notifications. Open"
                        },
                    badge = notifications,
                    onClick = onOpenNotifications,
                )
                GhostButton(
                    icon = "sync",
                    accessibilityLabel =
                        when {
                            !syncSignedIn -> "Sync is off. Open sync settings"
                            syncError != null -> "Sync problem. Open sync settings"
                            else -> "Synced. Open sync settings"
                        },
                    dot = syncDot,
                    onClick = onOpenSync,
                )
            },
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 0.dp)
                    .padding(top = 16.dp)
                    .pointerInput(atCurrent, onPrev, onNext) {
                        detectHorizontalDragGestures(
                            onDragStart = { drag = 0f },
                            onHorizontalDrag = { _, amount -> drag += amount },
                            onDragEnd = {
                                val threshold = with(density) { 40.dp.toPx() }
                                if (drag > threshold) {
                                    onPrev()
                                } else if (drag < -threshold && !atCurrent) {
                                    onNext()
                                }
                                drag = 0f
                            },
                            onDragCancel = { drag = 0f },
                        )
                    },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GhostButton(
                icon = "chevron_left",
                accessibilityLabel = "Previous month",
                onClick = onPrev,
                size = 36.dp,
            )
            Row(
                modifier =
                    Modifier
                        .height(44.dp)
                        .clickableRole(Role.Button) { onPickDate() }
                        .semantics {
                            contentDescription = "${monthLabel(month)}. Choose a date"
                        }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SnapText(
                    text = monthLabel(month),
                    color = c.text,
                    fontSize = 16f,
                    fontWeight = 600,
                    lineHeight = 20f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MaterialSymbol(
                    name = "calendar_month",
                    tint = c.muted,
                    size = 18.dp,
                )
            }
            Box(modifier = Modifier.alpha(if (atCurrent) 0.35f else 1f)) {
                GhostButton(
                    icon = "chevron_right",
                    accessibilityLabel = "Next month",
                    onClick = onNext,
                    size = 36.dp,
                    enabled = !atCurrent,
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 14.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatCard(
                icon = "account_balance_wallet",
                label = "Expenses",
                value = formatFt(monthTotal),
                main = true,
                accessibilityLabel = "Expenses in ${monthLabel(month)}, ${formatFt(monthTotal)}. Choose a date",
                onPress = onPickDate,
            )
            StatCard(
                icon = "savings",
                label = "Main balance",
                value =
                    if (balance == null) {
                        "Set it"
                    } else if (hidden) {
                        "•••••• Ft"
                    } else {
                        formatFt(balance.balance)
                    },
                negative = balance != null && !hidden && balance.balance < 0,
                accessibilityLabel =
                    when {
                        balance == null -> "Set your main balance"
                        hidden -> "Main balance hidden. Open"
                        else -> "Main balance ${formatFt(balance.balance)}. Open"
                    },
                onPress = onOpenBalance,
                corner =
                    if (balance != null) {
                        {
                            Box(
                                modifier =
                                    Modifier
                                        // RN `hitSlop={12}`: a larger touch area that takes no
                                        // layout space, so the card's top row stays 24 dp tall.
                                        .layout { measurable, constraints ->
                                            val slop = 12.dp.roundToPx()
                                            val placeable = measurable.measure(constraints.offset(2 * slop, 2 * slop))
                                            layout(placeable.width - 2 * slop, placeable.height - 2 * slop) {
                                                placeable.place(-slop, -slop)
                                            }
                                        }.clickableRole(Role.Button) { onToggleHidden() }
                                        .semantics {
                                            contentDescription = if (hidden) "Show balance" else "Hide balance"
                                        }.padding(12.dp),
                            ) {
                                MaterialSymbol(
                                    name =
                                        if (hidden) "visibility_off" else "visibility",
                                    tint = c.muted,
                                    size = 20.dp,
                                )
                            }
                        }
                    } else {
                        null
                    },
            )
            StatCard(
                icon = if (isThisMonth) "today" else "event_note",
                label = if (isThisMonth) "Today" else "Days with expenses",
                value = if (isThisMonth) formatFt(todayTotal) else dayCount.toString(),
                accessibilityLabel =
                    if (isThisMonth) {
                        "Today ${formatFt(todayTotal)}"
                    } else {
                        "$dayCount days with expenses"
                    },
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SnapText(
                text = counts,
                modifier = Modifier.weight(1f, fill = false),
                color = c.muted,
                fontSize = 13f,
                lineHeight = 18f,
            )
            if (!isThisMonth) {
                Spacer(modifier = Modifier.width(12.dp))
                SnapText(
                    text = "Back to this month",
                    modifier =
                        Modifier
                            .clickableRole(Role.Button) { onBackToThisMonth() }
                            .padding(vertical = 4.dp),
                    color = c.link,
                    fontSize = 13f,
                    fontWeight = 600,
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: String,
    label: String,
    value: String,
    main: Boolean = false,
    negative: Boolean = false,
    onPress: (() -> Unit)? = null,
    accessibilityLabel: String,
    corner: (@Composable () -> Unit)? = null,
) {
    val c = LocalSnapPalette.current
    val fg = if (main) Color.White else c.text
    val shape = RoundedCornerShape(20.dp)
    val surface =
        if (main) {
            Modifier.glowShadow(c, shape).kitGradient(c.gradient, shape)
        } else {
            Modifier.cardSurface(c, shape)
        }
    ScalePressable(
        onClick = onPress,
        modifier = Modifier.semantics { contentDescription = accessibilityLabel },
        enabled = onPress != null,
        scaleTo = 0.96f,
        role = Role.Button,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(144.dp)
                    .height(136.dp)
                    .then(surface)
                    .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MaterialSymbol(
                    name = icon,
                    tint = fg,
                    size = 24.dp,
                )
                corner?.invoke()
            }
            SnapText(
                text = label,
                modifier = Modifier.padding(top = 8.dp),
                color = if (main) Color.White else c.muted,
                fontSize = 14f,
                fontWeight = 600,
                lineHeight = 20f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.weight(1f))
            AutoSizeStatValue(
                text = value,
                color = if (negative) c.error else fg,
            )
        }
    }
}

@Composable
private fun Modifier.clickableRole(
    role: Role,
    onClick: () -> Unit,
): Modifier =
    this.clickable(
        interactionSource =
            remember {
                androidx.compose.foundation.interaction
                    .MutableInteractionSource()
            },
        indication = null,
        role = role,
        onClick = onClick,
    )

@Composable
private fun AutoSizeStatValue(
    text: String,
    color: Color,
) {
    val c = LocalSnapPalette.current
    val scaled =
        com.snapspend.core.misc
            .settingsType(18.0, 600, null)
    val family =
        com.snapspend.app.ui.theme
            .fontFamilyFor(scaled.fontFamily)
    val startSize = scaled.fontSize?.toFloat() ?: 17f
    var size by remember(text) { mutableStateOf(startSize) }
    val onLayout: (TextLayoutResult) -> Unit = { result ->
        if (result.hasVisualOverflow && size > 10f) {
            size = maxOf(10f, size - 0.5f)
        }
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        style =
            TextStyle(
                color = color,
                fontSize = size.sp,
                fontFamily = family,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                letterSpacing = (size * 0.02f).sp,
                lineHeight = 22f.sp,
            ).merge(rnTextBox(hasLineHeight = true)),
        onTextLayout = onLayout,
    )
}
