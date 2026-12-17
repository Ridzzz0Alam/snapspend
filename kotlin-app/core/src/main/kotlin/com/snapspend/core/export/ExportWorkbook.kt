/** Excel export (D71): an Items sheet and a Receipts sheet, oldest first. Pure. */
package com.snapspend.core.export

import com.snapspend.core.items.effectiveUnitPrice
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.realCard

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
    val sorted = receipts.sortedWith(chronological)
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
