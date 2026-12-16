package com.snapspend.core.misc

import com.snapspend.core.llm.DEFAULT_GEMINI_MODEL
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    @Test
    fun cleanApiKeyRemovesWhitespaceAndLineBreaksFromAPastedKey() {
        assertEquals("AIzaSyA-bc_123", cleanApiKey("  AIzaSyA-bc_123 \n"))
        assertEquals("AIzaSyA", cleanApiKey("AIza Sy\tA"))
    }

    @Test
    fun cleanApiKeyReturnsAnEmptyStringForBlankInput() {
        assertEquals("", cleanApiKey("   "))
    }

    @Test
    fun maskApiKeyShowsOnlyTheLastFourCharacters() {
        assertEquals("••••••••abcd", maskApiKey("AIzaSyA1234567890abcd"))
    }

    @Test
    fun maskApiKeyNeverRevealsAShortKey() {
        assertEquals("••••••••", maskApiKey("abcd"))
        assertEquals("••••••••", maskApiKey("abcdefg"))
    }

    @Test
    fun maskApiKeyReturnsAnEmptyStringForNoKey() {
        assertEquals("", maskApiKey(""))
        assertEquals("", maskApiKey(null))
    }

    @Test
    fun normalizeModelNameTrimsAndStripsAModelsPrefix() {
        assertEquals("gemini-3.6-flash", normalizeModelName("  models/gemini-3.6-flash "))
        assertEquals("gemini-3.8-flash", normalizeModelName("gemini-3.8-flash"))
    }

    @Test
    fun normalizeModelNameFallsBackToTheDefaultModelWhenBlank() {
        assertEquals(DEFAULT_GEMINI_MODEL, normalizeModelName(""))
        assertEquals(DEFAULT_GEMINI_MODEL, normalizeModelName("  "))
        assertEquals(DEFAULT_GEMINI_MODEL, normalizeModelName(null))
        assertEquals(DEFAULT_GEMINI_MODEL, normalizeModelName("models/"))
    }

    @Test
    fun resolveApiKeyPrefersTheKeySavedInSettings() {
        assertEquals(
            ResolvedApiKey("saved-key", ApiKeySource.SETTINGS),
            resolveApiKey(saved = "saved-key", envKey = "env-key", isDev = true),
        )
    }

    @Test
    fun resolveApiKeyFallsBackToTheEnvKeyInADevelopmentBuildOnly() {
        assertEquals(
            ResolvedApiKey("env-key", ApiKeySource.ENV),
            resolveApiKey(saved = null, envKey = " env-key\n", isDev = true),
        )
        assertEquals(
            ResolvedApiKey(null, null),
            resolveApiKey(saved = null, envKey = "env-key", isDev = false),
        )
    }

    @Test
    fun resolveApiKeyReturnsNoKeyWhenNeitherIsSet() {
        assertEquals(
            ResolvedApiKey(null, null),
            resolveApiKey(saved = "", envKey = null, isDev = true),
        )
        assertEquals(
            ResolvedApiKey(null, null),
            resolveApiKey(saved = null, envKey = "  ", isDev = true),
        )
    }
}
