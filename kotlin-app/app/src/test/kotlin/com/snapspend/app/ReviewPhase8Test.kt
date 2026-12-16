package com.snapspend.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 8 review. Insights numbers on the OnePlus (month total, count, by store,
 * by category, by card, the ten most bought items) equal the old TypeScript on the same database.
 */
class ReviewPhase8Test {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test
    fun theWalletListenerKeepsTheOldAppsComponentName() {
        // Android keeps notification access per component name. A new name loses the owner's grant
        // on the switch, while the Wallet settings screen (package check) still says "granted".
        assertTrue("android:name=\"com.snapspend.walletlistener.WalletNotificationService\"" in manifest)
        assertTrue(File("src/main/kotlin/com/snapspend/walletlistener/WalletNotificationService.kt").exists())
    }

    @Test
    fun theDailyTotalReceiverKeepsTheOldAppsComponentName() {
        // Alarms the old app already set name this receiver.
        assertTrue("android:name=\"com.snapspend.dailytotal.DailyTotalReceiver\"" in manifest)
        assertTrue(File("src/main/kotlin/com/snapspend/dailytotal/DailyTotalReceiver.kt").exists())
    }
}
