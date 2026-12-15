package com.snapspend.core.totals

import kotlin.test.Test
import kotlin.test.assertEquals

class RangesTest {
    private val today = "2026-11-28"

    @Test
    fun thisWeekStartsOnMonday() {
        assertEquals(
            DateRange("2026-11-23", "2026-11-28"),
            presetRange(RangePreset.THIS_WEEK, today),
        )
        assertEquals(
            DateRange("2026-11-23", "2026-11-23"),
            presetRange(RangePreset.THIS_WEEK, "2026-11-23"),
        )
        assertEquals(
            DateRange("2026-11-23", "2026-11-29"),
            presetRange(RangePreset.THIS_WEEK, "2026-11-29"),
        )
    }

    @Test
    fun thisWeekStaysInsideTheMonth() {
        assertEquals(
            DateRange("2026-12-01", "2026-12-01"),
            presetRange(RangePreset.THIS_WEEK, "2026-12-01"),
        )
        assertEquals(
            DateRange("2026-12-01", "2026-12-02"),
            presetRange(RangePreset.THIS_WEEK, "2026-12-02"),
        )
        assertEquals(
            DateRange("2027-01-01", "2027-01-01"),
            presetRange(RangePreset.THIS_WEEK, "2027-01-01"),
        )
        assertEquals(
            DateRange("2026-12-07", "2026-12-08"),
            presetRange(RangePreset.THIS_WEEK, "2026-12-08"),
        )
    }

    @Test
    fun thisMonth() {
        assertEquals(
            DateRange("2026-11-01", "2026-11-28"),
            presetRange(RangePreset.THIS_MONTH, today),
        )
    }

    @Test
    fun lastMonth() {
        assertEquals(
            DateRange("2026-10-01", "2026-10-31"),
            presetRange(RangePreset.LAST_MONTH, today),
        )
        assertEquals(
            DateRange("2026-12-01", "2026-12-31"),
            presetRange(RangePreset.LAST_MONTH, "2027-01-15"),
        )
        assertEquals(
            DateRange("2028-02-01", "2028-02-29"),
            presetRange(RangePreset.LAST_MONTH, "2028-03-10"),
        )
    }

    @Test
    fun todayPreset() {
        assertEquals(DateRange(today, today), presetRange(RangePreset.TODAY, today))
    }

    @Test
    fun presetsInDisplayOrder() {
        assertEquals(
            listOf(
                RangePreset.TODAY,
                RangePreset.THIS_WEEK,
                RangePreset.THIS_MONTH,
                RangePreset.LAST_MONTH,
            ),
            RANGE_PRESETS.map { it.key },
        )
    }

    @Test
    fun addDaysCrossesBoundaries() {
        assertEquals("2026-12-01", addDays("2026-11-30", 1))
        assertEquals("2026-12-31", addDays("2027-01-01", -1))
        assertEquals("2028-02-29", addDays("2028-02-28", 1))
    }

    @Test
    fun normalizeRangeSwapsBackwards() {
        assertEquals(
            DateRange("2026-11-10", "2026-11-20"),
            normalizeRange(DateRange("2026-11-20", "2026-11-10")),
        )
        val ok = DateRange("2026-11-10", "2026-11-20")
        assertEquals(ok, normalizeRange(ok))
    }

    @Test
    fun defaultGrandTotalForMultipleDays() {
        assertEquals(true, defaultGrandTotal(DateRange("2026-11-23", "2026-11-28")))
        assertEquals(false, defaultGrandTotal(DateRange(today, today)))
    }

    @Test
    fun formatRange() {
        assertEquals(
            "23/11/2026 \u2013 28/11/2026",
            formatRange(DateRange("2026-11-23", "2026-11-28")),
        )
        assertEquals("28/11/2026", formatRange(DateRange(today, today)))
    }
}
