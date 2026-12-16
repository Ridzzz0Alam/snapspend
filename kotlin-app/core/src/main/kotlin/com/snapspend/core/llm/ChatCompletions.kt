package com.snapspend.core.llm

import com.snapspend.core.receipt.RECEIPT_RESPONSE_SCHEMA
import com.snapspend.core.receipt.ValidationResult
import com.snapspend.core.receipt.buildReceiptPrompt
import com.snapspend.core.receipt.validateReceipt
import com.snapspend.core.text.JS_SPACE_CHARS
import com.snapspend.core.text.jsTrim
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val LLM_TIMEOUT_MS = 90_000L
const val TEST_TIMEOUT_MS = 30_000L
const val CHAT_RETRY_DELAY_MS = 2_000L
private const val MAX_DETAIL = 300

enum class ChatFlavor {
    OPENROUTER,
    OPENAI,
    GENERIC,
}

data class ChatEndpoint(
    val name: String,
    val baseUrl: String,
    val flavor: ChatFlavor,
    val keyOptional: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
)

fun toJsonSchema(schema: JsonObject): JsonObject {
    val type = (schema.stringOrNull("type") ?: "").lowercase()
    val nullable = schema["nullable"].jsTruthy()
    val enumValues = schema["enum"] as? JsonArray
    return buildJsonObject {
        if (nullable) {
            put(
                "type",
                buildJsonArray {
                    add(JsonPrimitive(type))
                    add(JsonPrimitive("null"))
                },
            )
        } else {
            put("type", type)
        }
        if (enumValues != null) {
            put(
                "enum",
                if (nullable) {
                    JsonArray(enumValues + JsonNull)
                } else {
                    enumValues
                },
            )
        }
        if (type == "object") {
            val properties = schema["properties"] as? JsonObject
            if (properties != null) {
                put(
                    "properties",
                    JsonObject(
                        properties.entries.associate { (key, value) ->
                            key to toJsonSchema(value as? JsonObject ?: JsonObject(emptyMap()))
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
            if (items != null) {
                put("items", toJsonSchema(items))
            }
        }
    }
}

val RECEIPT_JSON_SCHEMA: JsonObject by lazy { toJsonSchema(RECEIPT_RESPONSE_SCHEMA) }

private fun receiptMessages(
    images: List<String>,
    categories: List<String>?,
): JsonArray =
    buildJsonArray {
        add(
            buildJsonObject {
                put("role", "user")
                put(
                    "content",
                    buildJsonArray {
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
                        images.forEach { data ->
                            add(
                                buildJsonObject {
                                    put("type", "image_url")
                                    put(
                                        "image_url",
                                        buildJsonObject {
                                            put("url", "data:image/jpeg;base64,$data")
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            },
        )
    }

private val RESPONSE_FORMAT: JsonObject by lazy {
    buildJsonObject {
        put("type", "json_schema")
        put(
            "json_schema",
            buildJsonObject {
                put("name", "receipt")
                put("strict", true)
                put("schema", RECEIPT_JSON_SCHEMA)
            },
        )
    }
}

fun buildChatReceiptRequest(
    images: List<String>,
    categories: List<String>?,
    model: String,
    flavor: ChatFlavor = ChatFlavor.OPENROUTER,
): JsonObject {
    val messages = receiptMessages(images, categories)
    return buildJsonObject {
        put("model", model)
        put("messages", messages)
        when (flavor) {
            ChatFlavor.OPENAI -> {
                put("response_format", RESPONSE_FORMAT)
                put("reasoning_effort", "low")
            }
            ChatFlavor.GENERIC -> {
                put("temperature", 0.1)
                put("response_format", RESPONSE_FORMAT)
                put("reasoning_effort", "low")
            }
            ChatFlavor.OPENROUTER -> {
                put("temperature", 0.1)
                put("response_format", RESPONSE_FORMAT)
                put(
                    "reasoning",
                    buildJsonObject {
                        put("effort", "low")
                        put("exclude", true)
                    },
                )
            }
        }
    }
}

fun chatBodies(
    images: List<String>,
    categories: List<String>?,
    model: String,
    flavor: ChatFlavor,
): List<JsonObject> {
    val messages = receiptMessages(images, categories)
    return listOf(
        buildChatReceiptRequest(images, categories, model, flavor),
        buildJsonObject {
            put("model", model)
            put("messages", messages)
            put("response_format", RESPONSE_FORMAT)
        },
        buildJsonObject {
            put("model", model)
            put("messages", messages)
        },
    )
}

private fun apiErrorMessage(bodyText: String): String? {
    val parsed = parseJsonOrNull(bodyText)
    if (parsed == null) return bodyText.takeIf { it.isNotEmpty() }?.take(MAX_DETAIL)
    val root = parsed as? JsonObject ?: return null
    val error = root["error"] ?: return null
    if (error is JsonNull) return null
    val primitive = error as? JsonPrimitive
    if (primitive != null) {
        return if (primitive.isString) primitive.content.take(MAX_DETAIL) else null
    }
    if (error is JsonObject) {
        return error.stringOrNull("message")?.take(MAX_DETAIL)
    }
    return null
}

private val UNKNOWN_MODEL =
    Regex(
        "model[^.]*(not found|does not exist|not exist|not a valid|invalid model|unknown|not supported by)" +
            "|(not a valid|unknown|invalid|no such) model|model_not_found",
        RegexOption.IGNORE_CASE,
    )

private val CREDITS_GONE = Regex("insufficient_quota|credit balance|out of credits", RegexOption.IGNORE_CASE)

fun classifyChatError(
    status: Int,
    bodyText: String,
    model: String,
    name: String,
): GeminiError {
    val detail = apiErrorMessage(bodyText)

    fun error(
        kind: GeminiErrorKind,
        message: String,
    ): GeminiError = GeminiError(kind = kind, status = status, detail = detail, message = message)

    if (status == 401 || status == 403) {
        return error(GeminiErrorKind.BAD_KEY, "The $name API key was rejected. Check it in Settings.")
    }
    if (status == 402 || CREDITS_GONE.containsMatchIn(bodyText)) {
        return error(
            GeminiErrorKind.BAD_REQUEST,
            "Your $name credits are used up. Add credits or pick another model.",
        )
    }
    if (status == 404 || (status == 400 && detail != null && UNKNOWN_MODEL.containsMatchIn(detail))) {
        return error(GeminiErrorKind.MODEL_NOT_FOUND, "$name has no model \"$model\". Pick one in Settings.")
    }
    if (status == 429) {
        return error(GeminiErrorKind.RATE_LIMITED, "$name is busy. Try again in a minute.")
    }
    if (status == 408 || status >= 500) {
        return error(GeminiErrorKind.SERVER, "The model had a server problem. Try again shortly.")
    }
    return error(GeminiErrorKind.BAD_REQUEST, "$name refused the request (HTTP $status).")
}

fun redactKey(
    error: GeminiError,
    apiKey: String,
): GeminiError {
    val detail = error.detail ?: return error
    if (apiKey.isEmpty() || !detail.contains(apiKey)) return error
    return error.copy(detail = detail.replace(apiKey, "[key]"))
}

data class JsonRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val body: JsonElement?,
    val apiKey: String,
    val name: String,
    val model: String,
    val http: HttpTransport = HttpTransport(),
    val timeoutMs: Long = LLM_TIMEOUT_MS,
) {
    // headers carry the key too, so neither is printed.
    override fun toString(): String = "JsonRequest(method=$method, url=$url, name=$name, model=$model, apiKey=[key])"
}

suspend fun requestJson(request: JsonRequest): GeminiResult<JsonElement> {
    val outcome =
        request.http.execute(
            method = request.method,
            url = request.url,
            headers = request.headers,
            body = request.body?.toString(),
            timeoutMs = request.timeoutMs,
        )
    return when (outcome) {
        is HttpOutcome.Failure ->
            if (outcome.timedOut) {
                GeminiResult.Err(
                    GeminiError(
                        kind = GeminiErrorKind.TIMEOUT,
                        message = "The model took too long to answer. Try again.",
                    ),
                )
            } else {
                GeminiResult.Err(
                    redactKey(
                        GeminiError(
                            kind = GeminiErrorKind.NETWORK,
                            message = "Could not reach ${request.name}. Check the internet connection.",
                            detail = outcome.message?.take(MAX_DETAIL),
                        ),
                        request.apiKey,
                    ),
                )
            }
        is HttpOutcome.Response -> {
            if (outcome.status !in 200..299) {
                GeminiResult.Err(
                    redactKey(
                        classifyChatError(outcome.status, outcome.body, request.model, request.name),
                        request.apiKey,
                    ),
                )
            } else {
                val value = parseJsonOrNull(outcome.body)
                if (value == null) {
                    GeminiResult.Err(
                        GeminiError(
                            kind = GeminiErrorKind.BAD_RESPONSE,
                            status = outcome.status,
                            message = "${request.name} sent a response the app could not read.",
                        ),
                    )
                } else {
                    val upstream = (value as? JsonObject)?.objectOrNull("error")
                    if (upstream != null) {
                        val codeElement = upstream["code"]
                        val code =
                            if (codeElement is JsonPrimitive && !codeElement.isString) {
                                codeElement.content.toDoubleOrNull()?.toInt() ?: 502
                            } else {
                                502
                            }
                        GeminiResult.Err(
                            redactKey(
                                classifyChatError(code, value.toString(), request.model, request.name),
                                request.apiKey,
                            ),
                        )
                    } else {
                        GeminiResult.Ok(value)
                    }
                }
            }
        }
    }
}

fun chatHeaders(
    endpoint: ChatEndpoint,
    apiKey: String,
): Map<String, String> {
    val headers = LinkedHashMap<String, String>()
    headers["Content-Type"] = "application/json"
    if (apiKey.isNotEmpty()) headers["Authorization"] = "Bearer $apiKey"
    headers.putAll(endpoint.headers)
    return headers
}

fun chatAnswerText(body: JsonElement?): GeminiResult<AnswerText> {
    val root = body as? JsonObject ?: JsonObject(emptyMap())
    val choice = root.arrayOrNull("choices")?.firstOrNull() as? JsonObject
    val finish = choice?.stringOrNull("finish_reason")
    val message = choice?.objectOrNull("message")
    val refusalRaw = message?.get("refusal")
    val refusal = refusalRaw?.stringValueOrNull()
    if (refusalRaw.jsTruthy() || finish == "content_filter") {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.BLOCKED,
                detail = refusal ?: finish,
                message = "The model refused to read this image.",
            ),
        )
    }
    val content = message?.get("content")
    val text =
        when {
            content is JsonPrimitive && content.isString -> content.content
            content is JsonArray ->
                content.mapNotNull { part -> (part as? JsonObject)?.stringOrNull("text") }.joinToString("")
            else -> ""
        }
    if (text.jsTrim().isEmpty()) {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.EMPTY_RESPONSE,
                detail = finish,
                message = "The model sent an empty answer. Try again.",
            ),
        )
    }
    return GeminiResult.Ok(AnswerText(text = text, truncated = finish == "length"))
}

private val FENCED_JSON = Regex("```(?:json)?[$JS_SPACE_CHARS]*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

fun extractJsonText(text: String): String {
    val fenced = FENCED_JSON.find(text)
    val inner = (fenced?.groupValues?.get(1) ?: text).jsTrim()
    val start = inner.indexOf('{')
    val end = inner.lastIndexOf('}')
    return if (start >= 0 && end > start) inner.substring(start, end + 1) else inner
}

private val GEMINI_WORD = Regex("^Gemini")

fun receiptFromText(
    raw: String,
    truncated: Boolean,
): GeminiResult<ExtractedReceipt> {
    val text = extractJsonText(raw)
    return when (val validated = validateReceipt(text)) {
        is ValidationResult.Invalid ->
            GeminiResult.Err(
                GeminiError(
                    kind = GeminiErrorKind.INVALID_RECEIPT,
                    message =
                        if (truncated) {
                            "The answer was cut off (receipt too long). Try again, or edit it by hand."
                        } else {
                            "${validated.error.replace(GEMINI_WORD, "The model")} You can retry or edit it by hand."
                        },
                    issues = validated.issues,
                    rawText = raw,
                ),
            )
        is ValidationResult.Ok ->
            GeminiResult.Ok(
                ExtractedReceipt(
                    receipt = validated.data,
                    rawJson = text,
                ),
            )
    }
}

private val RETRYABLE = setOf(GeminiErrorKind.RATE_LIMITED, GeminiErrorKind.SERVER, GeminiErrorKind.TIMEOUT)

val defaultSleep: suspend (Long) -> Unit = { delay(it) }

suspend fun sendWithFallbacks(
    bodies: List<JsonObject>,
    send: suspend (JsonObject) -> GeminiResult<JsonElement>,
    retryDelayMs: Long,
    sleep: suspend (Long) -> Unit,
): GeminiResult<JsonElement> {
    var retried = false
    var response: GeminiResult<JsonElement> =
        GeminiResult.Err(GeminiError(GeminiErrorKind.BAD_REQUEST, "Nothing to send."))
    var index = 0
    while (index < bodies.size) {
        response = send(bodies[index])
        if (response is GeminiResult.Ok) return response
        val error = (response as GeminiResult.Err).error
        if (error.kind in RETRYABLE && !retried) {
            retried = true
            sleep(retryDelayMs)
            continue
        }
        if (error.kind == GeminiErrorKind.BAD_REQUEST && error.status == 400) {
            index++
            continue
        }
        return response
    }
    return response
}

internal fun missingInput(
    name: String,
    key: String,
    keyOptional: Boolean,
    images: List<String>,
): GeminiError? {
    if (key.isEmpty() && !keyOptional) {
        return GeminiError(GeminiErrorKind.NO_KEY, "Add your $name API key in Settings first.")
    }
    if (images.isEmpty()) {
        return GeminiError(GeminiErrorKind.BAD_REQUEST, "No receipt image to read.")
    }
    return null
}

data class ReadOptions(
    val apiKey: String,
    val model: String,
    val images: List<String>,
    val categories: List<String>? = null,
    val http: HttpTransport = HttpTransport(),
    val timeoutMs: Long = LLM_TIMEOUT_MS,
    val retryDelayMs: Long = CHAT_RETRY_DELAY_MS,
    val sleep: suspend (Long) -> Unit = defaultSleep,
) {
    override fun toString(): String = "ReadOptions(model=$model, images=${images.size}, apiKey=[key])"
}

suspend fun extractReceiptChat(
    endpoint: ChatEndpoint,
    options: ReadOptions,
): GeminiResult<ExtractedReceipt> {
    val key = options.apiKey.jsTrim()
    val missing = missingInput(endpoint.name, key, endpoint.keyOptional, options.images)
    if (missing != null) return GeminiResult.Err(missing)
    val modelName = options.model.jsTrim()
    val response =
        sendWithFallbacks(
            chatBodies(options.images, options.categories, modelName, endpoint.flavor),
            { body ->
                requestJson(
                    JsonRequest(
                        url = "${endpoint.baseUrl}/chat/completions",
                        method = "POST",
                        headers = chatHeaders(endpoint, key),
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
    val answer = chatAnswerText((response as GeminiResult.Ok).value)
    if (answer is GeminiResult.Err) return answer
    val (text, truncated) = (answer as GeminiResult.Ok).value
    return receiptFromText(text, truncated)
}

suspend fun testChatModel(
    endpoint: ChatEndpoint,
    apiKey: String,
    model: String,
    http: HttpTransport = HttpTransport(),
): GeminiResult<ModelTestResult> {
    val key = apiKey.jsTrim()
    if (key.isEmpty() && !endpoint.keyOptional) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.NO_KEY, "Enter a ${endpoint.name} API key first."),
        )
    }
    val body =
        buildJsonObject {
            put("model", model)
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
                url = "${endpoint.baseUrl}/chat/completions",
                method = "POST",
                headers = chatHeaders(endpoint, key),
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
