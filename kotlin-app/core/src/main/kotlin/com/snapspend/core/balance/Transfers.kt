package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatMinorUnits
import com.snapspend.core.money.formatMoney

data class TransferLike(
    val printedTotal: Long,
    val transferFee: Long?,
    val receivedAmount: Long?,
    val receivedCurrency: String?,
)

data class TransferSummary(
    val count: Int,
    val sent: Long,
    val fees: Long,
    val total: Long,
)

fun amountSent(t: TransferLike): Long = t.printedTotal - (t.transferFee ?: 0)

fun summarizeTransfers(list: List<TransferLike>): TransferSummary {
    var fees = 0L
    var total = 0L
    for (t in list) {
        fees += t.transferFee ?: 0
        total += t.printedTotal
    }
    return TransferSummary(count = list.size, sent = total - fees, fees = fees, total = total)
}

/** `25,000.50 BDT`, or null when nothing was recorded. */
fun receivedText(t: TransferLike): String? {
    val amount = t.receivedAmount
    val currency = t.receivedCurrency
    if (amount == null || currency.isNullOrEmpty()) return null
    return "${formatMinorUnits(amount)} $currency"
}

/** One line under a transfer: `Sent 50,000.00 Ft, fee 1,500.00 Ft, 25,000.50 BDT received`. */
fun transferDetail(
    t: TransferLike,
    currency: Currency = Currency.HUF,
): String {
    val parts = mutableListOf("Sent ${formatMoney(amountSent(t), currency)}")
    if ((t.transferFee ?: 0) != 0L) parts.add("fee ${formatMoney(t.transferFee!!, currency)}")
    val received = receivedText(t)
    if (received != null) parts.add("$received received")
    return parts.joinToString(", ")
}
