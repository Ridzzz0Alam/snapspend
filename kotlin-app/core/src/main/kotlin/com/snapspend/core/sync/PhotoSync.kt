package com.snapspend.core.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

val PHOTO_NAME_RE = Regex("""^page-(\d{1,3})\.jpg$""")
val RECEIPT_ID_RE = Regex("""^[A-Za-z0-9._-]{1,100}$""")
const val MAX_PHOTO_BYTES = 5_000_000

private val photoJson = Json { ignoreUnknownKeys = true }

data class PhotoKey(
    val receiptId: String,
    val name: String,
)

fun photoKey(
    receiptId: String,
    name: String,
): String = "$receiptId/$name"

fun parsePhotoKey(key: String): PhotoKey? {
    val parts = key.split('/')
    if (parts.size != 2) return null
    val receiptId = parts[0]
    val name = parts[1]
    if (!RECEIPT_ID_RE.matches(receiptId) || receiptId == "." || receiptId == "..") return null
    if (!PHOTO_NAME_RE.matches(name)) return null
    return PhotoKey(receiptId, name)
}

private fun pageNumber(name: String): Int =
    PHOTO_NAME_RE
        .find(name)
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull() ?: 0

fun sortPhotoNames(names: List<String>): List<String> = names.filter { PHOTO_NAME_RE.matches(it) }.distinct().sortedBy { pageNumber(it) }

private fun parseStringArray(json: String?): List<String> {
    if (json.isNullOrEmpty()) return emptyList()
    return try {
        (photoJson.parseToJsonElement(json) as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }
}

fun basename(path: String): String = path.substringAfterLast('/')

fun parsePhotoNames(json: String?): List<String> = sortPhotoNames(parseStringArray(json))

fun parseImagePathList(json: String?): List<String> = parseStringArray(json)

fun photoNamesFromPaths(paths: List<String>): List<String> = sortPhotoNames(paths.map { basename(it) })

fun photosColumn(names: List<String>): String? {
    val sorted = sortPhotoNames(names)
    if (sorted.isEmpty()) return null
    return JsonArray(sorted.map { JsonPrimitive(it) }).toString()
}

fun mergePhotosColumns(
    a: String?,
    b: String?,
): String? = photosColumn(parsePhotoNames(a) + parsePhotoNames(b))

data class PhotoRow(
    val id: String,
    val date: String,
    val imagePaths: String?,
    val photos: String?,
    val deletedAt: Long?,
)

data class PhotoUpload(
    val key: String,
    val uri: String,
)

fun planUploads(
    rows: List<PhotoRow>,
    uploaded: Set<String>,
): List<PhotoUpload> {
    val out = mutableListOf<PhotoUpload>()
    for (row in rows) {
        if (row.deletedAt != null || !RECEIPT_ID_RE.matches(row.id)) continue
        for (uri in parseImagePathList(row.imagePaths)) {
            val name = basename(uri)
            if (!PHOTO_NAME_RE.matches(name)) continue
            val key = photoKey(row.id, name)
            if (!uploaded.contains(key)) out.add(PhotoUpload(key, uri))
        }
    }
    return out
}

data class PhotoDownload(
    val key: String,
    val receiptId: String,
    val name: String,
)

fun planDownloads(
    rows: List<PhotoRow>,
    cutoff: String?,
): List<PhotoDownload> {
    val out = mutableListOf<PhotoDownload>()
    for (row in rows) {
        if (row.deletedAt != null || !RECEIPT_ID_RE.matches(row.id)) continue
        if (cutoff != null && row.date < cutoff) continue
        val local = photoNamesFromPaths(parseImagePathList(row.imagePaths)).toSet()
        for (name in parsePhotoNames(row.photos)) {
            if (!local.contains(name)) out.add(PhotoDownload(photoKey(row.id, name), row.id, name))
        }
    }
    return out
}

fun addImagePath(
    json: String?,
    uri: String,
): String {
    val byName = LinkedHashMap<String, String>()
    for (path in parseImagePathList(json)) byName[basename(path)] = path
    byName[basename(uri)] = uri
    val names = byName.keys.toList()
    val ordered = sortPhotoNames(names) + names.filter { !PHOTO_NAME_RE.matches(it) }
    return JsonArray(ordered.map { JsonPrimitive(byName.getValue(it)) }).toString()
}

fun looksLikeJpeg(bytes: ByteArray): Boolean =
    bytes.size > 3 &&
        bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte()
