package com.snapspend.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snapspend.app.media.toFileUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun loadBitmap(
    context: Context,
    uri: String?,
    maxEdge: Int,
): Bitmap? {
    if (uri.isNullOrEmpty()) return null
    return try {
        val parsed = Uri.parse(toFileUri(uri))

        fun open() =
            when (parsed.scheme) {
                "content", "android.resource" -> context.contentResolver.openInputStream(parsed)
                else -> parsed.path?.let { File(it).inputStream() }
            }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        var sample = 1
        while (maxOf(width / sample, height / sample) > maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        open()?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun LocalImage(
    uri: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    maxEdge: Int = 1600,
    cornerRadius: Int = 0,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri, maxEdge) {
        value =
            withContext(Dispatchers.IO) {
                loadBitmap(context, uri, maxEdge)?.asImageBitmap()
            }
    }
    val shape = if (cornerRadius > 0) RoundedCornerShape(cornerRadius.dp) else RectangleShape
    Box(modifier = modifier.clip(shape).background(Color(0xFF888888))) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
            )
        }
    }
}

private val RectangleShape =
    androidx.compose.foundation.shape
        .RoundedCornerShape(0.dp)
