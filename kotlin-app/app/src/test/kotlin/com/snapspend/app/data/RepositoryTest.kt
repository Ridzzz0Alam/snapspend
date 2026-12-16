package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.repoRoot
import com.snapspend.app.testDeps
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private val tesco = golden3Receipts[0]

    private fun golden(name: String): String = File(repoRoot(), "kotlin-app/core/src/test/resources/golden/$name.txt").readText()

    private fun log(
        receipts: List<StoredReceipt>,
        grandTotal: Boolean,
    ): String = formatDailyLog(receipts.map { it.toReceiptData() }, DailyLogOptions(grandTotal))

    @Test
    fun createReceiptWithItemsStoresTheReceiptItemsAdjustmentsAndDerivedFields() {
        val id =
            createReceiptWithItems(
                db,
                tesco.copy(imagePaths = listOf("file:///a.jpg", "file:///b.jpg"), cardLast4 = "4821"),
                testDeps(),
            )
        assertEquals("id-001", id)
        val r = listByDateRange(db, "2026-11-07", "2026-11-07").single()
        assertEquals("id-001", r.id)
        assertEquals("scanned", r.kind)
        assertEquals("TESCO", r.store)
        assertEquals(1366L, r.printedTotal)
        assertEquals(1366L, r.computedTotal)
        assertEquals("4821", r.cardLast4)
        assertEquals("[\"file:///a.jpg\",\"file:///b.jpg\"]", r.imagePaths)
        assertEquals(1000L, r.createdAt)
        assertEquals(1000L, r.updatedAt)
        assertEquals(
            listOf(
                Triple(0, "Dates", "dates 200g"),
                Triple(1, "Milka Alpine milk chocolate", "milka alpine milk chocolate 90g"),
                Triple(2, "Bio bag", "bio bag"),
            ),
            r.items.map { Triple(it.position, it.nameEn, it.normalizedKey) },
        )
        assertEquals(
            listOf("Snacks & Sweets", "Snacks & Sweets", "Household & Cleaning"),
            r.items.map { it.category },
        )
        assertEquals(
            listOf("discount" to 100L, "discount" to 400L),
            r.adjustments.map { it.type to it.amount },
        )
    }

    @Test
    fun storesAnOptionalReceiptLevelCategory() {
        createReceiptWithItems(
            db,
            ReceiptInput(
                kind = ReceiptKind.MANUAL,
                store = "Yettel Recharge",
                date = "2026-11-28",
                printedTotal = 5000,
                category = "Phone & Top-ups",
                items = emptyList(),
                adjustments = emptyList(),
            ),
        )
        createReceiptWithItems(db, tesco)
        assertEquals(
            listOf(null, "Phone & Top-ups"),
            listByDateRange(db, "2026-11-01", "2026-11-30").map { it.category },
        )
    }

    @Test
    fun usesAGivenReceiptId() {
        assertEquals(
            "chosen-id",
            createReceiptWithItems(db, tesco, RepoDeps(receiptId = "chosen-id")),
        )
        assertEquals("chosen-id", listByDateRange(db, tesco.date, tesco.date)[0].id)
    }

    @Test
    fun defaultsAMissingCategoryToOtherAndKeepsKgQuantitiesExact() {
        createReceiptWithItems(
            db,
            ReceiptInput(
                kind = ReceiptKind.SCANNED,
                store = "LIDL",
                date = "2026-11-20",
                printedTotal = 581,
                items =
                    listOf(
                        ItemInput(
                            nameEn = "Banana",
                            quantity = 0.792,
                            unit = ItemUnit.KG,
                            unitPrice = 449,
                            lineTotal = 356,
                        ),
                    ),
                adjustments = emptyList(),
            ),
        )
        val item = listItems(db).single()
        assertEquals("Other", item.category)
        assertEquals(0.792, item.quantity)
        assertEquals("kg", item.unit)
    }

    @Test
    fun rollsBackEverythingIfAnyRowFails() {
        val bad =
            tesco.copy(items = tesco.items + tesco.items[0].copy())
        assertFailsWith<Exception> {
            createReceiptWithItems(
                db,
                bad,
                RepoDeps(newId = { "same" }, now = { 1000L }),
            )
        }
        assertEquals(0, db.receiptDao().totalCount())
        assertEquals(0, db.itemDao().count())
    }

    @Test
    fun storesTotalOnlyAndManualReceiptsWithNoItems() {
        for (r in golden2Receipts) createReceiptWithItems(db, r)
        assertEquals(3, db.receiptDao().totalCount())
        assertEquals(2, db.itemDao().count())
    }

    @Test
    fun goldenDailyLogsThroughTheDatabase() {
        for (r in golden1Receipts) createReceiptWithItems(db, r)
        assertEquals(
            golden("golden1"),
            log(listByDateRange(db, "2026-11-01", "2026-11-30"), grandTotal = false),
        )
        db.receiptDao().deleteAll()
        db.itemDao().deleteAll()
        db.adjustmentDao().deleteAll()
        for (r in golden2Receipts) createReceiptWithItems(db, r)
        assertEquals(
            golden("golden2"),
            log(listByDateRange(db, "2026-11-01", "2026-11-30"), grandTotal = true),
        )
        db.receiptDao().deleteAll()
        db.itemDao().deleteAll()
        db.adjustmentDao().deleteAll()
        for (r in golden3Receipts) createReceiptWithItems(db, r)
        assertEquals(
            golden("golden3"),
            log(listByDateRange(db, "2026-11-01", "2026-11-30"), grandTotal = false),
        )
    }

    private fun seedAll() {
        val deps = testDeps()
        for (r in seedReceipts) createReceiptWithItems(db, r, deps)
    }

    @Test
    fun listByDateRangeIsInclusiveAtBothEnds() {
        seedAll()
        assertEquals(
            listOf("SPAR", "Kashmiri Bazar", "TESCO"),
            listByDateRange(db, "2026-11-06", "2026-11-07").map { it.store },
        )
    }

    @Test
    fun listByDateRangeOrdersByDateThenTimeWithUntimedLast() {
        seedAll()
        createReceiptWithItems(db, golden2Receipts[0].copy(date = "2026-11-02"))
        assertEquals(
            listOf("ALDI", "SPAR (Interspar)", "Yettel Recharge"),
            listByDateRange(db, "2026-11-02", "2026-11-02").map { it.store },
        )
    }

    @Test
    fun listByDateRangeReturnsEmptyForAnEmptyRange() {
        seedAll()
        assertTrue(listByDateRange(db, "2027-01-01", "2027-01-31").isEmpty())
    }

    @Test
    fun updateReceiptReplacesFieldsItemsAndAdjustmentsKeepingCreatedAt() {
        val deps = testDeps()
        val id = createReceiptWithItems(db, tesco, deps)
        val ok =
            updateReceipt(
                db,
                id,
                tesco.copy(
                    store = "TESCO Extra",
                    printedTotal = 449,
                    items = listOf(tesco.items[0]),
                    adjustments = emptyList(),
                ),
                deps,
            )
        assertTrue(ok)
        val r = listByDateRange(db, "2026-11-07", "2026-11-07").single()
        assertEquals("TESCO Extra", r.store)
        assertEquals(449L, r.computedTotal)
        assertEquals(1000L, r.createdAt)
        assertTrue(r.updatedAt > 1000L)
        assertEquals(listOf("Dates"), r.items.map { it.nameEn })
        assertTrue(r.adjustments.isEmpty())
        assertEquals(1, db.itemDao().count())
        assertEquals(0, db.adjustmentDao().count())
    }

    @Test
    fun updateReceiptReturnsFalseForAnUnknownIdAndWritesNothing() {
        assertFalse(updateReceipt(db, "nope", tesco))
        assertEquals(0, db.receiptDao().totalCount())
        assertEquals(0, db.itemDao().count())
    }

    @Test
    fun deleteReceiptSetsDeletedAtAndUpdatedAtButKeepsRowsItemsAndAdjustments() {
        val id = createReceiptWithItems(db, tesco, testDeps(1_000))
        assertNull(db.receiptDao().get(id)?.deletedAt)
        assertTrue(deleteReceipt(db, id, now = { 5_000L }))
        val row = db.receiptDao().get(id)!!
        assertEquals(id, row.id)
        assertEquals(5_000L, row.deletedAt)
        assertEquals(5_000L, row.updatedAt)
        assertEquals(1_000L, row.createdAt)
        assertEquals(1, db.receiptDao().totalCount())
        assertEquals(tesco.items.size, db.itemDao().count())
        assertEquals(tesco.adjustments.size, db.adjustmentDao().count())
    }

    @Test
    fun deleteReceiptReturnsFalseForUnknownOrAlreadyDeletedId() {
        assertFalse(deleteReceipt(db, "nope"))
        val id = createReceiptWithItems(db, tesco)
        assertTrue(deleteReceipt(db, id, now = { 5_000L }))
        assertFalse(deleteReceipt(db, id, now = { 9_000L }))
        assertEquals(5_000L, db.receiptDao().get(id)!!.deletedAt)
    }

    @Test
    fun deleteReceiptHidesDeletedFromListByDateRangeAndListItems() {
        val deps = testDeps()
        val ids = seedReceipts.map { createReceiptWithItems(db, it, deps) }
        val tescoId = ids[seedReceipts.indexOfFirst { it.store == "TESCO" }]
        deleteReceipt(db, tescoId)
        val listed = listByDateRange(db, "2026-11-01", "2026-11-30")
        assertEquals(seedReceipts.size - 1, listed.size)
        assertFalse(listed.map { it.id }.contains(tescoId))
        assertFalse(listItems(db).map { it.receiptId }.contains(tescoId))
        assertTrue(listItems(db, ItemFilters(stores = listOf("TESCO"))).isEmpty())
    }

    @Test
    fun deleteReceiptLeavesDeletedOutOfDailyLogTotals() {
        for (r in golden3Receipts) createReceiptWithItems(db, r)
        val extra = createReceiptWithItems(db, tesco.copy(printedTotal = 999))
        deleteReceipt(db, extra)
        assertEquals(
            golden("golden3"),
            log(listByDateRange(db, "2026-11-01", "2026-11-30"), grandTotal = false),
        )
    }

    @Test
    fun updateReceiptRefusesADeletedReceipt() {
        val id = createReceiptWithItems(db, tesco)
        deleteReceipt(db, id)
        assertFalse(updateReceipt(db, id, tesco.copy(store = "ALDI")))
        assertEquals("TESCO", db.receiptDao().get(id)!!.store)
    }

    @Test
    fun getReceiptReturnsReceiptWithOrderedItemsAndAdjustmentsOrNull() {
        val id = createReceiptWithItems(db, tesco)
        val r = getReceipt(db, id)!!
        assertEquals(id, r.id)
        assertEquals("TESCO", r.store)
        assertEquals(1366L, r.printedTotal)
        assertEquals(listOf(0, 1, 2), r.items.map { it.position })
        assertEquals(tesco.adjustments.size, r.adjustments.size)
        assertNull(getReceipt(db, "nope"))
        deleteReceipt(db, id)
        assertNull(getReceipt(db, id))
    }

    @Test
    fun listRecentListsNewestLiveReceiptsFirst() {
        seedAll()
        val recent = listRecent(db, 3)
        assertEquals(
            listOf("2026-11-13" to "Yettel Recharge", "2026-11-07" to "TESCO", "2026-11-06" to "Kashmiri Bazar"),
            recent.map { it.date to it.store },
        )
        deleteReceipt(db, recent[0].id)
        assertEquals("TESCO", listRecent(db, 1)[0].store)
    }

    @Test
    fun findDuplicatesMatchesSameStoreIgnoringCaseAndSpacingDateAndPrintedTotal() {
        val id = createReceiptWithItems(db, tesco)
        val probe = DuplicateProbe(" tesco ", tesco.date, tesco.printedTotal)
        assertEquals(listOf(id), findDuplicates(db, probe).map { it.id })
        assertTrue(findDuplicates(db, probe.copy(printedTotal = tesco.printedTotal + 1)).isEmpty())
        assertTrue(findDuplicates(db, probe.copy(date = "2026-01-01")).isEmpty())
        assertTrue(findDuplicates(db, probe.copy(store = "ALDI")).isEmpty())
    }

    @Test
    fun findDuplicatesIgnoresDeletedReceiptsAndTheReceiptBeingEdited() {
        val id = createReceiptWithItems(db, tesco)
        val probe = DuplicateProbe(tesco.store, tesco.date, tesco.printedTotal)
        assertTrue(findDuplicates(db, probe, excludeId = id).isEmpty())
        deleteReceipt(db, id)
        assertTrue(findDuplicates(db, probe).isEmpty())
    }

    @Test
    fun listItemsDefaultsToNewestFirstKeepingReceiptOrderWithinAReceipt() {
        seedAll()
        val rows = listItems(db)
        assertEquals(17, rows.size)
        assertEquals(
            listOf(
                "2026-11-07" to "Dates",
                "2026-11-07" to "Milka Alpine milk chocolate",
                "2026-11-07" to "Bio bag",
            ),
            rows.take(3).map { it.date to it.nameEn },
        )
        val last = rows.last()
        assertEquals("2026-11-02", last.date)
        assertEquals("ALDI", last.store)
        assertEquals("Toast bread", last.nameEn)
    }

    @Test
    fun listItemsFiltersByDateRangeStoreAndCategory() {
        seedAll()
        val rows =
            listItems(
                db,
                ItemFilters(
                    from = "2026-11-02",
                    to = "2026-11-06",
                    stores = listOf("SPAR", "SPAR (Interspar)"),
                    categories = listOf("Pantry"),
                ),
            )
        assertEquals(
            listOf("Chopped tomatoes", "Peeled tomatoes", "Sweet corn"),
            rows.map { it.nameEn }.sorted(),
        )
    }

    @Test
    fun listItemsSearchesEnglishAndOriginalNamesIgnoringCaseAndAccents() {
        seedAll()
        createReceiptWithItems(
            db,
            ReceiptInput(
                kind = ReceiptKind.SCANNED,
                store = "LIDL",
                date = "2026-11-21",
                printedTotal = 499,
                items =
                    listOf(
                        ItemInput(
                            nameEn = "Curd cheese",
                            nameOriginal = "TÚRÓ RÖGÖS",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            lineTotal = 499,
                            category = "Dairy & Eggs",
                        ),
                    ),
                adjustments = emptyList(),
            ),
        )
        assertEquals(listOf("Curd cheese"), listItems(db, ItemFilters(search = "turo")).map { it.nameEn })
        assertEquals(
            listOf("Milka Alpine milk chocolate", "Milk chocolate bar", "Chocolate donut"),
            listItems(db, ItemFilters(search = "CHOCOLATE")).map { it.nameEn },
        )
    }

    @Test
    fun listItemsFiltersOneProductByNormalizedKey() {
        seedAll()
        val rows = listItems(db, ItemFilters(normalizedKey = "sauce beans 420g"))
        assertEquals(
            listOf(Triple("2026-11-02", "ALDI", 239L), Triple("2026-11-02", "ALDI", 239L)),
            rows.map { Triple(it.date, it.store, it.lineTotal) },
        )
    }

    @Test
    fun listItemsSkipsDeletedReceiptsAndListsLiveStoresAZ() {
        seedAll()
        assertEquals(
            listOf("ALDI", "Kashmiri Bazar", "SPAR", "SPAR (Interspar)", "TESCO", "Yettel Recharge"),
            listStores(db),
        )
        val aldi = listByDateRange(db, "2026-11-02", "2026-11-02").first { it.store == "ALDI" }
        deleteReceipt(db, aldi.id)
        assertFalse(listStores(db).contains("ALDI"))
        assertTrue(listItems(db, ItemFilters(normalizedKey = "sauce beans 420g")).isEmpty())
    }

    @Test
    fun listItemsSortsByAmountAndByName() {
        seedAll()
        assertEquals(1398L, listItems(db, sort = ItemSort(by = ItemSortKey.AMOUNT)).first().lineTotal)
        assertEquals(
            listOf("Banana", "Bio bag"),
            listItems(db, sort = ItemSort(by = ItemSortKey.NAME)).take(2).map { it.nameEn },
        )
        assertEquals(19L, listItems(db, sort = ItemSort(by = ItemSortKey.AMOUNT, dir = "asc")).first().lineTotal)
    }

    @Test
    fun devSeedAddsSampleReceiptsOnceAndRemovesOnlyThem() {
        val real = createReceiptWithItems(db, tesco.copy(date = "2026-11-25"))
        assertEquals(6, seedSampleData(db))
        assertEquals(0, seedSampleData(db))
        assertEquals(6, countSampleReceipts(db))
        assertEquals(
            6,
            listByDateRange(db, "2026-11-01", "2026-11-30").count { it.note == SEED_NOTE },
        )
        assertEquals(6, clearSampleData(db))
        assertEquals(
            listOf(real),
            listByDateRange(db, "2026-11-01", "2026-11-30").map { it.id },
        )
    }

    @Test
    fun devSeedCountsOnlyLiveSampleReceiptsAndClearsDeletedOnesToo() {
        seedSampleData(db)
        val first = listByDateRange(db, "2026-11-01", "2026-11-30").first()
        deleteReceipt(db, first.id)
        assertEquals(5, countSampleReceipts(db))
        assertEquals(6, clearSampleData(db))
        assertEquals(0, db.receiptDao().totalCount())
    }
}
