package com.snapspend.core.totals

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TotalsTest {
    private fun item(lineTotal: Long): LineItem = LineItem(nameEn = "x", quantity = 1.0, unit = ItemUnit.PCS, lineTotal = lineTotal)

    private val tesco =
        ReceiptData(
            kind = ReceiptKind.SCANNED,
            store = "TESCO",
            date = "2026-11-07",
            printedTotal = 1366,
            items = listOf(item(449), item(1398), item(19)),
            adjustments =
                listOf(
                    Adjustment(AdjustmentType.DISCOUNT, "Clubcard discount", 100),
                    Adjustment(AdjustmentType.DISCOUNT, "Clubcard discount", 400),
                ),
        )

    @Test
    fun computedTotalSubtractsDiscounts() {
        assertEquals(1366L, computedTotal(tesco.items, tesco.adjustments))
    }

    @Test
    fun computedTotalAddsChargesAndIgnoresPoints() {
        val adjustments =
            listOf(
                Adjustment(AdjustmentType.CHARGE, "Service charge 10%", 150),
                Adjustment(AdjustmentType.POINTS, "Repont", 300),
            )
        assertEquals(1650L, computedTotal(listOf(item(1500)), adjustments))
    }

    @Test
    fun computedTotalEmpty() {
        assertEquals(0L, computedTotal(emptyList(), emptyList()))
    }

    @Test
    fun pointsTotalSumsOnlyPoints() {
        val adjustments =
            listOf(
                Adjustment(AdjustmentType.POINTS, "Repont", 200),
                Adjustment(AdjustmentType.DISCOUNT, "d", 50),
                Adjustment(AdjustmentType.POINTS, "Repont", 100),
            )
        assertEquals(300L, pointsTotal(adjustments))
    }

    @Test
    fun receiptTotalUsesComputedForScanned() {
        assertEquals(1366L, receiptTotal(tesco.copy(printedTotal = 9999)))
    }

    @Test
    fun receiptTotalUsesPrintedForManualKinds() {
        val base =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "X",
                date = "2026-11-06",
                printedTotal = 0,
                items = emptyList(),
                adjustments = emptyList(),
            )
        assertEquals(6490L, receiptTotal(base.copy(kind = ReceiptKind.TOTAL_ONLY, printedTotal = 6490)))
        assertEquals(3000L, receiptTotal(base.copy(kind = ReceiptKind.MANUAL, printedTotal = 3000)))
    }

    @Test
    fun dayTotalsGroupsAscending() {
        fun manual(
            date: String,
            total: Long,
        ): ReceiptData =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "X",
                date = date,
                printedTotal = total,
                items = emptyList(),
                adjustments = emptyList(),
            )
        val totals =
            dayTotals(
                listOf(
                    manual("2026-11-13", 3000),
                    tesco,
                    manual("2026-11-07", 34),
                ),
            )
        assertEquals(
            listOf("2026-11-07" to 1400L, "2026-11-13" to 3000L),
            totals.entries.map { it.key to it.value },
        )
    }

    @Test
    fun sanityCheckEqual() {
        assertEquals(SanityCheck(1366, 1366, 0, true), sanityCheck(tesco))
    }

    @Test
    fun sanityCheckDifference() {
        assertEquals(SanityCheck(1366, 1400, 34, false), sanityCheck(tesco.copy(printedTotal = 1400)))
    }

    @Test
    fun sanityCheckAcceptsPointsRedemption() {
        val receipt =
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "X",
                date = "2026-11-01",
                printedTotal = 1500,
                items = listOf(item(2000)),
                adjustments = listOf(Adjustment(AdjustmentType.POINTS, "Repont", 500)),
            )
        val check = sanityCheck(receipt)
        assertEquals(SanityCheck(2000, 1500, -500, true), check)
        assertTrue(check.ok)
        assertFalse(sanityCheck(tesco.copy(printedTotal = 1)).ok)
    }
}
