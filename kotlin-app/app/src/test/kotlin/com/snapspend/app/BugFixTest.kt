package com.snapspend.app

import android.net.Uri
import com.snapspend.app.data.CurrencyFilter
import com.snapspend.app.data.DuplicateProbe
import com.snapspend.app.data.createReceiptWithItems
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.findDuplicates
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.saveCard
import com.snapspend.app.data.setCardRemoved
import com.snapspend.app.media.saveReceiptImages
import com.snapspend.app.media.writeAtomically
import com.snapspend.app.media.writeWorkbook
import com.snapspend.app.sync.ScanQueueManager
import com.snapspend.app.sync.WATCHED_TABLES
import com.snapspend.app.sync.deviceIdOf
import com.snapspend.app.wallet.WalletQueue
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.ExtractedReceipt
import com.snapspend.core.llm.GeminiError
import com.snapspend.core.llm.GeminiErrorKind
import com.snapspend.core.llm.GeminiResult
import com.snapspend.core.llm.ModelTestResult
import com.snapspend.core.llm.ReaderConfig
import com.snapspend.core.llm.ReceiptReader
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.misc.JobSource
import com.snapspend.core.misc.JobStatus
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The bugs of the review of 2026-12-26 (D164). */
@RunWith(RobolectricTestRunner::class)
class BugFixTest {
    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var db: SnapSpendDatabase
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun open() {
        db = createTestDb()
    }

    @After
    fun close() = db.close()

    private fun expense(
        currency: String = "HUF",
        kind: ReceiptKind = ReceiptKind.MANUAL,
    ) = com.snapspend.app.data.ReceiptInput(
        kind = kind,
        store = "SPAR",
        date = "2026-12-26",
        printedTotal = 1250,
        currency = currency,
        items = emptyList(),
        adjustments = emptyList(),
    )

    @Test
    fun `cards and balance records start a sync`() {
        assertTrue(WATCHED_TABLES.toList().containsAll(listOf("cards", "balance_entries")))
    }

    @Test
    fun `a card changed with a slow clock is still newer`() {
        val id = saveCard(db, null, "Card", null, "", testDeps(5_000L))
        saveCard(db, id, "Other name", null, "", testDeps(1_000L))
        val renamed = db.cardDao().get(id)!!.updatedAt
        assertTrue(renamed > 5_000L)
        setCardRemoved(db, id, true, now = { 1_000L })
        assertTrue(db.cardDao().get(id)!!.updatedAt > renamed)
    }

    @Test
    fun `the queue drops the handled lines, whatever was added or lost meanwhile`() {
        val lines = (1..3).map { JSONObject().put("n", it) }
        lines.forEach { WalletQueue.append(context, it) }
        val read = WalletQueue.read(context)
        WalletQueue.drop(context, read.take(1))
        WalletQueue.drop(context, read.take(2))
        assertEquals(read.drop(2), WalletQueue.read(context))
        WalletQueue.drop(context, read)
        assertTrue(WalletQueue.read(context).isEmpty())
    }

    @Test
    fun `a write that fails leaves the old file`() {
        val file = File(folder.root, "a.txt")
        file.writeAtomically { it.write("old".toByteArray()) }
        assertFailsWith<IOException> {
            file.writeAtomically {
                it.write("ne".toByteArray())
                throw IOException("full")
            }
        }
        assertEquals("old", file.readText())
        assertEquals(1, folder.root.list()?.size)
    }

    @Test
    fun `pages are saved all or none`() {
        val good = File(folder.root, "good.jpg").apply { writeText("x") }
        val pages = listOf(Uri.fromFile(good).toString(), Uri.fromFile(File(folder.root, "gone.jpg")).toString())
        assertFailsWith<Exception> { saveReceiptImages(context, "r1", pages.map { CompressedPage(it, "") }) }
        val left =
            context.filesDir
                .walk()
                .filter { it.isFile && it.path.contains("r1") }
                .toList()
        assertEquals(emptyList(), left)
    }

    @Test
    fun `the Excel export has every currency and transfers`() {
        assertEquals(null, writeWorkbook(context, db))
        createReceiptWithItems(db, expense("EUR"))
        createReceiptWithItems(db, expense(kind = ReceiptKind.TRANSFER))
        val made = writeWorkbook(context, db)!!
        assertEquals(2, made.expenses)
        assertEquals("exports", made.file.parentFile?.name)
    }

    @Test
    fun `the same number in another currency is no duplicate`() {
        createReceiptWithItems(db, expense("EUR"))
        val probe = DuplicateProbe("SPAR", "2026-12-26", 1250)
        assertTrue(findDuplicates(db, probe).isEmpty())
        assertEquals(1, findDuplicates(db, probe.copy(currency = Currency.EUR)).size)
        assertEquals(1, listByDateRange(db, "2026-12-26", "2026-12-26", currencies = CurrencyFilter.ALL).size)
    }

    @Test
    fun `unreadable keys are reset once instead of crashing`() {
        val prefs = context.getSharedPreferences("test", 0)
        var opened = 0
        var resets = 0
        val once = SecretStore.openOrReset({ if (++opened == 1) throw IOException() else prefs }, { resets++ })
        assertFalse(once.wasReset)
        assertEquals(0, resets)
        val lost = SecretStore.openOrReset({ if (resets == 0) throw IOException() else prefs }, { resets++ })
        assertTrue(lost.wasReset)
        assertEquals(1, resets)
    }

    @Test
    fun `a phone knows its own name on the server`() {
        // sha256("abc")
        assertEquals("ba7816bf8f01cfea", deviceIdOf("abc"))
    }

    @Test
    fun `a retake while the old photo is being read reads the new photo`() {
        val reads = CopyOnWriteArrayList<String>()
        val reader =
            object : ReceiptReader {
                override suspend fun read(
                    config: ReaderConfig,
                    images: List<String>,
                    categories: List<String>?,
                ): GeminiResult<ExtractedReceipt> {
                    reads.add(images.single())
                    if (images.single() == "old") awaitCancellation()
                    return GeminiResult.Err(GeminiError(GeminiErrorKind.NETWORK, images.single()))
                }

                override suspend fun testKey(config: ReaderConfig): GeminiResult<ModelTestResult> = error("not used")
            }
        val prefs = AppPreferences.createAtFile(File(folder.root, "p.preferences_pb"))
        val queue =
            ScanQueueManager(
                context,
                db,
                prefs,
                SecretStore(context.getSharedPreferences("test", 0)),
                reader = reader,
                compress = { CompressedPage("$it.jpg", it) },
                deleteTemp = {},
                configProvider = { ReaderConfig(AiProvider.GEMINI, "k", "m") },
                categoriesProvider = { emptyList() },
            )
        runBlocking {
            withTimeout(10_000) {
                queue.enqueue(listOf(listOf("old")), JobSource.GALLERY)
                while (reads.isEmpty()) delay(10)
                val id =
                    queue.state.value.jobs
                        .single()
                        .id
                queue.retake(id, listOf("new"), JobSource.GALLERY)
                val done =
                    queue.state.first { state ->
                        state.jobs.single().let { it.attempt == 1 && it.status == JobStatus.FAILED }
                    }
                assertEquals(
                    "new",
                    done.jobs
                        .single()
                        .error
                        ?.message,
                )
            }
        }
        assertEquals(listOf("old", "new"), reads.toList())
    }
}
