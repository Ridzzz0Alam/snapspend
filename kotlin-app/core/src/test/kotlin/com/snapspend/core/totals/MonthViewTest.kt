package com.snapspend.core.totals

import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MonthViewTest {
    private fun receipt(
        date: String,
        printedTotal: Long,
    ): ReceiptData =
        ReceiptData(
            kind = ReceiptKind.MANUAL,
            store = "X",
            date = date,
            printedTotal = printedTotal,
            items = emptyList(),
            adjustments = emptyList(),
        )

    private val receipts =
        listOf(
            receipt("2026-10-01", 7238),
            receipt("2026-10-02", 1227),
            receipt("2026-10-20", 5000),
            receipt("2026-11-01", 1000),
            receipt("2026-11-01", 500),
            receipt("2026-11-28", 3046),
        )

    @Test
    fun daysInMonthLengths() {
        assertEquals(30, daysInMonth("2026-11"))
        assertEquals(31, daysInMonth("2026-12"))
        assertEquals(28, daysInMonth("2026-02"))
        assertEquals(29, daysInMonth("2028-02"))
    }

    @Test
    fun dailyTotalsPerDayOfMonth() {
        val days = dailyTotals(receipts, "2026-11")
        assertEquals(30, days.size)
        assertEquals(1500L, days[0])
        assertEquals(3046L, days[27])
        assertEquals(4546L, days.sum())
    }

    @Test
    fun currentMonthStats() {
        val stats = monthStats(receipts, "2026-11", "2026-11-29")
        assertEquals(4546L, stats.total)
        assertEquals(29, stats.elapsedDays)
        assertEquals(Math.round(4546.0 / 29), stats.dailyAverage)
        assertEquals(BiggestDay("2026-11-28", 3046), stats.biggest)
        assertEquals(2, stats.activeDays)
        assertEquals(13465L, stats.previousSamePoint)
    }

    @Test
    fun pastAndEmptyMonths() {
        assertEquals(31, monthStats(receipts, "2026-10", "2026-11-29").elapsedDays)
        val empty = monthStats(receipts, "2026-09", "2026-11-29")
        assertNull(empty.biggest)
        assertEquals(0L, empty.total)
    }

    @Test
    fun futureMonthCountsNoDays() {
        assertEquals(0L, monthStats(receipts, "2026-12", "2026-11-29").dailyAverage)
    }

    @Test
    fun paceLabels() {
        assertEquals("+10%", paceLabel(110, 100))
        assertEquals("\u221210%", paceLabel(90, 100))
        assertEquals("same", paceLabel(100, 100))
        assertNull(paceLabel(100, 0))
    }
}
