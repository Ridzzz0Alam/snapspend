package com.snapspend.core.misc

import com.snapspend.core.sync.PHOTO_NAME_RE
import com.snapspend.core.sync.basename
import com.snapspend.core.sync.parseImagePathList
import com.snapspend.core.sync.parsePhotoNames
import com.snapspend.core.sync.photoKey
import com.snapspend.core.sync.sortPhotoNames

data class GalleryRow(
    val id: String,
    val store: String,
    val date: String,
    val time: String?,
    val imagePaths: String?,
    val photos: String?,
    val walletKey: String?,
    val deletedAt: Long?,
)

data class GalleryPage(
    val name: String,
    val key: String,
    val localUri: String?,
)

data class GalleryTile(
    val receiptId: String,
    val store: String,
    val date: String,
    val time: String?,
    val linked: Boolean,
    val pages: List<GalleryPage>,
)

data class GalleryMonth(
    val month: String,
    val tiles: List<GalleryTile>,
)

fun galleryPages(
    row: GalleryRow,
    exists: (String) -> Boolean,
): List<GalleryPage> {
    val local = LinkedHashMap<String, String>()
    for (uri in parseImagePathList(row.imagePaths)) {
        val name = basename(uri)
        if (PHOTO_NAME_RE.matches(name) && !local.containsKey(name) && exists(uri)) {
            local[name] = uri
        }
    }
    val names = sortPhotoNames(parsePhotoNames(row.photos) + local.keys)
    return names.map { name ->
        GalleryPage(
            name = name,
            key = photoKey(row.id, name),
            localUri = local[name],
        )
    }
}

fun buildGallery(
    rows: List<GalleryRow>,
    exists: (String) -> Boolean,
): List<GalleryMonth> {
    val tiles = mutableListOf<GalleryTile>()
    for (row in rows) {
        if (row.deletedAt != null) continue
        val pages = galleryPages(row, exists)
        if (pages.isEmpty()) continue
        tiles.add(
            GalleryTile(
                receiptId = row.id,
                store = row.store,
                date = row.date,
                time = row.time,
                linked = row.walletKey != null,
                pages = pages,
            ),
        )
    }
    tiles.sortWith(
        compareByDescending<GalleryTile> { it.date }
            .thenByDescending { it.time ?: "" }
            .thenBy { it.receiptId },
    )
    val months = mutableListOf<GalleryMonth>()
    for (tile in tiles) {
        val month = tile.date.take(7)
        val last = months.lastOrNull()
        if (last != null && last.month == month) {
            months[months.size - 1] = last.copy(tiles = last.tiles + tile)
        } else {
            months.add(GalleryMonth(month, listOf(tile)))
        }
    }
    return months
}

fun photoCountLabel(n: Int): String = "$n photo${if (n == 1) "" else "s"}"
