package com.snapspend.core.llm

import com.snapspend.core.text.jsTrim

data class ReaderConfig(
    val provider: AiProvider,
    val apiKey: String?,
    val model: String,
    val server: String? = null,
) {
    override fun toString(): String = "ReaderConfig(provider=$provider, model=$model, server=$server, apiKey=[key])"
}

private fun chatEndpoint(config: ReaderConfig): ChatEndpoint =
    when (config.provider) {
        AiProvider.OPENAI -> ChatEndpoint("OpenAI", OPENAI_API, ChatFlavor.OPENAI)
        AiProvider.OPENCODE -> ChatEndpoint("OpenCode Zen", OPENCODE_CHAT_API, ChatFlavor.GENERIC)
        AiProvider.OLLAMA ->
            ChatEndpoint(
                name = "Ollama",
                baseUrl = "${normalizeOllamaServer(config.server)}/v1",
                flavor = ChatFlavor.GENERIC,
                keyOptional = true,
            )
        else -> OPENROUTER_ENDPOINT
    }

private fun messagesEndpoint(config: ReaderConfig): MessagesEndpoint =
    if (config.provider == AiProvider.OPENCODE) {
        MessagesEndpoint("OpenCode Zen", OPENCODE_MESSAGES_API)
    } else {
        ANTHROPIC_ENDPOINT
    }

private fun modelOf(config: ReaderConfig): String = config.model.jsTrim().ifEmpty { providerInfo(config.provider).defaultModel }

suspend fun readReceipt(
    config: ReaderConfig,
    images: List<String>,
    categories: List<String>? = null,
    http: HttpTransport = HttpTransport(),
): GeminiResult<ExtractedReceipt> {
    val model = modelOf(config)
    val apiKey = config.apiKey ?: ""
    return when (modelApi(config.provider, model)) {
        ModelApi.GEMINI ->
            extractReceipt(
                apiKey = apiKey,
                model = model,
                images = images,
                categories = categories,
                http = http,
            )
        ModelApi.MESSAGES ->
            extractReceiptAnthropic(
                messagesEndpoint(config),
                ReadOptions(
                    apiKey = apiKey,
                    model = model,
                    images = images,
                    categories = categories,
                    http = http,
                ),
            )
        ModelApi.CHAT ->
            extractReceiptChat(
                chatEndpoint(config),
                ReadOptions(
                    apiKey = apiKey,
                    model = model,
                    images = images,
                    categories = categories,
                    http = http,
                ),
            )
    }
}

suspend fun testReader(
    config: ReaderConfig,
    http: HttpTransport = HttpTransport(),
): GeminiResult<ModelTestResult> {
    val model = modelOf(config)
    val apiKey = config.apiKey ?: ""
    return when (modelApi(config.provider, model)) {
        ModelApi.GEMINI -> testApiKey(apiKey = apiKey, model = model, http = http)
        ModelApi.MESSAGES -> testAnthropicModel(messagesEndpoint(config), apiKey, model, http)
        ModelApi.CHAT -> testChatModel(chatEndpoint(config), apiKey, model, http)
    }
}

interface ReceiptReader {
    suspend fun read(
        config: ReaderConfig,
        images: List<String>,
        categories: List<String>? = null,
    ): GeminiResult<ExtractedReceipt>

    suspend fun testKey(config: ReaderConfig): GeminiResult<ModelTestResult>
}

class HttpReceiptReader(
    private val http: HttpTransport = HttpTransport(),
) : ReceiptReader {
    override suspend fun read(
        config: ReaderConfig,
        images: List<String>,
        categories: List<String>?,
    ): GeminiResult<ExtractedReceipt> = readReceipt(config, images, categories, http)

    override suspend fun testKey(config: ReaderConfig): GeminiResult<ModelTestResult> = testReader(config, http)
}
