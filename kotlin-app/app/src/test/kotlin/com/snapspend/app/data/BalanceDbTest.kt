package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.model.ReceiptKind
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class BalanceDbTest {
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun at(
        day: Int,
        hour: Int,
    ): Long =
        ZonedDateTime
            .of(2026, 12, day, hour, 0, 0, 0, ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun expense(
        date: String,
        total: Long,
        time: String? = "10:00",
    ): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.MANUAL,
            store = "Shop",
            date = date,
            time = time,
            printedTotal = total,
            cardLast4 = null,
            paymentMethod = null,
            note = null,
            category = "Other",
            items = emptyList(),
            adjustments = emptyList(),
        )

    @Test
    fun isNullUntilSetThenFollowsExpensesAndMoneyAdded() {
        val deps = testDeps(at(1, 12))
        assertNull(getBalance(db))
        addBalanceEntry(db, BalanceKind.SET, 78_000, at = at(1, 12), deps = deps)
        createReceiptWithItems(db, expense("2026-12-01", 958, "09:00"), deps)
        val later = createReceiptWithItems(db, expense("2026-12-02", 1_158), deps)
        addBalanceEntry(
            db,
            BalanceKind.ADD,
            20_000,
            note = "Transfer",
            at = at(3, 9),
            deps = deps,
        )
        val summary = getBalance(db)!!
        assertEquals(78_000L - 1_158L + 20_000L, summary.balance)
        assertEquals(1_158L, summary.spent)
        deleteReceipt(db, later)
        assertEquals(98_000L, getBalance(db)!!.balance)
    }

    @Test
    fun aNewerSetReplacesTheOlderOneAndDeletingItBringsTheOlderBack() {
        val deps = testDeps(at(1, 12))
        addBalanceEntry(db, BalanceKind.SET, 50_000, at = at(1, 12), deps = deps)
        val newer = addBalanceEntry(db, BalanceKind.SET, 60_000, at = at(5, 12), deps = deps)
        assertEquals(60_000L, getBalance(db)!!.balance)
        deleteBalanceEntry(db, newer, now = deps.now)
        assertEquals(50_000L, getBalance(db)!!.balance)
    }
}
