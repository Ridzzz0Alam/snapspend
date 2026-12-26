package com.snapspend.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.misc.JPEG_QUALITY
import com.snapspend.core.misc.LONG_EDGE_PX
import com.snapspend.core.misc.fitLongEdge
import com.snapspend.core.misc.receiptPageName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

/** Scanner / file paths sometimes come without a scheme. */
fun toFileUri(pathOrUri: String): String =
    if (Regex("^[a-z]+://", RegexOption.IGNORE_CASE).containsMatchIn(pathOrUri)) {
        pathOrUri
    } else {
        "file://$pathOrUri"
    }

private fun openStream(
    context: Context,
    uri: Uri,
): InputStream? =
    when (uri.scheme) {
        "content", "android.resource" -> context.contentResolver.openInputStream(uri)
        else -> uri.path?.let { File(it).inputStream() }
    }

internal fun readExifOrientation(
    context: Context,
    uri: Uri,
): Int =
    try {
        openStream(context, uri)?.use { stream ->
            @Suppress("DEPRECATION")
            android.media.ExifInterface(stream).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: android.media.ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) {
        android.media.ExifInterface.ORIENTATION_NORMAL
    }

internal fun applyOrientation(
    bitmap: Bitmap,
    orientation: Int,
): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            matrix.setRotate(180f)
            matrix.postScale(-1f, 1f)
        }
        android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

/** Compresses one page into the cache directory and returns its URI and base64. */
suspend fun compressPage(
    context: Context,
    sourceUri: String,
): CompressedPage =
    withContext(Dispatchers.IO) {
        val uri = Uri.parse(toFileUri(sourceUri))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) throw IOException("Could not open the image")

        var sample = 1
        val limit = LONG_EDGE_PX * 2
        while (maxOf(width / sample, height / sample) > limit) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded =
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
                ?: throw IOException("Could not open the image")

        val orientation = readExifOrientation(context, uri)
        val oriented = applyOrientation(decoded, orientation)
        if (oriented !== decoded) decoded.recycle()
        try {
            val target = fitLongEdge(oriented.width, oriented.height)
            val finalBitmap =
                if (target != null) {
                    Bitmap.createScaledBitmap(oriented, target.width, target.height, true).also {
                        if (it !== oriented) oriented.recycle()
                    }
                } else {
                    oriented
                }
            try {
                val file = File(context.cacheDir, "receipt-${UUID.randomUUID()}.jpg")
                val quality = (JPEG_QUALITY * 100).roundToInt()
                file.outputStream().use { out ->
                    if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                        throw IOException("Image compression failed")
                    }
                }
                val bytes = file.readBytes()
                CompressedPage(
                    uri = Uri.fromFile(file).toString(),
                    base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
                )
            } finally {
                finalBitmap.recycle()
            }
        } catch (e: Exception) {
            if (!oriented.isRecycled) oriented.recycle()
            throw e
        }
    }

private fun receiptDir(
    context: Context,
    receiptId: String,
): File = File(context.filesDir, "receipts/$receiptId")

private fun copyToFile(
    context: Context,
    sourceUri: String,
    dest: File,
) {
    val uri = Uri.parse(toFileUri(sourceUri))
    val input =
        openStream(context, uri) ?: throw IOException("Could not open the image")
    input.use { source ->
        dest.writeAtomically { target -> source.copyTo(target) }
    }
}

/** Copies the compressed pages into permanent storage, all or none; returns their file URIs in page order. */
fun saveReceiptImages(
    context: Context,
    receiptId: String,
    pages: List<CompressedPage>,
): List<String> {
    val dir = receiptDir(context, receiptId)
    dir.mkdirs()
    val saved = mutableListOf<File>()
    try {
        pages.forEachIndexed { index, page ->
            val dest = File(dir, receiptPageName(index))
            copyToFile(context, page.uri, dest)
            saved.add(dest)
        }
    } catch (e: Exception) {
        // Only these pages: the receipt may have had photos before.
        saved.forEach { it.delete() }
        throw e
    }
    return saved.map { Uri.fromFile(it).toString() }
}

/** Writes a photo downloaded from the sync server next to the receipt's own photos (D93). */
fun saveDownloadedPhoto(
    context: Context,
    receiptId: String,
    name: String,
    bytes: ByteArray,
): String {
    val dir = receiptDir(context, receiptId)
    val dest = File(dir, name)
    dest.writeAtomically { it.write(bytes) }
    return Uri.fromFile(dest).toString()
}

/** A saved photo's bytes, or null if the file is gone. */
fun readPhotoBytes(uri: String): ByteArray? =
    try {
        val parsed = Uri.parse(toFileUri(uri))
        val file = parsed.path?.let(::File)
        if (file != null && file.exists()) file.readBytes() else null
    } catch (_: Exception) {
        null
    }

/** Removes a receipt's saved images (used when a save fails half-way). Never throws. */
fun deleteReceiptImages(
    context: Context,
    receiptId: String,
) {
    try {
        receiptDir(context, receiptId).deleteRecursively()
    } catch (_: Exception) {
    }
}

/** Deletes temporary files (compressed cache copies, scanner output). Never throws. */
fun deleteTempFiles(uris: List<String>) {
    for (uri in uris) {
        try {
            val parsed = Uri.parse(toFileUri(uri))
            if (parsed.scheme == null || parsed.scheme == "file") {
                val file = parsed.path?.let(::File)
                if (file != null && file.exists()) file.delete()
            }
        } catch (_: Exception) {
        }
    }
}
