package com.snapspend.core.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.util.concurrent.TimeUnit
import kotlin.test.fail

data class SeenRequest(
    val method: String,
    val url: String,
    val headers: Headers,
    val body: String?,
)

class RecordingInterceptor(
    private val target: HttpUrl,
) : Interceptor {
    val seen = mutableListOf<SeenRequest>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val buffer = Buffer()
        request.body?.writeTo(buffer)
        seen.add(
            SeenRequest(
                method = request.method,
                url = request.url.toString(),
                headers = request.headers,
                body = if (request.body == null) null else buffer.readUtf8(),
            ),
        )
        val newUrl =
            request.url
                .newBuilder()
                .scheme(target.scheme)
                .host(target.host)
                .port(target.port)
                .build()
        return chain.proceed(request.newBuilder().url(newUrl).build())
    }
}

class LlmServer : AutoCloseable {
    private val server = MockWebServer()
    private val recorder: RecordingInterceptor
    val http: HttpTransport

    init {
        server.start()
        recorder = RecordingInterceptor(server.url("/"))
        val client =
            OkHttpClient
                .Builder()
                .connectTimeout(0, TimeUnit.MILLISECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .addInterceptor(recorder)
                .build()
        http = HttpTransport(client)
    }

    val requests: List<SeenRequest>
        get() = recorder.seen.toList()

    fun enqueue(
        status: Int,
        body: String,
        delayMs: Long? = null,
    ) {
        val response =
            MockResponse()
                .setResponseCode(status)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        if (delayMs != null) response.setBodyDelay(delayMs, TimeUnit.MILLISECONDS)
        server.enqueue(response)
    }

    override fun close() {
        server.shutdown()
    }
}

fun testServer(block: suspend (LlmServer) -> Unit) {
    val server = LlmServer()
    try {
        runBlocking { block(server) }
    } finally {
        server.close()
    }
}

fun parseJson(text: String): JsonElement = Json.parseToJsonElement(text)

fun parseObject(text: String?): JsonObject = parseJson(text ?: fail("no body")) as JsonObject

fun <T> GeminiResult<T>.okOrFail(): T =
    when (this) {
        is GeminiResult.Ok -> value
        is GeminiResult.Err -> fail("Expected ok, got ${error.kind}: ${error.message}")
    }

fun <T> GeminiResult<T>.errOrFail(): GeminiError =
    when (this) {
        is GeminiResult.Err -> error
        is GeminiResult.Ok -> fail("Expected an error, got $value")
    }

fun answerJson(
    text: String,
    finishReason: String = "STOP",
): String =
    buildJsonObject {
        put(
            "candidates",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put(
                            "content",
                            buildJsonObject {
                                put("role", "model")
                                put(
                                    "parts",
                                    buildJsonArray {
                                        add(buildJsonObject { put("text", text) })
                                    },
                                )
                            },
                        )
                        put("finishReason", finishReason)
                    },
                )
            },
        )
    }.toString()

fun chatResponse(
    content: JsonElement,
    finishReason: String = "stop",
): String =
    buildJsonObject {
        put(
            "choices",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("finish_reason", finishReason)
                        put(
                            "message",
                            buildJsonObject {
                                put("content", content)
                            },
                        )
                    },
                )
            },
        )
    }.toString()

fun chatStringResponse(
    content: String,
    finishReason: String = "stop",
): String = chatResponse(JsonPrimitive(content), finishReason)

fun messageResponse(
    text: String,
    stopReason: String = "end_turn",
): String =
    buildJsonObject {
        put(
            "content",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                )
            },
        )
        put("stop_reason", stopReason)
    }.toString()

val TESCO_RECEIPT_JSON: String =
    JsonObject(
        mapOf(
            "kind" to JsonPrimitive("scanned"),
            "store" to JsonPrimitive("Tesco"),
            "date" to JsonPrimitive("2026-11-28"),
            "time" to JsonPrimitive("17:43"),
            "cardLast4" to JsonPrimitive("3588"),
            "paymentMethod" to JsonPrimitive("card"),
            "items" to
                JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "nameEn" to JsonPrimitive("Peanuts"),
                                "nameOriginal" to JsonPrimitive("TS PIR.SOS FOLDIMOGY"),
                                "sizeLabel" to JsonNull,
                                "quantity" to JsonPrimitive(1),
                                "unit" to JsonPrimitive("pcs"),
                                "unitPrice" to JsonPrimitive(659),
                                "lineTotal" to JsonPrimitive(659),
                                "category" to JsonPrimitive("Snacks & Sweets"),
                            ),
                        ),
                    ),
                ),
            "adjustments" to JsonArray(emptyList()),
            "printedTotal" to JsonPrimitive(659),
        ),
    ).toString()

data class ResponseSpec(
    val status: Int,
    val body: String,
    val delayMs: Long? = null,
)

suspend fun readWith(
    config: ReaderConfig,
    responses: List<ResponseSpec>,
): Pair<GeminiResult<ExtractedReceipt>, List<SeenRequest>> {
    val server = LlmServer()
    return try {
        responses.forEach { server.enqueue(it.status, it.body, it.delayMs) }
        val out = readReceipt(config, listOf("AAA"), null, server.http)
        out to server.requests
    } finally {
        server.close()
    }
}

suspend fun testReaderWith(
    config: ReaderConfig,
    responses: List<ResponseSpec>,
): Pair<GeminiResult<ModelTestResult>, List<SeenRequest>> {
    val server = LlmServer()
    return try {
        responses.forEach { server.enqueue(it.status, it.body, it.delayMs) }
        val out = testReader(config, server.http)
        out to server.requests
    } finally {
        server.close()
    }
}
