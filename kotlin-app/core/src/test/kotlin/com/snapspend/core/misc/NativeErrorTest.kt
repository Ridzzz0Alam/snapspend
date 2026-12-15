package com.snapspend.core.misc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NativeErrorTest {
    @Test
    fun returnsNullForNoError() {
        assertNull(describeNativeError(null))
    }

    @Test
    fun usesTheMessageWhenThereIsNoNativeCause() {
        assertEquals("boom", describeNativeError(RuntimeException("boom")))
        assertEquals("plain", describeNativeError(RuntimeException("plain")))
    }

    @Test
    fun addsTheTopJavaFramesFromTheCause() {
        val cause =
            RuntimeException("java.lang.NullPointerException").apply {
                stackTrace =
                    arrayOf(
                        StackTraceElement("com.documentscanner.DocumentScannerModule", "scanDocument", null, 79),
                        StackTraceElement("a.b", "c", null, 1),
                        StackTraceElement("d.e", "f", null, 2),
                        StackTraceElement("g.h", "i", null, 3),
                    )
            }
        val e = RuntimeException("Exception in HostFunction: java.lang.NullPointerException", cause)
        assertEquals(
            "Exception in HostFunction: java.lang.NullPointerException\n" +
                "at com.documentscanner.DocumentScannerModule.scanDocument:79\n" +
                "at a.b.c:1\n" +
                "at d.e.f:2",
            describeNativeError(e),
        )
    }
}
