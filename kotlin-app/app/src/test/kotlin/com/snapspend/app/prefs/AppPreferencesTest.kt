package com.snapspend.app.prefs

import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppPreferencesTest {
    private fun tempFile(): File = Files.createTempFile("snapspend-prefs", ".preferences_pb").toFile()

    @Test
    fun readsWritesRemovesAndImportsStringKeys() =
        runBlocking {
            val prefs = AppPreferences.createAtFile(tempFile())
            prefs.setString(PrefKeys.AI_PROVIDER, "openrouter")
            assertEquals("openrouter", prefs.getString(PrefKeys.AI_PROVIDER))
            assertEquals("openrouter", prefs.stringFlow(PrefKeys.AI_PROVIDER).first())
            prefs.setString(PrefKeys.AI_PROVIDER, "anthropic")
            assertEquals("anthropic", prefs.getString(PrefKeys.AI_PROVIDER))
            prefs.importValues(
                mapOf(
                    PrefKeys.HOME_HIDE_BALANCE to "1",
                    "gemini_model" to "gemini-3.6-flash",
                ),
            )
            assertEquals("1", prefs.getString(PrefKeys.HOME_HIDE_BALANCE))
            assertEquals("gemini-3.6-flash", prefs.getString("gemini_model"))
            prefs.remove(PrefKeys.AI_PROVIDER)
            assertNull(prefs.getString(PrefKeys.AI_PROVIDER))
        }

    @Test
    fun keyNamesMatchTheOldKvStore() {
        assertEquals("app_color_mode", PrefKeys.APP_COLOR_MODE)
        assertEquals("home_hide_balance", PrefKeys.HOME_HIDE_BALANCE)
        assertEquals("notifications_shown", PrefKeys.NOTIFICATIONS_SHOWN)
        assertEquals("daily_total_permission_asked", PrefKeys.DAILY_TOTAL_PERMISSION_ASKED)
        assertEquals("ai_provider", PrefKeys.AI_PROVIDER)
        assertEquals("ollama_server", PrefKeys.OLLAMA_SERVER)
        assertEquals("image_retention", PrefKeys.IMAGE_RETENTION)
        assertEquals("wallet_keep_both", PrefKeys.WALLET_KEEP_BOTH)
        assertEquals("sync_account", PrefKeys.SYNC_ACCOUNT)
        assertEquals("sync_last_synced_at", PrefKeys.SYNC_LAST_SYNCED_AT)
        assertEquals("sync_last_error", PrefKeys.SYNC_LAST_ERROR)
    }
}
