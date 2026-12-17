package com.snapspend.app

import androidx.compose.ui.graphics.Color
import com.snapspend.app.ui.theme.parseColor
import com.snapspend.core.misc.categoryVisual
import com.snapspend.core.misc.storeVisual
import org.junit.Assert.assertEquals
import org.junit.Test

/** Found on the owner's phone at the switch (2026-12-17): the store badge had no circle. */
class ReviewPhase10Test {
    @Test
    fun readsEightDigitColorsWithTheAlphaLast() {
        assertEquals(Color(0x260055A4), parseColor("#0055A426"))
        assertEquals(Color(0xFF0055A4), parseColor("#0055A4"))
    }

    @Test
    fun badgeCirclesAreAFaintTintOfTheStoreColor() {
        for (store in listOf("ALDI", "Tesco", "SPAR", "Some other shop")) {
            val visual = storeVisual(store)
            val solid = parseColor(visual.color)
            for (bg in listOf(visual.bgDark, visual.bgLight)) {
                val circle = parseColor(bg)
                assertEquals(store, solid, circle.copy(alpha = 1f))
                assert(circle.alpha in 0.05f..0.4f) { "$store $bg ${circle.alpha}" }
            }
        }
    }

    @Test
    fun categoryCirclesAreVisibleButFaint() {
        for (category in listOf("Bakery", "Drinks & Coffee", "Other", "Made up", null)) {
            val visual = categoryVisual(category)
            for (bg in listOf(visual.bgDark, visual.bgLight)) {
                assert(parseColor(bg).alpha in 0.05f..1f) { "$category $bg" }
            }
        }
    }
}
