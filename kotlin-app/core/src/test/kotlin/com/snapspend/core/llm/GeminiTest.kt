package com.snapspend.core.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeminiTest {
    private val key = "AIzaSyTEST-secret-key-1234"

    private val okBody =
        """{"candidates":[{"content":{"role":"model","parts":[{"text":"OK"}]},"finishReason":"STOP"}]}"""

    private val badKeyBody =
        """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"API_KEY_INVALID"}]}}"""

    @Test
    fun generateContentUrlBuildsTheV1betaEndpointWithoutTheKey() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent",
            generateContentUrl("gemini-3.8-flash"),
        )
    }

    @Test
    fun generateContentUrlEscapesOddCharactersInTheModelName() {
        assertTrue(generateContentUrl("a b/c").contains("/models/a%20b%2Fc:generateContent"))
    }

    @Test
    fun testApiKeySendsATinyTextOnlyRequestWithTheKeyInAHeaderNotTheUrl() =
        testServer { s ->
            s.enqueue(200, okBody)
            val result = testApiKey(key, "gemini-3.6-flash", s.http)
            assertEquals(ModelTestResult("gemini-3.6-flash"), result.okOrFail())
            assertEquals(1, s.requests.size)
            val request = s.requests[0]
            assertEquals(generateContentUrl("gemini-3.6-flash"), request.url)
            assertFalse(request.url.contains(key))
            assertEquals("POST", request.method)
            assertEquals(key, request.headers["x-goog-api-key"])
            assertEquals("application/json", request.headers["Content-Type"])
            val body = parseObject(request.body)
            val contents = body["contents"] as JsonArray
            assertEquals(1, contents.size)
            val parts = ((contents[0] as JsonObject)["parts"]) as JsonArray
            assertEquals(1, parts.size)
            assertTrue(((parts[0] as JsonObject)["text"]).toString().isNotEmpty())
        }

    @Test
    fun testApiKeyUsesTheDefaultModelWhenNoneIsGiven() =
        testServer { s ->
            s.enqueue(200, okBody)
            testApiKey(key, "", s.http)
            assertEquals(generateContentUrl(DEFAULT_GEMINI_MODEL), s.requests[0].url)
        }

    @Test
    fun testApiKeyFailsWithoutCallingTheApiWhenThereIsNoKey() =
        testServer { s ->
            val result = testApiKey("  ", DEFAULT_GEMINI_MODEL, s.http)
            assertEquals(GeminiErrorKind.NO_KEY, result.errOrFail().kind)
            assertTrue(s.requests.isEmpty())
        }

    @Test
    fun testApiKeyReportsAnInvalidKeyAsBadKey() =
        testServer { s ->
            s.enqueue(400, badKeyBody)
            val error = testApiKey(key, DEFAULT_GEMINI_MODEL, s.http).errOrFail()
            assertEquals(GeminiErrorKind.BAD_KEY, error.kind)
            assertEquals(400, error.status)
        }

    @Test
    fun testApiKeyReportsAnUnknownModelAsModelNotFound() =
        testServer { s ->
            s.enqueue(
                404,
                """{"error":{"code":404,"message":"models/gemini-nope is not found","status":"NOT_FOUND"}}""",
            )
            val error = testApiKey(key, "gemini-nope", s.http).errOrFail()
            assertEquals(GeminiErrorKind.MODEL_NOT_FOUND, error.kind)
            assertEquals(404, error.status)
            assertTrue(error.message.contains("gemini-nope"))
        }

    @Test
    fun testApiKeyReports429AsRateLimited() =
        testServer { s ->
            s.enqueue(
                429,
                """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota"}}""",
            )
            val error = testApiKey(key, DEFAULT_GEMINI_MODEL, s.http).errOrFail()
            assertEquals(GeminiErrorKind.RATE_LIMITED, error.kind)
            assertEquals(429, error.status)
        }

    @Test
    fun testApiKeyReportsANetworkFailure() {
        val dead = LlmServer()
        val http = dead.http
        dead.close()
        val result = runBlocking { testApiKey(key, DEFAULT_GEMINI_MODEL, http) }
        assertEquals(GeminiErrorKind.NETWORK, result.errOrFail().kind)
        assertEquals(1, dead.requests.size)
    }

    @Test
    fun testApiKeyTimesOutAndAbortsTheRequest() =
        testServer { s ->
            s.enqueue(200, okBody, delayMs = 500)
            val result = testApiKey(key, DEFAULT_GEMINI_MODEL, s.http, timeoutMs = 30)
            assertEquals(GeminiErrorKind.TIMEOUT, result.errOrFail().kind)
            assertEquals(1, s.requests.size)
        }

    @Test
    fun testApiKeyReportsA200ThatIsNotJsonAsBadResponse() =
        testServer { s ->
            s.enqueue(200, "<html>proxy</html>")
            val error = testApiKey(key, DEFAULT_GEMINI_MODEL, s.http).errOrFail()
            assertEquals(GeminiErrorKind.BAD_RESPONSE, error.kind)
        }

    @Test
    fun testApiKeyNeverPutsTheApiKeyInAnErrorMessage() =
        testServer { s ->
            val echo = """{"error":{"code":400,"message":"bad key $key","status":"INVALID_ARGUMENT"}}"""
            s.enqueue(400, echo)
            val result = testApiKey(key, DEFAULT_GEMINI_MODEL, s.http)
            val error = result.errOrFail()
            assertFalse(result.toString().contains(key))
            assertFalse((error.detail ?: "").contains(key))
        }

    @Test
    fun classifyHttpErrorMapsEveryStatus() {
        val cases =
            listOf(
                Triple(400, badKeyBody, GeminiErrorKind.BAD_KEY),
                Triple(
                    403,
                    """{"error":{"code":403,"status":"PERMISSION_DENIED","message":"denied"}}""",
                    GeminiErrorKind.BAD_KEY,
                ),
                Triple(
                    400,
                    """{"error":{"code":400,"status":"INVALID_ARGUMENT","message":"bad field"}}""",
                    GeminiErrorKind.BAD_REQUEST,
                ),
                Triple(
                    404,
                    """{"error":{"code":404,"status":"NOT_FOUND","message":"x"}}""",
                    GeminiErrorKind.MODEL_NOT_FOUND,
                ),
                Triple(429, "{}", GeminiErrorKind.RATE_LIMITED),
                Triple(500, "{}", GeminiErrorKind.SERVER),
                Triple(503, "not json at all", GeminiErrorKind.SERVER),
                Triple(418, "{}", GeminiErrorKind.BAD_REQUEST),
            )
        for ((status, body, kind) in cases) {
            assertEquals(kind, classifyHttpError(status, body, "gemini-3.8-flash").kind, "$status")
        }
    }

    @Test
    fun classifyHttpErrorKeepsTheApiErrorMessageAsDetail() {
        assertEquals(
            "API key not valid. Please pass a valid API key.",
            classifyHttpError(400, badKeyBody, "m").detail,
        )
    }
}
