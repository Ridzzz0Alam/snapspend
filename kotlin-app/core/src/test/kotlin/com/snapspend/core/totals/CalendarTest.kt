package com.snapspend.core.totals

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalendarTest {
    @Test
    fun daysInMonthWithLeapYears() {
        assertEquals(28, daysInMonth("2026-02"))
        assertEquals(29, daysInMonth("2028-02"))
        assertEquals(31, daysInMonth("2026-12"))
        assertEquals(30, daysInMonth("2026-11"))
    }

    @Test
    fun addMonthsCrossesYears() {
        assertEquals("2027-01", addMonths("2026-12", 1))
        assertEquals("2025-12", addMonths("2026-01", -1))
        assertEquals("2024-12", addMonths("2026-05", -17))
        assertEquals("2026-05", addMonths("2026-05", 0))
    }

    @Test
    fun decemberGrid() {
        val grid = monthGrid("2026-12")
        assertEquals(6, grid.size)
        assertTrue(grid.all { it.size == 7 })
        assertEquals(CalendarCell("2026-11-30", 30, false), grid[0][0])
        assertEquals(CalendarCell("2026-12-01", 1, true), grid[0][1])
        val inMonth = grid.flatten().filter { it.inMonth }
        assertEquals(31, inMonth.size)
        assertEquals("2026-12-31", inMonth[30].iso)
        assertEquals(CalendarCell("2027-01-10", 10, false), grid[5][6])
    }

    @Test
    fun monthStartingOnMondayHasNoLeadingDays() {
        assertEquals(CalendarCell("2026-06-01", 1, true), monthGrid("2026-06")[0][0])
    }

    @Test
    fun monthTitles() {
        assertEquals("December 2026", monthTitle("2026-12"))
        assertEquals("January 2027", monthTitle("2027-01"))
    }

    @Test
    fun limits() {
        assertTrue(isSelectable("2026-12-01", null, "2026-12-01"))
        assertFalse(isSelectable("2026-12-02", null, "2026-12-01"))
        assertFalse(isSelectable("2026-11-30", "2026-12-01", null))
        assertTrue(isSelectable("2020-01-01"))
        assertTrue(monthAfter("2027-01", "2026-12-01"))
        assertFalse(monthAfter("2026-12", "2026-12-01"))
        assertTrue(monthBefore("2026-11", "2026-12-01"))
        assertFalse(monthBefore("2026-12", "2026-12-31"))
    }

    @Test
    fun clockAndMinuteChoices() {
        assertEquals("23:30", formatClock(23, 30))
        assertEquals("07:05", formatClock(7, 5))
        assertEquals(12, minuteChoices(30).size)
        assertEquals(
            listOf(0, 5, 10, 15, 17, 20, 25, 30, 35, 40, 45, 50, 55),
            minuteChoices(17),
        )
    }

    @Test
    fun twelveHourClock() {
        assertEquals("3:05 PM", formatClock12(15, 5))
        assertEquals("12:30 AM", formatClock12(0, 30))
        assertEquals("12:00 PM", formatClock12(12, 0))
        assertEquals("9:45 AM", formatClock12(9, 45))
        for (hour in 0 until 24) {
            val converted = to12Hour(hour)
            assertTrue(converted.hour12 in 1..12)
            assertEquals(hour, from12Hour(converted.hour12, converted.pm))
        }
        assertEquals(ClockTime(7, 5), parseClock("07:05"))
        assertEquals(ClockTime(7, 5), parseClock("7.05"))
        assertNull(parseClock(""))
        assertNull(parseClock("24:00"))
    }
}
