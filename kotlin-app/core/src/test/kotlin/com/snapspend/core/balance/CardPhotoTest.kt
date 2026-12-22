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
}
