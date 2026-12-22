package com.snapspend.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.snapspend.app.ui.components.loadBitmap
import com.snapspend.core.balance.PhotoBox
import com.snapspend.core.balance.PhotoLine
import com.snapspend.core.balance.cardLast4
import com.snapspend.core.balance.privateBoxes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** A saved card photo has twice the size of `CardFace`'s own units. */
const val CARD_PHOTO_WIDTH = 1032
const val CARD_PHOTO_HEIGHT = 648

private const val READ_EDGE = 2000
private const val PHOTO_QUALITY = 90

/** A card's own picture. [bright] says whether dark text reads best on it. */
data class CardPhoto(
    val image: ImageBitmap,
    val bright: Boolean,
)

/** A photographed card that isn't covered yet; it is only ever in memory. */
data class CardPhotoDraft(
    val bitmap: Bitmap,
    val covers: List<PhotoBox>,
    val last4: String?,
    /** Whether the phone found any text. Without it nothing is covered yet. */
    val read: Boolean,
)

fun cardPhotoOf(bitmap: Bitmap): CardPhoto {
    val small = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
    var light = 0.0
    for (x in 0 until 16) for (y in 0 until 16) light += brightness(small.getPixel(x, y))
    return CardPhoto(bitmap.asImageBitmap(), light / 256 > 0.55)
}

private fun brightness(pixel: Int): Double =
    (0.299 * (pixel shr 16 and 255) + 0.587 * (pixel shr 8 and 255) + 0.114 * (pixel and 255)) / 255

/**
 * The photos of cards (D135), with the private parts already painted over. They stay on this phone:
 * not synced and not in backups.
 */
class CardPhotos(
    private val dir: File,
) {
    private val lock = Mutex()
    private val loaded = MutableStateFlow<Map<String, CardPhoto>?>(null)

    /** Card id to photo. */
    val photos: Flow<Map<String, CardPhoto>> = loaded.filterNotNull().onStart { load() }

    /** Encoded, so an id can't name a file elsewhere. */
    private fun file(card: String) = File(dir, "card-${Uri.encode(card)}.jpg")

    private suspend fun load(): Map<String, CardPhoto> =
        lock.withLock {
            loaded.value ?: withContext(Dispatchers.IO) {
                dir
                    .listFiles { f -> f.name.startsWith("card-") && f.name.endsWith(".jpg") }
                    .orEmpty()
                    .mapNotNull { f ->
                        val card = Uri.decode(f.name.removePrefix("card-").removeSuffix(".jpg"))
                        BitmapFactory.decodeFile(f.path)?.let { card to cardPhotoOf(it) }
                    }.toMap()
            }.also { loaded.value = it }
        }

    suspend fun get(card: String): CardPhoto? = load()[card]

    /** Keeps [bitmap] as the card's picture; throws [IOException] when it can't be written. */
    suspend fun save(
        card: String,
        bitmap: Bitmap,
    ) {
        load()
        lock.withLock {
            val photo =
                withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    val temp = File(dir, "new.tmp")
                    val written = temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, it) }
                    if (!written || !temp.renameTo(file(card))) throw IOException("Could not save the photo")
                    cardPhotoOf(bitmap)
                }
            loaded.value = loaded.value.orEmpty() + (card to photo)
        }
    }

    suspend fun remove(card: String) {
        load()
        lock.withLock {
            withContext(Dispatchers.IO) { file(card).delete() }
            loaded.value = loaded.value.orEmpty() - card
        }
    }
}

/** The middle of [source] in the shape of a card; an upright card is laid on its side. */
internal fun cardShaped(source: Bitmap): Bitmap {
    val flat =
        if (source.height > source.width) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { setRotate(-90f) }, true)
        } else {
            source
        }
    val ratio = CARD_PHOTO_WIDTH.toFloat() / CARD_PHOTO_HEIGHT
    val width = minOf(flat.width, (flat.height * ratio).roundToInt()).coerceAtLeast(1)
    val height = minOf(flat.height, (flat.width / ratio).roundToInt()).coerceAtLeast(1)
    return Bitmap.createBitmap(flat, (flat.width - width) / 2, (flat.height - height) / 2, width, height)
}

private suspend fun readText(bitmap: Bitmap): List<PhotoLine> {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val text =
            suspendCancellableCoroutine<Text> { continuation ->
                recognizer
                    .process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                    .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
            }
        return text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { box ->
                PhotoLine(
                    line.text,
                    PhotoBox(
                        box.left.toFloat() / bitmap.width,
                        box.top.toFloat() / bitmap.height,
                        box.right.toFloat() / bitmap.width,
                        box.bottom.toFloat() / bitmap.height,
                    ),
                )
            }
        }
    } finally {
        recognizer.close()
    }
}

/**
 * Reads a scanned card on the phone itself and finds what to cover. The scan shows the whole card
 * number, so its file is deleted whatever happens.
 */
suspend fun readCardPhoto(
    context: Context,
    uri: String,
): CardPhotoDraft =
    try {
        withContext(Dispatchers.Default) {
            val scan = loadBitmap(context, uri, READ_EDGE) ?: throw IOException("Could not open the photo")
            val card = cardShaped(scan)
            val lines =
                try {
                    readText(card)
                } catch (_: com.google.mlkit.common.MlKitException) {
                    emptyList()
                }
            CardPhotoDraft(
                bitmap = Bitmap.createScaledBitmap(card, CARD_PHOTO_WIDTH, CARD_PHOTO_HEIGHT, true),
                covers = privateBoxes(lines),
                last4 = cardLast4(lines),
                read = lines.isNotEmpty(),
            )
        }
    } finally {
        deleteTempFiles(listOf(uri))
    }

fun turnedCardPhoto(draft: CardPhotoDraft): CardPhotoDraft =
    draft.copy(
        bitmap =
            Bitmap.createBitmap(
                draft.bitmap,
                0,
                0,
                draft.bitmap.width,
                draft.bitmap.height,
                Matrix().apply { setRotate(180f) },
                true,
            ),
        covers = draft.covers.map { it.turned() },
    )

/** A new picture with every cover painted over in the colour around it; nothing under it is left. */
fun coveredCardPhoto(
    bitmap: Bitmap,
    covers: List<PhotoBox>,
): Bitmap {
    val result = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(result)
    for (box in covers) {
        val left = (box.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val top = (box.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val right = (box.right * bitmap.width).roundToInt().coerceIn(left + 1, bitmap.width)
        val bottom = (box.bottom * bitmap.height).roundToInt().coerceIn(top + 1, bitmap.height)
        val edge =
            (left until right).flatMap { listOf(bitmap.getPixel(it, top), bitmap.getPixel(it, bottom - 1)) } +
                (top until bottom).flatMap { listOf(bitmap.getPixel(left, it), bitmap.getPixel(right - 1, it)) }

        fun mean(shift: Int) = edge.sumOf { it shr shift and 255 } / edge.size
        val paint = Paint().apply { color = android.graphics.Color.rgb(mean(16), mean(8), mean(0)) }
        canvas.drawRect(RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()), paint)
    }
    return result
}
