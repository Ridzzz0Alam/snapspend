package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.MainBalance
import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatFt
import com.snapspend.core.money.formatMoney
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
    dayCount: Int,
    balance: MainBalance?,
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
    val density = LocalDensity.current
    var drag by remember { mutableFloatStateOf(0f) }
    val swipeMonth =
        Modifier.pointerInput(atCurrent, onPrev, onNext) {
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
        }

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
                    .then(swipeMonth),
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

        val cardShape = RoundedCornerShape(24.dp)
        val borderColor = c.heroBorder
        val cardSurface =
            if (borderColor != null) {
                Modifier
                    .kitGradient(c.heroGradient, cardShape)
                    .border(1.25.dp, borderColor, cardShape)
            } else {
                Modifier
                    .glowShadow(c, cardShape)
                    .kitGradient(c.heroGradient, cardShape)
            }
        val amount = balance?.total
        // Cards in EUR or USD aren't converted (D117), so they stand below the total.
        val othersText = otherTotalsText(balance?.others.orEmpty())
        val otherCards = if (hidden || othersText.isEmpty()) null else "+ $othersText"
        val balanceValue =
            when {
                balance == null || amount == null -> "Set it"
                hidden -> "•••••• ${if (balance.currency == Currency.HUF) "Ft" else balance.currency.name}"
                else -> formatMoney(amount, balance.currency)
            }
        val balanceNegative = amount != null && !hidden && amount < 0
        val balanceA11y =
            when {
                balance == null || amount == null -> "Set your main balance"
                hidden -> "Main balance hidden. Open"
                else -> "Main balance ${formatMoney(amount, balance.currency)}${otherCards?.let { " $it" } ?: ""}. Open"
            }

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 14.dp, bottom = 14.dp)
                    .then(swipeMonth)
                    .then(cardSurface),
        ) {
            HoneycombBackdrop(modifier = Modifier.matchParentSize())
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickableRole(Role.Button) { onOpenBalance() }
                            .semantics { contentDescription = balanceA11y },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SnapText(
                                text = "Main balance",
                                color = c.heroSub,
                                fontSize = 13f,
                                fontWeight = 500,
                                lineHeight = 18f,
                                maxLines = 1,
                            )
                            if (amount != null) {
                                Box(
                                    modifier =
                                        Modifier
                                            .hitSlop(10.dp)
                                            .clickableRole(Role.Button) { onToggleHidden() }
                                            .semantics {
                                                contentDescription = if (hidden) "Show balance" else "Hide balance"
                                            }.padding(10.dp),
                                ) {
                                    MaterialSymbol(
                                        name = if (hidden) "visibility_off" else "visibility",
                                        tint = c.heroSub,
                                        size = 17.dp,
                                    )
                                }
                            }
                        }
                        if (!isThisMonth) {
                            SnapText(
                                text = "Back to this month",
                                modifier =
                                    Modifier
                                        .hitSlop(14.dp)
                                        .clickableRole(Role.Button) { onBackToThisMonth() }
                                        .padding(14.dp),
                                color = c.heroAccent,
                                fontSize = 12f,
                                fontWeight = 600,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SnapText(
                        text = balanceValue,
                        modifier = Modifier.fillMaxWidth(),
                        color = if (balanceNegative) c.heroNegative else c.heroAccent,
                        fontSize = 32f,
                        fontWeight = 700,
                        lineHeight = 38f,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        autoShrink = true,
                    )
                    if (otherCards != null) {
                        SnapText(
                            text = otherCards,
                            color = c.heroSub,
                            fontSize = 14f,
                            fontWeight = 600,
                            lineHeight = 20f,
                            maxLines = 1,
                            autoShrink = true,
                        )
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                            .height(0.75.dp)
                            .background(c.heroDivider),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .clickableRole(Role.Button) { onPickDate() }
                                .semantics {
                                    contentDescription =
                                        "Expenses in ${monthLabel(month)}, ${formatFt(monthTotal)}. Choose a date"
                                },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SnapText(
                            text =
                                if (isThisMonth) {
                                    "Spent this month"
                                } else {
                                    "Spent in ${monthLabel(month, short = true)}"
                                },
                            color = c.heroSub,
                            fontSize = 12f,
                            fontWeight = 500,
                            lineHeight = 16f,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        AutoSizeStatValue(
                            text = formatFt(monthTotal),
                            color = c.heroFg,
                        )
                        if (others.isNotEmpty()) {
                            SnapText(
                                text = "Also $others",
                                color = c.heroSub,
                                fontSize = 11f,
                                lineHeight = 14f,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Box(
                        modifier =
                            Modifier
                                .padding(horizontal = 16.dp)
                                .width(0.75.dp)
                                .height(40.dp)
                                .background(c.heroDivider),
                    )

                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .semantics(mergeDescendants = true) {
                                    contentDescription =
                                        if (isThisMonth) {
                                            "Today ${formatFt(todayTotal)}"
                                        } else {
                                            "$dayCount days with expenses"
                                        }
                                },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SnapText(
                            text = if (isThisMonth) "Today" else "Active days",
                            color = c.heroSub,
                            fontSize = 12f,
                            fontWeight = 500,
                            lineHeight = 16f,
                            maxLines = 1,
                        )
                        AutoSizeStatValue(
                            text =
                                if (isThisMonth) {
                                    formatFt(todayTotal)
                                } else {
                                    "$dayCount ${if (dayCount == 1) "day" else "days"}"
                                },
                            color = c.heroFg,
                        )
                    }
                }
            }
        }
    }
}

/**
 * React Native's `hitSlop`: a larger touch area that takes no layout space. Put it before the
 * click modifier and pad the content by the same [slop].
 */
private fun Modifier.hitSlop(slop: Dp): Modifier =
    layout { measurable, constraints ->
        val px = slop.roundToPx()
        val placeable = measurable.measure(constraints.offset(2 * px, 2 * px))
        layout(placeable.width - 2 * px, placeable.height - 2 * px) {
            placeable.place(-px, -px)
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
    SnapText(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        color = color,
        fontSize = 17f,
        fontWeight = 600,
        lineHeight = 22f,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        autoShrink = true,
    )
}
