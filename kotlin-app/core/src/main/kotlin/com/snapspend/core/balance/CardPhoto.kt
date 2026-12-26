package com.snapspend.core.balance

import com.snapspend.core.money.realCard

/** A part of a card photo, in fractions of its width and height (0 to 1). */
data class PhotoBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(
        x: Float,
        y: Float,
    ): Boolean = x in left..right && y in top..bottom

    /** The same part after the photo is turned upside down. */
    fun turned(): PhotoBox = PhotoBox(1 - right, 1 - bottom, 1 - left, 1 - top)
}

/** A line of text the phone read on a card photo. */
data class PhotoLine(
    val text: String,
    val box: PhotoBox,
)

/** Words printed on cards that say nothing about the owner. Any other word may be a name. */
private val CARD_WORDS =
    (
        "account authorized bank banka bankcard bic business card cardholder classic code contactless credit customer cvc cvv " +
            "date debit digital electronic end erste europe expires expiry from gold good hungary iban infinite international " +
            "kft maestro magnet mastercard mbh member month number nyrt otp platinum plus premium prepaid raiffeisen revolut " +
            "savings service signature since skrill standard thru through unicredit until valid virtual visa wise world year zrt"
    ).split(" ").toSet()

private const val PAD_X = 0.012f
private const val PAD_Y = 0.2f

/** Sideways, as a part of the line's height: the phone can miss part of the first or last digit (D146). */
private const val PAD_ENDS = 0.5f

private fun isPrivate(text: String): Boolean {
    // A card number, a part of one, an expiry date or a security code.
    if (text.count { it.isDigit() } >= 3) return true
    return text
        .split(" ")
        .map { word -> word.filter { it.isLetter() }.lowercase() }
        .any { it.length >= 2 && it !in CARD_WORDS }
}

/**
 * What to cover on a card photo (D135): numbers, dates and every word that could be a name. It
 * rather covers too much; the owner can take a cover off.
 */
fun privateBoxes(lines: List<PhotoLine>): List<PhotoBox> =
    lines.filter { isPrivate(it.text) }.map { (_, box) ->
        val height = box.bottom - box.top
        val padY = height * PAD_Y
        val padX = maxOf(PAD_X, height * PAD_ENDS / CropFrame.RATIO)
        PhotoBox(
            left = (box.left - padX).coerceAtLeast(0f),
            top = (box.top - padY).coerceAtLeast(0f),
            right = (box.right + padX).coerceAtMost(1f),
            bottom = (box.bottom + padY).coerceAtMost(1f),
        )
    }

private val DIGIT_GROUPS = Regex("^\\d{4}(?: ?\\d{4})*$")

/** The check digit every card number ends with; a misread number nearly always fails it. */
private fun isCardNumber(digits: String): Boolean {
    if (digits.length !in 13..19) return false
    val sum =
        digits.reversed().withIndex().sumOf { (i, c) ->
            val d = c.digitToInt()
            if (i % 2 == 0) d else (d * 2).let { if (it > 9) it - 9 else it }
        }
    return sum % 10 == 0
}

/** Lines as a person reads them: row by row, each from left to right. */
private fun inReadingOrder(lines: List<PhotoLine>): List<PhotoLine> {
    val rows = mutableListOf<MutableList<PhotoLine>>()
    for (line in lines.sortedBy { it.box.top + it.box.bottom }) {
        val row = rows.lastOrNull()
        val middle = (line.box.top + line.box.bottom) / 2
        if (row != null && middle in row.first().box.top..row.first().box.bottom) row.add(line) else rows.add(mutableListOf(line))
    }
    return rows.flatMap { row -> row.sortedBy { it.box.left } }
}

/** Card numbers in [text]: whole groups of digits next to each other. */
private fun cardNumbersIn(text: String): List<String> {
    val words = text.split(" ", "-").filter { it.isNotEmpty() }
    return words.indices.flatMap { from ->
        val digits = words.drop(from).takeWhile { word -> word.all { it.isDigit() } }
        digits.indices.map { to -> digits.take(to + 1).joinToString("") }.filter(::isCardNumber)
    }
}

/** The last 4 digits of the card number on the photo, or null when it wasn't read for certain. */
fun cardLast4(lines: List<PhotoLine>): String? {
    // Some cards print the number in groups that are read as separate lines.
    val groups = inReadingOrder(lines.filter { DIGIT_GROUPS.matches(it.text.trim()) }).joinToString(" ") { it.text }
    return (lines.map { it.text } + groups).flatMap(::cardNumbersIn).firstOrNull()?.takeLast(4)
}

/** [numbers] as typed, with [last4] added unless the card already has it. */
fun addCardNumber(
    numbers: String,
    last4: String,
): String {
    val known = parseCardNumbers(numbers).orEmpty()
    if (known.any { realCard(it) == realCard(last4) }) return numbers
    return listOf(numbers.trim().trimEnd(','), last4).filter { it.isNotEmpty() }.joinToString(", ")
}

/** The part of a picture inside the card frame, in pixels of the picture (D146). Its height is [width] / [RATIO]. */
data class CropFrame(
    val left: Float,
    val top: Float,
    val width: Float,
) {
    val height: Float get() = width / RATIO

    companion object {
        /** A card as `CardFace` draws it. */
        const val RATIO = 516f / 324f
    }
}

/** Smaller than this, a card is too blurred to use. */
private const val MIN_CROP_WIDTH = 200f

private fun widestCrop(
    imageWidth: Int,
    imageHeight: Int,
): Float = minOf(imageWidth.toFloat(), imageHeight * CropFrame.RATIO)

/** The widest frame that fits, in the middle of the picture. */
fun firstCrop(
    imageWidth: Int,
    imageHeight: Int,
): CropFrame {
    val width = widestCrop(imageWidth, imageHeight)
    return CropFrame((imageWidth - width) / 2, (imageHeight - width / CropFrame.RATIO) / 2, width)
}

/**
 * The frame after a gesture. [atX] and [atY] are where the fingers are and [panX] and [panY] how far
 * they moved, all in widths and heights of the frame. The picture always fills the frame.
 */
fun CropFrame.moved(
    atX: Float,
    atY: Float,
    panX: Float,
    panY: Float,
    zoom: Float,
    imageWidth: Int,
    imageHeight: Int,
): CropFrame {
    if (zoom <= 0f || listOf(atX, atY, panX, panY, zoom).any { !it.isFinite() }) return this
    val widest = widestCrop(imageWidth, imageHeight)
    val next = (width / zoom).coerceIn(minOf(MIN_CROP_WIDTH, widest), widest)
    val nextHeight = next / CropFrame.RATIO
    return CropFrame(
        left = (left + atX * width - (atX + panX) * next).coerceIn(0f, (imageWidth - next).coerceAtLeast(0f)),
        top = (top + atY * height - (atY + panY) * nextHeight).coerceIn(0f, (imageHeight - nextHeight).coerceAtLeast(0f)),
        width = next,
    )
}

private const val NO_COLOR = "#808080"

/** The colour most of the picture has, as `#RRGGBB`: the average of the largest group of alike pixels. */
fun mainColor(pixels: IntArray): String {
    val group =
        pixels
            .toList()
            .groupBy { ((it shr 21) and 7 shl 6) or ((it shr 13) and 7 shl 3) or ((it shr 5) and 7) }
            .values
            .maxByOrNull { it.size } ?: return NO_COLOR

    fun mean(shift: Int) = (group.sumOf { it shr shift and 255 } + group.size / 2) / group.size
    return "#%02X%02X%02X".format(mean(16), mean(8), mean(0))
}
