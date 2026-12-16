package com.snapspend.core.llm

import com.snapspend.core.text.LOCALE_ORDER
import com.snapspend.core.text.jsTrim
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.floor

const val OPENROUTER_API = "https://openrouter.ai/api/v1"
const val DEFAULT_OPENROUTER_MODEL = "deepseek/deepseek-v4.1-flash"

val OPENROUTER_ENDPOINT =
    ChatEndpoint(
        name = "OpenRouter",
        baseUrl = OPENROUTER_API,
        flavor = ChatFlavor.OPENROUTER,
        headers = mapOf("X-Title" to "Snap Spend"),
    )

fun buildOpenRouterReceiptRequest(
    images: List<String>,
    categories: List<String>?,
    model: String,
): JsonObject = buildChatReceiptRequest(images, categories, model, ChatFlavor.OPENROUTER)

fun classifyOpenRouterError(
    status: Int,
    bodyText: String,
    model: String,
): GeminiError = classifyChatError(status, bodyText, model, "OpenRouter")

suspend fun extractReceiptOpenRouter(options: ReadOptions): GeminiResult<ExtractedReceipt> =
    extractReceiptChat(
        OPENROUTER_ENDPOINT,
        options.copy(model = options.model.jsTrim().ifEmpty { DEFAULT_OPENROUTER_MODEL }),
    )

data class OpenRouterKeyResult(
    val label: String?,
)

suspend fun testOpenRouterKey(
    apiKey: String,
    http: HttpTransport = HttpTransport(),
): GeminiResult<OpenRouterKeyResult> {
    val key = apiKey.jsTrim()
    if (key.isEmpty()) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.NO_KEY, "Enter an OpenRouter API key first."),
        )
    }
    val headers = LinkedHashMap<String, String>()
    headers["Authorization"] = "Bearer $key"
    headers.putAll(OPENROUTER_ENDPOINT.headers)
    val res =
        requestJson(
            JsonRequest(
                url = "$OPENROUTER_API/key",
                method = "GET",
                headers = headers,
                body = null,
                apiKey = key,
                name = "OpenRouter",
                model = "",
                http = http,
                timeoutMs = TEST_TIMEOUT_MS,
            ),
        )
    if (res is GeminiResult.Err) return GeminiResult.Err(res.error)
    val value = (res as GeminiResult.Ok).value
    val label = (value as? JsonObject)?.objectOrNull("data")?.stringOrNull("label")
    return GeminiResult.Ok(OpenRouterKeyResult(label))
}

data class ImageModel(
    val id: String,
    val name: String,
    val inputPerMillion: Double?,
    val structured: Boolean,
    val free: Boolean,
)

private fun jsNumber(element: JsonElement?): Double {
    if (element == null) return Double.NaN
    if (element is JsonNull) return 0.0
    if (element is JsonPrimitive) {
        if (!element.isString && element.content == "true") return 1.0
        if (!element.isString && element.content == "false") return 0.0
        val content = element.content
        if (content.isBlank()) return 0.0
        return content.toDoubleOrNull() ?: Double.NaN
    }
    return Double.NaN
}

fun parseImageModels(body: JsonElement?): List<ImageModel> {
    val root = body as? JsonObject ?: return emptyList()
    val data = root["data"] as? JsonArray ?: return emptyList()
    val out = mutableListOf<ImageModel>()
    for (raw in data) {
        val m = raw as? JsonObject ?: continue
        val id = m.stringOrNull("id") ?: continue
        val arch = m["architecture"] as? JsonObject
        val inputs = arch?.get("input_modalities") as? JsonArray
        val hasImage =
            inputs != null &&
                inputs.any { it.isJsonString() && (it as JsonPrimitive).content == "image" }
        if (!hasImage) continue
        if (id.endsWith(":batch")) continue
        if (id.startsWith("openrouter/")) continue
        val params =
            (m["supported_parameters"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                ?: emptyList()
        val price = jsNumber((m["pricing"] as? JsonObject)?.get("prompt"))
        val inputPerMillion =
            if (price.isFinite() && price >= 0) {
                floor(price * 1e6 * 1000 + 0.5) / 1000
            } else {
                null
            }
        out.add(
            ImageModel(
                id = id,
                name = m.stringOrNull("name") ?: id,
                inputPerMillion = inputPerMillion,
                structured = params.contains("structured_outputs"),
                free = id.endsWith(":free") || price == 0.0,
            ),
        )
    }
    return out.sortedWith(
        Comparator { a, b ->
            val structuredOrder = b.structured.compareTo(a.structured)
            if (structuredOrder != 0) return@Comparator structuredOrder
            val priceOrder =
                (a.inputPerMillion ?: 1e9).compareTo(b.inputPerMillion ?: 1e9)
            if (priceOrder != 0) return@Comparator priceOrder
            LOCALE_ORDER.compare(a.id, b.id)
        },
    )
}

suspend fun fetchImageModels(http: HttpTransport = HttpTransport()): List<ImageModel>? {
    val outcome =
        http.execute(
            method = "GET",
            url = "$OPENROUTER_API/models",
            headers = emptyMap(),
            body = null,
            timeoutMs = LLM_TIMEOUT_MS,
        )
    if (outcome !is HttpOutcome.Response) return null
    if (outcome.status !in 200..299) return null
    val value = parseJsonOrNull(outcome.body) ?: return null
    return parseImageModels(value)
}
