package com.snapspend.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 6 review. Icons now come from the old app's own Material Symbols font
 * (expo-symbols' MaterialSymbols_400Regular.ttf and symbols.json), so a name missing from the table
 * would draw nothing. Layout parity (row heights, text boxes, the + button) was measured against
 * the old app on the OnePlus with uiautomator bounds.
 */
class ReviewPhase6Test {
    private val codes: Map<String, Int> by lazy {
        val text = File("src/main/assets/material_symbols.json").readText()
        (Json.parseToJsonElement(text) as JsonObject).mapValues { it.value.toString().toInt() }
    }

    @Test
    fun everySymbolTheUiDrawsIsInTheTable() {
        val used =
            File("src/main/kotlin/com/snapspend/app/ui")
                .walkTopDown()
                .filter { it.extension == "kt" }
                .flatMap { file ->
                    SYMBOL_CALL.findAll(file.readText()).flatMap { call ->
                        QUOTED.findAll(call.value).map { it.groupValues[1] }
                    }
                }.toSet()
        // Names passed through parameters (tab icons, add sheet rows, stat cards, toasts).
        val passed =
            setOf(
                "home",
                "receipt_long",
                "bar_chart",
                "settings",
                "document_scanner",
                "photo_library",
                "edit_note",
                "savings",
                "account_balance_wallet",
                "search",
                "notifications",
                "sync",
                "chevron_left",
                "chevron_right",
                "today",
                "event_note",
                "check_circle",
                "error_outline",
                "info",
                "code",
                "send_money",
                "account_balance",
                "add_card",
                "credit_card",
                "currency_exchange",
            )
        val missing = (used + passed).filterNot { it in codes }
        assertTrue(missing.isEmpty(), "missing symbols: $missing")
        assertTrue(used.size >= 5, "the scan found no MaterialSymbol calls: $used")
    }

    @Test
    fun theTransferIconIsSendMoneyNotThePaperPlane() {
        // The old app showed `send_money` (U+E8B7 here); the port first used Icons.AutoMirrored.Send.
        assertEquals(0xE8B7, codes.getValue("send_money"))
        val home = File("src/main/kotlin/com/snapspend/app/ui/screens/home/HomeScreen.kt").readText()
        assertTrue("\"send_money\"" in home)
    }

    private companion object {
        val SYMBOL_CALL = Regex("""MaterialSymbol\((?:[^()]|\([^()]*\))*\)""")
        val QUOTED = Regex(""""([a-z0-9_]+)"""")
    }
}
