package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImageSizingTest {
    @Test
    fun scalesTheLongEdgeDownTo1600KeepingAspectRatio() {
        assertEquals(1600, LONG_EDGE_PX)
        assertEquals(ImageSize(1200, 1600), fitLongEdge(3000, 4000))
        assertEquals(ImageSize(1600, 1200), fitLongEdge(4000, 3000))
    }

    @Test
    fun roundsToWholePixelsAndNeverBelowOne() {
        assertEquals(ImageSize(480, 1600), fitLongEdge(1000, 3333))
        assertEquals(ImageSize(1, 1600), fitLongEdge(1, 100000))
    }

    @Test
    fun returnsNullWhenAlreadySmallEnough() {
        assertNull(fitLongEdge(1600, 900))
        assertNull(fitLongEdge(800, 1200))
    }

    @Test
    fun supportsACustomLimit() {
        assertEquals(ImageSize(1000, 500), fitLongEdge(2000, 1000, 1000))
    }

    @Test
    fun receiptPageNamesAreNumberedFromOne() {
        assertEquals("page-1.jpg", receiptPageName(0))
        assertEquals("page-3.jpg", receiptPageName(2))
    }
}
