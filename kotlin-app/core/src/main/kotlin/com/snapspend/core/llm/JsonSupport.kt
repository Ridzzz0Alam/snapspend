package com.snapspend.core.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal val LLM_JSON: Json = Json { ignoreUnknownKeys = true }

private val JSON_NUMBER = Regex("-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?")

private fun isStrictJson(element: JsonElement): Boolean =
    when (element) {
        is JsonNull -> true
        is JsonObject -> element.values.all(::isStrictJson)
        is JsonArray -> element.all(::isStrictJson)
        is JsonPrimitive ->
            if (element.isString) {
                true
            } else {
                val content = element.content
                content == "true" || content == "false" || JSON_NUMBER.matches(content)
            }
    }

internal fun parseJsonOrNull(text: String): JsonElement? =
    try {
        val parsed = LLM_JSON.parseToJsonElement(text)
        if (isStrictJson(parsed)) parsed else null
    } catch (_: Exception) {
        null
    }

internal fun JsonElement?.objOrNull(): JsonObject? = this as? JsonObject

internal fun JsonObject.stringOrNull(key: String): String? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val primitive = value as? JsonPrimitive ?: return null
    if (!primitive.isString) return null
    return primitive.content
}

internal fun JsonObject.rawStringOrNull(key: String): String? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val primitive = value as? JsonPrimitive ?: return null
    if (!primitive.isString) return null
    return primitive.content
}

internal fun JsonObject.arrayOrNull(key: String): JsonArray? = this[key] as? JsonArray

internal fun JsonObject.objectOrNull(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonElement.stringValueOrNull(): String? {
    if (this is JsonNull) return null
    val primitive = this as? JsonPrimitive ?: return null
    return if (primitive.isString) primitive.content else null
}

internal fun JsonElement.isJsonString(): Boolean = (this as? JsonPrimitive)?.isString == true

/** JS truthiness for a JSON value (only used for fields like `refusal` / `thought`). */
internal fun JsonElement?.jsTruthy(): Boolean =
    when (this) {
        null, is JsonNull -> false
        is JsonPrimitive ->
            if (isString) {
                content.isNotEmpty()
            } else {
                val value = content
                value != "false" && value != "null" && (value.toDoubleOrNull() != 0.0)
            }
        else -> true
    }
