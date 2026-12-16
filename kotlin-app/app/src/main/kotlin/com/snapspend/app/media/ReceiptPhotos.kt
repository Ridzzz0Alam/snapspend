package com.snapspend.app.media

import android.net.Uri
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

fun fileExists(uri: String): Boolean =
    try {
        val parsed = Uri.parse(toFileUri(uri))
        val file = parsed.path?.let(::File)
        file != null && file.exists()
    } catch (_: Exception) {
        false
    }

/**
 * The receipt photos of an expense that are on this phone. `imagePaths` is a JSON list of file
 * URIs; photos removed by retention (D74, D99) or not downloaded yet are left out.
 */
fun localPhotoUris(json: String?): List<String> {
    if (json.isNullOrEmpty()) return emptyList()
    return try {
        val array = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
        array.mapNotNull { element ->
            val primitive = element as? JsonPrimitive ?: return@mapNotNull null
            if (!primitive.isString) return@mapNotNull null
            primitive.content.takeIf(::fileExists)
        }
    } catch (_: Exception) {
        emptyList()
    }
}
