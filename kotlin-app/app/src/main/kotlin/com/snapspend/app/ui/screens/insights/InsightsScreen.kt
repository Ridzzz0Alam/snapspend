package com.snapspend.app.ui.screens.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.toReceiptData
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.BarChartDatum
import com.snapspend.app.ui.components.CategoryBadge
import com.snapspend.app.ui.components.EmptyStateGraphic
import com.snapspend.app.ui.components.GhostButton
import com.snapspend.app.ui.components.HoneycombBackdrop
import com.snapspend.app.ui.components.Segmented
import com.snapspend.app.ui.components.SimpleBarChart
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.glowShadow
import com.snapspend.app.ui.components.kitGradient
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.parseColor
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.misc.categoryVisual
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.ADJUSTMENTS_LABEL
import com.snapspend.core.totals.LabelTotal
import com.snapspend.core.totals.dailyTotals
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.monthStats
import com.snapspend.core.totals.monthlyTotals
import com.snapspend.core.totals.paceLabel
import com.snapspend.core.totals.sumTotals
import com.snapspend.core.totals.topItems
import com.snapspend.core.totals.totalsByCard
import com.snapspend.core.totals.totalsByCategory
import com.snapspend.core.totals.totalsByStore
import com.snapspend.core.totals.weekdayShort
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.atan2
import kotlin.math.sqrt

private fun oneDecimal(value: Double): String = BigDecimal(value).setScale(1, RoundingMode.HALF_UP).toPlainString().removeSuffix(".0")

private fun compact(n: Long): String {
    if (n >= 1_000_000L) return "${oneDecimal(n / 1_000_000.0)}M"
    if (n >= 1000L) return "${oneDecimal(n / 1000.0)}k"
    return Math.round(n.toDouble()).toString()
}

@Composable
fun InsightsScreen(
    container: AppContainer,
    onOpenHistory: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: InsightsViewModel = appViewModel { InsightsViewModel(container) }
    val data by vm.data.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refreshToday()
        onPauseOrDispose { }
    }
    val current = data
    if (current == null) {
        Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
            TopBar(title = "Insights")
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        }
        return
    }
    val months = current.months
    var selected by remember { mutableStateOf(months.last()) }
    if (selected !in months) selected = months.last()
    var view by remember { mutableStateOf("year") }
    var focusedCat by remember { mutableStateOf<String?>(null) }
    val all =
        remember(current.all) {
            current.all.map { it.toReceiptData() }
        }
    val monthly = remember(all, months) { monthlyTotals(all, months) }
    val inMonth = remember(all, selected) { all.filter { it.date.startsWith(selected) } }
    val stores = remember(inMonth) { totalsByStore(inMonth) }
    val categories = remember(inMonth) { totalsByCategory(inMonth) }
    val cards = remember(inMonth) { totalsByCard(inMonth) }
    val top = remember(all) { topItems(all, 10) }
    val monthTotal = remember(inMonth) { sumTotals(inMonth) }
    val index = months.indexOf(selected)
    val maxMonth = maxOf(monthly.maxOfOrNull { it.total } ?: 0L, 1L)
    val density = androidx.compose.ui.platform.LocalDensity.current
    var drag by remember { mutableFloatStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Insights")
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 48.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 14.dp, bottom = 4.dp)
                        .pointerInput(selected, months) {
                            detectHorizontalDragGestures(
                                onDragStart = { drag = 0f },
                                onHorizontalDrag = { _, amount -> drag += amount },
                                onDragEnd = {
                                    val threshold = with(density) { 40.dp.toPx() }
                                    val at = months.indexOf(selected)
                                    if (drag > threshold && at > 0) {
                                        selected = months[at - 1]
                                    } else if (drag < -threshold && at < months.size - 1) {
                                        selected = months[at + 1]
                                    }
                                    drag = 0f
                                },
                                onDragCancel = { drag = 0f },
                            )
                        },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(modifier = Modifier.alpha(if (index <= 0) 0.35f else 1f)) {
                    GhostButton(
                        icon = "chevron_left",
                        accessibilityLabel = "Previous month",
                        onClick = { if (index > 0) selected = months[index - 1] },
                        size = 36.dp,
                        enabled = index > 0,
                    )
                }
                SnapText(
                    text = monthLabel(selected),
                    color = c.text,
                    fontSize = 16f,
                    fontWeight = 600,
                )
                Box(modifier = Modifier.alpha(if (index >= months.size - 1) 0.35f else 1f)) {
                    GhostButton(
                        icon = "chevron_right",
                        accessibilityLabel = "Next month",
                        onClick = { if (index < months.size - 1) selected = months[index + 1] },
                        size = 36.dp,
                        enabled = index < months.size - 1,
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val shape = RoundedCornerShape(20.dp)
                val borderColor = c.heroBorder
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (borderColor != null) {
                                    Modifier
                                        .kitGradient(c.heroGradient, shape)
                                        .border(1.25.dp, borderColor, shape)
                                } else {
                                    Modifier
                                        .glowShadow(c, shape)
                                        .kitGradient(c.heroGradient, shape)
                                },
                            ),
                ) {
                    HoneycombBackdrop(modifier = Modifier.matchParentSize())
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SnapText(
                            text = "Total expenses",
                            color = c.heroSub,
                            fontSize = 13f,
                            fontWeight = 500,
                        )
                        SnapText(
                            text = formatFt(monthTotal),
                            // Old `monthAmount` / `monthSub`: marginTop 2 on top of the 2 dp gap.
                            modifier = Modifier.padding(top = 2.dp),
                            color = c.heroAccent,
                            fontSize = 28f,
                            fontWeight = 700,
                            maxLines = 1,
                            autoShrink = true,
                        )
                        SnapText(
                            text =
                                "${inMonth.size} expense${if (inMonth.size == 1) "" else "s"} in ${monthLabel(selected)}",
                            modifier = Modifier.padding(top = 2.dp),
                            color = c.heroSub,
                            fontSize = 12f,
                        )
                    }
                }
                Segmented(
                    options = listOf("year", "month"),
                    value = view,
                    onChange = { view = it },
                    label = { if (it == "year") "12 months" else "Month" },
                )
                if (view == "year") {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .cardSurface(c, RoundedCornerShape(20.dp))
                                .padding(vertical = 14.dp, horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SnapText(
                            text = "Last 12 months",
                            color = c.text,
                            fontSize = 15f,
                            fontWeight = 700,
                        )
                        SimpleBarChart(
                            data =
                                monthly.map { m ->
                                    BarChartDatum(
                                        value = m.total,
                                        label = monthLabel(m.month, short = true).take(1),
                                        color =
                                            if (m.month == selected) {
                                                c.primary
                                            } else if (c.dark) {
                                                Color(0xFF36332F)
                                            } else {
                                                Color(0xFFDDD8CF)
                                            },
                                    )
                                },
                            maxValue =
                                if (maxMonth > 0) {
                                    ((Math.ceil(maxMonth * 1.1 / 1000.0)).toLong() * 1000L).coerceAtLeast(1000L)
                                } else {
                                    1000L
                                },
                            formatY = ::compact,
                            textColor = c.muted,
                            gridColor = c.border,
                            height = 160.dp,
                            yAxisWidth = 44.dp,
                            barRadius = 5.dp,
                            onBarClick = { i ->
                                monthly.getOrNull(i)?.let { selected = it.month }
                            },
                        )
                    }
                } else {
                    MonthChart(
                        receipts = all,
                        month = selected,
                        today = current.today,
                        c = c,
                    )
                }
                if (inMonth.isEmpty()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .cardSurface(c, RoundedCornerShape(20.dp))
                                .padding(14.dp),
                    ) {
                        EmptyStateGraphic(
                            kind = "insights",
                            title = "No spending this month",
                            subtitle = "Scan a receipt or switch months to see your breakdown.",
                        )
                    }
                } else {
                    CategoryDonut(
                        categories = categories,
                        monthTotal = monthTotal,
                        focused = focusedCat,
                        onFocus = { focusedCat = it },
                        c = c,
                    )
                    Section(
                        title = "By store",
                        kind = "store",
                        rows = stores.map { InsightBarRow(it.label, it.total, null) },
                        monthTotal = monthTotal,
                        c = c,
                    )
                    Section(
                        title = "By category",
                        kind = "category",
                        rows = categories.map { InsightBarRow(it.label, it.total, null) },
                        monthTotal = monthTotal,
                        c = c,
                    )
                    Section(
                        title = "By card",
                        rows =
                            cards.map { k ->
                                InsightBarRow(
                                    label = if (k.card != null) "•••• ${k.card}" else "No card (cash / unknown)",
                                    total = k.total,
                                    note = "${k.count} expense${if (k.count == 1) "" else "s"}",
                                )
                            },
                        monthTotal = monthTotal,
                        c = c,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .cardSurface(c, RoundedCornerShape(20.dp))
                            .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SnapText(
                        text = "Most bought (last 12 months)",
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 700,
                    )
                    if (top.isEmpty()) {
                        SnapText(text = "No items yet.", color = c.muted)
                    }
                    top.forEachIndexed { i, t ->
                        if (i > 0) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(c.border),
                            )
                        }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onOpenHistory(t.key) }
                                    .padding(vertical = 4.dp)
                                    .semantics {
                                        contentDescription =
                                            "${t.name}, bought ${t.count} times. Price history"
                                    },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(26.dp)
                                        .background(c.primarySoft, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                SnapText(
                                    text = (i + 1).toString(),
                                    color = c.onPrimarySoft,
                                    fontSize = 12f,
                                    fontWeight = 700,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                SnapText(
                                    text = t.name,
                                    color = c.text,
                                    fontSize = 14f,
                                    fontWeight = 600,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                SnapText(
                                    text =
                                        "Bought ${t.count} time${if (t.count == 1) "" else "s"}, average " +
                                            "${formatFt(t.averagePrice)}${if (t.unit == ItemUnit.KG) "/kg" else ""}",
                                    color = c.muted,
                                    fontSize = 13f,
                                )
                            }
                            SnapText(
                                text = formatFt(t.totalSpent),
                                color = c.text,
                                fontSize = 14f,
                                fontWeight = 700,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthChart(
    receipts: List<ReceiptData>,
    month: String,
    today: String,
    c: com.snapspend.app.ui.theme.SnapPalette,
) {
    val days = remember(receipts, month) { dailyTotals(receipts, month) }
    val stats = remember(receipts, month, today) { monthStats(receipts, month, today) }
    var picked by remember(month) { mutableStateOf<Int?>(null) }
    val max = maxOf(days.maxOrNull() ?: 0L, 1L)
    val todayIndex =
        if (today.startsWith(month)) {
            today
                .drop(8)
                .take(2)
                .toIntOrNull()
                ?.minus(1) ?: -1
        } else {
            -1
        }
    val pickedDate = picked?.let { "$month-${(it + 1).toString().padStart(2, '0')}" }
    val pace = paceLabel(stats.total, stats.previousSamePoint)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .cardSurface(c, RoundedCornerShape(20.dp))
                    .padding(vertical = 14.dp, horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SnapText(
                text =
                    if (pickedDate != null) {
                        "${weekdayShort(pickedDate)} ${formatLogDate(pickedDate)}, ${formatFt(days.getOrNull(picked ?: 0) ?: 0L)}"
                    } else {
                        "Tap a day to see its total"
                    },
                color = if (pickedDate != null) c.text else c.muted,
                fontSize = 12f,
                fontWeight = 500,
            )
            SimpleBarChart(
                data =
                    days.mapIndexed { i, total ->
                        BarChartDatum(
                            value = total,
                            label = if (i == 0 || (i + 1) % 5 == 0) (i + 1).toString() else "",
                            color =
                                when {
                                    // Not `warn`: in dark mode that is the same yellow as today's bar.
                                    i == picked -> c.chartColors[2]
                                    i == todayIndex -> c.primary
                                    total > 0L -> if (c.dark) Color(0xFF7D776E) else Color(0xFFA8A29A)
                                    else -> Color.Transparent
                                },
                        )
                    },
                maxValue =
                    if (max > 0) {
                        (Math.ceil(max * 1.15 / 1000.0).toLong() * 1000L).coerceAtLeast(1000L)
                    } else {
                        1000L
                    },
                formatY = ::compact,
                textColor = c.muted,
                gridColor = c.border,
                height = 160.dp,
                yAxisWidth = 44.dp,
                extraSlots = 1.5f,
                barWidthFraction = 0.62f,
                startFraction = 0.2f,
                barRadius = 4.dp,
                referenceLine = if (stats.dailyAverage > 0) stats.dailyAverage else null,
                referenceLabel = if (stats.dailyAverage > 0) "avg ${compact(stats.dailyAverage)}" else null,
                referenceColor = c.ok,
                onBarClick = { i -> picked = if (picked == i) null else i },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(
                    label = "Daily average",
                    value = formatFt(stats.dailyAverage),
                    modifier = Modifier.weight(1f),
                    c = c,
                )
                Tile(
                    label = "Biggest day",
                    value = stats.biggest?.let { formatFt(it.total) } ?: "None",
                    note =
                        stats.biggest?.let {
                            "${weekdayShort(it.date)} ${formatLogDate(it.date).take(5)}"
                        },
                    modifier = Modifier.weight(1f),
                    c = c,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val noSpend = stats.elapsedDays - stats.activeDays
                Tile(
                    label = "Spending days",
                    value = "${stats.activeDays} of ${if (stats.elapsedDays > 0) stats.elapsedDays else days.size}",
                    note =
                        if (stats.elapsedDays > 0) {
                            "$noSpend no-spend day${if (noSpend == 1) "" else "s"}"
                        } else {
                            null
                        },
                    modifier = Modifier.weight(1f),
                    c = c,
                )
                val tone =
                    when {
                        pace == null || pace == "same" -> "none"
                        pace.startsWith("+") -> "up"
                        else -> "down"
                    }
                Tile(
                    label = "Pace vs last month",
                    value = pace ?: "No data",
                    note = if (pace != null) "${formatFt(stats.previousSamePoint)} by day ${stats.elapsedDays}" else null,
                    tone = tone,
                    modifier = Modifier.weight(1f),
                    c = c,
                )
            }
        }
    }
}

@Composable
private fun Tile(
    label: String,
    value: String,
    c: com.snapspend.app.ui.theme.SnapPalette,
    modifier: Modifier = Modifier,
    note: String? = null,
    tone: String = "none",
) {
    val color =
        when (tone) {
            "up" -> c.error
            "down" -> c.ok
            else -> c.text
        }
    Column(
        modifier =
            modifier
                .cardSurface(c, RoundedCornerShape(14.dp))
                .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SnapText(text = label, color = c.muted, fontSize = 12f, fontWeight = 500)
        SnapText(
            text = value,
            color = color,
            fontSize = 16f,
            fontWeight = 700,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (note != null) {
            SnapText(
                text = note,
                color = c.muted,
                fontSize = 11f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryDonut(
    categories: List<LabelTotal>,
    monthTotal: Long,
    focused: String?,
    onFocus: (String?) -> Unit,
    c: com.snapspend.app.ui.theme.SnapPalette,
) {
    val positive = categories.filter { it.total > 0 && it.label != ADJUSTMENTS_LABEL }
    if (positive.isEmpty()) return
    val sum = positive.sumOf { it.total }
    val active = positive.firstOrNull { it.label == focused }
    val slices = positive.map { it to parseColor(categoryVisual(it.label).color) }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .cardSurface(c, RoundedCornerShape(20.dp))
                .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SnapText(text = "Spending mix", color = c.text, fontSize = 15f, fontWeight = 700)
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val ringSize = 190.dp
                Canvas(
                    modifier =
                        Modifier
                            .size(ringSize)
                            .pointerInput(slices, focused) {
                                detectTapGestures { tap ->
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    val dx = tap.x - center.x
                                    val dy = tap.y - center.y
                                    val radius = sqrt(dx * dx + dy * dy)
                                    val outer = 78.dp.toPx()
                                    val inner = 52.dp.toPx()
                                    if (radius < inner || radius > outer + 12.dp.toPx()) return@detectTapGestures
                                    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0
                                    if (angle < 0) angle += 360.0
                                    var start = 0.0
                                    for ((item, _) in slices) {
                                        val sweep = 360.0 * item.total / sum
                                        if (angle >= start && angle < start + sweep) {
                                            onFocus(if (item.label == focused) null else item.label)
                                            break
                                        }
                                        start += sweep
                                    }
                                }
                            },
                ) {
                    // gifted-charts `radius={78} innerRadius={52}`: a 26 dp ring centred 65 dp out.
                    val radius = 65.dp.toPx()
                    val stroke = 26.dp.toPx()
                    var startAngle = -90f
                    for ((item, color) in slices) {
                        val sweep = 360f * item.total / sum
                        val dimmed = active != null && item.label != active.label
                        drawArc(
                            color = if (dimmed) color.copy(alpha = 0.55f) else color,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = stroke, cap = StrokeCap.Butt),
                        )
                        startAngle += sweep
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    SnapText(
                        text = active?.label ?: "Total",
                        color = c.muted,
                        fontSize = 11f,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SnapText(
                        text = formatFt(active?.total ?: monthTotal),
                        // Inside the ring, with some air left and right.
                        modifier = Modifier.widthIn(max = 100.dp),
                        color = c.text,
                        fontSize = 14f,
                        fontWeight = 700,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoShrink = true,
                    )
                    if (active != null && sum > 0) {
                        SnapText(
                            text = "${Math.round(active.total.toDouble() / sum * 100)}%",
                            color = c.link,
                            fontSize = 11f,
                            fontWeight = 600,
                        )
                    }
                }
            }
            SnapText(
                text = "Tap a slice to highlight a category",
                modifier = Modifier.fillMaxWidth(),
                color = c.muted,
                fontSize = 11f,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private data class InsightBarRow(
    val label: String,
    val total: Long,
    val note: String?,
)

@Composable
private fun Section(
    title: String,
    rows: List<InsightBarRow>,
    monthTotal: Long,
    c: com.snapspend.app.ui.theme.SnapPalette,
    kind: String? = null,
) {
    val max = maxOf(rows.maxOfOrNull { Math.abs(it.total) } ?: 0L, 1L)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .cardSurface(c, RoundedCornerShape(20.dp))
                .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SnapText(text = title, color = c.text, fontSize = 15f, fontWeight = 700)
        rows.forEachIndexed { i, row ->
            val negative = row.total < 0L
            val barColor =
                when {
                    row.label == ADJUSTMENTS_LABEL || negative -> c.ok
                    kind == "category" -> parseColor(categoryVisual(row.label).color)
                    else -> c.chartColors[i % c.chartColors.size]
                }
            val pct =
                if (monthTotal > 0) {
                    Math.round(Math.abs(row.total).toDouble() / monthTotal * 100).toInt()
                } else {
                    0
                }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (kind == "category" && row.label != ADJUSTMENTS_LABEL) {
                        CategoryBadge(category = row.label, size = 26)
                    } else if (kind == "store") {
                        StoreAvatar(store = row.label, size = 26)
                    }
                    SnapText(
                        text = row.label + (row.note?.let { "  $it" } ?: ""),
                        modifier = Modifier.weight(1f),
                        color = c.text,
                        fontSize = 13f,
                        fontWeight = 500,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SnapText(
                        text =
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = if (negative) c.ok else c.text)) {
                                    append(formatFt(row.total))
                                }
                                if (pct > 0) {
                                    withStyle(SpanStyle(color = c.muted)) { append("  $pct%") }
                                }
                            },
                        color = c.text,
                        fontSize = 13f,
                        fontWeight = 600,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .background(c.field, RoundedCornerShape(999.dp)),
                ) {
                    val fraction = maxOf(0.02f, (Math.abs(row.total).toDouble() / max).toFloat()).coerceAtMost(1f)
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(6.dp)
                                .background(barColor, RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}
