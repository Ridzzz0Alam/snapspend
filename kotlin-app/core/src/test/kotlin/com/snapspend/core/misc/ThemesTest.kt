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
            for (background in listOf(p.primary) + p.gradient) {
                val ratio = contrast(p.onPrimary, background)
                assertTrue(ratio >= 4.5, "${p.onPrimary} on $background (dark=$dark) is only $ratio")
            }
            for (background in p.heroGradient) {
                val ratio = contrast(p.onHero, background)
                assertTrue(ratio >= 4.5, "${p.onHero} on $background (dark=$dark) is only $ratio")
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
    fun theSmokedHoneycombPaletteHasDistinctLightAndDarkSurfacesAndHoneyAccents() {
        val light = paletteFor(false)
        val dark = paletteFor(true)
        assertEquals("#F7F5EE", light.canvas)
        assertEquals("#FFFFFF", light.card)
        assertEquals("#15130F", light.text)
        assertEquals("#090908", dark.canvas)
        assertEquals("#141311", dark.card)
        assertEquals("#F7F4EC", dark.text)
        assertEquals("#15130F", light.primary)
        assertEquals("#FACC15", dark.primary)
        assertEquals("#FACC15", light.onPrimary)
        assertEquals("#12100B", dark.onPrimary)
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

    @Test
    fun storeLogosAreFoundInTheNamesOfReceiptsAndWallet() {
        val expected =
            mapOf(
                "SPAR (Interspar)" to StoreLogo.SPAR,
                "INTERSPAR" to StoreLogo.SPAR,
                "TESCO-GLOBAL ZRT." to StoreLogo.TESCO,
                "TESCO 44081 O:NKISZOLG" to StoreLogo.TESCO,
                "Lidl Magyarország Bt." to StoreLogo.LIDL,
                "Aldi" to StoreLogo.ALDI,
                "TEDi" to StoreLogo.TEDI,
                "Telekomfelt" to StoreLogo.TELEKOM,
                "Magyar Telekom" to StoreLogo.TELEKOM,
                "Yettel Recharge" to StoreLogo.YETTEL,
                "Eleven Labs" to StoreLogo.ELEVENLABS,
                "ElevenLabs" to StoreLogo.ELEVENLABS,
                "Google API Purchase" to StoreLogo.GOOGLE_CLOUD,
                "Google Cloud Platform" to StoreLogo.GOOGLE_CLOUD,
                "Google Play" to StoreLogo.GOOGLE_PLAY,
                "Google" to StoreLogo.GOOGLE,
                "Jójó Market" to null,
                "Sparkling Shop" to null,
                "Kashmiri Bazar Debrecen" to StoreLogo.KASHMIRI,
                "Kashmir Bazar Debrecen" to StoreLogo.KASHMIRI,
                "Kashmir Indian Restaurant" to null,
                "Kohinoor Bazár Kft." to StoreLogo.KOHINOOR,
                "Budapesti Sportszolgáltató Központ Nonprofit Kft - Városligeti Műjégpálya" to StoreLogo.MUJEGPALYA,
                "MIDO & ADAM KFT." to StoreLogo.MIDOS,
                "Smplpay*midos Chic" to StoreLogo.MIDOS,
                "Market Point Supermarket" to StoreLogo.MARKET_POINT,
                "Jójó Market" to StoreLogo.JO_ASIA,
                "Jó Market" to null,
                "MAV Student Hungary Pass" to StoreLogo.MAV,
                "MÁV-START Zrt." to StoreLogo.MAV,
                "Mavericks Bar" to null,
                "Smplpay*crown" to StoreLogo.ASIA_MART,
                "Asia Mart Debrecen" to StoreLogo.ASIA_MART,
                "Crown Express" to null,
                "Non Stop Family" to null,
                "Mcd Debrecen" to StoreLogo.MCDONALDS,
                "Nyx*aloisdallmayrautomat" to StoreLogo.UNIDEB,
                "Debreceni Egyetem" to StoreLogo.UNIDEB,
                "University Coffee Machine" to StoreLogo.UNIDEB,
            )
        for ((store, logo) in expected) assertEquals(logo, storeVisual(store).logo, store)
    }
}
