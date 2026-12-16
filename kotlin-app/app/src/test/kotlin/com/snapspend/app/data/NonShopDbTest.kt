package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.items.PASS_CATEGORY
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.receipt.ExpenseMode
import com.snapspend.core.receipt.draftFromStored
import com.snapspend.core.receipt.draftMode
import com.snapspend.core.receipt.validateDraft
import com.snapspend.core.sync.receiptDocProblem
import com.snapspend.core.totals.sumTotals
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NonShopDbTest {
    private lateinit var db: SnapSpendDatabase

    @Before
    fun setUp() {
        db = createTestDb()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun transferInput(): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.TRANSFER,
            store = "Mum",
            date = "2026-12-05",
            time = "10:00",
            printedTotal = 51_500,
            transferFee = 1_500,
            receivedAmount = 2_500_050,
            receivedCurrency = "BDT",
            items = emptyList(),
            adjustments = emptyList(),
        )

    private fun shop(): ReceiptInput =
        ReceiptInput(
            kind = ReceiptKind.MANUAL,
            store = "Pepco",
            date = "2026-12-05",
            time = "12:00",
            printedTotal = 4_990,
            category = "Clothes & Shoes",
            items = emptyList(),
            adjustments = emptyList(),
        )

    @Test
    fun keepsTransfersOutOfSpendingListsAndTheDailyLog() {
        val deps = testDeps(1_000)
        createReceiptWithItems(db, transferInput(), deps)
        createReceiptWithItems(db, shop(), deps)
        val spending = listByDateRange(db, "2026-12-01", "2026-12-31")
        assertEquals(listOf("Pepco"), spending.map { it.store })
        assertEquals(4_990L, sumTotals(spending.map { it.toReceiptData() }))
        assertEquals(
            "05/12/2026\nPepco => 4,990 Ft\nTOTAL - 4,990 Ft",
            formatDailyLog(spending.map { it.toReceiptData() }, DailyLogOptions(grandTotal = false)),
        )
        assertEquals(
            listOf("Mum"),
            listByDateRange(db, "2026-12-01", "2026-12-31", transfers = TransferFilter.ONLY)
                .map { it.store },
        )
        assertEquals(
            2,
            listByDateRange(db, "2026-12-01", "2026-12-31", transfers = TransferFilter.INCLUDE).size,
        )
        assertEquals(listOf("Pepco"), listStores(db))
    }

    @Test
    fun aTransferLowersTheMainBalanceBySentPlusFee() {
        val at =
            ZonedDateTime
                .of(2026, 12, 1, 8, 0, 0, 0, ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        val deps = testDeps(at)
        addBalanceEntry(db, BalanceKind.SET, 200_000, at = at, deps = deps)
        createReceiptWithItems(db, transferInput(), deps)
        createReceiptWithItems(db, shop(), deps)
        val summary = getBalance(db)!!
        assertEquals(200_000L - 51_500L - 4_990L, summary.balance)
        assertEquals(56_490L, summary.spent)
    }

    @Test
    fun roundTripsATransferAndAPassThroughTheFormAndThroughSyncDocuments() {
        val deps = testDeps(1_000)
        val tId = createReceiptWithItems(db, transferInput(), deps)
        val pId =
            createReceiptWithItems(
                db,
                shop().copy(
                    store = "DKV pass",
                    validFrom = "2026-12-01",
                    validUntil = "2026-12-31",
                    category = PASS_CATEGORY,
                ),
                deps,
            )
        var n = 0
        val key = { "k${++n}" }
        val d = draftFromStored(getReceipt(db, tId)!!.toReceiptData(), key)
        assertEquals("50000", d.printedTotal)
        assertEquals("1500", d.fee)
        assertEquals("25,000.50", d.receivedAmount)
        assertEquals("BDT", d.receivedCurrency)
        val again = validateDraft(d)
        assertTrue(again.ok, "${again.errors}")
        val input = again.input
        assertNotNull(input)
        assertEquals(51_500L, input.printedTotal)
        assertEquals(1_500L, input.transferFee)
        assertEquals(2_500_050L, input.receivedAmount)

        val p = draftFromStored(getReceipt(db, pId)!!.toReceiptData(), key)
        assertEquals(true, p.pass)
        assertEquals("01/12/2026", p.validFrom)
        assertEquals("31/12/2026", p.validUntil)
        assertEquals(ExpenseMode.PASS, draftMode(p))

        val docs = receiptDocs(db)
        for (doc in docs) assertNull(receiptDocProblem(doc))

        val db2 = createTestDb()
        try {
            db2.inTx {
                for (doc in docs) applyReceiptDoc(db2, doc)
            }
            val t = getReceipt(db2, tId)!!
            assertEquals("transfer", t.kind)
            assertEquals(1_500L, t.transferFee)
            assertEquals(2_500_050L, t.receivedAmount)
            assertEquals("BDT", t.receivedCurrency)
            val pass = getReceipt(db2, pId)!!
            assertEquals("2026-12-01", pass.validFrom)
            assertEquals("2026-12-31", pass.validUntil)
        } finally {
            db2.close()
        }
    }

    @Test
    fun stillAcceptsDocumentsFromBeforeNonShop() {
        createReceiptWithItems(db, shop(), testDeps(1_000))
        val doc =
            receiptDocs(db)[0].copy(
                transferFee = null,
                receivedAmount = null,
                receivedCurrency = null,
                validFrom = null,
                validUntil = null,
            )
        assertNull(receiptDocProblem(doc))
    }
}
