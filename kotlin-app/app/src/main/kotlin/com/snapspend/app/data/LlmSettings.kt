package com.snapspend.app.data

import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.GeminiResult
import com.snapspend.core.llm.HttpTransport
import com.snapspend.core.llm.ModelTestResult
import com.snapspend.core.llm.ReaderConfig
import com.snapspend.core.llm.normalizeOllamaServer
import com.snapspend.core.llm.parseProvider
import com.snapspend.core.llm.providerInfo
import com.snapspend.core.llm.testReader
import com.snapspend.core.misc.ApiKeySource
import com.snapspend.core.misc.cleanApiKey
import com.snapspend.core.misc.maskApiKey
import com.snapspend.core.misc.normalizeModelName

data class ProviderConfig(
    val apiKey: String?,
    val keySource: ApiKeySource?,
    val model: String,
    val server: String,
)

/** What the LLM settings screen shows: the key only ever as its masked form. */
data class ProviderScreenState(
    val maskedKey: String,
    val keySource: ApiKeySource?,
    val model: String,
    val server: String,
) {
    val hasKey: Boolean get() = maskedKey.isNotEmpty()
}

fun cleanModelName(
    provider: AiProvider,
    input: String?,
): String =
    if (provider == AiProvider.GEMINI) {
        normalizeModelName(input)
    } else {
        (input ?: "").trim().ifEmpty { providerInfo(provider).defaultModel }
    }

suspend fun getProvider(preferences: AppPreferences): AiProvider =
    try {
        parseProvider(preferences.getString(PrefKeys.AI_PROVIDER))
    } catch (_: Exception) {
        AiProvider.GEMINI
    }

suspend fun setProvider(
    preferences: AppPreferences,
    provider: AiProvider,
) {
    preferences.setString(PrefKeys.AI_PROVIDER, provider.wire)
}

suspend fun getProviderConfig(
    preferences: AppPreferences,
    secrets: SecretStore,
    provider: AiProvider,
): ProviderConfig {
    val saved =
        try {
            secrets.get(SecretKeys.providerApiKey(provider))
        } catch (_: Exception) {
            null
        }
    val apiKey = saved?.takeIf { it.isNotEmpty() }
    return ProviderConfig(
        apiKey = apiKey,
        keySource = if (apiKey != null) ApiKeySource.SETTINGS else null,
        model = cleanModelName(provider, preferences.getString("${provider.wire}_model")),
        server = normalizeOllamaServer(preferences.getString(PrefKeys.OLLAMA_SERVER)),
    )
}

suspend fun getProviderScreenState(
    preferences: AppPreferences,
    secrets: SecretStore,
    provider: AiProvider,
): ProviderScreenState {
    val config = getProviderConfig(preferences, secrets, provider)
    return ProviderScreenState(
        maskedKey = maskApiKey(config.apiKey),
        keySource = config.keySource,
        model = config.model,
        server = config.server,
    )
}

/** The scan flow's settings: the chosen provider with its key, model and server. */
suspend fun readReaderConfig(
    preferences: AppPreferences,
    secrets: SecretStore,
): ReaderConfig {
    val provider = getProvider(preferences)
    val config = getProviderConfig(preferences, secrets, provider)
    return ReaderConfig(
        provider = provider,
        apiKey = config.apiKey,
        model = config.model,
        server = config.server,
    )
}

suspend fun saveApiKey(
    secrets: SecretStore,
    provider: AiProvider,
    input: String,
): Boolean {
    val key = cleanApiKey(input)
    if (key.isEmpty()) return false
    secrets.set(SecretKeys.providerApiKey(provider), key)
    return true
}

suspend fun removeApiKey(
    secrets: SecretStore,
    provider: AiProvider,
) {
    secrets.delete(SecretKeys.providerApiKey(provider))
}

suspend fun saveModel(
    preferences: AppPreferences,
    provider: AiProvider,
    input: String?,
): String {
    val name = cleanModelName(provider, input)
    preferences.setString("${provider.wire}_model", name)
    return name
}

suspend fun saveServer(
    preferences: AppPreferences,
    input: String?,
): String {
    val url = normalizeOllamaServer(input)
    preferences.setString(PrefKeys.OLLAMA_SERVER, url)
    return url
}

suspend fun testProvider(
    preferences: AppPreferences,
    secrets: SecretStore,
    provider: AiProvider,
    http: HttpTransport = HttpTransport(),
): GeminiResult<ModelTestResult> {
    val config = getProviderConfig(preferences, secrets, provider)
    return testReader(
        ReaderConfig(provider, config.apiKey, config.model, config.server),
        http,
    )
}
