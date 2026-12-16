package com.snapspend.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snapspend.app.ui.theme.InterRegular

data class BarChartDatum(
    val value: Long,
    val label: String,
    val color: Color,
)

// gifted-charts leaves room above the top label too.
private val BAR_TOP = 10.dp
private val BAR_LABELS = 24.dp

@Composable
fun SimpleBarChart(
    data: List<BarChartDatum>,
    maxValue: Long,
    formatY: (Long) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    yAxisWidth: Dp = 44.dp,
    sections: Int = 4,
    extraSlots: Float = 0f,
    barWidthFraction: Float = 0.6f,
    startFraction: Float = 0.2f,
    textColor: Color,
    gridColor: Color,
    barRadius: Dp = 5.dp,
    referenceLine: Long? = null,
    referenceLabel: String? = null,
    referenceColor: Color = Color.Unspecified,
    onBarClick: ((Int) -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = textColor, fontSize = 10.sp, fontFamily = InterRegular)
    val axisMax = maxOf(maxValue, 1L)
    val barColorSnapshot = remember(data) { data.map { it.color } }
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                // gifted-charts `height` is the plot area; the x labels sit below it.
                .height(height + BAR_TOP + BAR_LABELS)
                .let { base ->
                    if (onBarClick != null) {
                        base.pointerInput(data, yAxisWidth) {
                            detectTapGestures { tap ->
                                val left = yAxisWidth.toPx()
                                val n = data.size
                                if (n == 0) return@detectTapGestures
                                val slot = (size.width - left) / (n + extraSlots)
                                val index = ((tap.x - left - slot * startFraction) / slot).toInt()
                                if (index in data.indices) onBarClick(index)
                            }
                        }
                    } else {
                        base
                    }
                },
    ) {
        val left = yAxisWidth.toPx()
        val bottom = size.height - BAR_LABELS.toPx()
        val top = BAR_TOP.toPx()
        val chartW = size.width - left
        val chartH = bottom - top
        val n = data.size
        val slot = if (n > 0) chartW / (n + extraSlots) else chartW
        val start = slot * startFraction
        val barW = maxOf(3.dp.toPx(), slot * barWidthFraction)
        val gridStroke = 1.dp.toPx()
        for (section in 0..sections) {
            val y = bottom - chartH * section / sections
            if (section > 0) {
                // gifted-charts rules are dashed by default (dashWidth 4, dashGap 8).
                drawLine(
                    gridColor,
                    Offset(left, y),
                    Offset(size.width, y),
                    gridStroke,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 8.dp.toPx())),
                )
            }
            val value = axisMax * section / sections
            val measured = measurer.measure(formatY(value), labelStyle)
            drawText(
                textLayoutResult = measured,
                topLeft =
                    Offset(
                        x = (left - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                        y = (y - measured.size.height / 2f).coerceIn(0f, bottom - measured.size.height),
                    ),
            )
        }
        drawLine(gridColor, Offset(left, bottom), Offset(size.width, bottom), gridStroke)

        for (i in 0 until n) {
            val datum = data[i]
            val x = left + start + slot * i
            val barHeight = (chartH * datum.value.toDouble() / axisMax).toFloat().coerceIn(0f, chartH)
            if (barHeight > 0f) {
                val radius = minOf(barRadius.toPx(), barW / 2f, barHeight / 2f)
                drawRoundRect(
                    color = barColorSnapshot[i],
                    topLeft = Offset(x, bottom - barHeight),
                    size = Size(barW, barHeight),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            if (datum.label.isNotEmpty()) {
                val measured = measurer.measure(datum.label, labelStyle)
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(x + barW / 2f - measured.size.width / 2f, bottom + 8.dp.toPx()),
                )
            }
        }

        val ref = referenceLine
        if (ref != null && ref > 0L) {
            val y = bottom - chartH * (ref.toDouble() / axisMax).toFloat().coerceIn(0f, 1f)
            drawLine(
                color = referenceColor,
                start = Offset(left, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )
            if (!referenceLabel.isNullOrEmpty()) {
                val measured =
                    measurer.measure(
                        referenceLabel,
                        labelStyle.copy(color = referenceColor),
                    )
                drawText(
                    textLayoutResult = measured,
                    topLeft =
                        Offset(
                            x = (size.width - measured.size.width - 2.dp.toPx()).coerceAtLeast(left),
                            y = (y - measured.size.height - 2.dp.toPx()).coerceAtLeast(top),
                        ),
                )
            }
        }
    }
}

data class LineChartPoint(
    val value: Long,
    val label: String,
)

@Composable
fun SimpleLineChart(
    points: List<LineChartPoint>,
    maxValue: Long,
    formatY: (Long) -> String,
    color: Color,
    cardColor: Color,
    gridColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    yAxisWidth: Dp = 56.dp,
    sections: Int = 4,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = textColor, fontSize = 11.sp, fontFamily = InterRegular)
    val axisMax = maxOf(maxValue, 1L)
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val left = yAxisWidth.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        val chartW = size.width - left
        val chartH = bottom - top
        val gridStroke = 1.dp.toPx()
        for (section in 0..sections) {
            val y = bottom - chartH * section / sections
            if (section > 0) {
                // gifted-charts rules are dashed by default (dashWidth 4, dashGap 8).
                drawLine(
                    gridColor,
                    Offset(left, y),
                    Offset(size.width, y),
                    gridStroke,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 8.dp.toPx())),
                )
            }
            val value = axisMax * section / sections
            val measured = measurer.measure(formatY(value), labelStyle)
            drawText(
                textLayoutResult = measured,
                topLeft =
                    Offset(
                        x = (left - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                        y = (y - measured.size.height / 2f).coerceIn(0f, bottom - measured.size.height),
                    ),
            )
        }
        drawLine(gridColor, Offset(left, bottom), Offset(size.width, bottom), gridStroke)

        if (points.isEmpty()) return@Canvas
        val n = points.size
        val pad = 16.dp.toPx()
        val usable = (chartW - pad * 2).coerceAtLeast(1f)

        fun xAt(index: Int): Float = if (n == 1) left + chartW / 2f else left + pad + usable * index / (n - 1)

        fun yAt(value: Long): Float = bottom - chartH * (value.toDouble() / axisMax).toFloat().coerceIn(0f, 1f)
        val coords = points.mapIndexed { index, point -> Offset(xAt(index), yAt(point.value)) }
        if (n > 1) {
            val line =
                Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) lineTo(coords[i].x, coords[i].y)
                }
            val area =
                Path().apply {
                    moveTo(coords.first().x, bottom)
                    lineTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) lineTo(coords[i].x, coords[i].y)
                    lineTo(coords.last().x, bottom)
                    close()
                }
            drawPath(
                path = area,
                brush =
                    Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.22f), cardColor.copy(alpha = 0.02f)),
                        startY = top,
                        endY = bottom,
                    ),
            )
            drawPath(
                path = line,
                color = color,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        for (index in coords.indices) {
            val point = coords[index]
            drawCircle(color = color, radius = 4.dp.toPx(), center = point)
            val label = points[index].label
            if (label.isNotEmpty()) {
                val measured = measurer.measure(label, labelStyle)
                drawText(
                    textLayoutResult = measured,
                    topLeft =
                        Offset(
                            x = (point.x - measured.size.width / 2f).coerceIn(left, size.width - measured.size.width),
                            y = bottom + 4.dp.toPx(),
                        ),
                )
            }
        }
    }
}
