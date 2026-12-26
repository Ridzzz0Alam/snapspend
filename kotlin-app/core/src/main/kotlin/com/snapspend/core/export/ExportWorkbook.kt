/**
 * Excel export (D71): an Items sheet and a Receipts sheet, oldest first. Pure. Those two hold the
 * forint spending only, so their columns can be added up; expenses in EUR and USD and transfers get
 * sheets of their own (D164).
 */
package com.snapspend.core.export

import com.snapspend.core.items.effectiveUnitPrice
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.money.realCard
import java.math.BigDecimal

data class ExportItem(
    val nameEn: String,
    val nameOriginal: String?,
    val sizeLabel: String?,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long?,
    val lineTotal: Long,
    val category: String,
)

data class ExportAdjustment(
    val type: AdjustmentType,
    val label: String,
    val amount: Long,
)

data class ExportReceipt(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String?,
    val printedTotal: Long,
    val cardLast4: String?,
    val category: String?,
    val note: String?,
    val items: List<ExportItem>,
    val adjustments: List<ExportAdjustment>,
    val currency: Currency = Currency.HUF,
    val transferFee: Long? = null,
    /** In hundredths of [receivedCurrency]. */
    val receivedAmount: Long? = null,
    val receivedCurrency: String? = null,
)

private val KIND_LABEL =
    mapOf(
        ReceiptKind.SCANNED to "Scanned",
        ReceiptKind.TOTAL_ONLY to "Total only",
        ReceiptKind.MANUAL to "Manual",
        ReceiptKind.TRANSFER to "Transfer",
    )

private val chronological =
    Comparator<ExportReceipt> { a, b ->
        val byDate = a.date.compareTo(b.date)
        if (byDate != 0) {
            byDate
        } else {
            (a.time ?: "99").compareTo(b.time ?: "99")
        }
    }

private fun sumOf(
    r: ExportReceipt,
    type: AdjustmentType,
): Long? {
    val list = r.adjustments.filter { it.type == type }
    return if (list.isEmpty()) null else list.sumOf { it.amount }
}

private fun unitLabel(unit: ItemUnit): String =
    when (unit) {
        ItemUnit.PCS -> "pcs"
        ItemUnit.KG -> "kg"
    }

/** items − discounts + charges. `points` adjustments are ignored (SPEC §5). */
private fun receiptTotalFor(r: ExportReceipt): Long {
    if (r.kind != ReceiptKind.SCANNED) return r.printedTotal
    var total = 0L
    for (item in r.items) total += item.lineTotal
    for (adjustment in r.adjustments) {
        when (adjustment.type) {
            AdjustmentType.DISCOUNT -> total -= adjustment.amount
            AdjustmentType.CHARGE -> total += adjustment.amount
            AdjustmentType.POINTS -> Unit
        }
    }
    return total
}

fun buildExportSheets(receipts: List<ExportReceipt>): List<SheetSpec> {
    val (transfers, expenses) = receipts.sortedWith(chronological).partition { it.kind == ReceiptKind.TRANSFER }
    val (forints, others) = expenses.partition { it.currency == Currency.HUF }
    return forintSheets(forints) +
        listOfNotNull(
            others.takeIf { it.isNotEmpty() }?.let(::otherCurrencySheet),
            transfers.takeIf { it.isNotEmpty() }?.let(::transferSheet),
        )
}

private fun cents(minor: Long): Cell = Cell.Number(BigDecimal.valueOf(minor, 2))

private fun text(value: String?): Cell? = value?.let { Cell.Text(it) }

private fun otherCurrencySheet(expenses: List<ExportReceipt>): SheetSpec =
    SheetSpec(
        name = "EUR and USD",
        columns =
            listOf(
                Column("Date", CellFormat.DATE, 11),
                Column("Time", width = 6),
                Column("Store", width = 18),
                Column("Type", width = 10),
                Column("Currency", width = 9),
                Column("Total", CellFormat.CENTS, 11),
                Column("Printed total", CellFormat.CENTS, 12),
                Column("Items", width = 40),
                Column("Card", width = 6),
                Column("Category", width = 18),
                Column("Note", width = 24),
            ),
        rows =
            expenses.map { r ->
                listOf(
                    Cell.Date(r.date),
                    text(r.time),
                    text(r.store),
                    text(KIND_LABEL.getValue(r.kind)),
                    text(r.currency.name),
                    cents(receiptTotalFor(r)),
                    cents(r.printedTotal),
                    text(r.items.joinToString(", ") { "${it.nameEn} ${BigDecimal.valueOf(it.lineTotal, 2).toPlainString()}" }),
                    text(realCard(r.cardLast4)),
                    text(r.category),
                    text(r.note),
                )
            },
    )

private fun transferSheet(transfers: List<ExportReceipt>): SheetSpec =
    SheetSpec(
        name = "Transfers",
        columns =
            listOf(
                Column("Date", CellFormat.DATE, 11),
                Column("Time", width = 6),
                Column("Sent to", width = 18),
                Column("Sent (Ft)", CellFormat.MONEY, 11),
                Column("Fee (Ft)", CellFormat.MONEY, 9),
                Column("Total (Ft)", CellFormat.MONEY, 11),
                Column("Received", CellFormat.CENTS, 12),
                Column("Received currency", width = 17),
                Column("Card", width = 6),
                Column("Note", width = 24),
            ),
        rows =
            transfers.map { r ->
                listOf(
                    Cell.Date(r.date),
                    text(r.time),
                    text(r.store),
                    Cell.Number(r.printedTotal - (r.transferFee ?: 0)),
                    r.transferFee?.let { Cell.Number(it) },
                    Cell.Number(r.printedTotal),
                    r.receivedAmount?.let(::cents),
                    text(r.receivedCurrency),
                    text(realCard(r.cardLast4)),
                    text(r.note),
                )
            },
    )

private fun forintSheets(sorted: List<ExportReceipt>): List<SheetSpec> {
    val itemsRows =
        sorted.flatMap { r ->
            r.items.map { it ->
                listOf<Cell?>(
                    Cell.Date(r.date),
                    r.time?.let { t -> Cell.Text(t) },
                    Cell.Text(r.store),
                    Cell.Text(it.nameEn),
                    it.nameOriginal?.let { v -> Cell.Text(v) },
                    it.sizeLabel?.let { v -> Cell.Text(v) },
                    Cell.Number(it.quantity),
                    Cell.Text(unitLabel(it.unit)),
                    if (it.quantity > 0) {
                        Cell.Number(effectiveUnitPrice(it.unitPrice, it.lineTotal, it.quantity))
                    } else {
                        it.unitPrice?.let { p -> Cell.Number(p) }
                    },
                    Cell.Number(it.lineTotal),
                    Cell.Text(it.category),
                    realCard(r.cardLast4)?.let { v -> Cell.Text(v) },
                )
            }
        }
    val receiptRows =
        sorted.map { r ->
            listOf<Cell?>(
                Cell.Date(r.date),
                r.time?.let { t -> Cell.Text(t) },
                Cell.Text(r.store),
                Cell.Text(KIND_LABEL.getValue(r.kind)),
                Cell.Number(receiptTotalFor(r)),
                Cell.Number(r.printedTotal),
                Cell.Number(r.items.size),
                sumOf(r, AdjustmentType.DISCOUNT)?.let { v -> Cell.Number(v) },
                sumOf(r, AdjustmentType.CHARGE)?.let { v -> Cell.Number(v) },
                sumOf(r, AdjustmentType.POINTS)?.let { v -> Cell.Number(v) },
                realCard(r.cardLast4)?.let { v -> Cell.Text(v) },
                r.category?.let { v -> Cell.Text(v) },
                r.note?.let { v -> Cell.Text(v) },
            )
        }
    return listOf(
        SheetSpec(
            name = "Items",
            columns =
                listOf(
                    Column("Date", CellFormat.DATE, 11),
                    Column("Time", width = 6),
                    Column("Store", width = 18),
                    Column("Item", width = 30),
                    Column("Original name", width = 28),
                    Column("Size", width = 8),
                    Column("Qty", CellFormat.QTY, 7),
                    Column("Unit", width = 5),
                    Column("Unit price (Ft)", CellFormat.MONEY, 13),
                    Column("Total (Ft)", CellFormat.MONEY, 11),
                    Column("Category", width = 20),
                    Column("Card", width = 6),
                ),
            rows = itemsRows,
        ),
        SheetSpec(
            name = "Receipts",
            columns =
                listOf(
                    Column("Date", CellFormat.DATE, 11),
                    Column("Time", width = 6),
                    Column("Store", width = 18),
                    Column("Type", width = 10),
                    Column("Total (Ft)", CellFormat.MONEY, 11),
                    Column("Printed total (Ft)", CellFormat.MONEY, 15),
                    Column("Items", width = 6),
                    Column("Discounts (Ft)", CellFormat.MONEY, 13),
                    Column("Charges (Ft)", CellFormat.MONEY, 12),
                    Column("Points (Ft)", CellFormat.MONEY, 11),
                    Column("Card", width = 6),
                    Column("Category", width = 18),
                    Column("Note", width = 24),
                ),
            rows = receiptRows,
        ),
    )
}

enum class ExportFileKind {
    XLSX,
    JSON,
}

fun exportFileName(
    todayIso: String,
    kind: ExportFileKind,
): String =
    if (kind == ExportFileKind.XLSX) {
        "snapspend-$todayIso.xlsx"
    } else {
        "snapspend-backup-$todayIso.json"
    }
