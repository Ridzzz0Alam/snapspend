package com.snapspend.core.receipt

import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.money.MAX_SAFE_INTEGER
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class GeminiLineItem(
    val nameEn: String,
    val nameOriginal: String? = null,
    val sizeLabel: String? = null,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long? = null,
    val lineTotal: Long,
    val category: String,
)

data class GeminiAdjustment(
    val type: AdjustmentType,
    val label: String,
    val amount: Long,
    val appliesTo: String? = null,
)

data class GeminiReceipt(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String? = null,
    val cardLast4: String? = null,
    val paymentMethod: String? = null,
    val currency: Currency = Currency.HUF,
    val items: List<GeminiLineItem>,
    val adjustments: List<GeminiAdjustment>,
    val printedTotal: Long,
    val confidence: Double? = null,
    val notes: List<String> = emptyList(),
)

sealed interface ValidationResult {
    data class Ok(
        val data: GeminiReceipt,
    ) : ValidationResult

    data class Invalid(
        val error: String,
        val issues: List<String>,
    ) : ValidationResult
}

private val json = Json { ignoreUnknownKeys = true }
private val ISO_DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")
private val TIME = Regex("""^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$""")

private fun JsonObject.primitive(key: String): JsonPrimitive? =
    when (val value = this[key]) {
        null, is JsonNull -> null
        is JsonPrimitive -> value
        else -> null
    }

private fun JsonPrimitive.stringOrNull(): String? = if (isString) content else null

/** A finite JSON number; zod's `z.number()` also rejects `1e400` (Infinity). */
private fun JsonPrimitive.numberOrNull(): Double? = if (isString) null else content.toDoubleOrNull()?.takeIf { it.isFinite() }

/** `YYYY-MM-DD` and a day that exists, so not 2026-02-31. */
fun validIsoDate(text: String): Boolean {
    if (!ISO_DATE.matches(text)) return false
    val parts = text.split('-')
    val year = parts[0].toIntOrNull() ?: return false
    val month = parts[1].toIntOrNull() ?: return false
    val day = parts[2].toIntOrNull() ?: return false
    if (year < 100) return false
    return try {
        val date = LocalDate.of(year, month, day)
        date.year == year && date.monthValue == month && date.dayOfMonth == day
    } catch (_: DateTimeParseException) {
        false
    } catch (_: java.time.DateTimeException) {
        false
    }
}

private class Issues {
    val list = mutableListOf<String>()

    fun add(
        path: String,
        message: String,
    ) {
        list.add("$path: $message")
    }
}

private fun requiredString(
    obj: JsonObject,
    key: String,
    issues: Issues,
    path: String = key,
): String? {
    val value = obj[key]
    if (value == null || value is JsonNull) {
        issues.add(path, "Required")
        return null
    }
    val text = (value as? JsonPrimitive)?.stringOrNull()
    if (text == null) {
        issues.add(path, "Expected string")
        return null
    }
    return text.trim()
}

private fun requiredRawString(
    obj: JsonObject,
    key: String,
    issues: Issues,
    path: String = key,
): String? {
    val value = obj[key]
    if (value == null || value is JsonNull) {
        issues.add(path, "Required")
        return null
    }
    val text = (value as? JsonPrimitive)?.stringOrNull()
    if (text == null) {
        issues.add(path, "Expected string")
        return null
    }
    return text
}

private fun optionalText(
    obj: JsonObject,
    key: String,
    path: String,
    issues: Issues,
): String? {
    val value = obj[key]
    if (value == null || value is JsonNull) return null
    val text = (value as? JsonPrimitive)?.stringOrNull()
    if (text == null) {
        issues.add(path, "Expected string")
        return null
    }
    return text.trim().ifEmpty { null }
}

private fun requiredNumber(
    obj: JsonObject,
    key: String,
    path: String,
    issues: Issues,
): Double? {
    val value = obj[key]
    if (value == null || value is JsonNull) {
        issues.add(path, "Required")
        return null
    }
    val number = (value as? JsonPrimitive)?.numberOrNull()
    if (number == null) {
        issues.add(path, "Expected number")
        return null
    }
    return number
}

private fun optionalNumber(
    obj: JsonObject,
    key: String,
    path: String,
    issues: Issues,
): Double? {
    val value = obj[key]
    if (value == null || value is JsonNull) return null
    val number = (value as? JsonPrimitive)?.numberOrNull()
    if (number == null) {
        issues.add(path, "Expected number")
        return null
    }
    return number
}

private fun whole(number: Double): Boolean = number % 1.0 == 0.0

private fun kindOf(text: String): ReceiptKind? =
    when (text) {
        "scanned" -> ReceiptKind.SCANNED
        "total_only" -> ReceiptKind.TOTAL_ONLY
        else -> null
    }

private fun unitOf(text: String): ItemUnit? =
    when (text) {
        "pcs" -> ItemUnit.PCS
        "kg" -> ItemUnit.KG
        else -> null
    }

private fun adjustmentTypeOf(text: String): AdjustmentType? =
    when (text) {
        "discount" -> AdjustmentType.DISCOUNT
        "charge" -> AdjustmentType.CHARGE
        "points" -> AdjustmentType.POINTS
        else -> null
    }

private fun toCents(value: Double): Long = Math.round(value * 100)

private fun money(
    value: Double,
    currency: Currency,
): Long = if (currency == Currency.HUF) value.toLong() else toCents(value)

private fun invalidFormat(issues: List<String>): ValidationResult.Invalid =
    ValidationResult.Invalid("Gemini's answer didn't match the receipt format.", issues)

fun validateReceipt(input: Any?): ValidationResult {
    val element: JsonElement =
        when (input) {
            is String -> {
                try {
                    json.parseToJsonElement(input)
                } catch (_: Exception) {
                    return ValidationResult.Invalid(
                        "Gemini returned text that is not valid JSON.",
                        emptyList(),
                    )
                }
            }
            is JsonElement -> input
            else -> return invalidFormat(listOf("(root): Expected object"))
        }

    val root = element as? JsonObject ?: return invalidFormat(listOf("(root): Expected object"))
    val issues = Issues()

    val kindText = requiredRawString(root, "kind", issues)
    val kind = kindText?.let { kindOf(it) }
    if (kindText != null && kind == null) issues.add("kind", "Invalid enum value")

    val store = requiredString(root, "store", issues)
    if (store != null && store.isEmpty()) issues.add("store", "Store name is empty")

    val date = requiredString(root, "date", issues)
    if (date != null && !validIsoDate(date)) issues.add("date", "Not a real calendar date")

    val time =
        run {
            val value = root["time"]
            if (value == null || value is JsonNull) {
                null
            } else {
                val text = (value as? JsonPrimitive)?.stringOrNull()
                if (text == null) {
                    issues.add("time", "Expected string")
                    null
                } else {
                    val trimmed = text.trim()
                    if (!TIME.matches(trimmed)) {
                        issues.add("time", "Expected time as HH:MM")
                        null
                    } else {
                        trimmed.substring(0, 5)
                    }
                }
            }
        }

    val cardLast4 =
        run {
            val value = root["cardLast4"]
            if (value == null || value is JsonNull) {
                null
            } else {
                val text = (value as? JsonPrimitive)?.stringOrNull()
                if (text == null) {
                    issues.add("cardLast4", "Expected string")
                    null
                } else {
                    val digits = text.filter { it in '0'..'9' }
                    if (digits.length >= 4) digits.takeLast(4) else null
                }
            }
        }

    val paymentMethod = optionalText(root, "paymentMethod", "paymentMethod", issues)

    val currency =
        run {
            val value = root["currency"]
            if (value == null || value is JsonNull) {
                Currency.HUF
            } else {
                val text = (value as? JsonPrimitive)?.stringOrNull()
                val parsed = text?.let { raw -> Currency.entries.firstOrNull { it.name == raw } }
                if (parsed == null) {
                    issues.add("currency", "Invalid enum value")
                    Currency.HUF
                } else {
                    parsed
                }
            }
        }

    val itemElements =
        when (val value = root["items"]) {
            null, is JsonNull -> {
                issues.add("items", "Required")
                emptyList()
            }
            is JsonArray -> value.toList()
            else -> {
                issues.add("items", "Expected array")
                emptyList()
            }
        }

    val items = mutableListOf<GeminiLineItem>()
    itemElements.forEachIndexed { index, rawItem ->
        val item = rawItem as? JsonObject
        if (item == null) {
            issues.add("items.$index", "Expected object")
            return@forEachIndexed
        }
        val base = "items.$index"
        val nameEn =
            requiredString(item, "nameEn", issues, "$base.nameEn").also { name ->
                if (name != null && name.isEmpty()) issues.add("$base.nameEn", "Item name is empty")
            }
        val nameOriginal = optionalText(item, "nameOriginal", "$base.nameOriginal", issues)
        val sizeLabel = optionalText(item, "sizeLabel", "$base.sizeLabel", issues)
        val quantity = requiredNumber(item, "quantity", "$base.quantity", issues)
        if (quantity != null && quantity <= 0) issues.add("$base.quantity", "Quantity must be > 0")
        val unitText =
            requiredRawString(item, "unit", issues, "$base.unit")?.also {
                if (unitOf(it) == null) issues.add("$base.unit", "Invalid enum value")
            }
        val unit = unitText?.let { unitOf(it) }
        val unitPrice = optionalNumber(item, "unitPrice", "$base.unitPrice", issues)
        if (unitPrice != null && unitPrice < 0) {
            issues.add("$base.unitPrice", "Number must be greater than or equal to 0")
        }
        val lineTotal = requiredNumber(item, "lineTotal", "$base.lineTotal", issues)
        val category = requiredString(item, "category", issues, "$base.category")
        if (nameEn != null && quantity != null && unit != null && lineTotal != null && category != null) {
            items.add(
                GeminiLineItem(
                    nameEn = nameEn,
                    nameOriginal = nameOriginal,
                    sizeLabel = sizeLabel,
                    quantity = quantity,
                    unit = unit,
                    unitPrice = unitPrice?.let { money(it, currency) },
                    lineTotal = money(lineTotal, currency),
                    category = category,
                ),
            )
        }
    }

    val adjustmentElements =
        when (val value = root["adjustments"]) {
            null, is JsonNull -> {
                issues.add("adjustments", "Required")
                emptyList()
            }
            is JsonArray -> value.toList()
            else -> {
                issues.add("adjustments", "Expected array")
                emptyList()
            }
        }

    val adjustments = mutableListOf<GeminiAdjustment>()
    adjustmentElements.forEachIndexed { index, rawAdjustment ->
        val adjustment = rawAdjustment as? JsonObject
        if (adjustment == null) {
            issues.add("adjustments.$index", "Expected object")
            return@forEachIndexed
        }
        val base = "adjustments.$index"
        val typeText =
            requiredRawString(adjustment, "type", issues, "$base.type")?.also {
                if (adjustmentTypeOf(it) == null) issues.add("$base.type", "Invalid enum value")
            }
        val type = typeText?.let { adjustmentTypeOf(it) }
        val label =
            requiredString(adjustment, "label", issues, "$base.label").also { text ->
                if (text != null && text.isEmpty()) issues.add("$base.label", "Adjustment label is empty")
            }
        val amount = requiredNumber(adjustment, "amount", "$base.amount", issues)
        val appliesTo = optionalText(adjustment, "appliesTo", "$base.appliesTo", issues)
        if (type != null && label != null && amount != null) {
            adjustments.add(
                GeminiAdjustment(
                    type = type,
                    label = label,
                    amount = money(Math.abs(amount), currency),
                    appliesTo = appliesTo,
                ),
            )
        }
    }

    val printedTotal = requiredNumber(root, "printedTotal", "printedTotal", issues)
    if (printedTotal != null && printedTotal < 0) {
        issues.add("printedTotal", "Number must be greater than or equal to 0")
    }

    val confidence =
        optionalNumber(root, "confidence", "confidence", issues)?.also { value ->
            if (value < 0 || value > 1) issues.add("confidence", "Number must be between 0 and 1")
        }

    val notes =
        run {
            val value = root["notes"]
            if (value == null || value is JsonNull) {
                emptyList()
            } else if (value !is JsonArray) {
                issues.add("notes", "Expected array")
                emptyList()
            } else {
                value.mapIndexedNotNull { index, entry ->
                    val text = (entry as? JsonPrimitive)?.stringOrNull()
                    if (text == null) issues.add("notes.$index", "Expected string")
                    text
                }
            }
        }

    // More than the database and sync take would silently become another amount.
    fun checkSize(
        path: String,
        value: Double?,
    ) {
        val minor = if (currency == Currency.HUF) value else value?.times(100)
        if (minor != null && Math.abs(minor) > MAX_SAFE_INTEGER) issues.add(path, "Amount is too large")
    }
    checkSize("printedTotal", printedTotal)
    itemElements.forEachIndexed { index, rawItem ->
        val item = rawItem as? JsonObject ?: return@forEachIndexed
        for (key in listOf("lineTotal", "unitPrice")) checkSize("items.$index.$key", item.primitive(key)?.numberOrNull())
    }
    adjustmentElements.forEachIndexed { index, rawAdjustment ->
        val adjustment = rawAdjustment as? JsonObject ?: return@forEachIndexed
        checkSize("adjustments.$index.amount", adjustment.primitive("amount")?.numberOrNull())
    }

    if (currency == Currency.HUF) {
        if (printedTotal != null && !whole(printedTotal)) {
            issues.add("printedTotal", "Money must be whole forints")
        }
        items.forEachIndexed { index, item ->
            if (!whole(item.lineTotal.toDouble())) issues.add("items.$index.lineTotal", "Money must be whole forints")
            val unitPrice = item.unitPrice
            if (unitPrice != null && !whole(unitPrice.toDouble())) {
                issues.add("items.$index.unitPrice", "Money must be whole forints")
            }
        }
        // Re-check the raw values: the typed items above already converted HUF to Long.
        itemElements.forEachIndexed { index, rawItem ->
            val item = rawItem as? JsonObject ?: return@forEachIndexed
            val line = item.primitive("lineTotal")?.numberOrNull()
            if (line != null && !whole(line)) issues.add("items.$index.lineTotal", "Money must be whole forints")
            val price = item.primitive("unitPrice")?.numberOrNull()
            if (price != null && !whole(price)) issues.add("items.$index.unitPrice", "Money must be whole forints")
        }
        adjustmentElements.forEachIndexed { index, rawAdjustment ->
            val adjustment = rawAdjustment as? JsonObject ?: return@forEachIndexed
            val amount = adjustment.primitive("amount")?.numberOrNull()
            if (amount != null && !whole(Math.abs(amount))) {
                issues.add("adjustments.$index.amount", "Money must be whole forints")
            }
        }
    }

    if (issues.list.isNotEmpty()) return invalidFormat(issues.list)

    val data =
        GeminiReceipt(
            kind = requireNotNull(kind),
            store = requireNotNull(store),
            date = requireNotNull(date),
            time = time,
            cardLast4 = cardLast4,
            paymentMethod = paymentMethod,
            currency = currency,
            items = items,
            adjustments = adjustments,
            printedTotal = money(requireNotNull(printedTotal), currency),
            confidence = confidence,
            notes = notes,
        )
    return ValidationResult.Ok(data)
}
