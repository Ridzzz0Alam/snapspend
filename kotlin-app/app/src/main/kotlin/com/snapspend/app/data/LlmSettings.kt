package com.snapspend.app.data

import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.ReaderConfig
import com.snapspend.core.llm.normalizeOllamaServer
import com.snapspend.core.llm.parseProvider
import com.snapspend.core.llm.providerInfo
import com.snapspend.core.misc.normalizeModelName

private fun cleanModel(
    provider: AiProvider,
    input: String?,
): String =
    if (provider == AiProvider.GEMINI) {
        normalizeModelName(input)
    } else {
        (input ?: "").trim().ifEmpty { providerInfo(provider).defaultModel }
    }

/** The scan flow's settings: the chosen provider with its key, model and server. */
suspend fun readReaderConfig(
    preferences: AppPreferences,
    secrets: SecretStore,
): ReaderConfig {
    val provider = parseProvider(preferences.getString(PrefKeys.AI_PROVIDER))
    val saved =
        try {
            secrets.get(SecretKeys.providerApiKey(provider))
        } catch (_: Exception) {
            null
        }
    val apiKey = saved?.takeIf { it.isNotEmpty() }
    val model = cleanModel(provider, preferences.getString("${provider.wire}_model"))
    val server = normalizeOllamaServer(preferences.getString(PrefKeys.OLLAMA_SERVER))
    return ReaderConfig(
        provider = provider,
        apiKey = apiKey,
        model = model,
        server = server,
    )
}
