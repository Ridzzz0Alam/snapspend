package com.snapspend.core.format

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatAmount
import com.snapspend.core.money.formatLogMoney
import com.snapspend.core.totals.receiptTotal
import java.math.BigDecimal
import java.math.RoundingMode

private const val TIMES = "\u00D7"
private const val MINUS = "\u2212"

data class DailyLogOptions(
    val grandTotal: Boolean,
)

fun formatLogDate(iso: String): String {
    val parts = iso.split('-')
    // Never crash the log on a malformed date: print it as stored.
    if (parts.size < 3) return iso
    return "${parts[2]}/${parts[1]}/${parts[0]}"
}

private fun unitPriceOf(item: LineItem): Long {
    if (item.unitPrice != null) return item.unitPrice
    if (item.quantity == 0.0) return 0L
    return Math.round(item.lineTotal.toDouble() / item.quantity)
}

/** Like JS `String(n)` for quantities: `2`, `1.5`, `0.0005` (never `5.0E-4`). */
private fun numberText(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }

/**
 * Like JS `toFixed(3)`: rounds the exact binary value, so 0.7925 (stored as 0.79249...) gives
 * `0.792`. `String.format("%.3f")` rounds the decimal text instead and would give `0.793`.
 */
private fun fixed3(value: Double): String = BigDecimal(value).setScale(3, RoundingMode.HALF_UP).toPlainString()

private fun itemMoney(
    amount: Long,
    currency: Currency,
): String =
    if (currency == Currency.HUF) {
        "${formatAmount(amount)}Ft"
    } else {
        "${formatLogMoney(amount, currency)} ${currency.name}"
    }

fun formatItemToken(
    item: LineItem,
    currency: Currency = Currency.HUF,
): String {
    val name = if (!item.sizeLabel.isNullOrEmpty()) "${item.nameEn} ${item.sizeLabel}" else item.nameEn
    val total = itemMoney(item.lineTotal, currency)
    val unitPrice = itemMoney(unitPriceOf(item), currency)

    if (item.unit == ItemUnit.KG) {
        val quantity = fixed3(item.quantity)
        return "$name ${quantity}Kg${TIMES}$unitPrice/Kg $total"
    }
    if (item.quantity == 1.0) return "$name $total"
    return "$name ${numberText(item.quantity)}Db${TIMES}$unitPrice/Db $total"
}

private fun formatAdjustment(
    adjustment: Adjustment,
    currency: Currency,
): String =
    when (adjustment.type) {
        AdjustmentType.DISCOUNT ->
            " $MINUS ${adjustment.label} ${itemMoney(adjustment.amount, currency)}"
        AdjustmentType.CHARGE -> " + ${adjustment.label} ${itemMoney(adjustment.amount, currency)}"
        AdjustmentType.POINTS -> ""
    }

private fun totalMoney(
    amount: Long,
    currency: Currency,
): String = "${formatLogMoney(amount, currency)} ${if (currency == Currency.HUF) "Ft" else currency.name}"

fun formatReceiptBody(receipt: ReceiptData): String {
    if (receipt.kind != ReceiptKind.SCANNED && receipt.items.isEmpty()) return ""
    val currency = currencyOf(receipt.currency)
    val items = receipt.items.joinToString(" + ") { formatItemToken(it, currency) }
    val adjustments = receipt.adjustments.joinToString("") { formatAdjustment(it, currency) }
    return "$items$adjustments"
}

fun formatReceiptLine(receipt: ReceiptData): String {
    val total = totalMoney(receiptTotal(receipt), currencyOf(receipt.currency))
    val body = formatReceiptBody(receipt)
    if (body.isEmpty()) return "${receipt.store} => $total"
    return "${receipt.store} => $body = $total"
}

fun compareInDay(
    a: ReceiptData,
    b: ReceiptData,
): Int {
    val timeA = a.time
    val timeB = b.time
    if (timeA != timeB) {
        if (timeA == null) return 1
        if (timeB == null) return -1
        return timeA.compareTo(timeB)
    }
    return (a.createdAt ?: 0L).compareTo(b.createdAt ?: 0L)
}

fun formatDailyLog(
    receipts: List<ReceiptData>,
    options: DailyLogOptions,
): String {
    val byDay = LinkedHashMap<String, MutableList<ReceiptData>>()
    for (receipt in receipts) {
        byDay.getOrPut(receipt.date) { mutableListOf() }.add(receipt)
    }
    val days = byDay.keys.sorted()

    val grand = LinkedHashMap<Currency, Long>()
    val blocks =
        days.map { day ->
            val dayReceipts = byDay.getValue(day).sortedWith(Comparator { a, b -> compareInDay(a, b) })
            val dayTotals = LinkedHashMap<Currency, Long>()
            val lines = mutableListOf(formatLogDate(day))
            for (receipt in dayReceipts) {
                lines.add(formatReceiptLine(receipt))
                val currency = currencyOf(receipt.currency)
                val total = receiptTotal(receipt)
                dayTotals[currency] = (dayTotals[currency] ?: 0L) + total
                grand[currency] = (grand[currency] ?: 0L) + total
            }
            for (currency in CURRENCIES) {
                val total = dayTotals[currency]
                if (total != null) lines.add("TOTAL - ${totalMoney(total, currency)}")
            }
            lines.joinToString("\n")
        }

    if (blocks.isEmpty()) return ""
    val result = blocks.toMutableList()
    if (options.grandTotal) {
        result.add(
            CURRENCIES
                .filter { grand.containsKey(it) }
                .joinToString("\n") { currency ->
                    "GRAND TOTAL - ${totalMoney(grand.getValue(currency), currency)}"
                },
        )
    }
    return result.joinToString("\n\n")
}
