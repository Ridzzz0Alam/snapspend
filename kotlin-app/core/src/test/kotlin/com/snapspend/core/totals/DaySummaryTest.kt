package com.snapspend.core.totals

import com.snapspend.core.money.Currency
import kotlin.test.Test
import kotlin.test.assertEquals

class DaySummaryTest {
    @Test
    fun `names of the same store are one line, the largest store first`() {
        val lines =
            mergeStores(
                listOf(
                    StoreTotal("TESCO", 300),
                    StoreTotal("Jójó Market", 900),
                    StoreTotal("TESCO-GLOBAL ZRT.", 1019),
                    StoreTotal("jójó market ", 100),
                ),
            )
        assertEquals(listOf(StoreTotal("TESCO-GLOBAL ZRT.", 1319), StoreTotal("Jójó Market", 1000)), lines)
    }

    @Test
    fun `stores that don't fit are added up`() {
        val stores = (1L..5L).map { StoreTotal("Shop $it", it * 100) }
        assertEquals(StoreLines(listOf(stores[4], stores[3], stores[2]), 2, 300), storeLines(stores, 3))
        assertEquals(4, storeLines(stores.take(4), 3).shown.size)
    }

    @Test
    fun `title`() {
        assertEquals("3,540 Ft spent today", spentTitle(3540, emptyList()))
        assertEquals("Nothing spent today", spentTitle(0, emptyList()))
        val euros = listOf(OtherTotal(Currency.EUR, 1250))
        assertEquals("${otherTotalsText(euros)} spent today", spentTitle(0, euros))
        assertEquals("500 Ft, ${otherTotalsText(euros)} spent on 23/12/2026", spentTitle(500, euros, "on 23/12/2026"))
    }
}
