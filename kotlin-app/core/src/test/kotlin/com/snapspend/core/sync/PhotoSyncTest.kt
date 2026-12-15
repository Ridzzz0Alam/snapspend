package com.snapspend.core.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoSyncTest {
    private fun jpeg(n: Int): ByteArray = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), n.toByte())

    private fun jsonStrings(text: String): List<String> = (Json.parseToJsonElement(text) as JsonArray).map { (it as JsonPrimitive).content }

    private fun row(
        id: String = "r1",
        date: String = "2026-11-29",
        imagePaths: String? = null,
        photos: String? = null,
        deletedAt: Long? = null,
    ): PhotoRow = PhotoRow(id, date, imagePaths, photos, deletedAt)

    @Test
    fun acceptsPhotoKeysOnly() {
        assertEquals(PhotoKey("abc-123", "page-1.jpg"), parsePhotoKey("abc-123/page-1.jpg"))
        for (
        bad in
        listOf(
            "../page-1.jpg",
            "../../etc/passwd",
            "a/b/page-1.jpg",
            "abc/page-1.png",
            "abc/page-.jpg",
            "abc/",
            "/page-1.jpg",
            "a b/page-1.jpg",
            "abc/page-1.jpg/x",
        )
        ) {
            assertNull(parsePhotoKey(bad), bad)
        }
    }

    @Test
    fun ordersPagesAndDropsOthers() {
        assertEquals(
            listOf("page-2.jpg", "page-10.jpg"),
            sortPhotoNames(listOf("page-10.jpg", "page-2.jpg", "x.png", "page-2.jpg")),
        )
        assertEquals(
            listOf("page-1.jpg", "page-2.jpg"),
            photoNamesFromPaths(
                listOf("file:///d/receipts/r1/page-2.jpg", "file:///d/receipts/r1/page-1.jpg"),
            ),
        )
    }

    @Test
    fun mergesPhotoNames() {
        assertEquals(
            "[\"page-1.jpg\",\"page-2.jpg\"]",
            mergePhotosColumns("[\"page-1.jpg\"]", "[\"page-2.jpg\",\"page-1.jpg\"]"),
        )
        assertNull(mergePhotosColumns(null, null))
        assertEquals("[\"page-1.jpg\"]", mergePhotosColumns("not json", "[\"page-1.jpg\"]"))
    }

    @Test
    fun addsDownloadedFileInPageOrder() {
        val text = addImagePath("[\"file:///b/r/page-2.jpg\"]", "file:///b/r/page-1.jpg")
        assertEquals(
            listOf("file:///b/r/page-1.jpg", "file:///b/r/page-2.jpg"),
            jsonStrings(text),
        )
        assertEquals(
            listOf("file:///b/r/page-1.jpg"),
            jsonStrings(addImagePath(null, "file:///b/r/page-1.jpg")),
        )
    }

    @Test
    fun recognisesJpegBytes() {
        assertEquals(true, looksLikeJpeg(jpeg(1)))
        assertEquals(false, looksLikeJpeg(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertEquals(false, looksLikeJpeg(ByteArray(0)))
    }

    @Test
    fun uploadsLocalFilesTheServerMayNotHave() {
        val rows =
            listOf(
                row(
                    imagePaths =
                        "[\"file:///a/receipts/r1/page-1.jpg\",\"file:///a/receipts/r1/page-2.jpg\"]",
                ),
                row(id = "gone", imagePaths = "[\"file:///a/receipts/gone/page-1.jpg\"]", deletedAt = 5),
                row(id = "r3", imagePaths = "[\"file:///tmp/whatever.png\"]"),
            )
        assertEquals(
            listOf(PhotoUpload("r1/page-2.jpg", "file:///a/receipts/r1/page-2.jpg")),
            planUploads(rows, setOf("r1/page-1.jpg")),
        )
    }

    @Test
    fun downloadsMissingPhotosNewerThanCutoff() {
        val rows =
            listOf(
                row(
                    photos = "[\"page-1.jpg\",\"page-2.jpg\"]",
                    imagePaths = "[\"file:///b/receipts/r1/page-1.jpg\"]",
                ),
                row(id = "old", date = "2024-01-01", photos = "[\"page-1.jpg\"]"),
                row(id = "del", photos = "[\"page-1.jpg\"]", deletedAt = 9),
            )
        assertEquals(
            listOf(PhotoDownload("r1/page-2.jpg", "r1", "page-2.jpg")),
            planDownloads(rows, "2025-11-29"),
        )
        assertEquals(
            listOf("r1/page-2.jpg", "old/page-1.jpg"),
            planDownloads(rows, null).map { it.key },
        )
    }
}
