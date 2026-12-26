package com.snapspend.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.categoryVisual
import com.snapspend.core.misc.storeVisual
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun EmptyStateGraphic(
    kind: String = "receipts",
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(modifier = Modifier.size(width = 96.dp, height = 84.dp)) {
            val w = size.width
            val h = size.height
            drawCircle(color = c.primarySoft, radius = w * 34f / 96f, center = Offset(w * 48f / 96f, h * 44f / 84f))
            if (kind == "insights") {
                val barW = w * 10f / 96f
                val radius = CornerRadius(4.dp.toPx())
                drawRoundRect(c.primary.copy(alpha = 0.45f), Offset(w * 28f / 96f, h * 46f / 84f), Size(barW, h * 18f / 84f), radius)
                drawRoundRect(c.primary.copy(alpha = 0.75f), Offset(w * 43f / 96f, h * 34f / 84f), Size(barW, h * 30f / 84f), radius)
                drawRoundRect(c.primary, Offset(w * 58f / 96f, h * 24f / 84f), Size(barW, h * 40f / 84f), radius)
            } else {
                val rx = w * 30f / 96f
                val ry = h * 18f / 84f
                drawRoundRect(
                    color = c.card,
                    topLeft = Offset(rx, ry),
                    size = Size(w * 36f / 96f, h * 48f / 84f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                drawRoundRect(
                    color = c.primary,
                    topLeft = Offset(rx, ry),
                    size = Size(w * 36f / 96f, h * 48f / 84f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx()),
                )
                drawRoundRect(c.primary, Offset(w * 38f / 96f, h * 29f / 84f), Size(w * 20f / 96f, h * 4f / 84f), CornerRadius(2.dp.toPx()))
                drawRoundRect(
                    c.muted.copy(alpha = 0.5f),
                    Offset(w * 38f / 96f, h * 38f / 84f),
                    Size(w * 14f / 96f, h * 3.5f / 84f),
                    CornerRadius(1.75.dp.toPx()),
                )
                drawRoundRect(
                    c.muted.copy(alpha = 0.5f),
                    Offset(w * 38f / 96f, h * 46f / 84f),
                    Size(w * 18f / 96f, h * 3.5f / 84f),
                    CornerRadius(1.75.dp.toPx()),
                )
                drawCircle(c.primary, radius = w * 10f / 96f, center = Offset(w * 66f / 96f, h * 56f / 84f))
                val check =
                    Path().apply {
                        moveTo(w * 62f / 96f, h * 56f / 84f)
                        lineTo(w * 65f / 96f, h * 59f / 84f)
                        lineTo(w * 70f / 96f, h * 53f / 84f)
                    }
                drawPath(
                    path = check,
                    color = c.onPrimary,
                    style =
                        Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
            }
        }
        SnapText(
            text = title,
            modifier = Modifier.padding(top = 4.dp),
            color = c.text,
            fontSize = 15f,
            fontWeight = 600,
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrEmpty()) {
            SnapText(
                text = subtitle,
                modifier = Modifier.padding(top = 2.dp),
                color = c.muted,
                fontSize = 13f,
                lineHeight = 18f,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun CategoryBadge(
    category: String?,
    size: Int = 32,
) {
    val c = LocalSnapPalette.current
    val visual = categoryVisual(category)
    val color = colorFromString(visual.color)
    Box(
        modifier =
            Modifier
                .size(size.dp)
                .background(
                    colorFromString(if (c.dark) visual.bgDark else visual.bgLight),
                    CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        MaterialSymbol(
            name = visual.icon,
            tint = color,
            size = (size * 0.56f).dp,
        )
    }
}

@Composable
fun StoreAvatar(
    store: String,
    size: Int = 30,
) {
    val c = LocalSnapPalette.current
    val visual = storeVisual(store)
    visual.logo?.let { logo ->
        Image(
            painter = painterResource(storeLogoRes(logo)),
            // The name always stands beside it.
            contentDescription = null,
            modifier =
                Modifier
                    .size(size.dp)
                    .clip(CircleShape)
                    .border(0.5.dp, c.border, CircleShape),
        )
        return
    }
    val color = colorFromString(visual.color)
    Box(
        modifier =
            Modifier
                .size(size.dp)
                .background(
                    colorFromString(if (c.dark) visual.bgDark else visual.bgLight),
                    CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        SnapText(
            text = visual.initials,
            color = color,
            fontSize = maxOf(10f, size * 0.38f),
            fontWeight = 700,
        )
    }
}

private fun colorFromString(value: String): Color =
    com.snapspend.app.ui.theme
        .parseColor(value)

/**
 * Fine curved lines like those on a banknote, for the card with the big amount (D157). Two bands of
 * waves cross each other on the right and fade out to the left, so the amount stays easy to read.
 */
@Composable
fun BanknoteBackdrop(modifier: Modifier = Modifier) {
    val c = LocalSnapPalette.current
    val line = if (c.dark) Color(0x4DF5B800) else Color(0x3314110B)
    Spacer(
        modifier =
            modifier.fillMaxSize().drawWithCache {
                val lines = banknoteWaves(size)
                val brush = Brush.horizontalGradient(0.35f to line.copy(alpha = 0f), 1f to line)
                val style = Stroke(width = 0.75.dp.toPx())
                onDrawBehind { drawPath(lines, brush = brush, style = style) }
            },
    )
}

private const val WAVES_PER_BAND = 9
private const val WAVE_STEPS = 72

private fun banknoteWaves(size: Size): Path =
    Path().apply {
        for (band in listOf(0f, PI.toFloat())) {
            for (i in 0 until WAVES_PER_BAND) {
                val place = i / (WAVES_PER_BAND - 1f) - 0.5f
                for (step in 0..WAVE_STEPS) {
                    val t = step / WAVE_STEPS.toFloat()
                    val turn = t * 2.6f * PI.toFloat()
                    // The lines of a band run together and apart again.
                    val spread = 0.36f + 0.22f * cos(turn * 2f)
                    val y = size.height * (0.5f + 0.24f * sin(turn + band) + place * spread)
                    if (step == 0) moveTo(0f, y) else lineTo(size.width * t, y)
                }
            }
        }
    }

@Composable
fun HeroBackdrop(modifier: Modifier = Modifier) {
    val c = LocalSnapPalette.current
    val tint = if (c.dark) Color(0xFFF5B800) else Color(0xFF14110B)
    val a1 = 0.06f
    val a2 = 0.04f
    Canvas(modifier = modifier.fillMaxSize()) {
        val sx = size.width / 400f
        val sy = size.height / 260f
        drawOval(
            color = tint.copy(alpha = a1),
            topLeft = Offset((330f - 95f) * sx, (40f - 95f) * sy),
            size = Size(190f * sx, 190f * sy),
        )
        val wave1 =
            Path().apply {
                moveTo(-10f * sx, 140f * sy)
                quadraticTo(105f * sx, 90f * sy, 215f * sx, 140f * sy)
                quadraticTo(325f * sx, 190f * sy, 415f * sx, 125f * sy)
                lineTo(415f * sx, 270f * sy)
                lineTo(-10f * sx, 270f * sy)
                close()
            }
        drawPath(wave1, tint.copy(alpha = a1))
        val wave2 =
            Path().apply {
                moveTo(-10f * sx, 185f * sy)
                quadraticTo(125f * sx, 130f * sy, 250f * sx, 182f * sy)
                quadraticTo(340f * sx, 212f * sy, 415f * sx, 165f * sy)
                lineTo(415f * sx, 270f * sy)
                lineTo(-10f * sx, 270f * sy)
                close()
            }
        drawPath(wave2, tint.copy(alpha = a2))
        val wave3 =
            Path().apply {
                moveTo(-10f * sx, 225f * sy)
                quadraticTo(150f * sx, 185f * sy, 280f * sx, 220f * sy)
                quadraticTo(350f * sx, 230f * sy, 415f * sx, 208f * sy)
                lineTo(415f * sx, 270f * sy)
                lineTo(-10f * sx, 270f * sy)
                close()
            }
        drawPath(wave3, tint.copy(alpha = a2))
    }
}
