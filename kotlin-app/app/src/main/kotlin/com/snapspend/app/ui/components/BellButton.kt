package com.snapspend.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette

/** Material's filled bell, on a 24 by 24 grid; the app's icon font has only the outline. */
private const val BELL =
    "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2zm6-6v-5c0-3.07-1.63-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5" +
        "s-1.5.67-1.5 1.5v.68C7.64 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z"

/**
 * The bell on Home (D161). With something waiting it is solid, on soft gold, with the number inside
 * the button; it swings once when the number goes up. Without, it is a plain button like the others.
 */
@Composable
fun BellButton(
    count: Int,
    onClick: () -> Unit,
) {
    if (count <= 0) {
        GhostButton(icon = "notifications", accessibilityLabel = "No notifications. Open", onClick = onClick)
        return
    }
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(12.dp)
    val swing = remember { Animatable(0f) }
    // Saveable, so that coming back to Home does not ring again.
    var rungFor by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(count) {
        val more = count > rungFor
        rungFor = count
        if (!more) return@LaunchedEffect
        swing.animateTo(
            0f,
            keyframes {
                delayMillis = 600
                durationMillis = 900
                16f at 120
                -13f at 280
                9f at 440
                -6f at 600
                3f at 750
            },
        )
    }
    Row(
        modifier =
            Modifier
                .height(40.dp)
                .clip(shape)
                .background(c.card)
                .background(c.primarySoft)
                .border(0.75.dp, c.primary.copy(alpha = 0.45f), shape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$count ${if (count == 1) "notification" else "notifications"}. Open"
                }.padding(start = 9.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        FilledBell(color = c.onPrimarySoft, angle = { swing.value })
        SnapText(text = if (count > 9) "9+" else "$count", color = c.onPrimarySoft, fontSize = 15f, fontWeight = 700, lineHeight = 20f)
    }
}

@Composable
private fun FilledBell(
    color: Color,
    angle: () -> Float,
) {
    val path = remember { PathParser().parsePathString(BELL).toPath() }
    Canvas(Modifier.size(22.dp)) {
        // It hangs from its top.
        rotate(angle(), pivot = Offset(size.width / 2, size.height * 0.1f)) {
            scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) { drawPath(path, color) }
        }
    }
}
