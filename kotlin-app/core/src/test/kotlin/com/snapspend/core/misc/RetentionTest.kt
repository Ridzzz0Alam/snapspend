package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RetentionTest {
    @Test
    fun cutoffIsNullForNever() {
        assertNull(retentionCutoff(Retention.NEVER, "2026-11-28"))
    }

    @Test
    fun cutoffGoesBackCalendarMonths() {
        assertEquals("2026-05-28", retentionCutoff(Retention.SIX_MONTHS, "2026-11-28"))
        assertEquals("2025-11-28", retentionCutoff(Retention.ONE_YEAR, "2026-11-28"))
        assertEquals("2026-08-28", retentionCutoff(Retention.THREE_MONTHS, "2026-11-28"))
        assertEquals("2026-10-28", retentionCutoff(Retention.ONE_MONTH, "2026-11-28"))
        assertEquals("2025-12-15", retentionCutoff(Retention.ONE_MONTH, "2026-01-15"))
        assertEquals("2026-02-28", retentionCutoff(Retention.ONE_MONTH, "2026-03-31"))
        assertEquals("2026-02-28", retentionCutoff(Retention.THREE_MONTHS, "2026-05-31"))
    }

    @Test
    fun cutoffCrossesTheYearBoundary() {
        assertEquals("2025-09-15", retentionCutoff(Retention.SIX_MONTHS, "2026-03-15"))
        assertEquals("2025-07-01", retentionCutoff(Retention.SIX_MONTHS, "2026-01-01"))
    }

    @Test
    fun cutoffClampsToTheEndOfShorterMonthsIncludingLeapYears() {
        assertEquals("2026-02-28", retentionCutoff(Retention.SIX_MONTHS, "2026-08-31"))
        assertEquals("2028-02-29", retentionCutoff(Retention.SIX_MONTHS, "2028-08-31"))
        assertEquals("2027-02-28", retentionCutoff(Retention.ONE_YEAR, "2028-02-29"))
        assertEquals("2026-06-30", retentionCutoff(Retention.SIX_MONTHS, "2026-12-31"))
    }

    @Test
    fun parseRetentionAcceptsStoredValuesAndFallsBackToNever() {
        assertEquals(Retention.SIX_MONTHS, parseRetention("6m"))
        assertEquals(Retention.ONE_YEAR, parseRetention("1y"))
        assertEquals(Retention.ONE_MONTH, parseRetention("1m"))
        assertEquals(Retention.THREE_MONTHS, parseRetention("3m"))
        assertEquals(Retention.NEVER, parseRetention(null))
        assertEquals(Retention.NEVER, parseRetention("2m"))
    }

    @Test
    fun isStricterIsTrueOnlyWhenTheNewSettingKeepsPhotosForLessTime() {
        assertTrue(isStricter(Retention.NEVER, Retention.ONE_YEAR))
        assertTrue(isStricter(Retention.ONE_YEAR, Retention.SIX_MONTHS))
        assertFalse(isStricter(Retention.SIX_MONTHS, Retention.ONE_YEAR))
        assertFalse(isStricter(Retention.ONE_YEAR, Retention.NEVER))
        assertFalse(isStricter(Retention.SIX_MONTHS, Retention.SIX_MONTHS))
    }

    @Test
    fun formatBytesShowsKbBelowOneMbAndMbWithOneDecimalAbove() {
        assertEquals("0 KB", formatBytes(0.0))
        assertEquals("150 KB", formatBytes((150 * 1024).toDouble()))
        assertEquals("1.4 MB", formatBytes(1.45 * 1024 * 1024))
    }
}
