package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.backup.Backup
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PhotoSyncDbTest {
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun receiptInput(imagePaths: List<String>?): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.SCANNED,
            store = "Tesco",
            date = "2026-11-29",
            time = "12:00",
            printedTotal = 500,
            cardLast4 = null,
            paymentMethod = "card",
            imagePaths = imagePaths,
            rawGeminiJson = null,
            note = null,
            items =
                listOf(
                    ItemInput(
                        nameEn = "Bread",
                        nameOriginal = "KENYER",
                        quantity = 1.0,
                        unit = ItemUnit.PCS,
                        unitPrice = 500,
                        lineTotal = 500,
                        category = "Bakery",
                    ),
                ),
            adjustments = emptyList(),
        )

    @Test
    fun recordsNamesOnSaveAndNeverDropsThemOnEdit() {
        val deps = testDeps()
        val id =
            createReceiptWithItems(
                db,
                receiptInput(
                    listOf("file:///a/receipts/x/page-1.jpg", "file:///a/receipts/x/page-2.jpg"),
                ),
                deps,
            )
        assertEquals("[\"page-1.jpg\",\"page-2.jpg\"]", getReceipt(db, id)!!.photos)
        assertTrue(updateReceipt(db, id, receiptInput(null), deps))
        assertEquals("[\"page-1.jpg\",\"page-2.jpg\"]", getReceipt(db, id)!!.photos)
    }

    @Test
    fun listsPhotoRowsIncludingDeletedOnesAndGalleryRowsLiveOnly() {
        val deps = testDeps()
        val live =
            createReceiptWithItems(db, receiptInput(listOf("file:///a/receipts/x/page-1.jpg")), deps)
        val gone = createReceiptWithItems(db, receiptInput(listOf("file:///a/receipts/y/page-1.jpg")), deps)
        deleteReceipt(db, gone)
        assertTrue(listPhotoRows(db).any { it.id == live })
        assertTrue(listPhotoRows(db).any { it.id == gone })
        assertTrue(listGalleryRows(db).all { it.deletedAt == null })
        assertEquals(listOf(live), listGalleryRows(db).map { it.id })
    }

    @Test
    fun keepsLocalNamesWhenABackupWithoutPhotosIsImported() {
        val deps = testDeps()
        val id = createReceiptWithItems(db, receiptInput(listOf("file:///a/receipts/x/page-1.jpg")), deps)
        val stored = getReceipt(db, id)!!
        val doc =
            stored.receipt
                .toDoc(stored.items, stored.adjustments)
                .copy(
                    photos = null,
                    store = "Tesco Express",
                    updatedAt = stored.updatedAt + 10,
                    items = emptyList(),
                    adjustments = emptyList(),
                )
        mergeBackup(
            db,
            Backup(
                format = "snapspend-backup",
                version = 1,
                exportedAt = 1,
                receipts = listOf(doc),
                storeAliases = emptyList(),
            ),
        )
        val after = getReceipt(db, id)!!
        assertEquals("Tesco Express", after.store)
        assertEquals("[\"page-1.jpg\"]", after.photos)
    }
}

@RunWith(RobolectricTestRunner::class)
class TwoPhonesPhotosTest {
    private lateinit var server: TestSyncServer
    private lateinit var a: SnapSpendDatabase
    private lateinit var b: SnapSpendDatabase
    private lateinit var filesA: FakeFiles
    private lateinit var filesB: FakeFiles
    private lateinit var clockA: RepoDeps
    private lateinit var clockB: RepoDeps
    private val bucket = mutableMapOf<String, ByteArray>()

    private val transport =
        object : PhotoTransport {
            override suspend fun put(
                key: String,
                jpeg: ByteArray,
            ) {
                bucket["receipts/$key"] = jpeg.copyOf()
            }

            override suspend fun get(key: String): ByteArray? = bucket["receipts/$key"]?.copyOf()
        }

    private fun jpeg(n: Int): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), n.toByte(), n.toByte(), n.toByte())

    private class FakeFiles(
        private val root: String,
    ) : PhotoFiles {
        val files = mutableMapOf<String, ByteArray>()

        fun uriFor(
            receiptId: String,
            name: String,
        ): String = "file:///$root/receipts/$receiptId/$name"

        override suspend fun read(uri: String): ByteArray? = files[uri]

        override suspend fun save(
            receiptId: String,
            name: String,
            bytes: ByteArray,
        ): String {
            val uri = uriFor(receiptId, name)
            files[uri] = bytes
            return uri
        }
    }

    @Before
    fun setUp() {
        server = TestSyncServer()
        a = createTestDb()
        b = createTestDb()
        filesA = FakeFiles("a")
        filesB = FakeFiles("b")
        clockA = testDeps(1_000_000)
        clockB = testDeps(2_000_000)
    }

    @After
    fun tearDown() {
        a.close()
        b.close()
    }

    private fun receiptInput(imagePaths: List<String>?): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.SCANNED,
            store = "Tesco",
            date = "2026-11-29",
            time = "12:00",
            printedTotal = 500,
            cardLast4 = null,
            paymentMethod = "card",
            imagePaths = imagePaths,
            rawGeminiJson = null,
            note = null,
            items =
                listOf(
                    ItemInput(
                        nameEn = "Bread",
                        nameOriginal = "KENYER",
                        quantity = 1.0,
                        unit = ItemUnit.PCS,
                        unitPrice = 500,
                        lineTotal = 500,
                        category = "Bakery",
                    ),
                ),
            adjustments = emptyList(),
        )

    private fun scanOnA(): String {
        val id = "rec-1"
        val uris =
            (1..2).map { n ->
                val uri = filesA.uriFor(id, "page-$n.jpg")
                filesA.files[uri] = jpeg(n)
                uri
            }
        createReceiptWithItems(a, receiptInput(uris), clockA.copy(receiptId = id))
        return id
    }

    private suspend fun syncA(): SyncResult = runSync(a, { server.send(it) }, clockA.now)

    private suspend fun syncB(): SyncResult = runSync(b, { server.send(it) }, clockB.now)

    @Test
    fun aUploadsBDownloadsNothingIsSentBackOrUploadedTwice() =
        runBlocking {
            val id = scanOnA()
            val up = runPhotoSync(a, transport, filesA, now = clockA.now)
            assertEquals(2, up.uploaded)
            assertEquals(0, up.downloaded)
            syncA()
            syncB()
            val before = getReceipt(b, id)!!
            assertEquals("[\"page-1.jpg\",\"page-2.jpg\"]", before.photos)
            assertNull(before.imagePaths)
            val down = runPhotoSync(b, transport, filesB, now = clockB.now)
            assertEquals(0, down.uploaded)
            assertEquals(2, down.downloaded)
            val after = getReceipt(b, id)!!
            assertEquals(
                parseJsonArray(after.imagePaths),
                listOf(
                    "file:///b/receipts/rec-1/page-1.jpg",
                    "file:///b/receipts/rec-1/page-2.jpg",
                ),
            )
            assertTrue(filesB.files["file:///b/receipts/rec-1/page-2.jpg"]!!.contentEquals(jpeg(2)))
            assertEquals(before.updatedAt, after.updatedAt)
            assertEquals(0, runPhotoSync(a, transport, filesA, now = clockA.now).uploaded)
            assertEquals(0, runPhotoSync(a, transport, filesA, now = clockA.now).downloaded)
            assertEquals(0, runPhotoSync(b, transport, filesB, now = clockB.now).uploaded)
            assertEquals(0, runPhotoSync(b, transport, filesB, now = clockB.now).downloaded)
            val res = syncB()
            assertEquals(0, res.applied)
            assertEquals(before.updatedAt, getReceipt(a, id)!!.updatedAt)
        }

    @Test
    fun reportsPhotosTheServerDoesNotHaveYetAndFetchesThemOnceUploaded() =
        runBlocking {
            val id = scanOnA()
            syncA()
            syncB()
            val early = runPhotoSync(b, transport, filesB, now = clockB.now)
            assertEquals(listOf("$id/page-1.jpg", "$id/page-2.jpg"), early.notOnServer)
            assertNull(getReceipt(b, id)!!.imagePaths)
            runPhotoSync(a, transport, filesA, now = clockA.now)
            assertEquals(
                0,
                runPhotoSync(b, transport, filesB, skip = early.notOnServer.toSet(), now = clockB.now)
                    .downloaded,
            )
            assertEquals(2, runPhotoSync(b, transport, filesB, now = clockB.now).downloaded)
        }

    @Test
    fun skipsPhotosOlderThanTheRetentionCutoffAndRespectsThePerRunLimit() =
        runBlocking {
            val id = scanOnA()
            val limited = runPhotoSync(a, transport, filesA, maxTransfers = 1, now = clockA.now)
            assertEquals(1, limited.uploaded)
            assertTrue(limited.more)
            val rest = runPhotoSync(a, transport, filesA, now = clockA.now)
            assertEquals(1, rest.uploaded)
            assertEquals(false, rest.more)
            syncA()
            syncB()
            val cutoff = runPhotoSync(b, transport, filesB, cutoff = "2026-12-01", now = clockB.now)
            assertEquals(0, cutoff.downloaded)
            assertNull(getReceipt(b, id)!!.imagePaths)
        }

    @Test
    fun doesNotUploadAFileThatIsGone() =
        runBlocking {
            val id = scanOnA()
            filesA.files.remove(filesA.uriFor(id, "page-2.jpg"))
            assertEquals(1, runPhotoSync(a, transport, filesA, now = clockA.now).uploaded)
            assertEquals(listOf("receipts/$id/page-1.jpg"), bucket.keys.toList())
        }

    private fun parseJsonArray(text: String?): List<String> =
        (Json.parseToJsonElement(text ?: "") as JsonArray).map { (it as JsonPrimitive).content }
}
