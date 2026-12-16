package com.snapspend.core.misc

const val LONG_EDGE_PX = 1600
const val JPEG_QUALITY = 0.7

data class ImageSize(
    val width: Int,
    val height: Int,
)

/**
 * Target size so the long edge is at most `max` px, keeping the aspect ratio.
 * Returns null when the image is already small enough (never upscales).
 */
fun fitLongEdge(
    width: Int,
    height: Int,
    max: Int = LONG_EDGE_PX,
): ImageSize? {
    val long = maxOf(width, height)
    if (long <= max) return null
    val scale = max.toDouble() / long
    return ImageSize(
        width = maxOf(1, Math.round(width * scale).toInt()),
        height = maxOf(1, Math.round(height * scale).toInt()),
    )
}

/** File name for page `index` (0-based) of a saved receipt: `page-1.jpg`, `page-2.jpg`, … */
fun receiptPageName(index: Int): String = "page-${index + 1}.jpg"
