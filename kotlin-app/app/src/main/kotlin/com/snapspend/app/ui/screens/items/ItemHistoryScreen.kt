package com.snapspend.app.ui.screens.items

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.ItemFilters
import com.snapspend.app.data.ItemListRow
import com.snapspend.app.data.ItemSort
import com.snapspend.app.data.ItemSortKey
import com.snapspend.app.data.listItems
import com.snapspend.app.ui.components.LineChartPoint
import com.snapspend.app.ui.components.SimpleLineChart
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.items.PricePoint
import com.snapspend.core.items.PricedRow
import com.snapspend.core.items.priceHistory
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.money.formatFt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun ItemHistoryScreen(
    container: AppContainer,
    key: String,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    var rows by remember { mutableStateOf<List<ItemListRow>?>(null) }
    LaunchedEffect(key, version) {
        rows =
            withContext(Dispatchers.IO) {
                if (key.isEmpty()) {
                    emptyList()
                } else {
                    listItems(
                        db,
                        ItemFilters(normalizedKey = key),
                        ItemSort(ItemSortKey.DATE, "desc"),
                    )
                }
            }
    }
    val currentRows = rows
    val history =
        remember(currentRows) {
            currentRows?.let { list ->
                priceHistory(
                    list.map {
                        PricedRow(
                            date = it.date,
                            time = it.time,
                            store = it.store,
                            quantity = it.quantity,
                            unit = if (it.unit == "kg") ItemUnit.KG else ItemUnit.PCS,
                            unitPrice = it.unitPrice,
                            lineTotal = it.lineTotal,
                        )
                    },
                )
            }
        }
    val latest = currentRows?.firstOrNull()
    val title =
        latest?.let {
            val size = it.sizeLabel
            it.nameEn +
                (
                    if (!size.isNullOrEmpty() && !it.nameEn.lowercase().contains(size.lowercase())) {
                        " $size"
                    } else {
                        ""
                    }
                )
        } ?: "Price history"

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = title, onBack = onBack)
        when {
            currentRows == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.primary)
                }
            }
            history == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SnapText(text = "No purchases of this item yet.", color = c.muted)
                }
            }
            else -> {
                val per = if (history.unit == ItemUnit.KG) "/kg" else ""
                val prices = history.points.map { it.price }
                val maxPrice = prices.maxOrNull() ?: 0L
                val minPrice = prices.minOrNull() ?: 0L
                val yOffset = maxOf(0L, Math.floor((minPrice * 0.8) / 10.0).toLong() * 10L)
                val pointCount = history.points.size
                val chartPoints =
                    history.points.mapIndexed { index, point ->
                        LineChartPoint(
                            value = point.price - yOffset,
                            label =
                                if (index == 0 || index == pointCount - 1 || pointCount <= 6) {
                                    formatLogDate(point.date).take(5)
                                } else {
                                    ""
                                },
                        )
                    }
                val maxValue =
                    maxOf(
                        1L,
                        Math.ceil(((maxPrice - yOffset) * 1.15) / 10.0).toLong() * 10L,
                    )
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                            .padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val originalName = latest?.nameOriginal
                    if (!originalName.isNullOrEmpty()) {
                        SnapText(text = originalName, color = c.muted)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatCard(
                            label = "Last paid",
                            point = history.last,
                            per = per,
                            c = c,
                            modifier = Modifier.weight(1f),
                        )
                        StatCard(
                            label = "Cheapest",
                            point = history.cheapest,
                            per = per,
                            c = c,
                            highlight = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SnapText(
                        text =
                            "Average ${formatFt(history.average)}$per, bought ${history.timesBought} " +
                                "time${if (history.timesBought == 1) "" else "s"}, spent ${formatFt(history.totalSpent)}",
                        color = c.muted,
                    )
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .cardSurface(c, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SnapText(
                            text = "Unit price over time",
                            color = c.text,
                            fontSize = 15f,
                            fontWeight = 700,
                        )
                        SimpleLineChart(
                            points = chartPoints,
                            maxValue = maxValue,
                            formatY = { value -> formatFt(value + yOffset).replace(".00 Ft", "") },
                            color = c.primary,
                            cardColor = c.card,
                            gridColor = c.border,
                            textColor = c.muted,
                            height = 180.dp,
                            yAxisWidth = 56.dp,
                        )
                        if (pointCount == 1) {
                            SnapText(
                                text = "Line appears after 2 purchases.",
                                color = c.muted,
                                fontSize = 13f,
                            )
                        }
                    }
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .cardSurface(c, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SnapText(
                            text = "Purchases",
                            modifier = Modifier.padding(bottom = 2.dp),
                            color = c.text,
                            fontSize = 15f,
                            fontWeight = 700,
                        )
                        history.points.reversed().forEachIndexed { index, point ->
                            if (index > 0) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .height(0.5.dp)
                                            .background(c.border),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StoreAvatar(store = point.store, size = 32)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    SnapText(
                                        text = point.store,
                                        color = c.text,
                                        fontSize = 14f,
                                        fontWeight = 600,
                                    )
                                    SnapText(
                                        text =
                                            "${formatLogDate(point.date)}${point.time?.let { " $it" } ?: ""}, " +
                                                if (history.unit == ItemUnit.KG) {
                                                    "${fixed3(point.quantity)} kg"
                                                } else {
                                                    "${numberText(point.quantity)} pcs"
                                                },
                                        color = c.muted,
                                        fontSize = 13f,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    SnapText(
                                        text = "${formatFt(point.price)}$per",
                                        color = c.text,
                                        fontSize = 14f,
                                        fontWeight = 700,
                                    )
                                    SnapText(
                                        text = "paid ${formatFt(point.lineTotal)}",
                                        color = c.muted,
                                        fontSize = 13f,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    point: PricePoint,
    per: String,
    c: SnapPalette,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    Column(
        modifier =
            modifier
                .then(
                    if (highlight) {
                        Modifier.background(c.okBg, RoundedCornerShape(14.dp))
                    } else {
                        Modifier.cardSurface(c, RoundedCornerShape(14.dp))
                    },
                ).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SnapText(
            text = label,
            color = if (highlight) c.ok else c.muted,
            fontSize = 13f,
            fontWeight = 600,
        )
        SnapText(
            text = "${formatFt(point.price)}$per",
            color = if (highlight) c.ok else c.text,
            fontSize = 17f,
            fontWeight = 700,
        )
        SnapText(
            text = point.store,
            color = c.text,
            fontSize = 13f,
            fontWeight = 500,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        SnapText(text = formatLogDate(point.date), color = c.muted, fontSize = 12f)
    }
}

private fun fixed3(value: Double): String = BigDecimal(value).setScale(3, RoundingMode.HALF_UP).toPlainString()

private fun numberText(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }
