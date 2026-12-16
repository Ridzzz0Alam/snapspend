package com.snapspend.app

import com.snapspend.app.data.CurrencyFilter
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.data.seedSampleData
import com.snapspend.app.data.toReceiptData
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.totals.groupDays
import com.snapspend.core.totals.sumTotals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class Phase6DataTest {
    @Test
    fun dailyLogFromRoomMatchesTheGoldenLog() {
        val db = createTestDb()
        seedSampleData(db)
        val rows = listByDateRange(db, "2026-11-01", "2026-11-30", currencies = CurrencyFilter.ALL)
        val text = formatDailyLog(rows.map { it.toReceiptData() }, DailyLogOptions(grandTotal = true))
        val expected =
            """
            |02/11/2026
            |ALDI => Sauce beans 420g 239Ft + Sauce beans 420g 239Ft + Toast bread 500g 369Ft = 847 Ft
            |SPAR (Interspar) => Corn snack 100g 2Db×155Ft/Db 310Ft + Peeled tomatoes 400g 259Ft + Banana 1.294Kg×449Ft/Kg 581Ft + Metal scourers 3pcs 299Ft + Red onion 1kg 2Db×277Ft/Db 554Ft + Milk chocolate bar 100g 2Db×459Ft/Db 918Ft + UHT milk 2.8% 1L 2Db×285Ft/Db 570Ft + Natural yogurt 3% 175g 85Ft + Chocolate donut 2Db×159Ft/Db 318Ft = 3,894 Ft
            |TOTAL - 4,741 Ft
            |
            |06/11/2026
            |SPAR => Sweet corn 285g 299Ft + Chopped tomatoes 2Db×295Ft/Db 590Ft = 889 Ft
            |Kashmiri Bazar => 6,490 Ft
            |TOTAL - 7,379 Ft
            |
            |07/11/2026
            |TESCO => Dates 200g 449Ft + Milka Alpine milk chocolate 90g 2Db×699Ft/Db 1,398Ft + Bio bag 19Ft − Clubcard discount 100Ft − Clubcard discount 400Ft = 1,366 Ft
            |TOTAL - 1,366 Ft
            |
            |13/11/2026
            |Yettel Recharge => 3,000 Ft
            |TOTAL - 3,000 Ft
            |
            |GRAND TOTAL - 16,486 Ft
            """.trimMargin()
        assertEquals(expected, text)
    }

    @Test
    fun homeDaysAndTotalsMatchTheOldApp() {
        val db = createTestDb()
        seedSampleData(db)
        val rows = listByDateRange(db, "2026-11-01", "2026-11-30", currencies = CurrencyFilter.ALL)
        val days = groupDays(rows) { it.toReceiptData() }
        assertEquals(listOf("2026-11-13", "2026-11-07", "2026-11-06", "2026-11-02"), days.map { it.date })
        assertEquals(listOf(3000L, 1366L, 7379L, 4741L), days.map { it.total })
        assertEquals(16_486L, sumTotals(rows.map { it.toReceiptData() }))
        assertEquals(listOf("ALDI", "SPAR (Interspar)"), days.last().stores)
        assertEquals(
            "Yettel Recharge",
            days
                .first()
                .receipts
                .first()
                .receipt.store,
        )
    }
}
