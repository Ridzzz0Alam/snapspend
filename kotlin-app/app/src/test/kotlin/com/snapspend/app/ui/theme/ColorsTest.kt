package com.snapspend.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.snapspend.core.misc.paletteFor
import kotlin.test.Test
import kotlin.test.assertEquals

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
        assertEquals(Color(0xFFF6F4F0), light.canvas)
        assertEquals(Color(0xFF0F0E0D), dark.canvas)
        assertEquals(Color(0xFF1C1B1A), light.primary)
        assertEquals(Color(0xFFF5F3EF), dark.primary)
        assertEquals(2, light.gradient.size)
        assertEquals(listOf("#2B2926", "#171615"), paletteFor(false).gradient)
        assertEquals(listOf("#F5F3EF", "#E4E0D8"), paletteFor(true).gradient)
    }
}
