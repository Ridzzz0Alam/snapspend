package com.snapspend.core.totals

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatesTest {
    @Test
    fun readDisplayDate() {
        assertEquals("2026-11-27", parseDisplayDate("27/11/2026"))
        assertEquals("2026-03-02", parseDisplayDate(" 2/3/2026 "))
    }

    @Test
    fun acceptsDotsDashesAndIso() {
        assertEquals("2026-11-27", parseDisplayDate("27.11.2026"))
        assertEquals("2026-11-27", parseDisplayDate("27-11-2026"))
        assertEquals("2026-11-27", parseDisplayDate("2026-11-27"))
        assertEquals("2026-11-27", parseDisplayDate("2026.11.27."))
    }

    @Test
    fun rejectsImpossibleDates() {
        assertNull(parseDisplayDate("31/02/2026"))
        assertNull(parseDisplayDate("27/13/2026"))
        assertNull(parseDisplayDate("27/11"))
        assertNull(parseDisplayDate(""))
        assertNull(parseDisplayDate("yesterday"))
    }

    @Test
    fun parseTimeReadsFormatsAndBlank() {
        assertEquals(ParsedTime(true, "18:42"), parseTime("18:42"))
        assertEquals(ParsedTime(true, "08:05"), parseTime("8:05"))
        assertEquals(ParsedTime(true, "18:42"), parseTime("18.42"))
        assertEquals(ParsedTime(true, null), parseTime("  "))
    }

    @Test
    fun rejectsBadTimes() {
        assertFalse(parseTime("24:00").ok)
        assertFalse(parseTime("12:60").ok)
        assertFalse(parseTime("noon").ok)
    }

    @Test
    fun isoFromDateUsesTheCalendarDate() {
        assertEquals("2026-11-28", isoFromDate(LocalDate.of(2026, 11, 28)))
        assertEquals("2026-01-05", isoFromDate(LocalDate.of(2026, 1, 5)))
    }

    @Test
    fun dateFromIsoRoundTrips() {
        assertEquals(LocalDate.of(2020, 10, 30), dateFromIso("2020-10-30"))
        for (iso in listOf("2024-02-29", "2026-01-01", "2026-12-31")) {
            assertEquals(iso, isoFromDate(dateFromIso(iso)))
        }
    }

    @Test
    fun passEnds() {
        assertEquals("2027-01-08", passEndFor("2026-12-09"))
        assertEquals("2026-02-27", passEndFor("2026-01-31"))
        assertEquals("2026-12-31", passEndFor("2026-12-01"))
        assertTrue(passEndFor("2026-12-09") < "2027-01-09")
    }
}
