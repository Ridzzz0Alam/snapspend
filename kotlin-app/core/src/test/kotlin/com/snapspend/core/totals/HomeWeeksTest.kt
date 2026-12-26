package com.snapspend.core.totals

import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeWeeksTest {
    private fun expense(
        date: String,
        total: Long,
        currency: String = "HUF",
    ) = ReceiptData(
        kind = ReceiptKind.MANUAL,
        store = "Shop",
        date = date,
        printedTotal = total,
        currency = currency,
        items = emptyList(),
        adjustments = emptyList(),
    )

    private fun weeks(vararg expenses: ReceiptData) = groupWeeks(groupDays(expenses.toList()))

    @Test
    fun groupsTheDaysFromMondayToSundayNewestFirst() {
        val weeks = weeks(expense("2026-12-20", 100), expense("2026-12-21", 400), expense("2026-12-23", 1000), expense("2026-12-14", 50))
        assertEquals(listOf("2026-12-21", "2026-12-14"), weeks.map { it.start })
        assertEquals(listOf(1400L, 150L), weeks.map { it.total })
        assertEquals(listOf("2026-12-23", "2026-12-21"), weeks[0].days.map { it.date })
        assertEquals("21 to 27 Dec", weekRange(weeks[0]))
    }

    @Test
    fun cutsAWeekAtTheMonth() {
        // 1 December 2026 is a Tuesday, 1 November 2026 a Sunday.
        val december = weeks(expense("2026-12-01", 10), expense("2026-12-31", 10))
        assertEquals(listOf("28 to 31 Dec", "1 to 6 Dec"), december.map { weekRange(it) })
        assertEquals("1 Nov", weekRange(weeks(expense("2026-11-01", 10)).single()))
    }

    @Test
    fun barsAreASharePerDayOfTheBiggestDay() {
        val bars = weeks(expense("2026-12-21", 500), expense("2026-12-23", 1000)).single().bars
        assertEquals(listOf(0.5f, 0f, 1f, 0f, 0f, 0f, 0f), bars.map { it.height })
        assertEquals(listOf("2026-12-21", "2026-12-23"), bars.filter { it.spent }.map { it.date })
        // A day with only euros was spent on, but has no height next to forints.
        val euros = weeks(expense("2026-12-22", 1250, "EUR")).single()
        assertEquals(0f, euros.bars[1].height)
        assertEquals(true, euros.bars[1].spent)
    }

    @Test
    fun totalsKeepCurrenciesApart() {
        assertEquals(DayHeadline("1,000.00 Ft", ""), weekHeadline(weeks(expense("2026-12-22", 1000)).single()))
        val both = weeks(expense("2026-12-22", 1000), expense("2026-12-23", 1250, "EUR"), expense("2026-12-24", 250, "EUR")).single()
        val euros = otherTotalsText(both.others)
        assertEquals(1500L, both.others.single().total)
        assertEquals(DayHeadline("1,000.00 Ft", "+ $euros"), weekHeadline(both))
        val abroad = weeks(expense("2026-12-23", 1500, "EUR")).single()
        assertEquals(DayHeadline(euros, ""), weekHeadline(abroad))
    }

    @Test
    fun namesWeeksAndDaysNearToday() {
        val weeks = weeks(expense("2026-12-22", 1), expense("2026-12-15", 1), expense("2026-12-08", 1))
        assertEquals(listOf("This week", "Last week", null), weeks.map { weekName(it, "2026-12-26") })
        assertEquals("This week", weekName(weeks[0], "2026-12-27"))
        assertEquals("Last week", weekName(weeks[0], "2026-12-28"))
        assertEquals("Today", dayName("2026-12-26", "2026-12-26"))
        assertEquals("Yesterday", dayName("2026-12-31", "2027-01-01"))
        assertEquals("Wednesday", dayName("2026-12-23", "2026-12-26"))
    }

    @Test
    fun showsAStoreWithTwoNamesOnce() {
        assertEquals(listOf("TESCO", "Bakery"), distinctStores(listOf("TESCO", "TESCO-GLOBAL ZRT.", "Bakery", "bakery ")))
    }
}
