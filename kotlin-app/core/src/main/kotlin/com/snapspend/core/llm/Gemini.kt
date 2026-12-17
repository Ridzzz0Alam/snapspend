package com.snapspend.core.llm

import com.snapspend.core.receipt.GeminiReceipt
import com.snapspend.core.receipt.RECEIPT_RESPONSE_SCHEMA
import com.snapspend.core.receipt.ValidationResult
import com.snapspend.core.receipt.buildReceiptPrompt
import com.snapspend.core.receipt.validateReceipt
import com.snapspend.core.text.jsTrim
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta"
const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
const val TEST_KEY_TIMEOUT_MS = 30_000L
const val RECEIPT_TIMEOUT_MS = 90_000L
const val RETRY_DELAY_MS = 2_000L

/** Used for the second try when the chosen model is busy, slow or out of quota (D122). */
const val FALLBACK_GEMINI_MODEL = "gemini-3.6-flash"

/** A healthy read takes 4 to 20 s: after this the fallback gets its turn (D123). */
const val FIRST_TRY_TIMEOUT_MS = 25_000L

/** Limit for the second try, so a failed read ends after about 70 s in all. */
const val SECOND_TRY_TIMEOUT_MS = 45_000L

enum class GeminiErrorKind {
    NO_KEY,
    BAD_KEY,
    BAD_REQUEST,
    MODEL_NOT_FOUND,
    RATE_LIMITED,
    SERVER,
    NETWORK,
    TIMEOUT,
    BAD_RESPONSE,
    BLOCKED,
    EMPTY_RESPONSE,
    INVALID_RECEIPT,
    IMAGE,
}

data class GeminiError(
    val kind: GeminiErrorKind,
    val message: String,
    val status: Int? = null,
    val detail: String? = null,
    val issues: List<String>? = null,
    val rawText: String? = null,
)

sealed interface GeminiResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : GeminiResult<T>

    data class Err(
        val error: GeminiError,
    ) : GeminiResult<Nothing>
}

data class ModelTestResult(
    val model: String,
)

data class GeminiRequestOptions(
    val apiKey: String,
    val model: String,
    val http: HttpTransport = HttpTransport(),
    val timeoutMs: Long = 60_000L,
) {
    override fun toString(): String = "GeminiRequestOptions(model=$model, timeoutMs=$timeoutMs, apiKey=[key])"
}

data class AnswerText(
    val text: String,
    val truncated: Boolean,
)

data class ExtractedReceipt(
    val receipt: GeminiReceipt,
    val rawJson: String,
)

private const val MAX_DETAIL = 300

private fun encodeURIComponent(value: String): String {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val out = StringBuilder(bytes.size)
    for (byte in bytes) {
        val c = (byte.toInt() and 0xFF).toChar()
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-_.!~*'()") {
            out.append(c)
        } else {
            out.append('%')
            out.append(HEX_DIGITS[(byte.toInt() shr 4) and 0xF])
            out.append(HEX_DIGITS[byte.toInt() and 0xF])
        }
    }
    return out.toString()
}

private const val HEX_DIGITS = "0123456789ABCDEF"

fun generateContentUrl(model: String): String = "$GEMINI_API_BASE/models/${encodeURIComponent(model)}:generateContent"

private data class ApiError(
    val message: String?,
    val reasons: List<String>,
)

private fun parseApiError(bodyText: String): ApiError {
    val parsed = parseJsonOrNull(bodyText) as? JsonObject ?: return ApiError(null, emptyList())
    val error = parsed.objectOrNull("error") ?: return ApiError(null, emptyList())
    val message = error.stringOrNull("message")?.take(MAX_DETAIL)
    val reasons =
        error
            .arrayOrNull("details")
            ?.mapNotNull { detail -> (detail as? JsonObject)?.stringOrNull("reason") }
            ?: emptyList()
    return ApiError(message, reasons)
}

private val API_KEY_MESSAGE = Regex("api key", RegexOption.IGNORE_CASE)

fun classifyHttpError(
    status: Int,
    bodyText: String,
    model: String,
): GeminiError {
    val api = parseApiError(bodyText)
    val detail = api.message
    val keyProblem =
        api.reasons.any { it.startsWith("API_KEY") } ||
            API_KEY_MESSAGE.containsMatchIn(api.message ?: "")
    return when {
        status == 403 || (status == 400 && keyProblem) || status == 401 ->
            GeminiError(
                kind = GeminiErrorKind.BAD_KEY,
                status = status,
                detail = detail,
                message = "The Gemini API key was rejected. Check it in Settings.",
            )
        status == 404 ->
            GeminiError(
                kind = GeminiErrorKind.MODEL_NOT_FOUND,
                status = status,
                detail = detail,
                message = "Gemini model \"$model\" was not found. Check the model name in Settings.",
            )
        status == 429 ->
            GeminiError(
                kind = GeminiErrorKind.RATE_LIMITED,
                status = status,
                detail = detail,
                message = "Gemini is busy or the free quota is used up. Try again in a minute.",
            )
        status >= 500 ->
            GeminiError(
                kind = GeminiErrorKind.SERVER,
                status = status,
                detail = detail,
                message = "Gemini had a server problem. Try again shortly.",
            )
        else ->
            GeminiError(
                kind = GeminiErrorKind.BAD_REQUEST,
                status = status,
                detail = detail,
                message = "Gemini refused the request (HTTP $status).",
            )
    }
}

private fun redact(
    error: GeminiError,
    apiKey: String,
): GeminiError {
    val detail = error.detail ?: return error
    if (apiKey.isEmpty() || !detail.contains(apiKey)) return error
    return error.copy(detail = detail.replace(apiKey, "[key]"))
}

suspend fun postGenerateContent(
    body: JsonElement,
    options: GeminiRequestOptions,
): GeminiResult<JsonElement> {
    val outcome =
        options.http.execute(
            method = "POST",
            url = generateContentUrl(options.model),
            headers = mapOf("x-goog-api-key" to options.apiKey, "Content-Type" to "application/json"),
            body = body.toString(),
            timeoutMs = options.timeoutMs,
        )
    return when (outcome) {
        is HttpOutcome.Failure ->
            if (outcome.timedOut) {
                GeminiResult.Err(
                    GeminiError(
                        kind = GeminiErrorKind.TIMEOUT,
                        message = "Gemini took too long to answer. Try again.",
                    ),
                )
            } else {
                GeminiResult.Err(
                    redact(
                        GeminiError(
                            kind = GeminiErrorKind.NETWORK,
                            message = "Could not reach Gemini. Check the internet connection.",
                            detail = outcome.message?.take(MAX_DETAIL),
                        ),
                        options.apiKey,
                    ),
                )
            }
        is HttpOutcome.Response -> {
            if (outcome.status !in 200..299) {
                GeminiResult.Err(
                    redact(
                        classifyHttpError(outcome.status, outcome.body, options.model),
                        options.apiKey,
                    ),
                )
            } else {
                val value = parseJsonOrNull(outcome.body)
                if (value == null) {
                    GeminiResult.Err(
                        GeminiError(
                            kind = GeminiErrorKind.BAD_RESPONSE,
                            status = outcome.status,
                            message = "Gemini sent a response the app could not read.",
                        ),
                    )
                } else {
                    GeminiResult.Ok(value)
                }
            }
        }
    }
}

suspend fun testApiKey(
    apiKey: String,
    model: String,
    http: HttpTransport = HttpTransport(),
    timeoutMs: Long = TEST_KEY_TIMEOUT_MS,
): GeminiResult<ModelTestResult> {
    val key = apiKey.jsTrim()
    val modelName = model.jsTrim().ifEmpty { DEFAULT_GEMINI_MODEL }
    if (key.isEmpty()) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.NO_KEY, "Enter a Gemini API key first."),
        )
    }
    val body =
        buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("text", "Reply with the single word OK.")
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }
    val result =
        postGenerateContent(
            body,
            GeminiRequestOptions(apiKey = key, model = modelName, http = http, timeoutMs = timeoutMs),
        )
    return when (result) {
        is GeminiResult.Ok -> GeminiResult.Ok(ModelTestResult(modelName))
        is GeminiResult.Err -> GeminiResult.Err(result.error)
    }
}

private val GEMINI_3 = Regex("^gemini-3")

fun receiptThinkingConfig(model: String): JsonObject? =
    if (GEMINI_3.containsMatchIn(model.jsTrim())) {
        buildJsonObject { put("thinkingLevel", "low") }
    } else {
        null
    }

fun buildReceiptRequest(
    images: List<String>,
    categories: List<String>? = null,
    model: String = DEFAULT_GEMINI_MODEL,
): JsonObject {
    val thinkingConfig = receiptThinkingConfig(model)
    return buildJsonObject {
        put(
            "contents",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put(
                            "parts",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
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
                                            put(
                                                "inline_data",
                                                buildJsonObject {
                                                    put("mime_type", "image/jpeg")
                                                    put("data", data)
                                                },
                                            )
                                        },
                                    )
                                }
                            },
                        )
                    },
                )
            },
        )
        put(
            "generationConfig",
            buildJsonObject {
                put("temperature", 0.1)
                put("responseMimeType", "application/json")
                put("responseSchema", RECEIPT_RESPONSE_SCHEMA)
                if (thinkingConfig != null) put("thinkingConfig", thinkingConfig)
            },
        )
    }
}

private val BLOCKED_FINISH = setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")

fun answerText(body: JsonElement?): GeminiResult<AnswerText> {
    val root = body as? JsonObject ?: JsonObject(emptyMap())
    val blockReason =
        root.objectOrNull("promptFeedback")?.stringOrNull("blockReason")?.takeIf { it.isNotEmpty() }
    if (blockReason != null) {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.BLOCKED,
                detail = blockReason,
                message = "Gemini refused to read this image.",
            ),
        )
    }
    val candidate = root.arrayOrNull("candidates")?.firstOrNull() as? JsonObject
    val finish = candidate?.stringOrNull("finishReason")
    if (finish != null && finish in BLOCKED_FINISH) {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.BLOCKED,
                detail = finish,
                message = "Gemini refused to read this image.",
            ),
        )
    }
    val parts = candidate?.objectOrNull("content")?.arrayOrNull("parts")
    val text =
        parts
            ?.mapNotNull { part ->
                val obj = part as? JsonObject ?: return@mapNotNull null
                if (obj["thought"].jsTruthy()) return@mapNotNull null
                obj.stringOrNull("text")
            }?.joinToString("")
            ?: ""
    if (text.jsTrim().isEmpty()) {
        return GeminiResult.Err(
            GeminiError(
                kind = GeminiErrorKind.EMPTY_RESPONSE,
                detail = finish,
                message = "Gemini sent an empty answer. Try again.",
            ),
        )
    }
    return GeminiResult.Ok(AnswerText(text = text, truncated = finish == "MAX_TOKENS"))
}

private val RETRYABLE = setOf(GeminiErrorKind.RATE_LIMITED, GeminiErrorKind.SERVER, GeminiErrorKind.TIMEOUT)

suspend fun extractReceipt(
    apiKey: String,
    model: String,
    images: List<String>,
    categories: List<String>? = null,
    http: HttpTransport = HttpTransport(),
    timeoutMs: Long = RECEIPT_TIMEOUT_MS,
    retryDelayMs: Long = RETRY_DELAY_MS,
    sleep: suspend (Long) -> Unit = { delay(it) },
): GeminiResult<ExtractedReceipt> {
    val key = apiKey.jsTrim()
    val modelName = model.jsTrim().ifEmpty { DEFAULT_GEMINI_MODEL }
    if (key.isEmpty()) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.NO_KEY, "Add your Gemini API key in Settings first."),
        )
    }
    if (images.isEmpty()) {
        return GeminiResult.Err(
            GeminiError(GeminiErrorKind.BAD_REQUEST, "No receipt image to read."),
        )
    }

    suspend fun ask(
        askModel: String,
        askTimeoutMs: Long,
    ): GeminiResult<JsonElement> =
        postGenerateContent(
            buildReceiptRequest(images, categories, askModel),
            GeminiRequestOptions(apiKey = key, model = askModel, http = http, timeoutMs = askTimeoutMs),
        )

    var response = ask(modelName, minOf(timeoutMs, FIRST_TRY_TIMEOUT_MS))
    if (response is GeminiResult.Err && response.error.kind in RETRYABLE) {
        sleep(retryDelayMs)
        response = ask(FALLBACK_GEMINI_MODEL, minOf(timeoutMs, SECOND_TRY_TIMEOUT_MS))
    }
    if (response is GeminiResult.Err) return response

    val answer = answerText((response as GeminiResult.Ok).value)
    if (answer is GeminiResult.Err) return answer
    val (text, truncated) = (answer as GeminiResult.Ok).value

    return when (val validated = validateReceipt(text)) {
        is ValidationResult.Invalid ->
            GeminiResult.Err(
                GeminiError(
                    kind = GeminiErrorKind.INVALID_RECEIPT,
                    message =
                        if (truncated) {
                            "Gemini’s answer was cut off (receipt too long). Try again, or edit it by hand."
                        } else {
                            "${validated.error} You can retry or edit it by hand."
                        },
                    issues = validated.issues,
                    rawText = text,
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
