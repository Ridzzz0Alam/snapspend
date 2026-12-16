package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.StoreAliasEntity
import com.snapspend.app.testDeps
import com.snapspend.app.toInput
import com.snapspend.core.backup.Backup
import com.snapspend.core.backup.ParseBackupResult
import com.snapspend.core.backup.parseBackup
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.receipt.StoreAlias
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class BackupDbTest {
    private lateinit var a: SnapSpendDatabase
    private lateinit var b: SnapSpendDatabase

    private val backupJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        }

    @Before
    fun setUp() {
        a = createTestDb()
        b = createTestDb()
    }

    @After
    fun tearDown() {
        a.close()
        b.close()
    }

    private fun everything(db: SnapSpendDatabase): List<StoredReceipt> = listByDateRange(db, "0000-01-01", "9999-12-31")

    private fun json(
        db: SnapSpendDatabase,
        now: Long = 9_000_000L,
    ): String = backupJson.encodeToString(Backup.serializer(), buildBackup(db, now))

    private fun seedA(): List<String> {
        val deps = testDeps()
        return seedReceipts.map { createReceiptWithItems(a, it, deps) }
    }

    private fun parsed(text: String): Backup =
        when (val result = parseBackup(text)) {
            is ParseBackupResult.Ok -> result.backup
            is ParseBackupResult.Error -> error(result.error)
        }

    @Test
    fun restoresEveryReceiptItemAndAdjustmentExactly() {
        seedA()
        a.storeAliasDao().upsert(StoreAliasEntity("TESCO EXTRA", "TESCO"))
        val result = mergeBackup(b, parsed(json(a)))
        assertEquals(MergeResult(6, 0, 0), result)
        assertEquals(everything(a), everything(b))
        assertEquals(
            formatDailyLog(everything(a).map { it.toReceiptData() }, DailyLogOptions(true)),
            formatDailyLog(everything(b).map { it.toReceiptData() }, DailyLogOptions(true)),
        )
        assertEquals(listStoreAliases(b), listStoreAliases(a))
        assertEquals(listCategories(b), listCategories(a))
    }

    @Test
    fun importingTheSameBackupTwiceChangesNothing() {
        seedA()
        val backup = parsed(json(a))
        mergeBackup(b, backup)
        assertEquals(MergeResult(0, 0, 6), mergeBackup(b, backup))
        assertEquals(6, everything(b).size)
    }

    @Test
    fun aNewerCopyInTheBackupReplacesTheLocalOneAndAnOlderOneIsIgnored() {
        val ids = seedA()
        val id = ids[0]
        mergeBackup(b, parsed(json(a)))
        val original = getReceipt(a, id)!!
        updateReceipt(
            a,
            id,
            original.toInput().copy(imagePaths = null, store = "ALDI Debrecen"),
            RepoDeps(now = { 5_000_000L }),
        )
        val newer = parsed(json(a))
        assertEquals(MergeResult(0, 1, 5), mergeBackup(b, newer))
        assertEquals("ALDI Debrecen", getReceipt(b, id)!!.store)
        updateReceipt(
            b,
            id,
            getReceipt(b, id)!!.toInput().copy(imagePaths = null, store = "ALDI (b)"),
            RepoDeps(now = { 7_000_000L }),
        )
        assertEquals(0, mergeBackup(b, newer).updated)
        assertEquals("ALDI (b)", getReceipt(b, id)!!.store)
    }

    @Test
    fun aDeleteTravelsWithTheBackupSoftDeletedRowsAreIncluded() {
        val ids = seedA()
        mergeBackup(b, parsed(json(a)))
        deleteReceipt(a, ids[0], now = { 6_000_000L })
        val after = parsed(json(a))
        assertEquals(1, mergeBackup(b, after).updated)
        assertNull(getReceipt(b, ids[0]))
        assertEquals(6_000_000L, b.receiptDao().get(ids[0])?.deletedAt)
    }

    @Test
    fun keepsLocalReceiptsTheBackupDoesNotKnowAbout() {
        seedA()
        val local = createReceiptWithItems(b, seedReceipts[0].copy(store = "Only on b"))
        mergeBackup(b, parsed(json(a)))
        assertEquals("Only on b", getReceipt(b, local)!!.store)
        assertEquals(7, everything(b).size)
    }

    @Test
    fun doesNotOverwriteALocalStoreAlias() {
        saveStoreAlias(b, StoreAlias("INTERSPAR", "Interspar (mine)"))
        a.storeAliasDao().upsert(StoreAliasEntity("TESCO EXTRA", "TESCO"))
        mergeBackup(b, parsed(json(a)))
        assertEquals(
            listOf(
                StoreAlias("INTERSPAR", "Interspar (mine)"),
                StoreAlias("TESCO EXTRA", "TESCO"),
            ),
            listStoreAliases(b),
        )
    }

    @Test
    fun addsCategoriesMissingHereBeforeOtherAndKeepsTheLocalOrder() {
        addCategory(a, "Pets")
        moveCategory(b, "Bakery", -1)
        mergeBackup(b, parsed(json(a)))
        val list = listCategories(b)
        assertEquals(listOf("Bakery", "Dairy & Eggs"), list.take(2))
        assertEquals(listOf("Pets", "Other"), list.takeLast(2))
    }

    @Test
    fun addsCategoriesThatImportedItemsUseEvenIfTheListLacksThem() {
        seedA()
        val data = buildBackup(a, 1)
        val modified =
            data.copy(
                categories = null,
                receipts =
                    data.receipts.mapIndexed { index, doc ->
                        if (index == 0) {
                            doc.copy(
                                items =
                                    doc.items.mapIndexed { itemIndex, item ->
                                        if (itemIndex == 0) item.copy(category = "Baby") else item
                                    },
                            )
                        } else {
                            doc
                        }
                    },
            )
        val merge = parsed(backupJson.encodeToString(Backup.serializer(), modified))
        mergeBackup(b, merge)
        assertTrue(listCategories(b).contains("Baby"))
    }

    @Test
    fun recordsWhenItWasMadeAndKeepsAllReceipts() {
        seedA()
        val backup = buildBackup(a, 123)
        assertEquals(123L, backup.exportedAt)
        assertEquals(6, backup.receipts.size)
        assertNotNull(backup.categories)
    }
}
