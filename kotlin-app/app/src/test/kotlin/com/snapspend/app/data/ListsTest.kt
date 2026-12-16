package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.items.NON_SHOP_CATEGORIES
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.receipt.StoreAlias
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ListsTest {
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun receipt(over: ReceiptInput? = null): ReceiptInput =
        over
            ?: ReceiptInput(
                kind = ReceiptKind.SCANNED,
                store = "TESCO",
                date = "2026-11-20",
                printedTotal = 500,
                items =
                    listOf(
                        ItemInput(
                            nameEn = "Bread",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            lineTotal = 300,
                            category = "Bakery",
                        ),
                        ItemInput(
                            nameEn = "Milk",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            lineTotal = 200,
                            category = "Dairy & Eggs",
                        ),
                    ),
                adjustments = emptyList(),
            )

    @Test
    fun startsWithTheSpecDefaultsInOrderOnceNonShopOnesAreAdded() {
        assertEquals(
            DEFAULT_CATEGORIES.filter { it !in NON_SHOP_CATEGORIES },
            listCategories(db),
        )
        assertEquals(NON_SHOP_CATEGORIES.size, addNewDefaultCategories(db))
        assertEquals(DEFAULT_CATEGORIES, listCategories(db))
    }

    @Test
    fun addsNonShopCategoriesOnlyOnceBeforeOtherAsASyncedEdit() {
        deleteCategory(db, "Bakery")
        addCategory(db, "electronics")
        val before = getSyncNumber(db, SyncStateKey.CATEGORIES_UPDATED_AT)
        assertEquals(NON_SHOP_CATEGORIES.size - 1, addNewDefaultCategories(db))
        val list = listCategories(db)
        assertEquals("Other", list.last())
        assertFalse(list.contains("Bakery"))
        assertEquals(listOf("electronics"), list.filter { it.lowercase() == "electronics" })
        assertTrue(getSyncNumber(db, SyncStateKey.CATEGORIES_UPDATED_AT) > before)
        deleteCategory(db, "Rent & Bills")
        assertEquals(0, addNewDefaultCategories(db))
        assertFalse(listCategories(db).contains("Rent & Bills"))
    }

    @Test
    fun addsANewCategoryJustBeforeOtherWithWhitespaceCleaned() {
        assertEquals("Pet food", addCategory(db, "  Pet   food "))
        assertEquals(listOf("Pet food", "Other"), listCategories(db).takeLast(2))
    }

    @Test
    fun movesCategoriesUpAndDownAndStopsAtTheEnds() {
        assertTrue(moveCategory(db, "Bakery", -1))
        assertEquals(listOf("Bakery", "Dairy & Eggs"), listCategories(db).take(2))
        assertFalse(moveCategory(db, "Bakery", -1))
        assertFalse(moveCategory(db, "Other", 1))
        assertFalse(moveCategory(db, "Nope", 1))
    }

    @Test
    fun renameUpdatesListItemsAndReceiptCategoriesAndBumpsUpdatedAt() {
        val deps = testDeps(1_000)
        val id = createReceiptWithItems(db, receipt(), deps)
        val manual =
            createReceiptWithItems(
                db,
                receipt().copy(
                    kind = ReceiptKind.MANUAL,
                    items = emptyList(),
                    category = "Bakery",
                    store = "Pék",
                ),
                deps,
            )
        val other =
            createReceiptWithItems(
                db,
                receipt().copy(
                    items =
                        listOf(
                            ItemInput(
                                nameEn = "Soap",
                                quantity = 1.0,
                                unit = ItemUnit.PCS,
                                lineTotal = 500,
                                category = "Household & Cleaning",
                            ),
                        ),
                ),
                deps,
            )
        assertEquals(2, renameCategory(db, "Bakery", "Bread & Pastry", now = { 5_000L }))
        assertEquals("Bread & Pastry", listCategories(db)[1])
        assertFalse(listCategories(db).contains("Bakery"))
        assertEquals(
            listOf("Bread & Pastry", "Dairy & Eggs"),
            getReceipt(db, id)!!.items.map { it.category },
        )
        assertEquals(5_000L, getReceipt(db, id)!!.updatedAt)
        assertEquals("Bread & Pastry", getReceipt(db, manual)!!.category)
        assertTrue(getReceipt(db, other)!!.updatedAt < 5_000L)
    }

    @Test
    fun aCaseOnlyRenameKeepsTheDataAndChangesNothingElse() {
        createReceiptWithItems(db, receipt(), testDeps())
        assertEquals(0, renameCategory(db, "Pantry", "PANTRY"))
        assertEquals("PANTRY", listCategories(db)[4])
    }

    @Test
    fun deleteMovesItsItemsAndReceiptsToOther() {
        val id = createReceiptWithItems(db, receipt(), testDeps())
        assertEquals(1, deleteCategory(db, "Bakery", now = { 7_000L }))
        assertFalse(listCategories(db).contains("Bakery"))
        assertEquals("Other", listCategories(db).last())
        assertEquals("Other", getReceipt(db, id)!!.items[0].category)
        assertEquals(7_000L, getReceipt(db, id)!!.updatedAt)
    }

    @Test
    fun otherCannotBeRenamedOrDeleted() {
        assertFailsWith<Exception> { renameCategory(db, "Other", "Misc") }
        assertFailsWith<Exception> { deleteCategory(db, "Other") }
        assertTrue(listCategories(db).contains("Other"))
    }

    @Test
    fun usageCountsLiveReceiptsAndTheirItemsOnly() {
        val deps = testDeps()
        createReceiptWithItems(db, receipt(), deps)
        val gone = createReceiptWithItems(db, receipt(), deps)
        createReceiptWithItems(
            db,
            receipt().copy(kind = ReceiptKind.MANUAL, items = emptyList(), category = "Bakery"),
            deps,
        )
        deleteReceipt(db, gone)
        assertEquals(2 to 1, categoryUsage(db, "Bakery"))
        assertEquals(0 to 0, categoryUsage(db, "Frozen"))
    }

    @Test
    fun storeAliasesStartWithTheDefaultIntersparAlias() {
        assertEquals(listOf(StoreAlias("INTERSPAR", "SPAR (Interspar)")), listStoreAliases(db))
    }

    @Test
    fun addsEditsAndDeletesAliasesSortedAZ() {
        saveStoreAlias(db, StoreAlias(" TESCO  GLOBAL ", "TESCO"))
        saveStoreAlias(db, StoreAlias("aldi magyarország", "ALDI"))
        assertEquals(
            listOf("aldi magyarország", "INTERSPAR", "TESCO GLOBAL"),
            listStoreAliases(db).map { it.raw },
        )
        saveStoreAlias(
            db,
            StoreAlias("ALDI MAGYARORSZÁG", "Aldi"),
            previousRaw = "aldi magyarország",
        )
        assertEquals(StoreAlias("ALDI MAGYARORSZÁG", "Aldi"), listStoreAliases(db)[0])
        assertEquals(3, listStoreAliases(db).size)
        deleteStoreAlias(db, "INTERSPAR")
        assertEquals(
            listOf("ALDI MAGYARORSZÁG", "TESCO GLOBAL"),
            listStoreAliases(db).map { it.raw },
        )
    }

    @Test
    fun renamesSavedReceiptsThatStillUseThePrintedNameLiveOnesOnly() {
        val deps = testDeps(1_000)
        val a = createReceiptWithItems(db, receipt().copy(store = "Tesco  Global"), deps)
        val b = createReceiptWithItems(db, receipt().copy(store = "TESCO GLOBAL"), deps)
        val gone = createReceiptWithItems(db, receipt().copy(store = "TESCO GLOBAL"), deps)
        val keep = createReceiptWithItems(db, receipt().copy(store = "TESCO EXPRESS"), deps)
        deleteReceipt(db, gone)
        assertEquals(2, countReceiptsWithStore(db, "tesco global"))
        assertEquals(
            2,
            applyAliasToReceipts(db, StoreAlias("TESCO GLOBAL", "TESCO"), now = { 9_000L }),
        )
        assertEquals("TESCO", getReceipt(db, a)!!.store)
        assertEquals(9_000L, getReceipt(db, b)!!.updatedAt)
        assertEquals("TESCO EXPRESS", getReceipt(db, keep)!!.store)
        assertEquals(0, countReceiptsWithStore(db, "TESCO GLOBAL"))
    }

    @Test
    fun photoRetentionFindsReceiptsWithPhotosBeforeCutoffAndClearsPaths() {
        val deps = testDeps(1_000)
        val old =
            createReceiptWithItems(
                db,
                receipt().copy(date = "2026-01-10", imagePaths = listOf("file:///r/a/page-1.jpg")),
                deps,
            )
        val oldGone =
            createReceiptWithItems(
                db,
                receipt().copy(date = "2025-12-01", imagePaths = listOf("file:///r/b/page-1.jpg")),
                deps,
            )
        createReceiptWithItems(db, receipt().copy(date = "2026-01-05"), deps)
        createReceiptWithItems(
            db,
            receipt().copy(date = "2026-05-28", imagePaths = listOf("file:///r/c/page-1.jpg")),
            deps,
        )
        deleteReceipt(db, oldGone, now = { 2_000L })
        val found = listReceiptsWithImagesBefore(db, "2026-05-28")
        assertEquals(listOf(old, oldGone).sorted(), found.map { it.id }.sorted())
        val parsed =
            Json.parseToJsonElement(found.first { it.id == old }.imagePaths) as kotlinx.serialization.json.JsonArray
        assertEquals(listOf(JsonPrimitive("file:///r/a/page-1.jpg")), parsed.toList())
        val before = getReceipt(db, old)!!
        clearImagePaths(db, listOf(old, oldGone))
        val after = getReceipt(db, old)!!
        assertNull(after.imagePaths)
        assertEquals(before.updatedAt, after.updatedAt)
        assertEquals(2, after.items.size)
        assertTrue(listReceiptsWithImagesBefore(db, "2026-05-28").isEmpty())
    }
}
