package com.snapspend.core.receipt

import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReceiptSchemaTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private val validScanned: JsonObject = Json.parseToJsonElement(resource("/gemini/valid_scanned.json")).jsonObject
    private val validTotalOnly: JsonObject =
        Json.parseToJsonElement(resource("/gemini/valid_total_only.json")).jsonObject

    private fun mutate(block: (MutableMap<String, JsonElement>) -> Unit): JsonObject {
        val map = validScanned.toMutableMap()
        block(map)
        return JsonObject(map)
    }

    private fun setItem(
        map: MutableMap<String, JsonElement>,
        index: Int,
        key: String,
        value: JsonElement,
    ) {
        val items = (map.getValue("items") as JsonArray).toMutableList()
        val item = (items[index] as JsonObject).toMutableMap()
        item[key] = value
        items[index] = JsonObject(item)
        map["items"] = JsonArray(items)
    }

    private fun setAdjustment(
        map: MutableMap<String, JsonElement>,
        index: Int,
        key: String,
        value: JsonElement,
    ) {
        val adjustments = (map.getValue("adjustments") as JsonArray).toMutableList()
        val adjustment = (adjustments[index] as JsonObject).toMutableMap()
        adjustment[key] = value
        adjustments[index] = JsonObject(adjustment)
        map["adjustments"] = JsonArray(adjustments)
    }

    private fun assertInvalid(
        input: Any?,
        path: String? = null,
    ) {
        val result = validateReceipt(input)
        assertTrue(result is ValidationResult.Invalid, "expected invalid")
        if (path != null) {
            assertTrue(
                result.issues.any { it.startsWith("$path:") },
                "expected issue at $path, got ${result.issues}",
            )
        }
    }

    @Test
    fun storesNegativeAdjustmentAsPositive() {
        val input =
            mutate { map ->
                setAdjustment(map, 0, "amount", JsonPrimitive(-100))
            }
        val result = validateReceipt(input)
        assertTrue(result is ValidationResult.Ok)
        assertEquals(100L, result.data.adjustments[0].amount)
        assertEquals(AdjustmentType.POINTS, result.data.adjustments[0].type)
    }

    @Test
    fun acceptsFullScannedAndFillsDefaults() {
        val result = validateReceipt(validScanned)
        assertTrue(result is ValidationResult.Ok)
        val data = result.data
        assertEquals("INTERSPAR", data.store)
        assertEquals("4821", data.cardLast4)
        assertEquals(3, data.items.size)
        assertEquals(
            GeminiLineItem(
                nameEn = "Bio bag",
                nameOriginal = null,
                sizeLabel = null,
                quantity = 1.0,
                unit = ItemUnit.PCS,
                unitPrice = null,
                lineTotal = 19,
                category = "Household & Cleaning",
            ),
            data.items[2],
        )
    }

    @Test
    fun acceptsTotalOnlyWithOptionalFieldsMissing() {
        val result = validateReceipt(validTotalOnly)
        assertTrue(result is ValidationResult.Ok)
        val data = result.data
        assertEquals(ReceiptKind.TOTAL_ONLY, data.kind)
        assertNull(data.time)
        assertNull(data.cardLast4)
        assertNull(data.paymentMethod)
        assertNull(data.confidence)
        assertEquals(emptyList(), data.notes)
    }

    @Test
    fun acceptsRawJsonString() {
        assertTrue(validateReceipt(resource("/gemini/valid_total_only.json")) is ValidationResult.Ok)
    }

    @Test
    fun dropsSecondsAndUnusableCard() {
        val input =
            mutate { map ->
                map["time"] = JsonPrimitive("09:05:33")
                map["cardLast4"] = JsonPrimitive("XX")
            }
        val result = validateReceipt(input)
        assertTrue(result is ValidationResult.Ok)
        assertEquals("09:05", result.data.time)
        assertNull(result.data.cardLast4)
    }

    @Test
    fun rejectsInvalidFieldsWithPaths() {
        assertInvalid(mutate { it.remove("store") }, "store")
        assertInvalid(mutate { it["store"] = JsonPrimitive("  ") }, "store")
        assertInvalid(mutate { it["kind"] = JsonPrimitive("manual") }, "kind")
        assertInvalid(mutate { it["date"] = JsonPrimitive("02/11/2026") }, "date")
        assertInvalid(mutate { it["date"] = JsonPrimitive("2026-02-30") }, "date")
        assertInvalid(mutate { it["time"] = JsonPrimitive("25:00") }, "time")
        assertInvalid(mutate { setItem(it, 0, "lineTotal", JsonPrimitive(570.5)) }, "items.0.lineTotal")
        assertInvalid(mutate { it["printedTotal"] = JsonPrimitive("1070") }, "printedTotal")
        assertInvalid(mutate { setItem(it, 1, "unit", JsonPrimitive("g")) }, "items.1.unit")
        assertInvalid(mutate { setItem(it, 0, "quantity", JsonPrimitive(0)) }, "items.0.quantity")
        assertInvalid(
            mutate { setAdjustment(it, 0, "amount", JsonPrimitive(99.5)) },
            "adjustments.0.amount",
        )
        assertInvalid(
            mutate { setAdjustment(it, 0, "type", JsonPrimitive("refund")) },
            "adjustments.0.type",
        )
        assertInvalid(mutate { it["items"] = JsonNull }, "items")
        assertInvalid(mutate { it["confidence"] = JsonPrimitive(1.5) }, "confidence")
    }

    @Test
    fun rejectsWrongShapesWithoutThrowing() {
        for (input in listOf(null, 42, "not json {", "[]")) {
            val result = validateReceipt(input)
            assertTrue(result is ValidationResult.Invalid)
            assertTrue(result.error.isNotEmpty())
        }
    }

    @Test
    fun refusesAmountsTooLargeToStore() {
        val result = validateReceipt(mutate { it["printedTotal"] = JsonPrimitive(1e17) })
        assertFalse(result is ValidationResult.Ok)
        assertTrue(result.toString().contains("printedTotal"))
    }

    @Test
    fun onlyRealDates() {
        assertTrue(validIsoDate("2028-02-29"))
        for (bad in listOf("2026-02-31", "2026-13-01", "0000-01-01", "2026-1-1", "", "x")) assertFalse(validIsoDate(bad), bad)
    }
}
