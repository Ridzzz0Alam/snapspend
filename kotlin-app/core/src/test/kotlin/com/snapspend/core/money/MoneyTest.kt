package com.snapspend.core.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoneyTest {
    @Test
    fun formatAmount() {
        val cases =
            listOf(
                0L to "0",
                19L to "19",
                847L to "847",
                999L to "999",
                1000L to "1,000",
                3894L to "3,894",
                10076L to "10,076",
                1234567L to "1,234,567",
                -1250L to "-1,250",
            )
        for ((value, expected) in cases) assertEquals(expected, formatAmount(value))
    }

    @Test
    fun formatAmountReceivesWholeForints() {
        assertEquals("581", formatAmount(581))
    }

    @Test
    fun formatFt() {
        val cases =
            listOf(
                0L to "0.00 Ft",
                19L to "19.00 Ft",
                847L to "847.00 Ft",
                1000L to "1,000.00 Ft",
                3894L to "3,894.00 Ft",
                10076L to "10,076.00 Ft",
                1234567L to "1,234,567.00 Ft",
                -1250L to "-1,250.00 Ft",
                581L to "581.00 Ft",
            )
        for ((value, expected) in cases) assertEquals(expected, formatFt(value))
    }

    @Test
    fun formatFtRoundTripsThroughParseHuf() {
        for (value in listOf(0L, 19L, 847L, 3894L, 1234567L, -1250L)) {
            assertEquals(value, parseHuf(formatFt(value)))
        }
    }

    @Test
    fun parseHuf() {
        val cases =
            listOf(
                "1059" to 1059L,
                "1 059" to 1059L,
                "1\u00A0059" to 1059L,
                "1.059" to 1059L,
                "1059 Ft" to 1059L,
                "1059Ft" to 1059L,
                "1.059 Ft" to 1059L,
                "1 059 Ft" to 1059L,
                "HUF 1059" to 1059L,
                "1059 HUF" to 1059L,
                "10.076" to 10076L,
                "1.234.567" to 1234567L,
                "1 059,50" to 1060L,
                "1059,4" to 1059L,
                "12.5" to 13L,
                "-250" to -250L,
                "\u2212250 Ft" to -250L,
                "0" to 0L,
                "  847  " to 847L,
                "3,894.00 Ft" to 3894L,
                "3,894.00" to 3894L,
                "1,059" to 1059L,
                "1,234,567" to 1234567L,
                "1,234,567.49" to 1234567L,
                "1.059,50" to 1060L,
                "847.00" to 847L,
            )
        for ((input, expected) in cases) assertEquals(expected, parseHuf(input), input)
    }

    @Test
    fun parseHufRejects() {
        val cases =
            listOf(
                "",
                "Ft",
                "abc",
                "12a",
                "1.05.9",
                "1,2,3",
                "1.059.5",
                "-",
                "1,",
                "1,05.00",
                "3,894.0.0",
                "1.234,56.7",
            )
        for (input in cases) assertNull(parseHuf(input), input)
    }

    @Test
    fun parsesAmountsWithSpacesAroundTheCurrency() {
        assertEquals(1250L, parseMoney(" 12.50 EUR ", Currency.EUR))
        assertEquals(1250L, parseMoney("\u00a0USD 12.50", Currency.USD))
    }

    @Test
    fun refusesMoreThanTheDatabaseTakes() {
        assertNull(parseHuf("99999999999999999999"))
        assertNull(parseMoney("99999999999999999999", Currency.EUR))
        assertNull(parseMinorUnits("99999999999999999999"))
        assertEquals(MAX_SAFE_INTEGER, parseHuf(MAX_SAFE_INTEGER.toString()))
    }
}
