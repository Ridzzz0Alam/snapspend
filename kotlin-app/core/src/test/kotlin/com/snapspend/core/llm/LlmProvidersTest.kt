package com.snapspend.core.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlmProvidersTest {
    private val key = "sk-test-secret-key-1234"

    private fun bodyOf(request: SeenRequest): JsonObject = parseObject(request.body)

    @Test
    fun hasTheSixProvidersEachWithAListedDefaultModel() {
        assertEquals(
            listOf(
                AiProvider.GEMINI,
                AiProvider.OPENAI,
                AiProvider.ANTHROPIC,
                AiProvider.OPENCODE,
                AiProvider.OPENROUTER,
                AiProvider.OLLAMA,
            ),
            PROVIDERS.map { it.id },
        )
        for (provider in PROVIDERS) {
            assertTrue(provider.models.map { it.id }.contains(provider.defaultModel))
            assertEquals(
                provider.models.size,
                provider.models
                    .map { it.id }
                    .toSet()
                    .size,
            )
            assertTrue(Regex("^https://").containsMatchIn(provider.keyUrl))
        }
        assertEquals("gemini-3.8-flash", providerInfo(AiProvider.GEMINI).defaultModel)
    }

    @Test
    fun keepsEmDashesOutOfTextShownInTheApp() {
        assertFalse(PROVIDERS.toString().contains("\u2014"))
    }

    @Test
    fun parsesSavedProvidersFallingBackToGemini() {
        assertEquals(AiProvider.ANTHROPIC, parseProvider("anthropic"))
        assertEquals(AiProvider.OLLAMA, parseProvider("ollama"))
        assertEquals(AiProvider.GEMINI, parseProvider(null))
        assertEquals(AiProvider.GEMINI, parseProvider("bard"))
    }

    @Test
    fun routesOpenCodeClaudeAndQwenModelsToTheMessagesApi() {
        assertEquals(ModelApi.CHAT, modelApi(AiProvider.OPENCODE, "deepseek-v4.1-flash"))
        assertEquals(ModelApi.MESSAGES, modelApi(AiProvider.OPENCODE, "qwen3.8-flash"))
        assertEquals(ModelApi.MESSAGES, modelApi(AiProvider.OPENCODE, "claude-opus-5-5"))
        assertEquals(ModelApi.CHAT, modelApi(AiProvider.OPENCODE, "kimi-k3"))
        assertEquals(ModelApi.MESSAGES, modelApi(AiProvider.ANTHROPIC, "anything"))
        assertEquals(ModelApi.CHAT, modelApi(AiProvider.OPENAI, "gpt-6-luna"))
        assertEquals(ModelApi.GEMINI, modelApi(AiProvider.GEMINI, "gemini-4-neon"))
    }

    @Test
    fun openAiUsesChatCompletionsWithABearerKeyNoTemperatureLowReasoning() =
        runBlocking {
            val (out, calls) =
                readWith(
                    ReaderConfig(AiProvider.OPENAI, key, "gpt-6-luna"),
                    listOf(ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON))),
                )
            assertNotNull(out.okOrFail())
            assertEquals("https://api.openai.com/v1/chat/completions", calls[0].url)
            assertEquals("Bearer $key", calls[0].headers["Authorization"])
            val body = bodyOf(calls[0])
            assertEquals("gpt-6-luna", body.stringOrNull("model"))
            assertEquals("low", body.stringOrNull("reasoning_effort"))
            assertFalse(body.containsKey("temperature"))
        }

    @Test
    fun anthropicUsesTheMessagesApiWithXApiKeyAndAVersionNeverABearer() =
        runBlocking {
            val (out, calls) =
                readWith(
                    ReaderConfig(AiProvider.ANTHROPIC, key, "claude-haiku-5-5"),
                    listOf(ResponseSpec(200, messageResponse(TESCO_RECEIPT_JSON))),
                )
            assertEquals("Tesco", out.okOrFail().receipt.store)
            assertEquals("https://api.anthropic.com/v1/messages", calls[0].url)
            assertEquals(key, calls[0].headers["x-api-key"])
            assertTrue(
                Regex("^\\d{4}-\\d{2}-\\d{2}$")
                    .matches(calls[0].headers["anthropic-version"] ?: ""),
            )
            assertNull(calls[0].headers["Authorization"])
            val body = bodyOf(calls[0])
            assertEquals("claude-haiku-5-5", body.stringOrNull("model"))
            val outputConfig = body["output_config"] as JsonObject
            assertEquals("low", outputConfig.stringOrNull("effort"))
            assertEquals("json_schema", (outputConfig["format"] as JsonObject).stringOrNull("type"))
            assertFalse(calls[0].url.contains(key))
        }

    @Test
    fun openCodeZenSendsChatModelsAndMessagesModelsToDifferentEndpoints() =
        runBlocking {
            val (a, aCalls) =
                readWith(
                    ReaderConfig(AiProvider.OPENCODE, key, "glm-5.3-flash"),
                    listOf(ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON))),
                )
            assertNotNull(a.okOrFail())
            assertEquals(
                "https://opencode.ai/inference/openai/v1/chat/completions",
                aCalls[0].url,
            )
            val (b, bCalls) =
                readWith(
                    ReaderConfig(AiProvider.OPENCODE, key, "qwen3.8-flash"),
                    listOf(ResponseSpec(200, messageResponse(TESCO_RECEIPT_JSON))),
                )
            assertNotNull(b.okOrFail())
            assertEquals(
                "https://opencode.ai/inference/anthropic/v1/messages",
                bCalls[0].url,
            )
        }

    @Test
    fun ollamaUsesCloudByDefaultAndOwnServerWithoutAKey() =
        runBlocking {
            val (cloud, cloudCalls) =
                readWith(
                    ReaderConfig(AiProvider.OLLAMA, key, "gemma4:31b"),
                    listOf(ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON))),
                )
            assertNotNull(cloud.okOrFail())
            assertEquals("https://ollama.com/v1/chat/completions", cloudCalls[0].url)
            val (local, localCalls) =
                readWith(
                    ReaderConfig(
                        AiProvider.OLLAMA,
                        apiKey = null,
                        model = "qwen3-vl:8b",
                        server = "https://box.lan:11434/",
                    ),
                    listOf(ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON))),
                )
            assertNotNull(local.okOrFail())
            assertEquals("https://box.lan:11434/v1/chat/completions", localCalls[0].url)
            assertNull(localCalls[0].headers["Authorization"])
        }

    @Test
    fun aBlankModelUsesTheProviderDefaultAndAMissingKeyIsReportedNotSent() =
        runBlocking {
            val (_, calls) =
                readWith(
                    ReaderConfig(AiProvider.OPENAI, key, " "),
                    listOf(ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON))),
                )
            assertEquals("gpt-6-luna", bodyOf(calls[0]).stringOrNull("model"))
            val (none, noneCalls) =
                readWith(
                    ReaderConfig(AiProvider.ANTHROPIC, apiKey = null, model = ""),
                    emptyList(),
                )
            assertEquals(GeminiErrorKind.NO_KEY, none.errOrFail().kind)
            assertTrue(noneCalls.isEmpty())
        }

    @Test
    fun testKeyAsksTheChosenModelOneWordOnTheRightEndpoint() =
        runBlocking {
            val (out, calls) =
                testReaderWith(
                    ReaderConfig(AiProvider.ANTHROPIC, key, "claude-sonnet-5-5"),
                    listOf(ResponseSpec(200, messageResponse("OK"))),
                )
            assertEquals(ModelTestResult("claude-sonnet-5-5"), out.okOrFail())
            assertEquals("https://api.anthropic.com/v1/messages", calls[0].url)
            val (bad, _) =
                testReaderWith(
                    ReaderConfig(AiProvider.OPENAI, key, "gpt-6-luna"),
                    listOf(
                        ResponseSpec(
                            401,
                            """{"error":{"message":"Incorrect API key"}}""",
                        ),
                    ),
                )
            val error = bad.errOrFail()
            assertEquals(GeminiErrorKind.BAD_KEY, error.kind)
            assertTrue(error.message.contains("OpenAI"))
        }

    @Test
    fun dropsAnUnsupportedFieldAfterA400AndStillReadsTheReceipt() =
        runBlocking {
            val (out, calls) =
                readWith(
                    ReaderConfig(AiProvider.OPENCODE, key, "kimi-k3"),
                    listOf(
                        ResponseSpec(
                            400,
                            """{"error":{"message":"Unsupported parameter: 'reasoning_effort' for this model"}}""",
                        ),
                        ResponseSpec(200, chatStringResponse(TESCO_RECEIPT_JSON)),
                    ),
                )
            assertNotNull(out.okOrFail())
            assertEquals(2, calls.size)
            assertTrue(bodyOf(calls[0]).containsKey("reasoning_effort"))
            assertFalse(bodyOf(calls[1]).containsKey("reasoning_effort"))
            assertTrue(bodyOf(calls[1]).containsKey("response_format"))
        }

    @Test
    fun givesUpAfterThePlainestBodyAndNeverRetriesAnUnknownModel() =
        runBlocking {
            val (all400, all400Calls) =
                readWith(
                    ReaderConfig(AiProvider.OLLAMA, apiKey = null, model = "x"),
                    listOf(
                        ResponseSpec(400, """{"error":"bad"}"""),
                        ResponseSpec(400, """{"error":"bad"}"""),
                        ResponseSpec(400, """{"error":"bad"}"""),
                    ),
                )
            assertEquals(3, all400Calls.size)
            assertEquals(GeminiErrorKind.BAD_REQUEST, all400.errOrFail().kind)
            val (unknown, unknownCalls) =
                readWith(
                    ReaderConfig(AiProvider.OPENAI, key, "gpt-9"),
                    listOf(
                        ResponseSpec(
                            404,
                            """{"error":{"message":"The model gpt-9 does not exist"}}""",
                        ),
                    ),
                )
            assertEquals(1, unknownCalls.size)
            assertEquals(GeminiErrorKind.MODEL_NOT_FOUND, unknown.errOrFail().kind)
        }

    @Test
    fun buildsThreeBodiesFullSchemaOnlyPlain() {
        val bodies = chatBodies(listOf("A"), null, "m", ChatFlavor.GENERIC)
        assertTrue(bodies[0].containsKey("temperature"))
        assertFalse(bodies[1].containsKey("temperature"))
        assertFalse(bodies[2].containsKey("response_format"))
        val a = anthropicBodies(listOf("A"), null, "m")
        assertEquals("low", ((a[0]["output_config"] as JsonObject)).stringOrNull("effort"))
        val second = a[1]["output_config"] as JsonObject
        assertFalse(second.containsKey("effort"))
        assertTrue(second.containsKey("format"))
        assertFalse(a[2].containsKey("output_config"))
    }

    @Test
    fun tellsAnUnknownModelApartFromAnUnsupportedParameter() {
        val kind = { msg: String ->
            classifyChatError(
                400,
                buildJsonObject {
                    put("error", buildJsonObject { put("message", msg) })
                }.toString(),
                "m",
                "X",
            ).kind
        }
        assertEquals(GeminiErrorKind.MODEL_NOT_FOUND, kind("model \"foo\" not found"))
        assertEquals(GeminiErrorKind.MODEL_NOT_FOUND, kind("Invalid model: foo"))
        assertEquals(GeminiErrorKind.BAD_REQUEST, kind("'temperature' is not supported with this model."))
        assertEquals(
            GeminiErrorKind.BAD_REQUEST,
            classifyChatError(
                429,
                """{"error":{"message":"You exceeded your quota","code":"insufficient_quota"}}""",
                "m",
                "OpenAI",
            ).kind,
        )
    }

    @Test
    fun writesNullableFieldsAsAnyOfAndClosesEveryObject() {
        val input =
            parseObject(
                """{"type":"OBJECT","properties":{"a":{"type":"STRING","nullable":true},"b":{"type":"INTEGER"}}}""",
            )
        val expected =
            parseJson(
                """{"type":"object","properties":{"a":{"anyOf":[{"type":"string"},{"type":"null"}]},"b":{"type":"integer"}},"required":["a","b"],"additionalProperties":false}""",
            )
        assertEquals(expected, toAnthropicSchema(input))
        assertFalse(
            Regex("nullable|\"STRING\"").containsMatchIn(RECEIPT_ANTHROPIC_SCHEMA.toString()),
        )
    }

    @Test
    fun joinsTextBlocksFlagsCutOffAnswersReportsRefusalsAndEmptyAnswers() {
        val body =
            parseJson(
                """{"content":[{"type":"thinking","thinking":""},{"type":"text","text":"{\"a\":"},{"type":"text","text":"1}"}],"stop_reason":"max_tokens"}""",
            )
        assertEquals(
            GeminiResult.Ok(AnswerText("""{"a":1}""", true)),
            messageAnswerText(body),
        )
        assertEquals(
            GeminiErrorKind.BLOCKED,
            messageAnswerText(parseJson(messageResponse("", "refusal"))).errOrFail().kind,
        )
        assertEquals(
            GeminiErrorKind.EMPTY_RESPONSE,
            messageAnswerText(parseJson("""{"content":[]}""")).errOrFail().kind,
        )
    }

    @Test
    fun neverPutsTheKeyIntoAnErrorDetail() =
        runBlocking {
            val (out, _) =
                readWith(
                    ReaderConfig(AiProvider.ANTHROPIC, key, "claude-haiku-5-5"),
                    listOf(
                        ResponseSpec(
                            401,
                            """{"type":"error","error":{"message":"invalid x-api-key $key"}}""",
                        ),
                    ),
                )
            val error = out.errOrFail()
            assertEquals(GeminiErrorKind.BAD_KEY, error.kind)
            assertFalse((error.detail ?: "").contains(key))
        }

    @Test
    fun fetchesImageModelsFromAnOllamaServerAndTurnsFailuresIntoNull() =
        runBlocking {
            val server = MockWebServer()
            server.start()
            try {
                val base = server.url("/").toString()
                server.enqueue(
                    MockResponse().setResponseCode(200).setBody(
                        """{"models":[{"slug":"qwen3-vl:8b","input_modalities":["text","image"]},{"slug":"llama3","input_modalities":["text"]}]}""",
                    ),
                )
                assertEquals(listOf("qwen3-vl:8b"), fetchOllamaModels(base, HttpTransport()))
                val request = server.takeRequest()
                assertEquals("/v1/models", request.path)
                server.enqueue(MockResponse().setResponseCode(500).setBody("nope"))
                assertNull(fetchOllamaModels(base, HttpTransport()))
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun cleansATypedServerAddress() {
        assertEquals("https://ollama.com", normalizeOllamaServer(""))
        assertEquals("https://ollama.com", normalizeOllamaServer(null))
        assertEquals("https://ollama.com", normalizeOllamaServer("ollama.com/"))
        assertEquals("https://box.lan:11434", normalizeOllamaServer("https://box.lan:11434/v1/"))
        assertEquals("http://10.0.0.5:11434", normalizeOllamaServer("http://10.0.0.5:11434/api"))
        assertTrue(isOllamaCloud("https://ollama.com"))
        assertFalse(isOllamaCloud("https://box.lan"))
    }

    @Test
    fun listsImageModelsFromOllamaCloudAndEveryModelFromALocalServer() {
        val cloud =
            parseJson(
                """{"data":[{"id":"glm-5.3"},{"id":"kimi-k3"}],"models":[{"slug":"kimi-k3","input_modalities":["text","image"]},{"slug":"glm-5.3","input_modalities":["text"]}]}""",
            )
        assertEquals(listOf("kimi-k3"), parseOllamaModels(cloud))
        val local =
            parseJson("""{"data":[{"id":"qwen3-vl:8b"},{"id":"gemma4:31b"}]}""")
        assertEquals(listOf("gemma4:31b", "qwen3-vl:8b"), parseOllamaModels(local))
        assertEquals(emptyList<String>(), parseOllamaModels(null))
    }
}
