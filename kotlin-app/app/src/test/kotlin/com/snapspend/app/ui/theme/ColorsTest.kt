package com.snapspend.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.snapspend.core.misc.paletteFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ColorsTest {
    @Test
    fun parsesHexAndRgba() {
        assertEquals(Color(0xFF0E33F3), parseColor("#0E33F3"))
        assertEquals(Color(0x80FFFFFF), parseColor("#FFFFFF80"))
        assertEquals(Color(255f / 255f, 255f / 255f, 255f / 255f, 0.08f), parseColor("rgba(255,255,255,0.08)"))
        assertEquals(Color(22f / 255f, 33f / 255f, 44f / 255f, 0.95f), parseColor("rgba(22,33,44,0.95)"))
        assertEquals(Color.Transparent, parseColor("not-a-color"))
    }

    @Test
    fun convertsTheKitPalette() {
        val light = snapPalette(paletteFor(false))
        val dark = snapPalette(paletteFor(true))
        assertEquals(Color(0xFFF7F5EE), light.canvas)
        assertEquals(Color(0xFF090908), dark.canvas)
        assertEquals(Color(0xFF15130F), light.primary)
        assertEquals(Color(0xFFFACC15), dark.primary)
        assertEquals(2, light.gradient.size)
        assertEquals(listOf("#24201A", "#12100C"), paletteFor(false).gradient)
        assertEquals(listOf("#FACC15", "#EAB308"), paletteFor(true).gradient)
    }

    @Test
    fun textOnTheHeroCardsIsReadable() {
        fun contrast(
            a: Color,
            b: Color,
        ): Float {
            val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
            return (high + 0.05f) / (low + 0.05f)
        }
        for (dark in listOf(false, true)) {
            val p = snapPalette(paletteFor(dark))
            for (background in p.heroGradient) {
                for (text in listOf(p.heroFg, p.heroSub, p.heroAccent)) assertTrue(contrast(text, background) >= 4.5f)
                // Only used for the large balance figure.
                assertTrue(contrast(p.heroNegative, background) >= 3f)
            }
        }
    }
}
