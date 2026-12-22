package com.snapspend.core.totals

import com.snapspend.core.format.formatReceiptLine
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeDaysTest {
    private val tesco =
        ReceiptData(
            kind = ReceiptKind.SCANNED,
            store = "TESCO",
            date = "2026-10-01",
            time = "18:10",
            printedTotal = 968,
            items =
                listOf(
                    LineItem("Chips", quantity = 1.0, unit = ItemUnit.PCS, unitPrice = 368, lineTotal = 368),
                    LineItem(
                        "Salted Peanuts",
                        quantity = 1.0,
                        unit = ItemUnit.PCS,
                        unitPrice = 600,
                        lineTotal = 600,
                    ),
                ),
            adjustments = emptyList(),
            createdAt = 1,
        )
    private val bazaar =
        ReceiptData(
            kind = ReceiptKind.MANUAL,
            store = "Kashmir Bazaar",
            date = "2026-10-01",
            time = "12:00",
            printedTotal = 6270,
            items = emptyList(),
            adjustments = emptyList(),
            createdAt = 2,
        )
    private val yettel =
        ReceiptData(
            kind = ReceiptKind.MANUAL,
            store = "Yettel Recharge",
            date = "2026-10-13",
            printedTotal = 3000,
            items = emptyList(),
            adjustments = emptyList(),
            createdAt = 3,
        )

    @Test
    fun calendarShowsWhatEachDayCost() {
        val coffee = yettel.copy(store = "Cafe", printedTotal = 1250, currency = "EUR")
        val abroad = coffee.copy(date = "2026-10-14")
        val amounts = calendarAmounts(groupDays(listOf(tesco, bazaar, yettel, coffee, abroad)))
        assertEquals(
            mapOf(
                "2026-10-01" to CalendarAmount("7,238 Ft", "7,238 Ft"),
                "2026-10-13" to CalendarAmount("3,000 Ft +", "3,000 Ft and 12.50 EUR"),
                "2026-10-14" to CalendarAmount("12.50 EUR", "12.50 EUR"),
            ),
            amounts,
        )
    }

    @Test
    fun aDayWithoutExpensesHasNoCalendarAmount() {
        val empty = HomeDay<Nothing>("2026-10-02", 0, false, emptyList(), emptyList(), emptyList(), "")
        assertEquals(emptyMap(), calendarAmounts(listOf(empty)))
    }

    @Test
    fun groupsNewestDayFirstWithTotals() {
        val days = groupDays(listOf(tesco, yettel, bazaar))
        assertEquals(
            listOf("2026-10-13" to 3000L, "2026-10-01" to 7238L),
            days.map { it.date to it.total },
        )
    }

    @Test
    fun ordersInsideDayAndKeepsLogLineFormat() {
        val oct1 = groupDays(listOf(tesco, bazaar))[0]
        assertEquals(
            listOf("Kashmir Bazaar", "TESCO"),
            oct1.receipts.map { it.receipt.store },
        )
        val line = oct1.receipts[1]
        assertEquals("Chips 368Ft + Salted Peanuts 600Ft", line.body)
        assertEquals(formatReceiptLine(tesco), "${line.receipt.store} => ${line.body} = 968 Ft")
        assertEquals("", oct1.receipts[0].body)
        assertEquals(listOf("Kashmir Bazaar", "TESCO"), oct1.stores)
        assertEquals(
            "01/10/2026\nKashmir Bazaar => 6,270 Ft\nTESCO => Chips 368Ft + Salted Peanuts 600Ft = 968 Ft\nTOTAL - 7,238 Ft",
            oct1.logText,
        )
    }

    @Test
    fun emptyInput() {
        assertEquals(emptyList(), groupDays(emptyList()))
    }

    @Test
    fun shiftMonthAcrossYears() {
        assertEquals("2025-12", shiftMonth("2026-01", -1))
        assertEquals("2027-01", shiftMonth("2026-12", 1))
        assertEquals("2026-11", shiftMonth("2026-11", 0))
    }

    @Test
    fun weekdayNames() {
        assertEquals("Sun", weekdayShort("2026-11-29"))
        assertEquals("Thu", weekdayShort("2026-10-01"))
    }

    @Test
    fun shareOfMonthRounds() {
        assertEquals("44% of month", shareOfMonth(3046, 6885))
        assertEquals("100% of month", shareOfMonth(6885, 6885))
        assertEquals("<1% of month", shareOfMonth(10, 100000))
        assertEquals("", shareOfMonth(0, 0))
    }

    @Test
    fun latestEntriesAreNewestFirstAlsoInsideADay() {
        fun row(
            store: String,
            date: String,
            time: String?,
            createdAt: Long,
        ) = ReceiptData(
            kind = ReceiptKind.MANUAL,
            store = store,
            date = date,
            time = time,
            printedTotal = 100,
            items = emptyList(),
            adjustments = emptyList(),
            createdAt = createdAt,
        )
        val days =
            groupDays(
                listOf(
                    row("old day", "2026-12-16", "20:00", 1),
                    row("morning", "2026-12-17", "08:00", 2),
                    row("evening", "2026-12-17", "19:00", 3),
                    row("no time, first", "2026-12-17", null, 4),
                    row("no time, second", "2026-12-17", null, 5),
                ),
            )
        assertEquals(
            listOf("evening", "morning", "no time, second", "no time, first", "old day"),
            latestEntries(days) { it }.map { it.second.receipt.store },
        )
    }

    @Test
    fun topCategoriesNeverShowsOtherTwice() {
        val rows = listOf("Bakery", "Other", "Pantry", "Frozen", "Drinks").mapIndexed { i, l -> LabelTotal(l, 500L - i * 100) }
        assertEquals(
            listOf(LabelTotal("Bakery", 500), LabelTotal("Other", 400), LabelTotal("Pantry", 300), LabelTotal("2 more", 300)),
            topCategories(rows),
        )
        assertEquals(rows.take(4), topCategories(rows.take(4)))
    }
}
