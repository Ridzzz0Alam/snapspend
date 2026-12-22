package com.snapspend.app.media

import android.graphics.Bitmap
import android.graphics.Color
import com.snapspend.core.balance.CropFrame
import com.snapspend.core.balance.PhotoBox
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Card photos (D135) with real drawing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardPhotosTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun plain(
        color: Int,
        width: Int = CARD_PHOTO_WIDTH,
        height: Int = CARD_PHOTO_HEIGHT,
    ): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun nothingUnderACoverIsLeft() {
        val card = plain(Color.BLUE)
        for (x in 300 until 700 step 3) for (y in 320 until 380) card.setPixel(x, y, Color.WHITE)
        val covered = coveredCardPhoto(card, listOf(PhotoBox(0.25f, 0.45f, 0.75f, 0.65f)))
        for (x in 0 until covered.width step 7) for (y in 0 until covered.height step 5) assertEquals(Color.BLUE, covered.getPixel(x, y))
        assertEquals(Color.WHITE, card.getPixel(300, 350), "the scan itself isn't changed")
    }

    @Test
    fun aCoverAtTheEdgeAndAnEmptyOneAreFine() {
        val card = plain(Color.RED)
        val covered = coveredCardPhoto(card, listOf(PhotoBox(0f, 0f, 1f, 1f), PhotoBox(1f, 1f, 1f, 1f)))
        assertEquals(Color.RED, covered.getPixel(CARD_PHOTO_WIDTH - 1, CARD_PHOTO_HEIGHT - 1))
    }

    @Test
    fun anUprightCardIsLaidOnItsSide() {
        for (card in listOf(cardShaped(plain(Color.RED, 600, 950)), cardShaped(plain(Color.RED, 2000, 900)))) {
            assertEquals(CARD_PHOTO_WIDTH.toFloat() / CARD_PHOTO_HEIGHT, card.width.toFloat() / card.height, 0.01f)
        }
    }

    @Test
    fun coversTurnWithThePhoto() {
        val card = plain(Color.RED)
        card.setPixel(0, 0, Color.GREEN)
        val turned = turnedCardPhoto(CardPhotoDraft(card, listOf(PhotoBox(0f, 0f, 0.25f, 0.25f)), "1111", true))
        assertEquals(Color.GREEN, turned.bitmap.getPixel(CARD_PHOTO_WIDTH - 1, CARD_PHOTO_HEIGHT - 1))
        assertEquals(listOf(PhotoBox(0.75f, 0.75f, 1f, 1f)), turned.covers)
    }

    @Test
    fun theTextColourFollowsWhatIsBehindTheBalance() {
        val card = plain(Color.WHITE)
        android.graphics.Canvas(card).drawRect(150f, 150f, 880f, 480f, android.graphics.Paint().apply { color = Color.BLACK })
        assertFalse(cardPhotoOf(card).bright, "a dark stripe on a bright card")
        assertEquals("#FFFFFF", cardPhotoColor(card))
    }

    @Test
    fun aCardIsCutOutOfAScreenshot() {
        val screen = plain(Color.BLACK, 1080, 2340)
        val card = android.graphics.Rect(48, 600, 1032, 1218)
        android.graphics.Canvas(screen).drawRect(card, android.graphics.Paint().apply { color = Color.GREEN })
        val cut = croppedCard(screen, CropFrame(48f, 600f, 984f))
        assertEquals(984, cut.width)
        for (x in listOf(0, cut.width - 1)) for (y in listOf(0, cut.height - 1)) assertEquals(Color.GREEN, cut.getPixel(x, y))
        assertEquals(1, croppedCard(plain(Color.RED, 1, 1), CropFrame(0f, 0f, 1f)).width)
    }

    @Test
    fun aPhotoIsKeptReplacedAndRemoved() =
        runBlocking {
            val dir = File(folder.root, "cards")
            val id = "../wise/1"
            val photos = CardPhotos(dir)
            assertTrue(photos.photos.first().isEmpty())
            photos.save(id, plain(Color.BLACK))
            assertFalse(photos.get(id)!!.bright)
            photos.save(id, plain(Color.WHITE))
            // The app starts again.
            assertTrue(assertNotNull(CardPhotos(dir).photos.first()[id]).bright)
            assertEquals(1, dir.listFiles()!!.size)
            photos.remove(id)
            assertNull(photos.get(id))
            assertTrue(CardPhotos(dir).photos.first().isEmpty())
        }
}
