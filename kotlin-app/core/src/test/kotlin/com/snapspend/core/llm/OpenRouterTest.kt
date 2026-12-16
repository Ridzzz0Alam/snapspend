package com.snapspend.core.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenRouterTest {
    private val key = "sk-or-v1-secret-test-key"

    @Test
    fun turnsTheGeminiSchemaIntoClosedNullableJsonSchema() {
        val input =
            parseObject(
                """{"type":"OBJECT","properties":{"a":{"type":"STRING"},"b":{"type":"STRING","nullable":true},"c":{"type":"ARRAY","items":{"type":"NUMBER"}},"d":{"type":"STRING","enum":["x","y"]}}}""",
            )
        val expected =
            parseJson(
                """{"type":"object","properties":{"a":{"type":"string"},"b":{"type":["string","null"]},"c":{"type":"array","items":{"type":"number"}},"d":{"type":"string","enum":["x","y"]}},"required":["a","b","c","d"],"additionalProperties":false}""",
            )
        assertEquals(expected, toJsonSchema(input))
    }

    @Test
    fun convertsTheRealReceiptSchema() {
        assertEquals("object", RECEIPT_JSON_SCHEMA.stringOrNull("type"))
        assertEquals(false, RECEIPT_JSON_SCHEMA["additionalProperties"].let { (it as JsonPrimitive).content.toBoolean() })
        assertFalse(Regex("\"(STRING|OBJECT|ARRAY)\"|nullable").containsMatchIn(RECEIPT_JSON_SCHEMA.toString()))
    }

    @Test
    fun sendsThePromptAndOneDataUriImagePerPageWithAJsonSchema() {
        val body =
            buildOpenRouterReceiptRequest(
                listOf("AAA", "BBB"),
                listOf("Bakery", "Other"),
                "z-ai/glm-5.3-flash",
            )
        assertEquals("z-ai/glm-5.3-flash", body.stringOrNull("model"))
        val messages = body["messages"] as JsonArray
        val content = (messages[0] as JsonObject)["content"] as JsonArray
        val first = content[0] as JsonObject
        assertEquals("text", first.stringOrNull("type"))
        assertTrue((first.stringOrNull("text") ?: "").contains("Bakery"))
        val images = JsonArray(content.drop(1))
        assertEquals(
            parseJson(
                """[{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,AAA"}},{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,BBB"}}]""",
            ),
            images,
        )
        assertEquals("json_schema", (body["response_format"] as JsonObject).stringOrNull("type"))
    }

    @Test
    fun readsStringAndArrayContentAndFlagsCutOffAnswers() {
        assertEquals(
            GeminiResult.Ok(AnswerText("""{"a":1}""", false)),
            chatAnswerText(parseJson(chatStringResponse("""{"a":1}"""))),
        )
        val arrayContent =
            JsonArray(
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", """{"a":""")
                    },
                    buildJsonObject {
                        put("type", "text")
                        put("text", "1}")
                    },
                ),
            )
        assertEquals(
            GeminiResult.Ok(AnswerText("""{"a":1}""", true)),
            chatAnswerText(parseJson(chatResponse(arrayContent, "length"))),
        )
    }

    @Test
    fun reportsRefusalsAndEmptyAnswers() {
        assertEquals(
            GeminiErrorKind.BLOCKED,
            chatAnswerText(parseJson(chatStringResponse("", "content_filter"))).errOrFail().kind,
        )
        assertEquals(
            GeminiErrorKind.EMPTY_RESPONSE,
            chatAnswerText(parseJson(chatResponse(JsonNull))).errOrFail().kind,
        )
        assertEquals(
            GeminiErrorKind.EMPTY_RESPONSE,
            chatAnswerText(parseJson("{}")).errOrFail().kind,
        )
    }

    @Test
    fun unwrapsFencedOrChattyJson() {
        assertEquals("""{"a":1}""", extractJsonText("```json\n{\"a\":1}\n```"))
        assertEquals(
            """{"a":{"b":2}}""",
            extractJsonText("Here it is: {\"a\":{\"b\":2}} Hope that helps"),
        )
        assertEquals("""{"a":1}""", extractJsonText("""{"a":1}"""))
    }

    @Test
    fun classifyOpenRouterErrorMapsEveryStatus() {
        val cases =
            listOf(
                401 to GeminiErrorKind.BAD_KEY,
                402 to GeminiErrorKind.BAD_REQUEST,
                404 to GeminiErrorKind.MODEL_NOT_FOUND,
                429 to GeminiErrorKind.RATE_LIMITED,
                502 to GeminiErrorKind.SERVER,
                418 to GeminiErrorKind.BAD_REQUEST,
            )
        for ((status, kind) in cases) {
            assertEquals(
                kind,
                classifyOpenRouterError(status, """{"error":{"message":"x"}}""", "m").kind,
                "$status",
            )
        }
    }

    @Test
    fun readsAReceiptWithTheKeyOnlyInTheAuthorizationHeader() =
        testServer { s ->
            s.enqueue(
                200,
                chatStringResponse("```json\n$TESCO_RECEIPT_JSON\n```"),
            )
            val out =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "moonshotai/kimi-k3.1-pro",
                        images = listOf("AAA"),
                        http = s.http,
                    ),
                )
            val value = out.okOrFail()
            assertEquals("Tesco", value.receipt.store)
            assertEquals(659L, value.receipt.printedTotal)
            val request = s.requests[0]
            assertEquals("https://openrouter.ai/api/v1/chat/completions", request.url)
            assertEquals("Bearer $key", request.headers["Authorization"])
            assertEquals("Snap Spend", request.headers["X-Title"])
            assertFalse(request.url.contains(key))
        }

    @Test
    fun retriesOnceOn429Or5xxThenGivesUpWithTheError() {
        testServer { s ->
            s.enqueue(503, """{"error":{"message":"busy"}}""")
            s.enqueue(200, chatStringResponse(TESCO_RECEIPT_JSON))
            val ok =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "m",
                        images = listOf("AAA"),
                        http = s.http,
                        sleep = {},
                    ),
                )
            assertNotNull(ok.okOrFail())
            assertEquals(2, s.requests.size)
        }
        testServer { s ->
            s.enqueue(429, "{}")
            s.enqueue(429, "{}")
            val bad =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "m",
                        images = listOf("AAA"),
                        http = s.http,
                        sleep = {},
                    ),
                )
            assertEquals(GeminiErrorKind.RATE_LIMITED, bad.errOrFail().kind)
        }
    }

    @Test
    fun treatsAnUpstreamErrorInsideA200AnswerAsAnError() =
        testServer { s ->
            val upstream = """{"error":{"code":502,"message":"provider down"}}"""
            s.enqueue(200, upstream)
            s.enqueue(200, upstream)
            val out =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "m",
                        images = listOf("AAA"),
                        http = s.http,
                        sleep = {},
                    ),
                )
            assertEquals(GeminiErrorKind.SERVER, out.errOrFail().kind)
        }

    @Test
    fun returnsTheRawTextForManualEditingWhenTheAnswerIsNotAReceipt() =
        testServer { s ->
            s.enqueue(200, chatStringResponse("""{"store": 5}"""))
            val out =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "m",
                        images = listOf("AAA"),
                        http = s.http,
                    ),
                )
            val error = out.errOrFail()
            assertEquals(GeminiErrorKind.INVALID_RECEIPT, error.kind)
            assertEquals("""{"store": 5}""", error.rawText)
            assertFalse(error.message.startsWith("Gemini"))
        }

    @Test
    fun neverPutsTheKeyIntoAnErrorDetail() =
        testServer { s ->
            s.enqueue(401, """{"error":{"message":"bad key $key"}}""")
            val out =
                extractReceiptOpenRouter(
                    ReadOptions(
                        apiKey = key,
                        model = "m",
                        images = listOf("AAA"),
                        http = s.http,
                    ),
                )
            val error = out.errOrFail()
            assertEquals(GeminiErrorKind.BAD_KEY, error.kind)
            assertFalse((error.detail ?: "").contains(key))
        }

    @Test
    fun needsAKeyAndAnImage() =
        testServer { s ->
            val noKey =
                extractReceiptOpenRouter(
                    ReadOptions(apiKey = " ", model = "", images = listOf("A"), http = s.http),
                )
            assertEquals(GeminiErrorKind.NO_KEY, noKey.errOrFail().kind)
            val noImage =
                extractReceiptOpenRouter(
                    ReadOptions(apiKey = key, model = "", images = emptyList(), http = s.http),
                )
            assertEquals(GeminiErrorKind.BAD_REQUEST, noImage.errOrFail().kind)
            assertTrue(s.requests.isEmpty())
        }

    @Test
    fun checksTheKeyWithGetKey() =
        testServer { s ->
            s.enqueue(200, """{"data":{"label":"snap"}}""")
            val out = testOpenRouterKey(key, s.http)
            assertEquals(OpenRouterKeyResult("snap"), out.okOrFail())
            assertEquals("https://openrouter.ai/api/v1/key", s.requests[0].url)
            assertEquals("GET", s.requests[0].method)
        }

    @Test
    fun defaultsToGeminiAndRoutesOpenRouterRequestsToOpenRouter() =
        testServer { s ->
            assertEquals(AiProvider.GEMINI, parseProvider(null))
            assertEquals(AiProvider.GEMINI, parseProvider("nonsense"))
            assertEquals(AiProvider.OPENROUTER, parseProvider("openrouter"))
            s.enqueue(200, chatStringResponse(TESCO_RECEIPT_JSON))
            readReceipt(
                ReaderConfig(
                    provider = AiProvider.OPENROUTER,
                    apiKey = key,
                    model = DEFAULT_OPENROUTER_MODEL,
                ),
                listOf("AAA"),
                null,
                s.http,
            )
            assertTrue(s.requests[0].url.contains("openrouter.ai"))
            s.enqueue(200, "{}")
            readReceipt(
                ReaderConfig(
                    provider = AiProvider.GEMINI,
                    apiKey = "g",
                    model = "gemini-3.8-flash",
                ),
                listOf("AAA"),
                null,
                s.http,
            )
            assertTrue(s.requests[1].url.contains("generativelanguage.googleapis.com"))
        }

    @Test
    fun keepsImageModelsOnlyStructuredOnesFirstCheapestFirstNoBatchVariants() {
        val body =
            parseJson(
                """
                {"data":[
                  {"id":"a/text-only","architecture":{"input_modalities":["text"]},"pricing":{"prompt":"0"}},
                  {"id":"b/vision-cheap","name":"B","architecture":{"input_modalities":["text","image"]},"pricing":{"prompt":"0.0000001"},"supported_parameters":[]},
                  {"id":"c/vision-json","architecture":{"input_modalities":["image","text"]},"pricing":{"prompt":"0.000002"},"supported_parameters":["structured_outputs"]},
                  {"id":"c/vision-json:batch","architecture":{"input_modalities":["image"]},"pricing":{"prompt":"0.000001"},"supported_parameters":["structured_outputs"]},
                  {"id":"openrouter/auto","architecture":{"input_modalities":["image"]},"pricing":{"prompt":"-1"},"supported_parameters":["structured_outputs"]},
                  {"id":"e/varies","architecture":{"input_modalities":["image"]},"pricing":{"prompt":"-1"},"supported_parameters":["structured_outputs"]},
                  {"id":"d/free:free","architecture":{"input_modalities":["image"]},"pricing":{"prompt":"0"},"supported_parameters":["structured_outputs"]}
                ]}
                """,
            )
        val list = parseImageModels(body)
        assertEquals(
            listOf("d/free:free", "c/vision-json", "e/varies", "b/vision-cheap"),
            list.map { it.id },
        )
        assertNull(list.find { it.id == "e/varies" }?.inputPerMillion)
        assertEquals(true, list[0].free)
        assertEquals(true, list[0].structured)
        assertEquals(0.0, list[0].inputPerMillion)
        assertEquals(2.0, list[1].inputPerMillion)
        assertEquals(emptyList(), parseImageModels(parseJson("""{"nope":1}""")))
    }
}
