package com.snapspend.app.ui.screens.insights

import org.junit.Test
import kotlin.test.assertEquals

/** D129: the category bar graph's axis uses round steps. */
class NiceAxisTest {
    @Test
    fun axisTopIsFourRoundStepsAboveTheTallestBar() {
        assertEquals(100_000L, niceAxisMax(80_424L)) // steps of 25k
        assertEquals(20_000L, niceAxisMax(16_489L)) // steps of 5k
        assertEquals(1_000L, niceAxisMax(0L)) // empty month: steps of 250
        assertEquals(2_000_000L, niceAxisMax(1_500_000L)) // steps of 500k
    }
}
