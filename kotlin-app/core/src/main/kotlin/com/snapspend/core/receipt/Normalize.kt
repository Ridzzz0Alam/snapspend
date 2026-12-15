package com.snapspend.core.receipt

import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.items.coerceCategory
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.totals.computedTotal

data class StoreAlias(
    val raw: String,
    val canonical: String,
)

val DEFAULT_STORE_ALIASES: List<StoreAlias> =
    listOf(StoreAlias("INTERSPAR", "SPAR (Interspar)"))

private val SPACES = Regex("[\\s\\p{Zs}]+")

private fun collapse(value: String): String = value.trim().replace(SPACES, " ")

fun normalizedKey(
    nameEn: String,
    sizeLabel: String? = null,
): String {
    val name = collapse(nameEn).lowercase()
    val size = if (sizeLabel != null) collapse(sizeLabel).lowercase() else ""
    if (size.isEmpty() || name == size || name.endsWith(" $size")) return name
    return "$name $size"
}

fun applyStoreAlias(
    store: String,
    aliases: List<StoreAlias> = DEFAULT_STORE_ALIASES,
): String {
    val cleaned = collapse(store)
    val key = cleaned.lowercase()
    val hit = aliases.firstOrNull { collapse(it.raw).lowercase() == key }
    return hit?.canonical ?: cleaned
}

data class StoreAliasErrors(
    val raw: String? = null,
    val canonical: String? = null,
)

fun checkStoreAlias(
    raw: String,
    canonical: String,
    existing: List<StoreAlias>,
    currentRaw: String? = null,
): StoreAliasErrors? {
    val cleanedRaw = collapse(raw)
    val cleanedCanonical = collapse(canonical)
    var rawError: String? = null
    var canonicalError: String? = null
    if (cleanedRaw.isEmpty()) rawError = "Enter the name as printed"
    if (cleanedCanonical.isEmpty()) canonicalError = "Enter the name to show"
    if (
        cleanedRaw.isNotEmpty() &&
        cleanedCanonical.isNotEmpty() &&
        cleanedRaw.lowercase() == cleanedCanonical.lowercase()
    ) {
        canonicalError = "Same as the printed name"
    }
    val key = cleanedRaw.lowercase()
    val clash =
        existing.firstOrNull {
            collapse(it.raw).lowercase() == key && it.raw != currentRaw
        }
    if (cleanedRaw.isNotEmpty() && clash != null) {
        rawError = "Already mapped to \"${clash.canonical}\""
    }
    return if (rawError != null || canonicalError != null) {
        StoreAliasErrors(rawError, canonicalError)
    } else {
        null
    }
}

data class NormalizedItem(
    val line: GeminiLineItem,
    val position: Int,
    val normalizedKey: String,
) {
    val category: String
        get() = line.category
}

data class NormalizedReceipt(
    val source: GeminiReceipt,
    val store: String,
    val items: List<NormalizedItem>,
    val computedTotal: Long,
) {
    val kind: ReceiptKind
        get() = source.kind
    val date: String
        get() = source.date
    val time: String?
        get() = source.time
    val cardLast4: String?
        get() = source.cardLast4
    val paymentMethod: String?
        get() = source.paymentMethod
    val currency
        get() = source.currency
    val adjustments: List<GeminiAdjustment>
        get() = source.adjustments
    val printedTotal: Long
        get() = source.printedTotal
    val confidence: Double?
        get() = source.confidence
    val notes: List<String>
        get() = source.notes
}

fun normalizeReceipt(
    receipt: GeminiReceipt,
    aliases: List<StoreAlias> = DEFAULT_STORE_ALIASES,
    categories: List<String> = DEFAULT_CATEGORIES,
): NormalizedReceipt {
    val items =
        receipt.items.mapIndexed { position, item ->
            NormalizedItem(
                line = item.copy(category = coerceCategory(item.category, categories)),
                position = position,
                normalizedKey = normalizedKey(item.nameEn, item.sizeLabel),
            )
        }
    val computed =
        computedTotal(
            items.map { item ->
                com.snapspend.core.model.LineItem(
                    nameEn = item.line.nameEn,
                    nameOriginal = item.line.nameOriginal,
                    sizeLabel = item.line.sizeLabel,
                    quantity = item.line.quantity,
                    unit = item.line.unit,
                    unitPrice = item.line.unitPrice,
                    lineTotal = item.line.lineTotal,
                    category = item.line.category,
                )
            },
            receipt.adjustments.map { adjustment ->
                com.snapspend.core.model.Adjustment(
                    type = adjustment.type,
                    label = adjustment.label,
                    amount = adjustment.amount,
                    appliesTo = adjustment.appliesTo,
                )
            },
        )
    return NormalizedReceipt(
        source = receipt,
        store = applyStoreAlias(receipt.store, aliases),
        items = items,
        computedTotal = computed,
    )
}
