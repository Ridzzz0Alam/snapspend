package com.snapspend.core.misc

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReleaseNotesTest {
    @Test
    fun `newest first, each listed once, with changes`() {
        val dates = RELEASE_NOTES.map { LocalDate.parse(it.date) }
        assertEquals(dates.sortedDescending(), dates)
        assertEquals(RELEASE_NOTES.size, RELEASE_NOTES.distinctBy { it.version to it.date }.size)
        assertTrue(RELEASE_NOTES.all { it.changes.isNotEmpty() })
    }

    @Test
    fun `texts follow the app's style`() {
        for (text in RELEASE_NOTES.flatMap { it.changes }) {
            assertTrue(text.endsWith("."), text)
            assertTrue(text.none { it in "\u2014\u00b7\u2192" }, text)
        }
    }
}
