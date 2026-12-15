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

    @Test
    fun theMonexPaletteHasDistinctLightAndDarkSurfacesAndTheKitBrandBlue() {
        val light = paletteFor(false)
        val dark = paletteFor(true)
        assertEquals("#F5F6F7", light.canvas)
        assertEquals("#FFFFFF", light.card)
        assertEquals("#242D35", light.text)
        assertEquals("#0B1219", dark.canvas)
        assertEquals("#16212C", dark.card)
        assertEquals("#F5F6F7", dark.text)
        assertEquals(BRAND, light.primary)
        assertEquals(BRAND, dark.primary)
        assertEquals(2, light.gradient.size)
        assertTrue(light.chartColors.size >= 5)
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
