package com.snapspend.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val MAX_SCALE = 6f

@Composable
private fun ZoomableImage(
    uri: String,
    label: String,
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var tx by remember(uri) { mutableFloatStateOf(0f) }
    var ty by remember(uri) { mutableFloatStateOf(0f) }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(uri) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, MAX_SCALE)
                        scale = next
                        if (next > 1f) {
                            tx += pan.x
                            ty += pan.y
                        } else {
                            tx = 0f
                            ty = 0f
                        }
                    }
                }.pointerInput(uri) {
                    detectTapGestures(
                        onDoubleTap = {
                            val next = if (scale > 1f) 1f else 2.5f
                            scale = next
                            tx = 0f
                            ty = 0f
                        },
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        LocalImage(
            uri = uri,
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = tx
                        translationY = ty
                        scaleX = scale
                        scaleY = scale
                    },
            contentScale = ContentScale.Fit,
            contentDescription = label,
            maxEdge = 2400,
        )
    }
}

@Composable
fun ImageViewer(
    uris: List<String>,
    index: Int?,
    onClose: () -> Unit,
) {
    var page by remember { mutableIntStateOf(index ?: 0) }
    var lastIndex by remember { mutableStateOf(index) }
    if (index != lastIndex) {
        lastIndex = index
        if (index != null) page = index
    }
    val uri = uris.getOrNull(page)
    if (index == null || uri == null) return

    BackHandler(enabled = true) { onClose() }
    Dialog(
        onDismissRequest = onClose,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier =
                        Modifier
                            .clickable(role = Role.Button, onClick = onClose)
                            .semantics { contentDescription = "Close" }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    SnapText(text = "Close", color = Color.White, fontSize = 18f)
                }
                if (uris.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier =
                                Modifier
                                    .size(44.dp)
                                    .alpha(if (page == 0) 0.3f else 1f)
                                    .clickable(enabled = page > 0, role = Role.Button) { page -= 1 }
                                    .semantics { contentDescription = "Previous page" },
                            contentAlignment = Alignment.Center,
                        ) {
                            MaterialSymbol(name = "chevron_left", tint = Color.White, size = 28.dp)
                        }
                        SnapText(
                            text = "${page + 1} / ${uris.size}",
                            color = Color.White,
                            fontSize = 18f,
                        )
                        Box(
                            modifier =
                                Modifier
                                    .size(44.dp)
                                    .alpha(if (page == uris.size - 1) 0.3f else 1f)
                                    .clickable(
                                        enabled = page < uris.size - 1,
                                        role = Role.Button,
                                    ) { page += 1 }
                                    .semantics { contentDescription = "Next page" },
                            contentAlignment = Alignment.Center,
                        ) {
                            MaterialSymbol(name = "chevron_right", tint = Color.White, size = 28.dp)
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                ZoomableImage(uri = uri, label = "Receipt page ${page + 1}")
            }
            SnapText(
                text = "Pinch or double-tap to zoom",
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                color = Color(0xFFAAAAAA),
                fontSize = 12f,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
