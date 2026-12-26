package com.snapspend.core.balance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The numbers are the public test numbers of the card networks. */
class CardPhotoTest {
    private fun line(
        text: String,
        left: Float = 0.1f,
        top: Float = 0.5f,
        height: Float = 0.1f,
    ) = PhotoLine(text, PhotoBox(left, top, left + 0.2f, top + height))

    private fun covered(text: String) = privateBoxes(listOf(line(text))).isNotEmpty()

    @Test
    fun numbersDatesAndNamesAreCovered() {
        for (text in listOf(
            "4111 1111 1111 1111",
            "4111",
            "VALID THRU 12/28",
            "12/28",
            "123",
            "ANNA KOVÁCS",
            "Kovács",
            "MR J. SMITH",
            "VISA ANNA",
        )) {
            assertTrue(covered(text), text)
        }
    }

    @Test
    fun wordsOfTheCardItselfStay() {
        for (text in listOf("VISA", "Erste Bank", "DEBIT", "VALID THRU", "World Mastercard", ")))", "")) assertTrue(!covered(text), text)
    }

    @Test
    fun aCoverIsALittleLargerThanTheTextAndStaysOnThePhoto() {
        val box = privateBoxes(listOf(PhotoLine("1234", PhotoBox(0f, 0.5f, 0.995f, 0.6f)))).single()
        assertEquals(listOf(0f, 1f), listOf(box.left, box.right))
        assertTrue(box.top < 0.5f && box.bottom > 0.6f)
    }

    @Test
    fun aTurnedCoverLiesOverTheSameText() {
        val box = PhotoBox(0.25f, 0f, 0.5f, 0.125f)
        assertEquals(PhotoBox(0.5f, 0.875f, 0.75f, 1f), box.turned())
        assertEquals(box, box.turned().turned())
    }

    @Test
    fun theLastFourDigitsComeFromAWholeNumber() {
        assertEquals("1111", cardLast4(listOf(line("VISA"), line("4111 1111 1111 1111"))))
        assertEquals("4444", cardLast4(listOf(line("5555555555554444 12/28"))))
        assertEquals("0005", cardLast4(listOf(line("3782 822463 10005"))))
    }

    @Test
    fun aNumberInSeparateGroupsIsReadRowByRow() {
        val column = listOf("5555", "5555", "5555", "4444").mapIndexed { i, t -> line(t, top = 0.2f + i * 0.15f) }
        assertEquals("4444", cardLast4(column.reversed()))
        val row = listOf("5555", "5555", "5555", "4444").mapIndexed { i, t -> line(t, left = i * 0.22f, top = 0.5f + i * 0.01f) }
        assertEquals("4444", cardLast4(row.reversed()))
    }

    @Test
    fun aMisreadOrPartialNumberIsNotUsed() {
        assertNull(cardLast4(listOf(line("4111 1111 1111 1112"))))
        assertNull(cardLast4(listOf(line("1111"), line("12/28"))))
        assertNull(cardLast4(emptyList()))
    }

    @Test
    fun aReadNumberIsAddedOnce() {
        assertEquals("1234", addCardNumber("", "1234"))
        assertEquals("5678, 1234", addCardNumber("5678, ", "1234"))
        assertEquals("5678, 1234", addCardNumber("5678, 1234", "1234"))
        // Erste's card prints 3588 where receipts say 8061 (D121).
        assertEquals("8061", addCardNumber("8061", "3588"))
    }

    @Test
    fun aCoverReachesHalfALinePastTheText() {
        val box = privateBoxes(listOf(line("4111 1111 1111 1111", left = 0.2f, height = 0.1f))).single()
        assertEquals(0.2f - 0.05f / CropFrame.RATIO, box.left, 0.001f)
        assertEquals(0.4f + 0.05f / CropFrame.RATIO, box.right, 0.001f)
    }

    @Test
    fun theCropStartsAsWideAsItFits() {
        assertEquals(CropFrame(0f, (3088 - 1440 / CropFrame.RATIO) / 2, 1440f), firstCrop(1440, 3088))
        val wide = firstCrop(4000, 324)
        assertEquals(516f, wide.width, 0.01f)
        assertEquals(1742f, wide.left, 0.01f)
    }

    @Test
    fun thePointBetweenTheFingersStaysWhileZooming() {
        val start = firstCrop(1440, 3088)
        val near = start.moved(0.25f, 0.75f, 0f, 0f, zoom = 2f, imageWidth = 1440, imageHeight = 3088)
        assertEquals(720f, near.width, 0.01f)
        assertEquals(start.left + 0.25f * start.width, near.left + 0.25f * near.width, 0.01f)
        assertEquals(start.top + 0.75f * start.height, near.top + 0.75f * near.height, 0.01f)
        // Dragging the picture down shows what is above it.
        assertEquals(near.top - near.height / 2, near.moved(0.5f, 0.5f, 0f, 0.5f, 1f, 1440, 3088).top, 0.01f)
    }

    @Test
    fun theCropNeverLeavesThePicture() {
        for ((w, h) in listOf(1440 to 3088, 3000 to 700, 90 to 60)) {
            var crop = firstCrop(w, h)
            for ((x, y, zoom) in listOf(Triple(9f, 9f, 3f), Triple(-9f, -9f, 100f), Triple(5f, -5f, 0.01f))) {
                crop = crop.moved(0.5f, 0.5f, x, y, zoom, w, h)
                assertTrue(crop.left >= 0 && crop.top >= 0, "$crop")
                assertTrue(crop.left + crop.width <= w + 0.01f && crop.top + crop.height <= h + 0.01f, "$crop in $w x $h")
            }
        }
    }

    @Test
    fun theMainColorIgnoresLogosAndText() {
        val teal = 0xFF00B7B7.toInt()
        assertEquals("#00B7B7", mainColor(IntArray(100) { if (it < 40) -1 else teal }))
        assertEquals("#000000", mainColor(intArrayOf(0xFF000000.toInt())))
    }

    @Test
    fun `an empty picture and an impossible pinch don't crash`() {
        assertEquals("#808080", mainColor(IntArray(0)))
        val frame = CropFrame(10f, 10f, 100f)
        assertEquals(frame, frame.moved(0f, 0f, 0f, 0f, 0f, 500, 500))
        assertEquals(frame, frame.moved(0f, 0f, Float.NaN, 0f, 1f, 500, 500))
        assertEquals(frame, frame.moved(0f, 0f, 0f, 0f, Float.NaN, 500, 500))
    }
}
