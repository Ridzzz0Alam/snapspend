package com.snapspend.core.items

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest {
    @Test
    fun foldForSearchLowercasesStripsAccentsAndCollapsesSpaces() {
        assertEquals("turo rogos", foldForSearch("  TÚRÓ   RÖGÖS "))
        assertEquals("gyurus fank", foldForSearch("GYŰRŰS FÁNK"))
    }

    @Test
    fun matchesSearchFoldsQueryWordsAgainstEveryField() {
        val fields = listOf("Chocolate donut", "GYŰRŰS FÁNK CSOKI")
        val cases =
            listOf(
                "" to true,
                "   " to true,
                "donut" to true,
                "DONUT" to true,
                "fank" to true,
                "fánk csoki" to true,
                "choc fank" to true,
                "donut milk" to false,
                "bread" to false,
            )
        for ((query, expected) in cases) {
            assertEquals(expected, matchesSearch(fields, query), "query=$query")
        }
    }

    @Test
    fun matchesSearchIgnoresNullFields() {
        assertEquals(true, matchesSearch(listOf("Banana", null, null), "banana"))
    }
}
