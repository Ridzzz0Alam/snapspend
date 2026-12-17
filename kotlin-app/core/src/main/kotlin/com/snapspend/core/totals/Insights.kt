package com.snapspend.core.totals

import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.effectiveUnitPrice
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.realCard
import com.snapspend.core.receipt.normalizedKey
import com.snapspend.core.text.LOCALE_ORDER

data class LabelTotal(
    val label: String,
    val total: Long,
)

/** Net receipt-level discounts and charges in the category breakdown, so categories add up. */
const val ADJUSTMENTS_LABEL = "Discounts & charges"

private val SHORT_MONTHS =
    listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** `YYYY-MM` keys for the `n` months ending with `today`'s month, oldest first. */
fun lastNMonths(
    today: String,
    n: Int,
): List<String> {
    var year = today.substring(0, 4).toInt()
    var month = today.substring(5, 7).toInt()
    val out = mutableListOf<String>()
    repeat(n) {
        out.add(0, "$year-${month.toString().padStart(2, '0')}")
        month -= 1
        if (month == 0) {
            month = 12
            year -= 1
        }
    }
    return out
}

fun monthLabel(
    month: String,
    short: Boolean = false,
): String {
    val index = (month.substring(5, 7).toIntOrNull() ?: 0) - 1
    val name = SHORT_MONTHS.getOrNull(index) ?: month
    return if (short) name else "$name ${month.substring(0, 4)}"
}

fun sumTotals(receipts: List<ReceiptData>): Long = receipts.sumOf { receiptTotal(it) }

data class MonthTotal(
    val month: String,
    val total: Long,
)

fun monthlyTotals(
    receipts: List<ReceiptData>,
    months: List<String>,
): List<MonthTotal> {
    val byMonth = LinkedHashMap<String, Long>()
    for (month in months) byMonth[month] = 0L
    for (receipt in receipts) {
        val month = receipt.date.take(7)
        if (byMonth.containsKey(month)) byMonth[month] = byMonth.getValue(month) + receiptTotal(receipt)
    }
    return months.map { MonthTotal(it, byMonth.getValue(it)) }
}

private fun sorted(map: Map<String, Long>): List<LabelTotal> =
    map.entries
        .map { LabelTotal(it.key, it.value) }
        .sortedWith(compareByDescending<LabelTotal> { it.total }.thenBy(LOCALE_ORDER) { it.label })

private fun add(
    map: MutableMap<String, Long>,
    key: String,
    amount: Long,
) {
    map[key] = (map[key] ?: 0L) + amount
}

private fun categoryOrFallback(category: String?): String = if (category.isNullOrEmpty()) FALLBACK_CATEGORY else category

fun totalsByStore(receipts: List<ReceiptData>): List<LabelTotal> {
    val map = LinkedHashMap<String, Long>()
    for (receipt in receipts) add(map, receipt.store, receiptTotal(receipt))
    return sorted(map)
}

/**
 * Item line totals per category. Receipts without items count under their receipt category
 * (or Other). Receipt-level discounts/charges go in one net row at the end, so the rows always
 * add up to `sumTotals` (D67).
 */
fun totalsByCategory(receipts: List<ReceiptData>): List<LabelTotal> {
    val map = LinkedHashMap<String, Long>()
    var adjustments = 0L
    for (receipt in receipts) {
        if (receipt.items.isEmpty()) {
            add(map, categoryOrFallback(receipt.category), receiptTotal(receipt))
            continue
        }
        for (item in receipt.items) add(map, categoryOrFallback(item.category), item.lineTotal)
        if (receipt.kind == ReceiptKind.SCANNED) {
            val itemsSum = receipt.items.sumOf { it.lineTotal }
            adjustments += computedTotal(receipt.items, receipt.adjustments) - itemsSum
        } else {
            // A total-only receipt that somehow has items: its printed total is what counts.
            adjustments += receipt.printedTotal - receipt.items.sumOf { it.lineTotal }
        }
    }
    val rows = sorted(map).toMutableList()
    if (adjustments != 0L) rows.add(LabelTotal(ADJUSTMENTS_LABEL, adjustments))
    return rows
}

data class CardTotal(
    val card: String?,
    val total: Long,
    val count: Int,
)

private class CardAgg(
    var total: Long = 0L,
    var count: Int = 0,
)

/** Totals per card's last 4 digits; `card = null` = no card printed (cash, unknown). */
fun totalsByCard(receipts: List<ReceiptData>): List<CardTotal> {
    val map = LinkedHashMap<String?, CardAgg>()
    for (receipt in receipts) {
        val entry = map.getOrPut(realCard(receipt.cardLast4)) { CardAgg() }
        entry.total += receiptTotal(receipt)
        entry.count += 1
    }
    return map.entries
        .map { CardTotal(it.key, it.value.total, it.value.count) }
        .sortedByDescending { it.total }
}

data class TopItem(
    val key: String,
    /** Name (+ size) as last seen. */
    val name: String,
    /** Number of purchases (receipt lines). */
    val count: Int,
    val averagePrice: Long,
    val unit: ItemUnit,
    val totalSpent: Long,
)

private class TopItemGroup(
    var name: String,
    var count: Int,
    var priceSum: Long,
    var unit: ItemUnit,
    var spent: Long,
    var date: String,
)

/** Most-bought products by number of purchases; ties -> more money spent first. */
fun topItems(
    receipts: List<ReceiptData>,
    limit: Int = 10,
): List<TopItem> {
    val groups = LinkedHashMap<String, TopItemGroup>()
    for (receipt in receipts) {
        for (item in receipt.items) {
            if (item.lineTotal <= 0L || item.quantity <= 0.0) continue
            val key = normalizedKey(item.nameEn, item.sizeLabel)
            val sizeLabel = item.sizeLabel
            val addSize = !sizeLabel.isNullOrEmpty() && !item.nameEn.lowercase().endsWith(sizeLabel.lowercase())
            val name = if (addSize) "${item.nameEn} $sizeLabel" else item.nameEn
            val price = effectiveUnitPrice(item.unitPrice, item.lineTotal, item.quantity)
            val group = groups[key]
            if (group == null) {
                groups[key] = TopItemGroup(name, 1, price, item.unit, item.lineTotal, receipt.date)
            } else {
                group.count += 1
                group.priceSum += price
                group.spent += item.lineTotal
                if (receipt.date >= group.date) {
                    group.name = name
                    group.unit = item.unit
                    group.date = receipt.date
                }
            }
        }
    }
    val ranked =
        groups.entries
            .map { (key, group) ->
                TopItem(
                    key = key,
                    name = group.name,
                    count = group.count,
                    averagePrice = Math.round(group.priceSum.toDouble() / group.count),
                    unit = group.unit,
                    totalSpent = group.spent,
                )
            }.sortedWith(
                compareByDescending<TopItem> { it.count }
                    .thenByDescending { it.totalSpent }
                    .thenBy(LOCALE_ORDER) { it.key },
            )
    return if (limit <= 0) emptyList() else ranked.take(limit)
}
