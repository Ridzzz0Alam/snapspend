package com.snapspend.app.prefs

import android.content.Context
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.core.llm.AiProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SecretStoreTest {
    @Test
    fun usesTheSameSecretKeyNamesAsExpoSecureStore() {
        assertEquals("sync_device_token", SecretKeys.SYNC_DEVICE_TOKEN)
        assertEquals("gemini_api_key", SecretKeys.providerApiKey(AiProvider.GEMINI))
        assertEquals("openai_api_key", SecretKeys.providerApiKey(AiProvider.OPENAI))
        assertEquals("anthropic_api_key", SecretKeys.providerApiKey(AiProvider.ANTHROPIC))
        assertEquals("opencode_api_key", SecretKeys.providerApiKey(AiProvider.OPENCODE))
        assertEquals("openrouter_api_key", SecretKeys.providerApiKey(AiProvider.OPENROUTER))
        assertEquals("ollama_api_key", SecretKeys.providerApiKey(AiProvider.OLLAMA))
    }

    @Test
    fun readsWritesAndDeletesSecretsAndNeverPrintsThemViaToString() {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("test-secrets", Context.MODE_PRIVATE)
        val store = SecretStore(prefs)
        store.set(SecretKeys.SYNC_DEVICE_TOKEN, "device-secret-value")
        assertEquals("device-secret-value", store.get(SecretKeys.SYNC_DEVICE_TOKEN))
        assertFalse(store.toString().contains("device-secret-value"))
        store.delete(SecretKeys.SYNC_DEVICE_TOKEN)
        assertNull(store.get(SecretKeys.SYNC_DEVICE_TOKEN))
    }

    @Test
    fun encryptedStoreKeepsKeyNamesAndRoundTripsValues() {
        val context: Context = RuntimeEnvironment.getApplication()
        val store =
            try {
                SecretStore.encrypted(context)
            } catch (e: Exception) {
                org.junit.Assume.assumeNoException("Robolectric lacks AndroidKeyStore", e)
                return
            }
        store.set(SecretKeys.providerApiKey(AiProvider.GEMINI), "AIzaSySecret")
        assertEquals("AIzaSySecret", store.get(SecretKeys.providerApiKey(AiProvider.GEMINI)))
        assertFalse(store.toString().contains("AIzaSySecret"))
        store.delete(SecretKeys.providerApiKey(AiProvider.GEMINI))
        assertNull(store.get(SecretKeys.providerApiKey(AiProvider.GEMINI)))
        assertTrue(store.toString().contains("[key]"))
    }
}
