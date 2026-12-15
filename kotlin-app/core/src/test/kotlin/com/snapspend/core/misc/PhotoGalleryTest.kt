package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals

class PhotoGalleryTest {
    private fun row(
        id: String = "r1",
        store: String = "Tesco",
        date: String = "2026-12-08",
        time: String? = null,
        imagePaths: String? = null,
        photos: String? = null,
        walletKey: String? = null,
        deletedAt: Long? = null,
    ): GalleryRow = GalleryRow(id, store, date, time, imagePaths, photos, walletKey, deletedAt)

    private val all: (String) -> Boolean = { true }
    private val none: (String) -> Boolean = { false }

    @Test
    fun joinsNamesAndLocalFilesInPageOrder() {
        val pages =
            galleryPages(
                row(
                    imagePaths = "[\"file:///doc/receipts/r1/page-2.jpg\"]",
                    photos = "[\"page-1.jpg\",\"page-2.jpg\"]",
                ),
                all,
            )
        assertEquals(
            listOf(
                GalleryPage("page-1.jpg", "r1/page-1.jpg", null),
                GalleryPage(
                    "page-2.jpg",
                    "r1/page-2.jpg",
                    "file:///doc/receipts/r1/page-2.jpg",
                ),
            ),
            pages,
        )
    }

    @Test
    fun missingLocalFileLoadsFromServer() {
        val pages =
            galleryPages(
                row(
                    imagePaths = "[\"file:///doc/receipts/r1/page-1.jpg\"]",
                    photos = "[\"page-1.jpg\"]",
                ),
                none,
            )
        assertEquals(listOf(GalleryPage("page-1.jpg", "r1/page-1.jpg", null)), pages)
    }

    @Test
    fun ignoresOtherFilesAndBrokenJson() {
        assertEquals(emptyList(), galleryPages(row(imagePaths = "[\"file:///x/other.png\"]"), all))
        assertEquals(
            emptyList(),
            galleryPages(row(imagePaths = "not json", photos = "{"), all),
        )
    }

    @Test
    fun listsPhotosNewestFirstByMonth() {
        val p = "[\"page-1.jpg\"]"
        val months =
            buildGallery(
                listOf(
                    row(id = "a", date = "2026-11-30", photos = p),
                    row(id = "b", date = "2026-12-08", time = "09:00", photos = p),
                    row(id = "c", date = "2026-12-08", time = "17:44", photos = p),
                    row(id = "d", date = "2026-12-09"),
                    row(id = "e", date = "2026-12-09", photos = p, deletedAt = 1),
                ),
                all,
            )
        assertEquals(
            listOf(
                "2026-12" to listOf("c", "b"),
                "2026-11" to listOf("a"),
            ),
            months.map { it.month to it.tiles.map { tile -> tile.receiptId } },
        )
    }

    @Test
    fun marksWalletLinkedExpenses() {
        val p = "[\"page-1.jpg\"]"
        val month =
            buildGallery(
                listOf(
                    row(id = "a", photos = p, walletKey = "wallet-1"),
                    row(id = "b", date = "2026-12-07", photos = p),
                ),
                all,
            ).first()
        assertEquals(
            listOf("a" to true, "b" to false),
            month.tiles.map { it.receiptId to it.linked },
        )
    }

    @Test
    fun emptyWithoutPhotos() {
        assertEquals(emptyList(), buildGallery(listOf(row()), all))
    }

    @Test
    fun photoCountLabels() {
        assertEquals("1 photo", photoCountLabel(1))
        assertEquals("0 photos", photoCountLabel(0))
        assertEquals("12 photos", photoCountLabel(12))
    }
}
