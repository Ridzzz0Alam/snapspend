package com.snapspend.core

import com.snapspend.core.format.formatItemToken
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.totals.dailyTotals
import com.snapspend.core.totals.groupDays
import com.snapspend.core.totals.isSelectable
import com.snapspend.core.totals.monthAfter
import com.snapspend.core.totals.monthBefore
import com.snapspend.core.totals.parseDisplayDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cases found in the Phase 2 review, checked against the TypeScript (`node`) output. */
class ReviewPhase2Test {
    private fun kg(quantity: Double) =
        LineItem(nameEn = "Banana", quantity = quantity, unit = ItemUnit.KG, unitPrice = 1000, lineTotal = 793)

    @Test
    fun kgQuantityRoundsLikeJsToFixed() {
        // JS (0.7925).toFixed(3) is "0.792"; String.format("%.3f") would give "0.793".
        assertEquals("Banana 0.792Kg×1,000Ft/Kg 793Ft", formatItemToken(kg(0.7925)))
        assertEquals("Banana 1.294Kg×1,000Ft/Kg 793Ft", formatItemToken(kg(1.2945)))
        assertEquals("Banana 1.000Kg×1,000Ft/Kg 793Ft", formatItemToken(kg(1.0005)))
        assertEquals("Banana 0.063Kg×1,000Ft/Kg 793Ft", formatItemToken(kg(0.0625)))
        assertEquals("Banana 1.294Kg×1,000Ft/Kg 793Ft", formatItemToken(kg(1.294)))
    }

    @Test
    fun fractionalPieceQuantityPrintsLikeJsString() {
        val rope = LineItem(nameEn = "Rope", quantity = 1.5, unit = ItemUnit.PCS, unitPrice = 200, lineTotal = 300)
        assertEquals("Rope 1.5Db×200Ft/Db 300Ft", formatItemToken(rope))
        val tiny = rope.copy(quantity = 0.0005)
        assertTrue(formatItemToken(tiny).startsWith("Rope 0.0005Db"))
    }

    @Test
    fun malformedDatesNeverCrash() {
        assertEquals("2026-11", formatLogDate("2026-11"))
        assertEquals("", formatLogDate(""))
        val odd =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "X",
                date = "2026-12-5",
                printedTotal = 10,
                items = emptyList(),
                adjustments = emptyList(),
            )
        assertEquals(31, dailyTotals(listOf(odd), "2026-12").size)
    }

    @Test
    fun yearsBelow100AreRejectedLikeJs() {
        assertNull(parseDisplayDate("01/01/0026"))
        assertEquals("2026-01-01", parseDisplayDate("01/01/2026"))
    }

    @Test
    fun emptyLimitsMeanNoLimit() {
        assertTrue(isSelectable("2026-12-15", "", ""))
        assertEquals(false, monthAfter("2026-12", ""))
        assertEquals(false, monthBefore("2026-12", ""))
    }

    private data class Row(
        val id: String,
        val data: ReceiptData,
    )

    @Test
    fun groupDaysKeepsTheCallersRow() {
        fun row(
            id: String,
            date: String,
            time: String?,
        ) = Row(
            id,
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = id,
                date = date,
                time = time,
                printedTotal = 100,
                items = emptyList(),
                adjustments = emptyList(),
            ),
        )
        val days =
            groupDays(listOf(row("a", "2026-12-01", "10:00"), row("b", "2026-12-02", null), row("c", "2026-12-01", "09:00"))) { it.data }
        assertEquals(listOf("2026-12-02", "2026-12-01"), days.map { it.date })
        assertEquals(listOf("c", "a"), days[1].receipts.map { it.receipt.id })
        assertEquals(200L, days[1].total)
    }
}
