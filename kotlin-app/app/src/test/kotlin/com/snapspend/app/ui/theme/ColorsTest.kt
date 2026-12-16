package com.snapspend.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.snapspend.core.misc.paletteFor
import kotlin.test.Test
import kotlin.test.assertEquals

class ColorsTest {
    @Test
    fun parsesHexAndRgba() {
        assertEquals(Color(0xFF0E33F3), parseColor("#0E33F3"))
        assertEquals(Color(0x80FFFFFF), parseColor("#80FFFFFF"))
        assertEquals(Color(255f / 255f, 255f / 255f, 255f / 255f, 0.08f), parseColor("rgba(255,255,255,0.08)"))
        assertEquals(Color(22f / 255f, 33f / 255f, 44f / 255f, 0.95f), parseColor("rgba(22,33,44,0.95)"))
        assertEquals(Color.Transparent, parseColor("not-a-color"))
    }

    @Test
    fun convertsTheKitPalette() {
        val light = snapPalette(paletteFor(false))
        val dark = snapPalette(paletteFor(true))
        assertEquals(Color(0xFFF5F6F7), light.canvas)
        assertEquals(Color(0xFF0B1219), dark.canvas)
        assertEquals(Color(0xFF0E33F3), light.primary)
        assertEquals(2, light.gradient.size)
        assertEquals(listOf("#2F51FF", "#0E33F3"), paletteFor(false).gradient)
    }
}
