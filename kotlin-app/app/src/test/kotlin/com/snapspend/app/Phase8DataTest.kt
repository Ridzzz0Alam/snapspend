package com.snapspend.app

import android.net.Uri
import androidx.room.Room
import com.snapspend.app.dailytotal.DailyTotalNotifier
import com.snapspend.app.data.ItemInput
import com.snapspend.app.data.ReceiptInput
import com.snapspend.app.data.RepoDeps
import com.snapspend.app.data.WalletImportKind
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.createReceiptWithItems
import com.snapspend.app.data.db.SeedCallback
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.deleteReceipt
import com.snapspend.app.data.parseStringList
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.media.PhotoCache
import com.snapspend.app.notifications.markShownNotifications
import com.snapspend.app.wallet.WalletImportManager
import com.snapspend.app.wallet.WalletQueue
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.localMoment
import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class Phase8DataTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun fileDb(): SnapSpendDatabase {
        context.deleteDatabase("snapspend-room.db")
        return Room
            .databaseBuilder(context, SnapSpendDatabase::class.java, "snapspend-room.db")
            .allowMainThreadQueries()
            .addCallback(SeedCallback)
            .build()
    }

    private fun manual(
        store: String,
        date: String,
        total: Long,
        currency: String = "HUF",
        time: String? = null,
        validFrom: String? = null,
        validUntil: String? = null,
    ): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.MANUAL,
            store = store,
            date = date,
            time = time,
            printedTotal = total,
            currency = currency,
            validFrom = validFrom,
            validUntil = validUntil,
            items = emptyList(),
            adjustments = emptyList(),
        )

    private fun texts(view: android.view.View): List<String> =
        when {
            view.visibility != android.view.View.VISIBLE -> emptyList()
            view is android.widget.TextView -> listOf(view.text.toString())
            view is android.view.ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
            else -> emptyList()
        }

    @Test
    fun dailyTotalReadsRoomWithHufOnlyAndExcludesTransfersAndDeleted() {
        val db = fileDb()
        var seq = 0
        val deps = RepoDeps(newId = { "i${++seq}" }, now = { 1000L })
        createReceiptWithItems(
            db,
            ReceiptInput(
                kind = ReceiptKind.SCANNED,
                store = "SPAR",
                date = "2026-12-16",
                printedTotal = 999,
                currency = "HUF",
                items =
                    listOf(
                        ItemInput("Bread", quantity = 1.0, unit = ItemUnit.PCS, lineTotal = 1000, category = "Bakery"),
                    ),
                adjustments =
                    listOf(Adjustment(AdjustmentType.DISCOUNT, "Coupon", 110)),
            ),
            deps,
        )
        createReceiptWithItems(db, manual("Manual shop", "2026-12-16", 500), deps)
        createReceiptWithItems(
            db,
            ReceiptInput(
                kind = ReceiptKind.TRANSFER,
                store = "Mum",
                date = "2026-12-16",
                printedTotal = 10_000,
                transferFee = 0,
                currency = "HUF",
                items = emptyList(),
                adjustments = emptyList(),
            ),
            deps,
        )
        createReceiptWithItems(db, manual("Berlin", "2026-12-16", 1250, currency = "EUR"), deps)
        val deletedId = createReceiptWithItems(db, manual("Deleted", "2026-12-16", 777), deps)
        deleteReceipt(db, deletedId, now = { 2000L })
        createReceiptWithItems(
            db,
            manual(
                "BKV pass",
                "2026-12-01",
                8950,
                validFrom = "2026-12-01",
                validUntil = "2026-12-17",
            ),
            deps,
        )
        addBalanceEntry(
            db,
            BalanceKind.SET,
            100_000,
            at = localMoment("2026-12-15", "10:00"),
            deps = deps,
        )
        addBalanceEntry(
            db,
            BalanceKind.ADD,
            20_000,
            at = localMoment("2026-12-16", "09:00"),
            deps = deps,
        )
        db.close()

        val day = DailyTotalNotifier.dayTotal(context, "2026-12-16")
        assertEquals(2, day.count)
        assertEquals(890L + 500L, day.total)
        assertEquals(listOf("BKV pass"), DailyTotalNotifier.passesEnding(context, "2026-12-17"))
        assertEquals(108_610L, DailyTotalNotifier.mainBalance(context)?.total)
        assertEquals("3,540 Ft", DailyTotalNotifier.formatFt(3540))
        // The notification itself (D154): stores, balance, and the pass that ends the next day.
        DailyTotalNotifier.post(context, "2026-12-16")
        val shade = context.getSystemService(android.app.NotificationManager::class.java)
        val posted = shade.activeNotifications.single().notification
        assertEquals("1,390 Ft, 12.50 EUR spent today", posted.extras.getString("android.title"))
        assertEquals("Balance 108,610 Ft", posted.extras.getString("android.text"))
        assertEquals(
            listOf(
                "1,390 Ft, 12.50 EUR spent today",
                "SPAR",
                "890 Ft",
                "Manual shop",
                "500 Ft",
                "Balance",
                "108,610 Ft",
                "Your BKV pass ends tomorrow.",
            ),
            texts(posted.bigContentView.apply(context, android.widget.FrameLayout(context))),
        )
        context.deleteDatabase("snapspend-room.db")
    }

    @Test
    fun dailyTotalCountsPendingWalletPaymentsInQueueForThatDay() {
        val file = File(context.filesDir, "wallet_queue.jsonl")
        file.parentFile?.mkdirs()
        val whenMs = localMoment("2026-12-16", "12:00")
        file.writeText(
            listOf(
                JSONObject()
                    .put("when", whenMs)
                    .put("title", "TESCO")
                    .put("text", "HUF 1,234.00 paid")
                    .toString(),
                JSONObject()
                    .put("when", whenMs)
                    .put("title", "TESCO")
                    .put("text", "No amount here")
                    .toString(),
                JSONObject()
                    .put("when", localMoment("2026-12-15", "12:00"))
                    .put("title", "TESCO")
                    .put("text", "HUF 2,000.00 paid")
                    .toString(),
            ).joinToString("\n", postfix = "\n"),
        )
        try {
            assertEquals(1, DailyTotalNotifier.pendingWalletPayments(context, "2026-12-16"))
            assertEquals(0, DailyTotalNotifier.pendingWalletPayments(context, "2026-12-17"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun walletManagerImportsQueuedPaymentAndDropsHandledLine() {
        runBlocking {
            val db = createTestDb()
            val queueFile = File(context.filesDir, "wallet_queue.jsonl")
            if (queueFile.exists()) queueFile.delete()
            val whenMs = 1_760_000_000_000L
            WalletQueue.append(
                context,
                JSONObject()
                    .put("key", "test-wallet-key-1")
                    .put("when", whenMs)
                    .put("postTime", whenMs)
                    .put("channel", "wallet")
                    .put("title", "TESCO")
                    .put("text", "HUF 1,999.00 paid"),
            )
            val manager = WalletImportManager(context, db, now = { whenMs + 10 * 60_000L })
            val out = manager.importNow(all = true)
            assertEquals(1, out.size)
            assertEquals(WalletImportKind.ADDED, out.first().kind)
            val stored = db.receiptDao().get(out.first().id!!)
            assertEquals("Tesco", stored?.store)
            assertEquals(1999L, stored?.printedTotal)
            val expectedTime =
                java.time.format.DateTimeFormatter
                    .ofPattern("HH:mm")
                    .format(
                        java.time.Instant
                            .ofEpochMilli(whenMs)
                            .atZone(java.time.ZoneId.systemDefault()),
                    )
            assertEquals(expectedTime, stored?.time)
            assertTrue(WalletQueue.read(context).isEmpty())
            queueFile.delete()
        }
    }

    @Test
    fun shownNotificationsPreferNewestKeysAndCapList() {
        runBlocking {
            val file = Files.createTempFile("phase8-prefs", ".preferences_pb").toFile()
            val prefs = AppPreferences.createAtFile(file)
            markShownNotifications(prefs, listOf("a", "b"))
            markShownNotifications(prefs, listOf("b", "c"))
            assertEquals(listOf("a", "b", "c"), parseStringList(prefs.getString(PrefKeys.NOTIFICATIONS_SHOWN)))
            val many = (1..350).map { "k$it" }
            markShownNotifications(prefs, many)
            val stored = parseStringList(prefs.getString(PrefKeys.NOTIFICATIONS_SHOWN))
            assertEquals(300, stored.size)
            assertEquals("k350", stored.last())
        }
    }

    @Test
    fun photoCacheFetchesOnceAndRefusesNonJpegBytes() {
        runBlocking {
            var fetches = 0
            val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x01, 0x02)
            val cache =
                PhotoCache(context) { key ->
                    fetches++
                    if (key.endsWith("page-2.jpg")) "not jpeg".toByteArray() else jpeg
                }
            val receiptId = "cachetest-${System.nanoTime()}"
            val key = "$receiptId/page-1.jpg"
            val first = cache.loadServerPhoto(key)
            val second = cache.loadServerPhoto(key)
            assertEquals(Uri.fromFile(File(File(context.cacheDir, "server-photos/$receiptId"), "page-1.jpg")).toString(), first)
            assertEquals(first, second)
            assertEquals(1, fetches)
            assertNull(cache.loadServerPhoto("$receiptId/page-2.jpg"))
            assertNull(cache.cachedPhotoUri("$receiptId/page-2.jpg"))
            File(context.cacheDir, "server-photos/$receiptId").deleteRecursively()
        }
    }
}
