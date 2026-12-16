package com.snapspend.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 7 review. The scan flow was run end to end on the OnePlus against a fake
 * OpenAI-compatible server (Ollama provider), and the saved rows matched the old TypeScript
 * read -> normalize -> draft -> validate path field for field.
 */
class ReviewPhase7Test {
    @Test
    fun theAppDeclaresInternetItself() {
        // It only reached the merged manifest through a library; the AI readers depend on it.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android.permission.INTERNET" in manifest)
    }

    @Test
    fun buttonsShrinkTheirLabelInsteadOfCuttingIt() {
        // Old Button: numberOfLines={1} adjustsFontSizeToFit. "RETRY WITH GEMINI" was cut to "RETRY WITH GE...".
        val kit = File("src/main/kotlin/com/snapspend/app/ui/components/KitUi.kt").readText()
        assertTrue("autoShrink = true" in kit)
    }
}
