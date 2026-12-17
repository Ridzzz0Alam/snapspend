package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemesTest {
    @Test
    fun parseColorModeAcceptsValidValuesAndFallsBackToTheDefault() {
        assertEquals(ColorMode.SYSTEM, parseColorMode("system"))
        assertEquals(ColorMode.LIGHT, parseColorMode("light"))
        assertEquals(ColorMode.DARK, parseColorMode("dark"))
        assertEquals(DEFAULT_COLOR_MODE, parseColorMode(null))
        assertEquals(DEFAULT_COLOR_MODE, parseColorMode("other"))
    }

    /** White text on the near-white dark-mode primary made pop-up buttons and the calendar unreadable. */
    @Test
    fun textOnThePrimaryColourAndOnTheGradientsIsReadable() {
        for (dark in listOf(false, true)) {
            val p = paletteFor(dark)
            for (background in listOf(p.primary) + p.gradient + p.heroGradient) {
                val ratio = contrast(p.onPrimary, background)
                assertTrue(ratio >= 4.5, "${p.onPrimary} on $background (dark=$dark) is only $ratio")
            }
            assertTrue(contrast(p.text, p.card) >= 4.5)
            assertTrue(contrast(p.muted, p.card) >= 4.5)
        }
    }

    private fun contrast(
        a: String,
        b: String,
    ): Double {
        val (low, high) = listOf(luminance(a), luminance(b)).sorted()
        return (high + 0.05) / (low + 0.05)
    }

    private fun luminance(hex: String): Double {
        val (r, g, b) =
            hex.removePrefix("#").chunked(2).map {
                val v = it.toInt(16) / 255.0
                if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    @Test
    fun theWarmObsidianPaletteHasDistinctLightAndDarkSurfacesAndMonochromeChrome() {
        val light = paletteFor(false)
        val dark = paletteFor(true)
        assertEquals("#F6F4F0", light.canvas)
        assertEquals("#FFFFFF", light.card)
        assertEquals("#1C1B1A", light.text)
        assertEquals("#0F0E0D", dark.canvas)
        assertEquals("#191817", dark.card)
        assertEquals("#F5F3EF", dark.text)
        assertEquals(BRAND, light.primary)
        assertEquals("#F5F3EF", dark.primary)
        assertEquals("#FAF9F6", light.onPrimary)
        assertEquals("#141312", dark.onPrimary)
        assertEquals(2, light.gradient.size)
        assertEquals(2, dark.gradient.size)
        assertTrue(light.chartColors.size >= 5)
        assertTrue(dark.chartColors.size >= 5)
    }

    @Test
    fun categoryVisualMapsKnownCategoriesAndProvidesDeterministicFallback() {
        assertEquals("eco", categoryVisual("Fruit & Veg").icon)
        assertEquals("egg_alt", categoryVisual("Dairy & Eggs").icon)
        val customA = categoryVisual("Transport & Passes")
        val customB = categoryVisual("Transport & Passes")
        assertEquals("label", customA.icon)
        assertEquals(customA.color, customB.color)
    }

    @Test
    fun storeVisualRecognizesHungarianChainsAndBuildsInitialsForCustomStores() {
        val spar = storeVisual("SPAR (Interspar)")
        assertEquals("SP", spar.initials)
        assertEquals("#00843D", spar.color)

        val aldi = storeVisual("ALDI")
        assertEquals("AL", aldi.initials)
        assertEquals("#0055A4", aldi.color)

        val tesco = storeVisual("TESCO")
        assertEquals("TE", tesco.initials)
        assertEquals("#EE1C2E", tesco.color)

        assertEquals("CB", storeVisual("Corner Bakery").initials)
        assertEquals("CA", storeVisual("Cafe").initials)
    }
}
