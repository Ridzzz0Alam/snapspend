package com.snapspend.core.llm

import com.snapspend.core.receipt.RECEIPT_RESPONSE_SCHEMA
import com.snapspend.core.receipt.buildReceiptPrompt
import com.snapspend.core.text.jsTrim
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val ANTHROPIC_API = "https://api.anthropic.com/v1"
const val ANTHROPIC_VERSION = "2026-10-21"
private const val MAX_TOKENS = 16_000
const val ANTHROPIC_RETRY_DELAY_MS = 2_000L

data class MessagesEndpoint(
    val name: String,
    val baseUrl: String,
)

val ANTHROPIC_ENDPOINT = MessagesEndpoint("Anthropic", ANTHROPIC_API)

fun toAnthropicSchema(schema: JsonObject): JsonObject {
    val type = (schema.stringOrNull("type") ?: "").lowercase()
    val nullable = schema["nullable"].jsTruthy()
    val enumValues = schema["enum"] as? JsonArray
    val out =
        buildJsonObject {
            put("type", type)
            if (enumValues != null) put("enum", enumValues)
            if (type == "object") {
                val properties = schema["properties"] as? JsonObject
                if (properties != null) {
                    put(
                        "properties",
                        JsonObject(
                            properties.entries.associate { (key, value) ->
                                key to toAnthropicSchema(value as? JsonObject ?: JsonObject(emptyMap()))
                            },
                        ),
                    )
                    put(
                        "required",
                        JsonArray(properties.keys.map { JsonPrimitive(it) }),
                    )
                    put("additionalProperties", false)
                }
            }
            if (type == "array") {
                val items = schema["items"] as? JsonObject
                if (items != null) put("items", toAnthropicSchema(items))
            }
        }
    return if (nullable) {
        buildJsonObject {
            put(
                "anyOf",
                buildJsonArray {
                    add(out)
                    add(buildJsonObject { put("type", "null") })
                },
            )
        }
    } else {
        out
    }
}

val RECEIPT_ANTHROPIC_SCHEMA: JsonObject by lazy { toAnthropicSchema(RECEIPT_RESPONSE_SCHEMA) }

fun anthropicBodies(
    images: List<String>,
    categories: List<String>?,
    model: String,
): List<JsonObject> {
    val base =
        buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    images.forEach { data ->
                                        add(
                                            buildJsonObject {
                                                put("type", "image")
                                                put(
                                                    "source",
                                                    buildJsonObject {
                                                        put("type", "base64")
                                                        put("media_type", "image/jpeg")
                                                        put("data", data)
                                                    },
                                                )
                                            },
                                        )
                                    }
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put(
                                                "text",
                                                if (categories == null) {
                                                    buildReceiptPrompt()
                                                } else {
                                                    buildReceiptPrompt(categories)
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }
    val format =
        buildJsonObject {
            put("type", "json_schema")
            put("schema", RECEIPT_ANTHROPIC_SCHEMA)
        }
    return listOf(
        buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            put("messages", base["messages"]!!)
            put(
                "output_config",
                buildJsonObject {
                    put("effort", "low")
                    put("format", format)
                },
            )
        },
        buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            put("messages", base["messages"]!!)
            put(
                "output_config",
                buildJsonObject {
                    put("format", format)
                },
            )
        },
        base,
    )
}

fun anthropicHeaders(apiKey: String): Map<String, String> =
    linkedMapOf(
        "Content-Type" to "application/json",
        "x-api-key" to apiKey,
        "anthropic-version" to ANTHROPIC_VERSION,
    )

fun messageAnswerText(body: JsonElement?): GeminiResult<AnswerText> {
    val root = body as? JsonObject ?: JsonObject(emptyMap())
    val stop = root.stringOrNull("stop_reason")
    if (stop == "refusal") {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.BLOCKED,
                detail = stop,
                message = "The model refused to read this image.",
            ),
        )
    }
    val content = root["content"] as? JsonArray
    val text =
        content
            ?.map { part ->
                val obj = part as? JsonObject
                if (obj != null && obj.stringOrNull("type") == "text") {
                    obj.stringOrNull("text") ?: ""
                } else {
                    ""
                }
            }?.joinToString("")
            ?: ""
    if (text.jsTrim().isEmpty()) {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.EMPTY_RESPONSE,
                detail = stop,
                message = "The model sent an empty answer. Try again.",
            ),
        )
    }
    return GeminiResult.Ok(AnswerText(text = text, truncated = stop == "max_tokens"))
}

suspend fun extractReceiptAnthropic(
    endpoint: MessagesEndpoint,
    options: ReadOptions,
): GeminiResult<ExtractedReceipt> {
    val key = options.apiKey.jsTrim()
    val missing = missingInput(endpoint.name, key, false, options.images)
    if (missing != null) return GeminiResult.Err(missing)
    val modelName = options.model.jsTrim()
    val response =
        sendWithFallbacks(
            anthropicBodies(options.images, options.categories, modelName),
            { body ->
                requestJson(
                    JsonRequest(
                        url = "${endpoint.baseUrl}/messages",
                        method = "POST",
                        headers = anthropicHeaders(key),
                        body = body,
                        apiKey = key,
                        name = endpoint.name,
                        model = modelName,
                        http = options.http,
                        timeoutMs = options.timeoutMs,
                    ),
                )
            },
            options.retryDelayMs,
            options.sleep,
        )
    if (response is GeminiResult.Err) return response
    val answer = messageAnswerText((response as GeminiResult.Ok).value)
    if (answer is GeminiResult.Err) return answer
    val (text, truncated) = (answer as GeminiResult.Ok).value
    return receiptFromText(text, truncated)
}

suspend fun testAnthropicModel(
    endpoint: MessagesEndpoint,
    apiKey: String,
    model: String,
    http: HttpTransport = HttpTransport(),
): GeminiResult<ModelTestResult> {
    val key = apiKey.jsTrim()
    if (key.isEmpty()) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.NO_KEY, "Enter a ${endpoint.name} API key first."),
        )
    }
    val body =
        buildJsonObject {
            put("model", model)
            put("max_tokens", 256)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", "Reply with the word OK.")
                        },
                    )
                },
            )
        }
    val res =
        requestJson(
            JsonRequest(
                url = "${endpoint.baseUrl}/messages",
                method = "POST",
                headers = anthropicHeaders(key),
                body = body,
                apiKey = key,
                name = endpoint.name,
                model = model,
                http = http,
                timeoutMs = TEST_TIMEOUT_MS,
            ),
        )
    return when (res) {
        is GeminiResult.Ok -> GeminiResult.Ok(ModelTestResult(model))
        is GeminiResult.Err -> GeminiResult.Err(res.error)
    }
}
