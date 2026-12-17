package com.snapspend.app.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.snapspend.app.createTestDb
import com.snapspend.app.data.SyncStateKey
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.importLegacyIfNeeded
import com.snapspend.app.data.getSyncNumber
import com.snapspend.app.data.listCategories
import com.snapspend.app.data.listStoreAliases
import com.snapspend.app.repoRoot
import com.snapspend.core.receipt.StoreAlias
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class LegacyImporterTest {
    private lateinit var context: Context
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "SQLite").deleteRecursively()
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "SQLite").deleteRecursively()
    }

    private fun migration(name: String): String =
        File(repoRoot(), "kotlin-app/app/src/test/resources/legacy-migrations/$name.sql").readText()

    private fun runMigration(
        old: SQLiteDatabase,
        name: String,
    ) {
        for (part in migration(name).split("--> statement-breakpoint")) {
            val stmt = part.trim()
            if (stmt.isNotEmpty()) old.execSQL(stmt)
        }
    }

    private fun legacyFile(): File = File(context.filesDir, "SQLite/snapspend.db")

    private fun newLegacyDb(): SQLiteDatabase {
        val file = legacyFile()
        file.parentFile?.mkdirs()
        return SQLiteDatabase.openOrCreateDatabase(file, null)
    }

    private fun insertReceipt(
        old: SQLiteDatabase,
        values: ContentValues,
    ) {
        old.insertOrThrow("receipts", null, values)
    }

    private fun baseReceipt(
        id: String,
        kind: String = "scanned",
        store: String = "SPAR",
        date: String = "2026-11-02",
    ): ContentValues =
        ContentValues().apply {
            put("id", id)
            put("kind", kind)
            put("store", store)
            put("date", date)
            put("printed_total", 1000)
            put("computed_total", 1000)
            put("created_at", 100)
            put("updated_at", 200)
        }

    private fun buildFullLegacyDb(): File {
        val old = newLegacyDb()
        try {
            for (n in 0..10) {
                val name =
                    when (n) {
                        0 -> "0000_init"
                        1 -> "0001_soft_delete"
                        2 -> "0002_receipt_category"
                        3 -> "0003_categories"
                        4 -> "0004_sync_state"
                        5 -> "0005_photo_sync"
                        6 -> "0006_wallet"
                        7 -> "0007_wallet_no_receipt"
                        8 -> "0008_balance"
                        9 -> "0009_non_shop"
                        else -> "0010_currency"
                    }
                runMigration(old, name)
            }
            val live =
                baseReceipt("r-live").apply {
                    put("time", "17:40")
                    put(
                        "image_paths",
                        "[\"file:///data/user/0/com.snapspend.app/files/receipts/r-live/page-1.jpg\"]",
                    )
                    put("photos", "[\"page-1.jpg\"]")
                    put("raw_gemini_json", "{\"kind\":\"scanned\"}")
                    putNull("note")
                    put("category", "Pantry")
                }
            insertReceipt(old, live)
            old.insertOrThrow(
                "items",
                null,
                ContentValues().apply {
                    put("id", "i-1")
                    put("receipt_id", "r-live")
                    put("position", 0)
                    put("name_en", "Bread")
                    put("quantity", 1.0)
                    put("unit", "pcs")
                    put("unit_price", 600L)
                    put("line_total", 600L)
                    put("category", "Bakery")
                    put("normalized_key", "bread")
                },
            )
            old.insertOrThrow(
                "items",
                null,
                ContentValues().apply {
                    put("id", "i-2")
                    put("receipt_id", "r-live")
                    put("position", 1)
                    put("name_en", "Milk")
                    put("size_label", "1L")
                    put("quantity", 0.792)
                    put("unit", "kg")
                    put("unit_price", 449L)
                    put("line_total", 356L)
                    put("category", "Dairy & Eggs")
                    put("normalized_key", "milk 1l")
                },
            )
            old.insertOrThrow(
                "adjustments",
                null,
                ContentValues().apply {
                    put("id", "a-1")
                    put("receipt_id", "r-live")
                    put("type", "discount")
                    put("label", "Coupon")
                    put("amount", 100L)
                },
            )
            insertReceipt(
                old,
                baseReceipt("r-del", date = "2026-11-03").apply {
                    put("printed_total", 500L)
                    put("computed_total", 500L)
                    put("deleted_at", 123456L)
                },
            )
            insertReceipt(
                old,
                baseReceipt("r-eur", date = "2026-11-04").apply {
                    put("printed_total", 1250L)
                    put("computed_total", 1250L)
                    put("currency", "EUR")
                },
            )
            old.insertOrThrow(
                "items",
                null,
                ContentValues().apply {
                    put("id", "i-eur")
                    put("receipt_id", "r-eur")
                    put("position", 0)
                    put("name_en", "Coffee")
                    put("quantity", 1.0)
                    put("unit", "pcs")
                    put("unit_price", 1250L)
                    put("line_total", 1250L)
                    put("category", "Drinks & Coffee")
                    put("normalized_key", "coffee")
                },
            )
            insertReceipt(
                old,
                baseReceipt("r-wallet", kind = "manual", store = "Tesco", date = "2026-11-05").apply {
                    put("time", "17:43")
                    put("printed_total", 958L)
                    put("computed_total", 0L)
                    put("card_last4", "8061")
                    put("payment_method", "card")
                    put("wallet_key", "wk-1")
                    put("wallet_descriptor", "TESCO 44081 O:NKISZOLG")
                    put("wallet_no_receipt", 1)
                },
            )
            insertReceipt(
                old,
                baseReceipt("r-transfer", kind = "transfer", store = "Mum", date = "2026-11-06").apply {
                    put("time", "10:00")
                    put("printed_total", 51_500L)
                    put("computed_total", 0L)
                    put("transfer_fee", 1_500L)
                    put("received_amount", 2_500_050L)
                    put("received_currency", "BDT")
                },
            )
            insertReceipt(
                old,
                baseReceipt("r-pass", kind = "manual", store = "DKV pass", date = "2026-11-07").apply {
                    put("printed_total", 4_950L)
                    put("computed_total", 4_950L)
                    put("category", "Transport & Passes")
                    put("valid_from", "2026-11-07")
                    put("valid_until", "2026-12-06")
                },
            )
            old.insertOrThrow(
                "categories",
                null,
                ContentValues().apply {
                    put("name", "Pets")
                    put("position", 13)
                },
            )
            old.insertOrThrow(
                "store_aliases",
                null,
                ContentValues().apply {
                    put("raw", "TESCO EXTRA")
                    put("canonical", "TESCO")
                },
            )
            old.insertOrThrow(
                "sync_state",
                null,
                ContentValues().apply {
                    put("key", "push_mark")
                    put("value", "999")
                },
            )
            old.insertOrThrow(
                "sync_state",
                null,
                ContentValues().apply {
                    put("key", "cursor")
                    put("value", "42")
                },
            )
            old.insertOrThrow(
                "photo_uploads",
                null,
                ContentValues().apply {
                    put("key", "r-live/page-1.jpg")
                    put("at", 555L)
                },
            )
            old.insertOrThrow(
                "balance_entries",
                null,
                ContentValues().apply {
                    put("id", "b-1")
                    put("kind", "set")
                    put("amount", 78_000L)
                    put("at", 1_000L)
                    put("created_at", 1_000L)
                    put("updated_at", 1_000L)
                },
            )
            old.insertOrThrow(
                "balance_entries",
                null,
                ContentValues().apply {
                    put("id", "b-2")
                    put("kind", "add")
                    put("amount", 5_000L)
                    put("note", "Old")
                    put("at", 2_000L)
                    put("created_at", 2_000L)
                    put("updated_at", 2_000L)
                    put("deleted_at", 2_000L)
                },
            )
        } finally {
            old.close()
        }
        return legacyFile()
    }

    private fun parseJsonList(text: String?): List<String> =
        (Json.parseToJsonElement(text!!) as JsonArray).map { (it as JsonPrimitive).content }

    @Test
    fun copiesEveryTableByColumnNameVerifiesCountsAndWritesTheMarker() {
        val file = buildFullLegacyDb()
        val bytesBefore = file.readBytes()
        val result = importLegacyIfNeeded(context, db)
        val expected =
            mapOf(
                "receipts" to 6,
                "items" to 3,
                "adjustments" to 1,
                "store_aliases" to 2,
                "categories" to 14,
                "sync_state" to 2,
                "photo_uploads" to 1,
                "balance_entries" to 2,
            )
        assertEquals(LegacyImportResult.Imported(expected), result)
        assertTrue(File(file.parentFile, "snapspend.db.imported").exists())
        assertTrue(file.exists())
        assertTrue(bytesBefore.contentEquals(file.readBytes()))
        assertEquals(6, db.receiptDao().totalCount())
        assertEquals(3, db.itemDao().count())
        assertEquals(1, db.adjustmentDao().count())
        assertEquals(14, db.categoryDao().count())
        assertEquals(2, db.storeAliasDao().count())

        val live = db.receiptDao().get("r-live")!!
        assertEquals("scanned", live.kind)
        assertEquals("HUF", live.currency)
        assertEquals(100L, live.createdAt)
        assertEquals(200L, live.updatedAt)
        assertNull(live.deletedAt)
        assertEquals("[\"page-1.jpg\"]", live.photos)
        assertEquals("{\"kind\":\"scanned\"}", live.rawGeminiJson)
        val rewrittenBase = "file://" + context.filesDir.canonicalPath
        assertEquals(
            listOf("$rewrittenBase/receipts/r-live/page-1.jpg"),
            parseJsonList(live.imagePaths),
        )
        val liveItems = db.itemDao().byReceiptId("r-live")
        assertEquals(listOf("i-1", "i-2"), liveItems.map { it.id })
        assertEquals("Bread", liveItems[0].nameEn)
        assertEquals(1.0, liveItems[0].quantity)
        assertEquals("Milk", liveItems[1].nameEn)
        assertEquals(0.792, liveItems[1].quantity)
        assertEquals("milk 1l", liveItems[1].normalizedKey)
        val adjustment = db.adjustmentDao().byReceiptId("r-live").single()
        assertEquals("discount", adjustment.type)
        assertEquals(100L, adjustment.amount)

        assertEquals(123456L, db.receiptDao().get("r-del")!!.deletedAt)
        val eur = db.receiptDao().get("r-eur")!!
        assertEquals("EUR", eur.currency)
        assertEquals(1250L, eur.printedTotal)
        assertEquals(
            1250L,
            db
                .itemDao()
                .byReceiptId("r-eur")
                .single()
                .lineTotal,
        )
        val wallet = db.receiptDao().get("r-wallet")!!
        assertEquals("wk-1", wallet.walletKey)
        assertEquals("TESCO 44081 O:NKISZOLG", wallet.walletDescriptor)
        assertEquals(true, wallet.walletNoReceipt)
        val transfer = db.receiptDao().get("r-transfer")!!
        assertEquals("transfer", transfer.kind)
        assertEquals(1_500L, transfer.transferFee)
        assertEquals(2_500_050L, transfer.receivedAmount)
        assertEquals("BDT", transfer.receivedCurrency)
        val pass = db.receiptDao().get("r-pass")!!
        assertEquals("2026-11-07", pass.validFrom)
        assertEquals("2026-12-06", pass.validUntil)
        assertEquals("Transport & Passes", pass.category)

        val categories = listCategories(db)
        assertEquals(14, categories.size)
        assertEquals("Pets", categories.last())
        assertEquals(
            listOf(
                StoreAlias("INTERSPAR", "SPAR (Interspar)"),
                StoreAlias("TESCO EXTRA", "TESCO"),
            ),
            listStoreAliases(db),
        )
        assertEquals(999L, getSyncNumber(db, SyncStateKey.PUSH_MARK))
        assertEquals(42L, getSyncNumber(db, SyncStateKey.CURSOR))
        assertEquals(listOf("r-live/page-1.jpg"), db.photoUploadDao().keys())
        assertEquals(2, db.balanceEntryDao().all().size)
        assertEquals(1, db.balanceEntryDao().liveOrdered().size)

        assertEquals(LegacyImportResult.NotNeeded, importLegacyIfNeeded(context, db))
    }

    @Test
    fun missingCurrencyColumnDefaultsToHuf() {
        val old = newLegacyDb()
        try {
            for (name in listOf(
                "0000_init",
                "0001_soft_delete",
                "0002_receipt_category",
                "0003_categories",
                "0004_sync_state",
                "0005_photo_sync",
                "0006_wallet",
                "0007_wallet_no_receipt",
                "0008_balance",
                "0009_non_shop",
            )) {
                runMigration(old, name)
            }
            insertReceipt(
                old,
                baseReceipt("old-1").apply {
                    put("printed_total", 700L)
                    put("computed_total", 700L)
                },
            )
        } finally {
            old.close()
        }
        val result = importLegacyIfNeeded(context, db)
        assertTrue(result is LegacyImportResult.Imported)
        val row = db.receiptDao().get("old-1")!!
        assertEquals("HUF", row.currency)
        assertEquals(700L, row.printedTotal)
        assertEquals(0, db.itemDao().count())
        assertEquals(13, db.categoryDao().count())
    }

    @Test
    fun migration0005BackfillCarriesOverIntoRoom() {
        val old = newLegacyDb()
        try {
            for (name in listOf("0000_init", "0001_soft_delete", "0002_receipt_category", "0003_categories", "0004_sync_state")) {
                runMigration(old, name)
            }
            insertReceipt(
                old,
                baseReceipt("two").apply {
                    put(
                        "image_paths",
                        "[\"file:///data/user/0/com.snapspend.app/files/receipts/two/page-1.jpg\",\"file:///data/user/0/com.snapspend.app/files/receipts/two/page-2.jpg\"]",
                    )
                },
            )
            old.insertOrThrow(
                "sync_state",
                null,
                ContentValues().apply {
                    put("key", "push_mark")
                    put("value", "999")
                },
            )
            runMigration(old, "0005_photo_sync")
        } finally {
            old.close()
        }
        val result = importLegacyIfNeeded(context, db)
        assertTrue(result is LegacyImportResult.Imported)
        val row = db.receiptDao().get("two")!!
        assertEquals("[\"page-1.jpg\",\"page-2.jpg\"]", row.photos)
        assertEquals(201L, row.updatedAt)
        assertEquals("HUF", row.currency)
        assertEquals(0L, getSyncNumber(db, SyncStateKey.PUSH_MARK))
    }

    @Test
    fun aFailedImportRollsBackEverythingAndLeavesTheOldFileUntouched() {
        val old = newLegacyDb()
        try {
            for (name in listOf(
                "0000_init",
                "0001_soft_delete",
                "0002_receipt_category",
                "0003_categories",
                "0004_sync_state",
                "0005_photo_sync",
                "0006_wallet",
                "0007_wallet_no_receipt",
                "0008_balance",
                "0009_non_shop",
                "0010_currency",
            )) {
                runMigration(old, name)
            }
            insertReceipt(old, baseReceipt("r1"))
            old.insertOrThrow(
                "items",
                null,
                ContentValues().apply {
                    put("id", "orphan")
                    put("receipt_id", "missing")
                    put("position", 0)
                    put("name_en", "Orphan")
                    put("quantity", 1.0)
                    put("unit", "pcs")
                    put("line_total", 10L)
                    put("category", "Other")
                    put("normalized_key", "orphan")
                },
            )
        } finally {
            old.close()
        }
        val file = legacyFile()
        val bytesBefore = file.readBytes()
        val result = importLegacyIfNeeded(context, db)
        assertTrue(result is LegacyImportResult.Failed)
        assertFalse(File(file.parentFile, "snapspend.db.imported").exists())
        assertTrue(bytesBefore.contentEquals(file.readBytes()))
        assertEquals(0, db.receiptDao().totalCount())
        assertEquals(0, db.itemDao().count())
        assertEquals(13, db.categoryDao().count())
        assertEquals(1, db.storeAliasDao().count())
    }
}
