package com.snapspend.core

import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.GeminiErrorKind
import com.snapspend.core.llm.GeminiRequestOptions
import com.snapspend.core.llm.GeminiResult
import com.snapspend.core.llm.JsonRequest
import com.snapspend.core.llm.ReadOptions
import com.snapspend.core.llm.ReaderConfig
import com.snapspend.core.llm.chatAnswerText
import com.snapspend.core.llm.extractJsonText
import com.snapspend.core.llm.parseImageModels
import com.snapspend.core.llm.readReceipt
import com.snapspend.core.llm.testReader
import com.snapspend.core.text.jsTrim
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 4 review. Each was checked against the TypeScript with the same input
 * (reviewer's differential run: 240 Gemini and 240 chat error bodies, 34 answer bodies, the JSON
 * and Anthropic schemas, every request body, model lists, Ollama servers and provider routing all
 * matched after these fixes).
 */
class ReviewPhase4Test {
    private val secret = "sk-SECRET-123"

    private fun err(result: GeminiResult<*>) = (result as GeminiResult.Err).error

    @Test
    fun malformedOllamaServerIsANetworkErrorNotACrash() =
        runBlocking {
            val config = ReaderConfig(AiProvider.OLLAMA, null, "gemma4:31b", server = "my pc:11434")
            assertEquals(GeminiErrorKind.NETWORK, err(readReceipt(config, listOf("AAA"))).kind)
            assertEquals(GeminiErrorKind.NETWORK, err(testReader(config)).kind)
        }

    @Test
    fun keyWithForbiddenCharactersIsANetworkErrorWithoutTheKey() =
        runBlocking {
            for (provider in listOf(AiProvider.GEMINI, AiProvider.ANTHROPIC, AiProvider.OPENAI)) {
                for (key in listOf("$secret\nX", "${secret}é")) {
                    val error = err(readReceipt(ReaderConfig(provider, key, ""), listOf("AAA")))
                    assertEquals(GeminiErrorKind.NETWORK, error.kind, "$provider")
                    assertFalse(error.toString().contains(secret), "$provider leaked the key")
                }
            }
        }

    @Test
    fun keyHoldersDoNotPrintTheKey() {
        val printed =
            listOf(
                GeminiRequestOptions(apiKey = secret, model = "m"),
                JsonRequest("https://x/v1", "POST", mapOf("Authorization" to "Bearer $secret"), null, secret, "X", "m"),
                ReadOptions(apiKey = secret, model = "m", images = listOf("A")),
                ReaderConfig(AiProvider.OPENAI, secret, "m"),
            ).map { it.toString() }
        printed.forEach { assertFalse(it.contains(secret), it) }
    }

    @Test
    fun trimMatchesJavaScript() {
        assertEquals("x", "﻿ x ﻿".jsTrim())
        assertEquals("\u001Fx\u001F", "\u001Fx\u001F".jsTrim())
        // A BOM-only answer is empty in JS; a U+001F answer is not.
        val bom = chatAnswerText(Json.parseToJsonElement("""{"choices":[{"message":{"content":"﻿"}}]}"""))
        assertEquals(GeminiErrorKind.EMPTY_RESPONSE, err(bom).kind)
        val unit = chatAnswerText(Json.parseToJsonElement("""{"choices":[{"message":{"content":"\u001F"}}]}"""))
        assertTrue(unit is GeminiResult.Ok)
        assertEquals("{\"t\":1}", extractJsonText("  {\"t\":1} ﻿"))
    }

    @Test
    fun booleanPriceIsANumberLikeJs() {
        val body =
            Json.parseToJsonElement(
                """{"data":[{"id":"h/img","architecture":{"input_modalities":["image"]},"pricing":{"prompt":true}}]}""",
            )
        assertEquals(1_000_000.0, parseImageModels(body).single().inputPerMillion)
    }
}
