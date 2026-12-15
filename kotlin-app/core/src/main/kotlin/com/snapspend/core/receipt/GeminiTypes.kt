package com.snapspend.core.receipt

data class ExtractedReceipt(
    val receipt: GeminiReceipt,
    val rawJson: String,
)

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
