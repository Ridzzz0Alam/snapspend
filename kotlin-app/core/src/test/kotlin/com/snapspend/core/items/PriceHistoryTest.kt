package com.snapspend.core.items

import com.snapspend.core.model.ItemUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PriceHistoryTest {
    private fun row(
        date: String = "2026-11-01",
        time: String? = null,
        store: String = "SPAR",
        quantity: Double = 1.0,
        unit: ItemUnit = ItemUnit.PCS,
        unitPrice: Long? = null,
        lineTotal: Long = 100,
    ): PricedRow = PricedRow(date, time, store, quantity, unit, unitPrice, lineTotal)

    @Test
    fun effectiveUnitPriceUsesPrintedPriceElseLineTotalPerQuantity() {
        assertEquals(285L, effectiveUnitPrice(row(unitPrice = 285, quantity = 2.0, lineTotal = 570)))
        assertEquals(33L, effectiveUnitPrice(row(quantity = 3.0, lineTotal = 100)))
        assertEquals(1059L, effectiveUnitPrice(row(quantity = 0.792, unit = ItemUnit.KG, lineTotal = 839)))
    }

    @Test
    fun sortsPointsOldestFirstAndFindsLastCheapestAverage() {
        val rows =
            listOf(
                row(date = "2026-11-10", store = "TESCO", unitPrice = 299, lineTotal = 299),
                row(date = "2026-11-02", store = "ALDI", unitPrice = 239, lineTotal = 239),
                row(date = "2026-11-20", time = "18:00", store = "SPAR", unitPrice = 259, lineTotal = 518, quantity = 2.0),
                row(date = "2026-11-20", time = "09:00", store = "LIDL", unitPrice = 239, lineTotal = 239),
            )
        val h = priceHistory(rows)!!
        assertEquals(ItemUnit.PCS, h.unit)
        assertEquals(
            listOf(
                Triple("2026-11-02", "ALDI", 239L),
                Triple("2026-11-10", "TESCO", 299L),
                Triple("2026-11-20", "LIDL", 239L),
                Triple("2026-11-20", "SPAR", 259L),
            ),
            h.points.map { Triple(it.date, it.store, it.price) },
        )
        assertEquals("SPAR", h.last.store)
        assertEquals(259L, h.last.price)
        assertEquals("2026-11-20", h.last.date)
        // Two stores tie at 239: the most recent one wins.
        assertEquals("LIDL", h.cheapest.store)
        assertEquals(239L, h.cheapest.price)
        assertEquals("2026-11-20", h.cheapest.date)
        assertEquals(259L, h.average) // (239 + 299 + 239 + 259) / 4 = 259
        assertEquals(4, h.timesBought)
        assertEquals(299L + 239L + 518L + 239L, h.totalSpent)
    }

    @Test
    fun usesUnitOfTheMostRecentPurchaseWhenUnitsAreMixed() {
        val h =
            priceHistory(
                listOf(
                    row(date = "2026-11-01", unit = ItemUnit.PCS, unitPrice = 500, lineTotal = 500),
                    row(date = "2026-11-05", unit = ItemUnit.KG, quantity = 0.5, unitPrice = 1200, lineTotal = 600),
                ),
            )!!
        assertEquals(ItemUnit.KG, h.unit)
        assertEquals(1, h.points.size)
        assertEquals(1, h.timesBought)
    }

    @Test
    fun ignoresReturnedItems() {
        val h =
            priceHistory(
                listOf(
                    row(lineTotal = 239, unitPrice = 239),
                    row(lineTotal = -239, unitPrice = 239),
                ),
            )!!
        assertEquals(1, h.points.size)
    }

    @Test
    fun returnsNullWhenThereIsNothingToShow() {
        assertNull(priceHistory(emptyList()))
        assertNull(priceHistory(listOf(row(lineTotal = -10))))
    }

    @Test
    fun sumLineTotalsAddsLineTotalsIncludingReturns() {
        assertEquals(
            300L,
            sumLineTotals(listOf(row(lineTotal = 100), row(lineTotal = 250), row(lineTotal = -50))),
        )
        assertEquals(0L, sumLineTotals(emptyList()))
    }
}
