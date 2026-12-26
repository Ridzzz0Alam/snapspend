package com.snapspend.app.ui.screens.offline

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.network.NetworkMonitor
import com.snapspend.app.network.OfflineReason
import com.snapspend.app.network.offlineReason
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.theme.LocalSnapPalette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Why the phone is offline and the way back (D150). Changes by itself once the internet is back. */
@Composable
fun OfflineScreen(
    monitor: NetworkMonitor,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val online by monitor.online.collectAsStateWithLifecycle()
    var reason by remember { mutableStateOf(offlineReason(context)) }
    LaunchedEffect(online) {
        while (!online) {
            reason = offlineReason(context)
            delay(1_000)
        }
    }
    OfflineContent(
        reason = if (online) null else reason,
        onBack = onBack,
        onGoOnline = { goOnline(context, reason) },
        onSettings = { context.openSettings(Settings.ACTION_WIRELESS_SETTINGS) },
    )
}

/** Android's own small panel with the Wi-Fi and mobile data switches, over the app (Android 10+). */
private fun goOnline(
    context: Context,
    reason: OfflineReason,
) {
    when {
        reason == OfflineReason.AIRPLANE_MODE -> context.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> context.openSettings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        else -> context.openSettings(Settings.ACTION_WIFI_SETTINGS)
    }
}

private fun Context.openSettings(action: String) {
    try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

/** [reason] is null when the phone is online. [animate] is off in tests, where the endless wave never lets the screen settle. */
@Composable
internal fun OfflineContent(
    reason: OfflineReason?,
    onBack: () -> Unit,
    onGoOnline: () -> Unit,
    onSettings: () -> Unit,
    animate: Boolean = true,
) {
    val c = LocalSnapPalette.current
    val online = reason == null
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Connection", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SignalHoneycomb(
                online = online,
                animate = animate,
                icon =
                    when (reason) {
                        null -> "wifi"
                        OfflineReason.AIRPLANE_MODE -> "airplanemode_active"
                        else -> "wifi_off"
                    },
            )
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SnapText(
                    text = if (online) "You're back online" else "You're currently offline",
                    modifier = Modifier.semantics { heading() },
                    color = c.text,
                    fontSize = 24f,
                    fontWeight = 700,
                    textAlign = TextAlign.Center,
                )
                SnapText(
                    text =
                        when (reason) {
                            null -> "Everything works again."
                            OfflineReason.AIRPLANE_MODE -> "Airplane mode is on."
                            OfflineReason.WIFI_WITHOUT_INTERNET -> "Wi-Fi is connected, but it has no internet."
                            OfflineReason.NO_CONNECTION -> "No Wi-Fi or mobile data."
                        },
                    color = c.muted,
                    fontSize = 15f,
                    lineHeight = 21f,
                    textAlign = TextAlign.Center,
                )
            }
            if (online) {
                SnapButton(label = "Done", onClick = onBack, modifier = Modifier.fillMaxWidth())
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SnapButton(label = "Go online", onClick = onGoOnline, modifier = Modifier.fillMaxWidth())
                    SnapButton(
                        label = "Internet settings",
                        kind = ButtonKind.SECONDARY,
                        onClick = onSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().cardSurface(c).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatusRow("check_circle", c.ok, "Adding expenses by hand")
                    StatusRow("check_circle", c.ok, "Your expenses, balances and analytics")
                    StatusRow("schedule", c.warn, "Reading receipts needs internet")
                    StatusRow("schedule", c.warn, "Sync starts again when you're online")
                }
            }
        }
    }
}

@Composable
private fun StatusRow(
    icon: String,
    tint: Color,
    text: String,
) {
    val c = LocalSnapPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MaterialSymbol(name = icon, tint = tint, size = 20.dp)
        SnapText(text = text, modifier = Modifier.weight(1f), color = c.text, fontSize = 14f, lineHeight = 20f)
    }
}

/** A cell of the honeycomb around the middle one; [ring] is 0 for the middle. */
private data class Cell(
    val q: Int,
    val r: Int,
) {
    val ring = max(max(abs(q), abs(r)), abs(q + r))
}

private const val RINGS = 2

private val CELLS =
    (-RINGS..RINGS).flatMap { q -> (-RINGS..RINGS).map { r -> Cell(q, r) } }.filter { it.ring <= RINGS }

/** Where the wave stands when it doesn't move: just past the first ring. */
private const val STILL_WAVE = 0.3f

@Composable
private fun searchWave(): Float {
    val wave by rememberInfiniteTransition(label = "search").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "wave",
    )
    return wave
}

/** Home's honeycomb, looking for a signal: a wave runs outwards. Online, every cell is filled green. */
@Composable
private fun SignalHoneycomb(
    online: Boolean,
    animate: Boolean,
    icon: String,
) {
    val c = LocalSnapPalette.current
    val color by animateColorAsState(if (online) c.ok else c.primary, tween(500), label = "signal")
    val wave = if (animate && !online) searchWave() else STILL_WAVE
    Box(modifier = Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = size.width / (2 * RINGS + 1)
            val radius = step / sqrt(3f)
            for (cell in CELLS) {
                val center =
                    Offset(
                        x = size.width / 2 + step * (cell.q + cell.r / 2f),
                        y = size.height / 2 + radius * 1.5f * cell.r,
                    )
                // Brightest when the wave passes the cell's ring, then it fades.
                val since = (wave - cell.ring * 0.22f + 1f) % 1f
                val glow =
                    when {
                        online -> 0.30f - cell.ring * 0.07f
                        cell.ring == 0 -> 0.22f
                        else -> 0.26f * (1f - since * 2f).coerceAtLeast(0f)
                    }
                val path = hexagon(center, radius * 0.92f)
                drawPath(path, color.copy(alpha = glow))
                drawPath(path, color.copy(alpha = 0.2f + glow), style = Stroke(1.5.dp.toPx()))
            }
        }
        MaterialSymbol(name = icon, tint = color, size = 28.dp)
    }
}

private fun hexagon(
    center: Offset,
    radius: Float,
): Path =
    Path().apply {
        for (i in 0 until 6) {
            val angle = PI / 3 * i - PI / 2
            val x = center.x + radius * cos(angle).toFloat()
            val y = center.y + radius * sin(angle).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
