package com.snapspend.app.ui.screens.balance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.snapspend.app.media.CARD_PHOTO_HEIGHT
import com.snapspend.app.media.CARD_PHOTO_WIDTH
import com.snapspend.app.media.CardPhotoDraft
import com.snapspend.app.media.coveredCardPhoto
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.PhotoBox

/** Smaller than this is a slip of the finger, not a cover. */
private const val MIN_COVER = 0.02f

/** The photographed card as it will be kept (D135): drag over it to cover more, tap a cover to take it off. */
@Composable
internal fun CardPhotoReview(
    draft: CardPhotoDraft,
    busy: Boolean,
    onCovers: (List<PhotoBox>) -> Unit,
    onTurn: () -> Unit,
    onCancel: () -> Unit,
    onUse: () -> Unit,
) {
    val c = LocalSnapPalette.current
    BackHandler(onBack = onCancel)
    val shown = remember(draft.bitmap, draft.covers) { coveredCardPhoto(draft.bitmap, draft.covers).asImageBitmap() }
    val covers by rememberUpdatedState(draft.covers)
    val change by rememberUpdatedState(onCovers)
    var from by remember { mutableStateOf<Offset?>(null) }
    var to by remember { mutableStateOf(Offset.Zero) }

    fun drawn(
        width: Float,
        height: Float,
    ): PhotoBox? {
        val start = from ?: return null
        return PhotoBox(
            left = (minOf(start.x, to.x) / width).coerceIn(0f, 1f),
            top = (minOf(start.y, to.y) / height).coerceIn(0f, 1f),
            right = (maxOf(start.x, to.x) / width).coerceIn(0f, 1f),
            bottom = (maxOf(start.y, to.y) / height).coerceIn(0f, 1f),
        )
    }
    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = "Check the photo", onBack = onCancel)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!draft.read) {
                Banner(
                    tone = BannerTone.WARN,
                    text = "The phone couldn't read this card, so nothing is covered yet. Cover the number, name and expiry date yourself.",
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(CARD_PHOTO_WIDTH.toFloat() / CARD_PHOTO_HEIGHT)
                        .clip(RoundedCornerShape(16.dp))
                        .drawWithContent {
                            drawContent()
                            val outline = Stroke(width = 1.5.dp.toPx())
                            (covers + listOfNotNull(drawn(size.width, size.height))).forEach { box ->
                                val at = Offset(box.left * size.width, box.top * size.height)
                                val area = Size((box.right - box.left) * size.width, (box.bottom - box.top) * size.height)
                                drawRect(Color.Black, at, area, style = Stroke(width = 3.dp.toPx()))
                                drawRect(Color.White, at, area, style = outline)
                            }
                        }.pointerInput(Unit) {
                            detectTapGestures { at ->
                                val x = at.x / size.width
                                val y = at.y / size.height
                                covers.lastOrNull { it.contains(x, y) }?.let { change(covers - it) }
                            }
                        }.pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    from = it
                                    to = it
                                },
                                onDragCancel = { from = null },
                                onDragEnd = {
                                    val box = drawn(size.width.toFloat(), size.height.toFloat())
                                    from = null
                                    if (box != null && box.right - box.left > MIN_COVER && box.bottom - box.top > MIN_COVER) {
                                        change(covers + box)
                                    }
                                },
                                onDrag = { pointer, _ ->
                                    pointer.consume()
                                    to = pointer.position
                                },
                            )
                        },
            ) {
                Image(
                    bitmap = shown,
                    contentDescription = "Your card, with ${draft.covers.size} covered parts",
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.FillBounds,
                )
            }
            SnapText(
                text =
                    "Check that the number, name and expiry date can't be read. Drag over the card to cover more; tap a cover " +
                        "to take it off. Only this covered picture is kept, on this phone.",
                color = c.muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SnapButton(
                    label = "Turn around",
                    kind = ButtonKind.SECONDARY,
                    disabled = busy,
                    onClick = onTurn,
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "Use photo",
                    disabled = busy,
                    onClick = onUse,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
