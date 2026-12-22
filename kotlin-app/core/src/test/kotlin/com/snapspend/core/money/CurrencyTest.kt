package com.snapspend.core.money

import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.totals.DayHeadline
import com.snapspend.core.totals.dayHeadline
import com.snapspend.core.totals.dayTotalLines
import com.snapspend.core.totals.groupDays
import com.snapspend.core.totals.otherTotalsText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CurrencyTest {
    private fun baseReceipt(
        store: String,
        printedTotal: Long,
        currency: String? = null,
        kind: ReceiptKind = ReceiptKind.MANUAL,
        time: String? = null,
        items: List<LineItem> = emptyList(),
    ): ReceiptData =
        ReceiptData(
            kind = kind,
            store = store,
            date = "2026-12-11",
            time = time,
            printedTotal = printedTotal,
            items = items,
            adjustments = emptyList(),
            currency = currency,
        )

    @Test
    fun moneyInThreeCurrencies() {
        assertEquals(3894L, parseMoney("3 894", Currency.HUF))
        assertEquals(1250L, parseMoney("12.50", Currency.EUR))
        assertEquals(1250L, parseMoney("12,5", Currency.EUR))
        assertEquals(399L, parseMoney("€3.99", Currency.EUR))
        assertEquals(123456L, parseMoney("\$1,234.56", Currency.USD))
        assertNull(parseMoney("abc", Currency.USD))
        assertNull(parseMoney("99999999999999999", Currency.EUR), "more than the database takes")
        assertEquals("3,894.00 Ft", formatMoney(3894, Currency.HUF))
        assertEquals("12.50 EUR", formatMoney(1250, Currency.EUR))
        assertEquals("1,234.56 USD", formatMoney(123456, Currency.USD))
        assertEquals("1234.56", moneyInputText(123456, Currency.USD))
        assertEquals("3894", moneyInputText(3894, Currency.HUF))
        assertEquals(Currency.HUF, currencyOf(null))
        assertEquals(Currency.EUR, currencyOf("EUR"))
        assertEquals(Currency.HUF, currencyOf("GBP"))
    }

    @Test
    fun dailyLogWithOtherCurrencies() {
        val log =
            formatDailyLog(
                listOf(
                    baseReceipt("Tesco", 4741),
                    baseReceipt(
                        store = "EDEKA",
                        printedTotal = 339,
                        currency = "EUR",
                        kind = ReceiptKind.SCANNED,
                        time = "10:00",
                        items =
                            listOf(
                                LineItem(
                                    nameEn = "Milk",
                                    quantity = 1.0,
                                    unit = ItemUnit.PCS,
                                    lineTotal = 129,
                                ),
                                LineItem(
                                    nameEn = "Bread",
                                    quantity = 2.0,
                                    unit = ItemUnit.PCS,
                                    unitPrice = 105,
                                    lineTotal = 210,
                                ),
                            ),
                    ),
                ),
                DailyLogOptions(grandTotal = true),
            )
        assertEquals(
            listOf(
                "11/12/2026",
                "EDEKA => Milk 1.29 EUR + Bread 2Db\u00D71.05 EUR/Db 2.10 EUR = 3.39 EUR",
                "Tesco => 4,741 Ft",
                "TOTAL - 4,741 Ft",
                "TOTAL - 3.39 EUR",
                "",
                "GRAND TOTAL - 4,741 Ft",
                "GRAND TOTAL - 3.39 EUR",
            ).joinToString("\n"),
            log,
        )
    }

    @Test
    fun homeKeepsCurrenciesApart() {
        val day =
            groupDays(
                listOf(
                    baseReceipt("Shop", 1000),
                    baseReceipt("Shop", 1250, currency = "EUR"),
                    baseReceipt("Shop", 300, currency = "USD"),
                ),
            )[0]
        assertEquals(1000L, day.total)
        assertEquals("12.50 EUR, 3.00 USD", otherTotalsText(day.others))
        assertEquals(
            DayHeadline("1,000.00 Ft", "+ 12.50 EUR, 3.00 USD"),
            dayHeadline(day, 2000),
        )
        assertEquals(
            listOf("TOTAL - 1,000 Ft", "TOTAL - 12.50 EUR", "TOTAL - 3.00 USD"),
            dayTotalLines(day),
        )
    }

    @Test
    fun dayAbroadShowsItsOwnCurrencyFirst() {
        val day = groupDays(listOf(baseReceipt("Shop", 1250, currency = "EUR")))[0]
        assertEquals(DayHeadline("12.50 EUR", ""), dayHeadline(day, 5000))
        assertEquals(listOf("TOTAL - 12.50 EUR"), dayTotalLines(day))
    }
}
