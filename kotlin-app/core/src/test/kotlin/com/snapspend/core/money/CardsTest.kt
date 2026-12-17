package com.snapspend.core.money

import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.totals.totalsByCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardsTest {
    @Test
    fun theVirtualNumberBecomesTheRealCard() {
        assertEquals("8061", realCard("3588"))
        assertEquals("8061", realCard("8061"))
        assertEquals("5202", realCard("5202"))
        assertNull(realCard(null))
    }

    @Test
    fun bothNumbersCountAsOneCardInInsights() {
        fun paid(
            card: String?,
            total: Long,
        ) = ReceiptData(
            kind = ReceiptKind.MANUAL,
            store = "Aldi",
            date = "2026-12-01",
            printedTotal = total,
            items = emptyList(),
            adjustments = emptyList(),
            cardLast4 = card,
        )
        val cards = totalsByCard(listOf(paid("3588", 1000), paid("8061", 500), paid(null, 200)))
        assertEquals(listOf("8061" to 1500L, null to 200L), cards.map { it.card to it.total })
    }
}
