package com.snapspend.core.llm

import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.receipt.RECEIPT_RESPONSE_SCHEMA
import com.snapspend.core.receipt.buildReceiptPrompt
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeminiReceiptTest {
    private val key = "AIzaSyTEST-secret-key-1234"
    private val img1 = "BASE64PAGEONE"
    private val img2 = "BASE64PAGETWO"

    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private val validScanned: String = parseJson(resource("/gemini/valid_scanned.json")).toString()
    private val validScannedObj: JsonObject = parseJson(validScanned) as JsonObject

    private fun apiError(
        code: Int,
        status: String,
        message: String = "x",
    ): String =
        buildJsonObject {
            put(
                "error",
                buildJsonObject {
                    put("code", code)
                    put("status", status)
                    put("message", message)
                },
            )
        }.toString()

    private suspend fun run(
        server: LlmServer,
        images: List<String> = listOf(img1),
        apiKey: String = key,
        model: String = "gemini-3.8-flash",
        categories: List<String>? = null,
        timeoutMs: Long = RECEIPT_TIMEOUT_MS,
        sleep: suspend (Long) -> Unit = {},
    ): GeminiResult<ExtractedReceipt> =
        extractReceipt(
            apiKey = apiKey,
            model = model,
            images = images,
            categories = categories,
            http = server.http,
            timeoutMs = timeoutMs,
            retryDelayMs = RETRY_DELAY_MS,
            sleep = sleep,
        )

    @Test
    fun sendsTheSpecRequestWithPromptOneInlineJpegPerPageJsonSchemaAndTemperature() =
        testServer { s ->
            s.enqueue(200, answerJson(validScanned))
            run(s, images = listOf(img1, img2), categories = listOf("Bakery", "Other"))

            val request = s.requests[0]
            assertEquals(generateContentUrl("gemini-3.8-flash"), request.url)
            assertEquals(key, request.headers["x-goog-api-key"])
            assertEquals("application/json", request.headers["Content-Type"])
            val expected =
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
                                                    put("text", buildReceiptPrompt(listOf("Bakery", "Other")))
                                                },
                                            )
                                            add(
                                                buildJsonObject {
                                                    put(
                                                        "inline_data",
                                                        buildJsonObject {
                                                            put("mime_type", "image/jpeg")
                                                            put("data", img1)
                                                        },
                                                    )
                                                },
                                            )
                                            add(
                                                buildJsonObject {
                                                    put(
                                                        "inline_data",
                                                        buildJsonObject {
                                                            put("mime_type", "image/jpeg")
                                                            put("data", img2)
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
                    put(
                        "generationConfig",
                        buildJsonObject {
                            put("temperature", 0.1)
                            put("responseMimeType", "application/json")
                            put("responseSchema", RECEIPT_RESPONSE_SCHEMA)
                            put("thinkingConfig", buildJsonObject { put("thinkingLevel", "low") })
                        },
                    )
                }
            assertEquals(expected, parseObject(request.body))
        }

    @Test
    fun asksGemini3ModelsForLowThinkingAndOlderModelsForNothing() {
        assertEquals<JsonElement?>(
            parseJson("""{"thinkingLevel":"low"}"""),
            receiptThinkingConfig("gemini-3.8-flash"),
        )
        assertEquals<JsonElement?>(
            parseJson("""{"thinkingLevel":"low"}"""),
            receiptThinkingConfig(" gemini-3.6-flash "),
        )
        assertNull(receiptThinkingConfig("gemini-2.5-flash"))
        val request = buildReceiptRequest(listOf("x"), null, "gemini-2.5-flash")
        val config = request["generationConfig"] as JsonObject
        assertFalse(config.containsKey("thinkingConfig"))
    }

    @Test
    fun usesTheDefaultCategoriesWhenNoneAreGiven() =
        testServer { s ->
            s.enqueue(200, answerJson(validScanned))
            run(s)
            val body = parseObject(s.requests[0].body)
            val text =
                (((body["contents"] as JsonArray)[0] as JsonObject)["parts"] as JsonArray)[0]
                    .let { (it as JsonObject)["text"] as JsonPrimitive }
                    .content
            assertEquals(buildReceiptPrompt(DEFAULT_CATEGORIES), text)
        }

    @Test
    fun refusesWithoutCallingTheApiWhenThereIsNoKeyOrNoImage() =
        testServer { s ->
            assertEquals(GeminiErrorKind.NO_KEY, run(s, apiKey = " ").errOrFail().kind)
            assertEquals(
                GeminiErrorKind.BAD_REQUEST,
                run(s, images = emptyList()).errOrFail().kind,
            )
            assertTrue(s.requests.isEmpty())
        }

    @Test
    fun defaultsToThe90sTimeout() {
        assertEquals(90_000L, RECEIPT_TIMEOUT_MS)
    }

    @Test
    fun returnsTheValidatedReceiptAndTheRawJsonText() =
        testServer { s ->
            s.enqueue(200, answerJson(validScanned))
            val value = run(s).okOrFail()
            assertEquals(validScanned, value.rawJson)
            assertEquals("INTERSPAR", value.receipt.store)
            assertEquals("4821", value.receipt.cardLast4)
            assertEquals(1070L, value.receipt.printedTotal)
            assertEquals(3, value.receipt.items.size)
        }

    @Test
    fun ignoresThoughtPartsAndJoinsSplitTextParts() =
        testServer { s ->
            val half = validScanned.length / 2
            val response =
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
                                                    add(
                                                        buildJsonObject {
                                                            put("text", "Let me read the receipt…")
                                                            put("thought", true)
                                                        },
                                                    )
                                                    add(
                                                        buildJsonObject {
                                                            put("text", validScanned.substring(0, half))
                                                        },
                                                    )
                                                    add(
                                                        buildJsonObject {
                                                            put("text", validScanned.substring(half))
                                                        },
                                                    )
                                                },
                                            )
                                        },
                                    )
                                    put("finishReason", "STOP")
                                },
                            )
                        },
                    )
                }.toString()
            s.enqueue(200, response)
            assertNotNull(run(s).okOrFail())
        }

    @Test
    fun malformedJsonIsInvalidReceiptWithTheRawText() =
        testServer { s ->
            val raw = """{"store": "SPAR", "items": [ oops"""
            s.enqueue(200, answerJson(raw))
            val error = run(s).errOrFail()
            assertEquals(GeminiErrorKind.INVALID_RECEIPT, error.kind)
            assertEquals(raw, error.rawText)
            assertEquals(1, s.requests.size)
        }

    @Test
    fun jsonThatBreaksTheSchemaIsInvalidReceiptWithTheIssues() =
        testServer { s ->
            val bad =
                JsonObject(
                    validScannedObj.toMutableMap().apply {
                        put("printedTotal", JsonPrimitive(10.5))
                        put("date", JsonPrimitive("2026-13-40"))
                    },
                ).toString()
            s.enqueue(200, answerJson(bad))
            val error = run(s).errOrFail()
            assertEquals(GeminiErrorKind.INVALID_RECEIPT, error.kind)
            val issues = error.issues ?: emptyList()
            assertTrue(issues.any { it.startsWith("printedTotal:") })
            assertTrue(issues.any { it.startsWith("date:") })
            assertEquals(bad, error.rawText)
        }

    @Test
    fun aBlockedPromptIsBlocked() =
        testServer { s ->
            s.enqueue(200, """{"promptFeedback":{"blockReason":"SAFETY"}}""")
            val error = run(s).errOrFail()
            assertEquals(GeminiErrorKind.BLOCKED, error.kind)
            assertEquals("SAFETY", error.detail)
        }

    @Test
    fun aCandidateStoppedForSafetyIsBlocked() =
        testServer { s ->
            s.enqueue(
                200,
                """{"candidates":[{"content":{"role":"model","parts":[]},"finishReason":"SAFETY"}]}""",
            )
            assertEquals(GeminiErrorKind.BLOCKED, run(s).errOrFail().kind)
        }

    @Test
    fun noTextAtAllIsEmptyResponse() =
        testServer { s ->
            s.enqueue(200, """{"candidates":[{"finishReason":"STOP"}]}""")
            assertEquals(GeminiErrorKind.EMPTY_RESPONSE, run(s).errOrFail().kind)
        }

    @Test
    fun cutOffByTheTokenLimitIsInvalidReceiptMentioningTruncation() =
        testServer { s ->
            s.enqueue(200, answerJson("""{"kind":"scanned","store":"SP""", finishReason = "MAX_TOKENS"))
            val error = run(s).errOrFail()
            assertEquals(GeminiErrorKind.INVALID_RECEIPT, error.kind)
            assertTrue(error.message.contains("cut off", ignoreCase = true))
        }

    @Test
    fun a400BadKeyIsBadKeyWithNoRetry() =
        testServer { s ->
            s.enqueue(
                400,
                """{"error":{"code":400,"status":"INVALID_ARGUMENT","message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}""",
            )
            val sleeps = mutableListOf<Long>()
            val error = run(s, sleep = { sleeps.add(it) }).errOrFail()
            assertEquals(GeminiErrorKind.BAD_KEY, error.kind)
            assertEquals(1, s.requests.size)
            assertTrue(sleeps.isEmpty())
        }

    @Test
    fun a429ThenSuccessRetriesOnceAfterABackoff() =
        testServer { s ->
            s.enqueue(429, apiError(429, "RESOURCE_EXHAUSTED"))
            s.enqueue(200, answerJson(validScanned))
            val sleeps = mutableListOf<Long>()
            assertNotNull(run(s, sleep = { sleeps.add(it) }).okOrFail())
            assertEquals(2, s.requests.size)
            assertEquals(1, sleeps.size)
            assertTrue(sleeps[0] > 0)
        }

    @Test
    fun a429TwiceIsRateLimitedAfterOneRetry() =
        testServer { s ->
            s.enqueue(429, apiError(429, "RESOURCE_EXHAUSTED"))
            s.enqueue(429, apiError(429, "RESOURCE_EXHAUSTED"))
            val error = run(s).errOrFail()
            assertEquals(GeminiErrorKind.RATE_LIMITED, error.kind)
            assertEquals(2, s.requests.size)
        }

    @Test
    fun a503ThenSuccessRetriesOnce() =
        testServer { s ->
            s.enqueue(503, apiError(503, "UNAVAILABLE", "high demand"))
            s.enqueue(200, answerJson(validScanned))
            assertNotNull(run(s).okOrFail())
            assertEquals(2, s.requests.size)
        }

    @Test
    fun a500TwiceIsServer() =
        testServer { s ->
            s.enqueue(500, apiError(500, "INTERNAL"))
            s.enqueue(500, apiError(500, "INTERNAL"))
            assertEquals(GeminiErrorKind.SERVER, run(s).errOrFail().kind)
        }

    @Test
    fun aNetworkFailureIsNetworkWithNoRetry() {
        val dead = LlmServer()
        val http = dead.http
        dead.close()
        val result =
            runBlocking {
                extractReceipt(
                    apiKey = key,
                    model = "gemini-3.8-flash",
                    images = listOf(img1),
                    http = http,
                    sleep = {},
                )
            }
        assertEquals(GeminiErrorKind.NETWORK, result.errOrFail().kind)
        assertEquals(1, dead.requests.size)
    }

    @Test
    fun timeoutTwiceIsTimeoutAfterOneRetry() =
        testServer { s ->
            s.enqueue(200, answerJson(validScanned), delayMs = 500)
            s.enqueue(200, answerJson(validScanned), delayMs = 500)
            val sleeps = mutableListOf<Long>()
            val error = run(s, timeoutMs = 30, sleep = { sleeps.add(it) }).errOrFail()
            assertEquals(GeminiErrorKind.TIMEOUT, error.kind)
            assertEquals(2, s.requests.size)
            assertEquals(1, sleeps.size)
        }

    @Test
    fun timeoutThenSuccessRetriesOnce() =
        testServer { s ->
            s.enqueue(200, answerJson(validScanned), delayMs = 500)
            s.enqueue(200, answerJson(validScanned))
            assertNotNull(run(s, timeoutMs = 250).okOrFail())
            assertEquals(2, s.requests.size)
        }

    @Test
    fun aBusyModelFallsBackToTheFallbackModel() =
        testServer { s ->
            s.enqueue(503, apiError(503, "UNAVAILABLE", "high demand"))
            s.enqueue(200, answerJson(validScanned))
            assertNotNull(run(s, model = "gemini-3.8-flash").okOrFail())
            assertEquals(
                listOf(generateContentUrl("gemini-3.8-flash"), generateContentUrl(FALLBACK_GEMINI_MODEL)),
                s.requests.map { it.url },
            )
        }

    @Test
    fun theFallbackModelItselfIsTriedTwice() =
        testServer { s ->
            s.enqueue(503, apiError(503, "UNAVAILABLE"))
            s.enqueue(200, answerJson(validScanned))
            assertNotNull(run(s, model = FALLBACK_GEMINI_MODEL).okOrFail())
            assertEquals(List(2) { generateContentUrl(FALLBACK_GEMINI_MODEL) }, s.requests.map { it.url })
        }

    @Test
    fun neverPutsTheApiKeyInAnError() =
        testServer { s ->
            s.enqueue(500, apiError(500, "INTERNAL", "boom $key"))
            s.enqueue(500, apiError(500, "INTERNAL", "boom $key"))
            val result = run(s)
            val error = result.errOrFail()
            assertFalse(result.toString().contains(key))
            assertFalse((error.detail ?: "").contains(key))
        }
}
