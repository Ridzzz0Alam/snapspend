package com.snapspend.core.totals

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind

fun computedTotal(
    items: List<LineItem>,
    adjustments: List<Adjustment>,
): Long {
    var total = 0L
    for (item in items) total += item.lineTotal
    for (adjustment in adjustments) {
        when (adjustment.type) {
            AdjustmentType.DISCOUNT -> total -= adjustment.amount
            AdjustmentType.CHARGE -> total += adjustment.amount
            AdjustmentType.POINTS -> Unit
        }
    }
    return total
}

fun pointsTotal(adjustments: List<Adjustment>): Long = adjustments.filter { it.type == AdjustmentType.POINTS }.sumOf { it.amount }

fun receiptTotal(receipt: ReceiptData): Long =
    if (receipt.kind == ReceiptKind.SCANNED) {
        computedTotal(receipt.items, receipt.adjustments)
    } else {
        receipt.printedTotal
    }

fun dayTotals(receipts: List<ReceiptData>): Map<String, Long> {
    val byDay = LinkedHashMap<String, Long>()
    for (receipt in receipts) {
        byDay[receipt.date] = (byDay[receipt.date] ?: 0L) + receiptTotal(receipt)
    }
    val sorted = LinkedHashMap<String, Long>()
    for (key in byDay.keys.sorted()) sorted[key] = byDay.getValue(key)
    return sorted
}

data class SanityCheck(
    val computed: Long,
    val printed: Long,
    val diff: Long,
    val ok: Boolean,
)

fun sanityCheck(receipt: ReceiptData): SanityCheck {
    val computed = computedTotal(receipt.items, receipt.adjustments)
    val printed = receipt.printedTotal
    val diff = printed - computed
    val points = pointsTotal(receipt.adjustments)
    val ok = diff == 0L || (points > 0L && printed + points == computed)
    return SanityCheck(computed, printed, diff, ok)
}
