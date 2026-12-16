package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.app.toInput
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.receipt.StoreAlias
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SyncDbTest {
    private lateinit var a: SnapSpendDatabase
    private lateinit var b: SnapSpendDatabase
    private lateinit var server: TestSyncServer
    private lateinit var clockA: RepoDeps
    private lateinit var clockB: RepoDeps

    @Before
    fun setUp() {
        server = TestSyncServer()
        a = createTestDb()
        b = createTestDb()
        clockA = testDeps(1_000_000)
        clockB = testDeps(2_000_000)
    }

    @After
    fun tearDown() {
        a.close()
        b.close()
    }

    private fun syncA(): kotlinx.coroutines.Job? = null

    private suspend fun sync(
        db: SnapSpendDatabase,
        clock: RepoDeps,
    ): SyncResult = runSync(db, { server.send(it) }, clock.now)

    private fun everything(db: SnapSpendDatabase): List<StoredReceipt> = listByDateRange(db, "0000-01-01", "9999-12-31")

    private fun log(db: SnapSpendDatabase): String = formatDailyLog(everything(db).map { it.toReceiptData() }, DailyLogOptions(true))

    private fun seedA(): List<String> = seedReceipts.map { createReceiptWithItems(a, it, clockA) }

    @Test
    fun copiesReceiptsFromAToBWithIdenticalDailyLog() =
        runBlocking {
            seedA()
            val first = sync(a, clockA)
            assertTrue(first.pushed >= seedReceipts.size)
            val pulled = sync(b, clockB)
            assertEquals(seedReceipts.size, pulled.applied)
            assertEquals(log(a), log(b))
            assertEquals(everything(a), everything(b))
        }

    @Test
    fun settlesFurtherSyncsPushAndApplyNothing() =
        runBlocking {
            seedA()
            sync(a, clockA)
            sync(b, clockB)
            sync(a, clockA)
            val again = listOf(sync(a, clockA), sync(b, clockB), sync(a, clockA))
            for (r in again) {
                assertEquals(0, r.pushed)
                assertEquals(0, r.applied)
            }
        }

    @Test
    fun anEditOnEitherPhoneReachesTheOtherAndTheNewerEditWins() =
        runBlocking {
            val id = seedA()[0]
            sync(a, clockA)
            sync(b, clockB)
            val r = getReceipt(b, id)!!
            updateReceipt(b, id, r.toInput().copy(store = "EDITED ON B"), clockB)
            sync(b, clockB)
            sync(a, clockA)
            assertEquals("EDITED ON B", getReceipt(a, id)!!.store)
            val ra = getReceipt(a, id)!!
            updateReceipt(a, id, ra.toInput().copy(store = "LATER ON A"), clockA)
            sync(a, clockA)
            sync(b, clockB)
            assertEquals("LATER ON A", getReceipt(a, id)!!.store)
            assertEquals("LATER ON A", getReceipt(b, id)!!.store)
        }

    @Test
    fun simultaneousEditsTheLaterClockWinsAndBothPhonesAgree() =
        runBlocking {
            val id = seedA()[0]
            sync(a, clockA)
            sync(b, clockB)
            val ra = getReceipt(a, id)!!
            val rb = getReceipt(b, id)!!
            updateReceipt(a, id, ra.toInput().copy(store = "A"), clockA)
            updateReceipt(b, id, rb.toInput().copy(store = "B"), clockB)
            sync(a, clockA)
            sync(b, clockB)
            sync(a, clockA)
            assertEquals("B", getReceipt(a, id)!!.store)
            assertEquals("B", getReceipt(b, id)!!.store)
        }

    @Test
    fun deletesTravel() =
        runBlocking {
            val id = seedA()[0]
            sync(a, clockA)
            sync(b, clockB)
            deleteReceipt(b, id, now = clockB.now)
            sync(b, clockB)
            sync(a, clockA)
            assertNull(getReceipt(a, id))
            assertEquals(log(a), log(b))
        }

    @Test
    fun syncsTheCategoryListAndKeepsTheRemoteTime() =
        runBlocking {
            addCategory(a, "Pets")
            sync(a, clockA)
            sync(b, clockB)
            assertEquals(listCategories(a), listCategories(b))
            assertEquals(
                getSyncNumber(a, SyncStateKey.CATEGORIES_UPDATED_AT),
                getSyncNumber(b, SyncStateKey.CATEGORIES_UPDATED_AT),
            )
            val again = sync(b, clockB)
            assertEquals(0, again.pushed)
        }

    @Test
    fun syncsStoreAliases() =
        runBlocking {
            saveStoreAlias(a, StoreAlias("TESCO EXTRA", "TESCO"))
            sync(a, clockA)
            sync(b, clockB)
            assertEquals(listStoreAliases(a), listStoreAliases(b))
        }

    @Test
    fun keepsPhotosOnThePhoneThatTookThem() =
        runBlocking {
            val id = seedA()[0]
            val entity = a.receiptDao().get(id)!!
            a.receiptDao().update(entity.copy(imagePaths = "[\"file:///a/page-1.jpg\"]"))
            sync(a, clockA)
            sync(b, clockB)
            assertNull(getReceipt(b, id)!!.imagePaths)
            val r = getReceipt(b, id)!!
            updateReceipt(b, id, r.toInput().copy(note = "from B"), clockB)
            sync(b, clockB)
            sync(a, clockA)
            assertEquals("from B", getReceipt(a, id)!!.note)
            assertEquals("[\"file:///a/page-1.jpg\"]", getReceipt(a, id)!!.imagePaths)
        }

    @Test
    fun aFailedSyncLosesNothingAndTheChangeIsPushedNextTime() =
        runBlocking {
            val id = seedA()[0]
            sync(a, clockA)
            val r = getReceipt(a, id)!!
            updateReceipt(a, id, r.toInput().copy(store = "OFFLINE EDIT"), clockA)
            assertFailsWith<RuntimeException> {
                runSync(a, { throw RuntimeException("network down") }, clockA.now)
            }
            sync(a, clockA)
            sync(b, clockB)
            assertEquals("OFFLINE EDIT", getReceipt(b, id)!!.store)
        }

    @Test
    fun pushesAndPullsBigChangeSetsInSeveralRequests() =
        runBlocking {
            val base = seedReceipts[0]
            for (i in 0 until 230) createReceiptWithItems(a, base, clockA)
            val pushed = sync(a, clockA)
            assertTrue(pushed.requests > 1)
            val pulled = sync(b, clockB)
            assertEquals(230, pulled.applied)
            assertTrue(pulled.requests > 1)
            assertEquals(230, everything(b).size)
        }

    @Test
    fun receiptsImportedFromABackupArePushedEvenThoughTheirTimestampsAreOld() =
        runBlocking {
            val backupPhone = createTestDb()
            val backup =
                try {
                    val old = testDeps(10)
                    for (r in seedReceipts) createReceiptWithItems(backupPhone, r, old)
                    buildBackup(backupPhone)
                } finally {
                    backupPhone.close()
                }
            sync(a, clockA)
            clockA.now()
            assertEquals(seedReceipts.size, mergeBackup(a, backup).added)
            sync(a, clockA)
            sync(b, clockB)
            assertEquals(seedReceipts.size, everything(b).size)
            assertEquals(0, mergeBackup(a, backup).added)
            val again = sync(a, clockA)
            assertTrue(again.requests >= 1)
        }

    @Test
    fun aBackupImportedWhileASyncIsInFlightIsStillPushed() =
        runBlocking {
            val backupPhone = createTestDb()
            val backup =
                try {
                    val old = testDeps(10)
                    for (r in seedReceipts) createReceiptWithItems(backupPhone, r, old)
                    buildBackup(backupPhone)
                } finally {
                    backupPhone.close()
                }
            sync(a, clockA)
            val importDuringRequest: SendSync = { req ->
                mergeBackup(a, backup)
                server.send(req)
            }
            runSync(a, importDuringRequest, clockA.now)
            assertEquals(0L, getSyncNumber(a, SyncStateKey.PUSH_MARK))
            sync(a, clockA)
            sync(b, clockB)
            assertEquals(seedReceipts.size, everything(b).size)
        }

    @Test
    fun addsCategoriesThatPulledReceiptsUseButTheLocalListLacks() =
        runBlocking {
            val id = seedA()[0]
            val r = getReceipt(a, id)!!
            updateReceipt(
                a,
                id,
                r.toInput().copy(
                    items = r.toInput().items.map { it.copy(category = "Brand New") },
                ),
                clockA,
            )
            sync(a, clockA)
            sync(b, clockB)
            assertTrue(listCategories(b).contains("Brand New"))
        }

    @Test
    fun mainBalanceEntriesSyncAndTheirDeleteTravels() =
        runBlocking {
            val id = addBalanceEntry(a, BalanceKind.SET, 78_000, at = 5_000_000, deps = clockA)
            addBalanceEntry(
                a,
                BalanceKind.ADD,
                150_000,
                note = "Salary",
                at = 6_000_000,
                deps = clockA,
            )
            sync(a, clockA)
            sync(b, clockB)
            assertEquals(
                listOf(Triple("add", 150_000L, "Salary"), Triple("set", 78_000L, null)),
                listBalanceEntries(b).map { Triple(it.kind, it.amount, it.note) },
            )
            deleteBalanceEntry(b, id, now = clockB.now)
            sync(b, clockB)
            sync(a, clockA)
            assertEquals(listOf("add"), listBalanceEntries(a).map { it.kind })
            assertEquals(0, sync(a, clockA).applied)
        }

    @Test
    fun aBackupCarriesBalanceEntriesDeletedOnesIncluded() =
        runBlocking {
            addBalanceEntry(a, BalanceKind.SET, 1_000, deps = clockA)
            val gone = addBalanceEntry(a, BalanceKind.ADD, 500, deps = clockA)
            deleteBalanceEntry(a, gone, now = clockA.now)
            val backup = buildBackup(a)
            assertEquals(2, backup.balance?.size)
            mergeBackup(b, backup)
            assertEquals(listOf(1_000L), listBalanceEntries(b).map { it.amount })
        }
}
