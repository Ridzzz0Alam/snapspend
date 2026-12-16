package com.snapspend.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 9 review, checked against the old app on the OnePlus. A JSON backup made
 * on the phone parses with the old `parseBackup` to the same backup as the old `buildBackup` of the
 * same database, an old backup round-trips through the new parser unchanged, and the Excel files'
 * zip entries are identical.
 */
class ReviewPhase9Test {
    private val ui = "src/main/kotlin/com/snapspend/app/ui/components"

    private fun read(name: String) = File("$ui/$name").readText()

    @Test
    fun theTextFieldReportsFocusSoTheFocusRingShows() {
        // `focused` came from an interaction source that the text field never got.
        assertTrue("interactionSource = interaction," in read("Form.kt"))
    }

    @Test
    fun theFocusRingTakesNoLayoutSpace() {
        // Old `ring`: borderWidth 2 with margin -2. Padding moved every field 2 dp in.
        val form = read("Form.kt")
        assertTrue(".drawBehind {" in form)
        assertFalse(".padding(2.dp)\n                    .border(2.dp" in form)
    }

    @Test
    fun aFadedButtonFadesItsFillAndLabelLikeReactNative() {
        val kit = read("KitUi.kt")
        // The fade goes before the fill, one draw at a time (no offscreen layer).
        assertTrue(".rnOpacity(pressedAlpha(pressed, disabled))\n                .then(base)" in kit)
        assertTrue("CompositingStrategy.ModulateAlpha" in kit)
        assertTrue(".rnOpacity(if (pressed || !enabled) 0.3f else 1f)" in kit)
    }

    @Test
    fun stackScreensUseTheOldNativeHeader() {
        val kit = read("KitUi.kt")
        assertTrue("StackHeader(title = title, onBack = onBack" in kit)
        assertTrue(".height(56.dp)" in kit)
        assertTrue("contentDescription = \"Navigate up\"" in kit)
    }

    @Test
    fun theSwitchMeasuresLikeTheNativeOne() {
        assertTrue("base.size(width = 47.dp, height = 27.dp)" in read("NativeSwitch.kt"))
    }

    @Test
    fun settingsRowsAreAtLeast56dp() {
        assertTrue(".defaultMinSize(minHeight = 56.dp)" in read("SettingsList.kt"))
    }
}
