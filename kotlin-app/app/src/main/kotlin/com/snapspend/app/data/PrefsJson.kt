package com.snapspend.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

fun parseStringList(raw: String?): List<String> {
    if (raw.isNullOrEmpty()) return emptyList()
    return try {
        val array = Json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        array.mapNotNull { element ->
            val primitive = element as? JsonPrimitive ?: return@mapNotNull null
            if (primitive.isString) primitive.content else null
        }
    } catch (_: Exception) {
        emptyList()
    }
}

fun parseStringSet(raw: String?): Set<String> = parseStringList(raw).toSet()

fun encodeStringList(values: Collection<String>): String = JsonArray(values.map { JsonPrimitive(it) }).toString()
