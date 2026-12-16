package com.snapspend.core.llm

import com.snapspend.core.text.jsTrim
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class AiProvider(
    val wire: String,
) {
    GEMINI("gemini"),
    OPENAI("openai"),
    ANTHROPIC("anthropic"),
    OPENCODE("opencode"),
    OPENROUTER("openrouter"),
    OLLAMA("ollama"),
}

enum class ModelApi {
    GEMINI,
    CHAT,
    MESSAGES,
}

data class ModelOption(
    val id: String,
    val note: String,
    val api: ModelApi? = null,
)

data class ProviderInfo(
    val id: AiProvider,
    val label: String,
    val blurb: String,
    val keyUrl: String,
    val keyRequired: Boolean,
    val defaultModel: String,
    val models: List<ModelOption>,
)

const val OPENAI_API = "https://api.openai.com/v1"
const val OPENCODE_CHAT_API = "https://opencode.ai/inference/openai/v1"
const val OPENCODE_MESSAGES_API = "https://opencode.ai/inference/anthropic/v1"
const val OLLAMA_CLOUD = "https://ollama.com"

val PROVIDERS: List<ProviderInfo> =
    listOf(
        ProviderInfo(
            id = AiProvider.GEMINI,
            label = "Google Gemini",
            blurb = "Default. Free tier available",
            keyUrl = "https://aistudio.google.com/apikey",
            keyRequired = true,
            defaultModel = DEFAULT_GEMINI_MODEL,
            models =
                listOf(
                    ModelOption("gemini-3.8-flash", "Default. Fast and accurate, \$0.83"),
                    ModelOption("gemini-4-hydrogen", "Newest everyday model, free tier, \$1.50"),
                    ModelOption("gemini-4-argon", "Fast frontier model, \$2.00"),
                    ModelOption("gemini-4-carbon", "Strongest reasoning, \$2.00"),
                    ModelOption("gemini-4-neon", "Newest (Nov 2026), \$3.00"),
                    ModelOption("gemini-3.6-flash", "Reliable fallback when busy, \$0.75"),
                    ModelOption("gemini-3.5-flash-lite", "Cheapest, \$0.30"),
                ),
        ),
        ProviderInfo(
            id = AiProvider.OPENAI,
            label = "OpenAI",
            blurb = "GPT models",
            keyUrl = "https://platform.openai.com/api-keys",
            keyRequired = true,
            defaultModel = "gpt-6-luna",
            models =
                listOf(
                    ModelOption("gpt-6-luna", "Small and cheap, \$0.10"),
                    ModelOption("gpt-6.1-terra", "Balanced, \$1.00"),
                    ModelOption("gpt-6.2-sol", "Newest (Nov 2026), \$2.00"),
                    ModelOption("gpt-6.2-astra", "Most capable, \$8.00"),
                    ModelOption("gpt-5.6-luna", "Previous small model, \$0.20"),
                    ModelOption("gpt-5.4-mini", "Older mini, \$0.75"),
                ),
        ),
        ProviderInfo(
            id = AiProvider.ANTHROPIC,
            label = "Anthropic",
            blurb = "Claude models",
            keyUrl = "https://platform.claude.com/settings/keys",
            keyRequired = true,
            defaultModel = "claude-haiku-5-5",
            models =
                listOf(
                    ModelOption("claude-haiku-5-5", "Fast and cheap, \$0.10"),
                    ModelOption("claude-sonnet-5-5", "Balanced, \$2.00"),
                    ModelOption("claude-opus-5-5", "Very capable, \$4.00"),
                    ModelOption("claude-fable-5-2", "Most capable, \$8.00"),
                ),
        ),
        ProviderInfo(
            id = AiProvider.OPENCODE,
            label = "OpenCode Zen",
            blurb = "One key for DeepSeek, GLM, Kimi, Claude …",
            keyUrl = "https://opencode.ai/auth",
            keyRequired = true,
            defaultModel = "deepseek-v4.1-flash",
            models =
                listOf(
                    ModelOption("deepseek-v4.1-flash", "DeepSeek, cheap, \$0.12", api = ModelApi.CHAT),
                    ModelOption("deepseek-v4.1-flash-free", "DeepSeek, free (rate limited)", api = ModelApi.CHAT),
                    ModelOption("glm-5.3-flash", "GLM (Z.ai), \$0.15", api = ModelApi.CHAT),
                    ModelOption("qwen3.8-flash", "Qwen, \$0.15", api = ModelApi.MESSAGES),
                    ModelOption("claude-haiku-5-5", "Claude Haiku, \$0.10", api = ModelApi.MESSAGES),
                    ModelOption("mistral-large-4", "Mistral, \$0.68", api = ModelApi.CHAT),
                    ModelOption("kimi-k3.1-pro", "Kimi (Moonshot), \$2.00", api = ModelApi.CHAT),
                    ModelOption("claude-sonnet-5-5", "Claude Sonnet, \$2.00", api = ModelApi.MESSAGES),
                ),
        ),
        ProviderInfo(
            id = AiProvider.OPENROUTER,
            label = "OpenRouter",
            blurb = "Hundreds of models with one key",
            keyUrl = "https://openrouter.ai/settings/keys",
            keyRequired = true,
            defaultModel = DEFAULT_OPENROUTER_MODEL,
            models =
                listOf(
                    ModelOption("deepseek/deepseek-v4.1-flash", "DeepSeek, cheapest, \$0.05"),
                    ModelOption("anthropic/claude-haiku-5.5", "Claude Haiku, \$0.10"),
                    ModelOption("openai/gpt-6-luna", "GPT small, \$0.10"),
                    ModelOption("qwen/qwen3.8-flash", "Qwen, \$0.15"),
                    ModelOption("z-ai/glm-5.3-flash", "GLM (Z.ai), \$0.15"),
                    ModelOption("mistralai/mistral-small-2603", "Mistral, \$0.15"),
                    ModelOption("moonshotai/kimi-k3.1-pro", "Kimi (Moonshot), \$0.25"),
                    ModelOption("google/gemini-3.8-flash", "Gemini Flash, \$0.83"),
                    ModelOption("x-ai/grok-4.7", "Grok (xAI), \$2.00"),
                ),
        ),
        ProviderInfo(
            id = AiProvider.OLLAMA,
            label = "Ollama",
            blurb = "Ollama Cloud, or your own computer",
            keyUrl = "https://ollama.com/settings/keys",
            keyRequired = false,
            defaultModel = "deepseek-v4.1-flash",
            models =
                listOf(
                    ModelOption("deepseek-v4.1-flash", "Cloud, DeepSeek"),
                    ModelOption("glm-5.3-flash", "Cloud, GLM (Z.ai)"),
                    ModelOption("kimi-k3.1-pro", "Cloud, Kimi (Moonshot)"),
                    ModelOption("mistral-large-4", "Cloud, Mistral"),
                    ModelOption("gemma4:31b", "Cloud or local, Gemma 4"),
                    ModelOption("mimo-v2.6-flash", "Cloud, MiMo (Xiaomi)"),
                    ModelOption("qwen3-vl:8b", "Local, Qwen3-VL, 6 GB"),
                ),
        ),
    )

fun providerInfo(id: AiProvider): ProviderInfo = PROVIDERS.find { it.id == id } ?: PROVIDERS[0]

fun parseProvider(value: String?): AiProvider = PROVIDERS.find { it.id.wire == value }?.id ?: AiProvider.GEMINI

private val OPENCODE_MESSAGES_FALLBACK = Regex("^(claude-|qwen3\\.[5-8]-(plus|flash))")

fun modelApi(
    provider: AiProvider,
    model: String,
): ModelApi {
    if (provider == AiProvider.GEMINI) return ModelApi.GEMINI
    if (provider == AiProvider.ANTHROPIC) return ModelApi.MESSAGES
    if (provider != AiProvider.OPENCODE) return ModelApi.CHAT
    val listed = providerInfo(AiProvider.OPENCODE).models.find { it.id == model }?.api
    if (listed != null) return listed
    return if (OPENCODE_MESSAGES_FALLBACK.containsMatchIn(model)) ModelApi.MESSAGES else ModelApi.CHAT
}

private val TRAILING_SLASHES = Regex("/+$")
private val HTTP_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)
private val TRAILING_VERSION = Regex("/(v1|api)$", RegexOption.IGNORE_CASE)
private val OLLAMA_CLOUD_HOST = Regex("^https://(www\\.)?ollama\\.com$", RegexOption.IGNORE_CASE)

fun normalizeOllamaServer(input: String?): String {
    var s = (input ?: "").jsTrim().replace(TRAILING_SLASHES, "")
    if (s.isEmpty()) return OLLAMA_CLOUD
    if (!HTTP_SCHEME.containsMatchIn(s)) s = "https://$s"
    return s.replace(TRAILING_VERSION, "")
}

fun isOllamaCloud(server: String): Boolean = OLLAMA_CLOUD_HOST.matches(normalizeOllamaServer(server))

private fun jsString(element: JsonElement?): String =
    when (element) {
        null -> "undefined"
        is JsonNull -> "null"
        is JsonPrimitive -> element.content
        else -> "[object Object]"
    }

fun parseOllamaModels(body: JsonElement?): List<String> {
    val root = body as? JsonObject ?: return emptyList()
    val models = root["models"] as? JsonArray
    if (models != null && models.any { (it as? JsonObject)?.get("input_modalities") is JsonArray }) {
        return models
            .mapNotNull { it as? JsonObject }
            .filter { model ->
                val modalities = model["input_modalities"] as? JsonArray ?: return@filter false
                modalities.any { it.isJsonString() && (it as JsonPrimitive).content == "image" }
            }.map { jsString(it["slug"]) }
            .sorted()
    }
    val data = root["data"] as? JsonArray ?: return emptyList()
    return data
        .mapNotNull { (it as? JsonObject)?.get("id") }
        .filter { it.isJsonString() }
        .map { (it as JsonPrimitive).content }
        .sorted()
}

/** Ollama `/v1/models`, image-reading models only on Ollama Cloud (D96). Null when the server fails. */
suspend fun fetchOllamaModels(
    server: String,
    http: HttpTransport = HttpTransport(),
): List<String>? {
    val base = normalizeOllamaServer(server)
    val outcome = http.execute("GET", "$base/v1/models", emptyMap(), null, LLM_TIMEOUT_MS)
    if (outcome !is HttpOutcome.Response) return null
    if (outcome.status !in 200..299) return null
    val body = parseJsonOrNull(outcome.body) ?: return null
    return parseOllamaModels(body)
}
