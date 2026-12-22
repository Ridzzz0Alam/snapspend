package com.snapspend.app.ui.screens.balance

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.CropFrame
import com.snapspend.core.balance.moved
import kotlin.math.roundToInt

/** The card's place on the screen: as wide as fits, in the middle. */
private fun frameIn(
    size: Size,
    margin: Float,
): Rect {
    val width = minOf(size.width - 2 * margin, (size.height - 2 * margin) * CropFrame.RATIO).coerceAtLeast(1f)
    val height = width / CropFrame.RATIO
    return Rect(Offset((size.width - width) / 2, (size.height - height) / 2), Size(width, height))
}

/** Moves and zooms a picture from the gallery until the card fills the frame (D146). */
@Composable
internal fun CardCropScreen(
    picture: Bitmap,
    frame: CropFrame,
    busy: Boolean,
    onFrame: (CropFrame) -> Unit,
    onCancel: () -> Unit,
    onUse: () -> Unit,
) {
    val c = LocalSnapPalette.current
    BackHandler(onBack = onCancel)
    val image = remember(picture) { picture.asImageBitmap() }
    val now by rememberUpdatedState(frame)
    val change by rememberUpdatedState(onFrame)
    val locked by rememberUpdatedState(busy)
    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = "Fit the card", onBack = onCancel)
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .semantics { contentDescription = "Your picture, with a frame for the card" }
                    .pointerInput(picture) {
                        detectTransformGestures { at, pan, zoom, _ ->
                            if (locked) return@detectTransformGestures
                            val place = frameIn(Size(size.width.toFloat(), size.height.toFloat()), 16.dp.toPx())
                            // [at] is where the fingers are now, so where they came from is the pan before it.
                            val from = at - pan
                            change(
                                now.moved(
                                    atX = (from.x - place.left) / place.width,
                                    atY = (from.y - place.top) / place.height,
                                    panX = pan.x / place.width,
                                    panY = pan.y / place.height,
                                    zoom = zoom,
                                    imageWidth = picture.width,
                                    imageHeight = picture.height,
                                ),
                            )
                        }
                    },
        ) {
            val place = frameIn(size, 16.dp.toPx())
            val scale = place.width / now.width
            drawImage(
                image = image,
                dstOffset =
                    IntOffset(
                        (place.left - now.left * scale).roundToInt(),
                        (place.top - now.top * scale).roundToInt(),
                    ),
                dstSize = IntSize((picture.width * scale).roundToInt(), (picture.height * scale).roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            // The corners of CardFace.
            val corner = CornerRadius(place.width * 26f / CARD_WIDTH)
            val card = Path().apply { addRoundRect(RoundRect(place, corner)) }
            clipPath(card, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.6f)) }
            drawRoundRect(Color.White, place.topLeft, place.size, corner, style = Stroke(width = 2.dp.toPx()))
        }
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SnapText(
                text = "Drag the picture and zoom with two fingers until the card fills the frame. Your own picture isn't changed.",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 19f,
            )
            SnapButton(
                label = if (busy) "Reading" else "Next",
                onClick = onUse,
                disabled = busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
