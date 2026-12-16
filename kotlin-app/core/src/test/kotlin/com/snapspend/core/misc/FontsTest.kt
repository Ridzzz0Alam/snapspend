package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals

class FontsTest {
    @Test
    fun fontForWeightMatchesTheOldApp() {
        val cases: List<Pair<Any?, String>> =
            listOf(
                null to FontFamilyNames.REGULAR,
                "normal" to FontFamilyNames.REGULAR,
                "300" to FontFamilyNames.REGULAR,
                "400" to FontFamilyNames.REGULAR,
                "500" to FontFamilyNames.MEDIUM,
                "600" to FontFamilyNames.SEMIBOLD,
                600 to FontFamilyNames.SEMIBOLD,
                "700" to FontFamilyNames.BOLD,
                "bold" to FontFamilyNames.BOLD,
                "900" to FontFamilyNames.BOLD,
                "ultralight" to FontFamilyNames.REGULAR,
            )
        for ((weight, expected) in cases) {
            assertEquals(expected, fontForWeight(weight), "weight $weight")
        }
    }

    @Test
    fun settingsTypeMatchesTheOldApp() {
        val cases: List<Pair<Triple<Double?, Any?, String?>, Pair<Double?, String>>> =
            listOf(
                Triple(16.0, "700", null) to (15.0 to FontFamilyNames.MEDIUM),
                Triple(17.0, "600", null) to (15.0 to FontFamilyNames.MEDIUM),
                Triple(16.0, null, null) to (15.0 to FontFamilyNames.REGULAR),
                Triple(16.0, "500", null) to (15.0 to FontFamilyNames.MEDIUM),
                Triple(16.0, null, FontFamilyNames.BOLD) to (15.0 to FontFamilyNames.MEDIUM),
                Triple(15.0, "700", null) to (15.0 to FontFamilyNames.SEMIBOLD),
                Triple(15.0, "500", null) to (15.0 to FontFamilyNames.MEDIUM),
                Triple(14.0, "700", null) to (14.0 to FontFamilyNames.BOLD),
                Triple(18.0, "700", null) to (17.0 to FontFamilyNames.SEMIBOLD),
                Triple(20.0, null, FontFamilyNames.SEMIBOLD) to (17.0 to FontFamilyNames.SEMIBOLD),
                Triple(22.0, "400", null) to (17.0 to FontFamilyNames.REGULAR),
                Triple(24.0, "700", null) to (24.0 to FontFamilyNames.BOLD),
                Triple(null, "700", null) to (null to FontFamilyNames.BOLD),
                Triple(16.0, null, FontFamilyNames.MONO) to (16.0 to FontFamilyNames.MONO),
            )
        for ((input, expected) in cases) {
            val (size, weight, family) = input
            val result = settingsType(size, weight, family)
            assertEquals(expected.first, result.fontSize, "size for $input")
            assertEquals(expected.second, result.fontFamily, "family for $input")
        }
    }
}
