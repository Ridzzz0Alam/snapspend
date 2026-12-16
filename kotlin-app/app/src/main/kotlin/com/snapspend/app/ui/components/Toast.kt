package com.snapspend.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ToastTone {
    DEFAULT,
    OK,
    WARN,
}

data class ToastItem(
    val id: Int,
    val message: String,
    val tone: ToastTone,
    val durationMs: Int,
)

object Toasts {
    private var seq = 0
    private val _current = MutableStateFlow<ToastItem?>(null)
    val current: StateFlow<ToastItem?> = _current

    fun show(
        message: String,
        tone: ToastTone = ToastTone.DEFAULT,
        durationMs: Int = 2200,
    ) {
        if (tone == ToastTone.OK) Haptics.success()
        _current.value = ToastItem(++seq, message, tone, durationMs)
    }

    fun dismiss(id: Int) {
        if (_current.value?.id == id) _current.value = null
    }
}

fun showToast(
    message: String,
    tone: ToastTone = ToastTone.DEFAULT,
    durationMs: Int = 2200,
) {
    Toasts.show(message, tone, durationMs)
}

@Composable
fun ToastHost() {
    val toast by Toasts.current.collectAsState()
    var last by remember { mutableStateOf<ToastItem?>(null) }
    if (toast != null) last = toast
    val displayed = toast ?: last
    LaunchedEffect(toast?.id) {
        val item = toast ?: return@LaunchedEffect
        delay(item.durationMs.toLong())
        Toasts.dismiss(item.id)
    }
    val c = LocalSnapPalette.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = toast != null,
            enter =
                fadeIn(tween(180)) +
                    slideInVertically(tween(180)) { it / 2 },
            exit =
                fadeOut(tween(160)) +
                    slideOutVertically(tween(160)) { it / 2 },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = maxOf(bottomInset, 12.dp) + 68.dp,
                    ),
        ) {
            val item = displayed ?: return@AnimatedVisibility
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    modifier =
                        Modifier
                            .background(
                                if (c.dark) Color(0xFF232734) else Color(0xFF111827),
                                RoundedCornerShape(999.dp),
                            ).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val icon =
                        when (item.tone) {
                            ToastTone.OK -> Icons.Filled.CheckCircle
                            ToastTone.WARN -> Icons.Filled.ErrorOutline
                            ToastTone.DEFAULT -> Icons.Filled.Info
                        }
                    val iconColor =
                        when (item.tone) {
                            ToastTone.OK -> c.ok
                            ToastTone.WARN -> c.warn
                            ToastTone.DEFAULT -> c.onPrimary
                        }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(17.dp),
                    )
                    SnapText(
                        text = item.message,
                        color = Color.White,
                        fontSize = 13f,
                        fontWeight = 600,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
