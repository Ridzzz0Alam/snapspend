package com.snapspend.core.export

import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportWorkbookTest {
    private val receipts =
        listOf(
            ExportReceipt(
                kind = ReceiptKind.SCANNED,
                store = "TESCO",
                date = "2026-11-07",
                time = "18:05",
                printedTotal = 1366,
                cardLast4 = "4821",
                category = null,
                note = null,
                items =
                    listOf(
                        ExportItem(
                            nameEn = "Milka",
                            nameOriginal = "MILKA ALPESI",
                            sizeLabel = "90g",
                            quantity = 2.0,
                            unit = ItemUnit.PCS,
                            unitPrice = 699,
                            lineTotal = 1398,
                            category = "Snacks & Sweets",
                        ),
                        ExportItem(
                            nameEn = "Banana",
                            nameOriginal = null,
                            sizeLabel = null,
                            quantity = 0.792,
                            unit = ItemUnit.KG,
                            unitPrice = null,
                            lineTotal = 839,
                            category = "Fruit & Veg",
                        ),
                    ),
                adjustments =
                    listOf(
                        ExportAdjustment(AdjustmentType.DISCOUNT, "Clubcard", 900),
                        ExportAdjustment(AdjustmentType.CHARGE, "Deposit", 29),
                        ExportAdjustment(AdjustmentType.POINTS, "Repont", 50),
                    ),
            ),
            ExportReceipt(
                kind = ReceiptKind.MANUAL,
                store = "Yettel Recharge",
                date = "2026-11-02",
                time = null,
                printedTotal = 3000,
                cardLast4 = null,
                category = "Phone & Top-ups",
                note = "monthly",
                items = emptyList(),
                adjustments = emptyList(),
            ),
        )

    private val sheets = buildExportSheets(receipts)
    private val itemsSheet = sheets[0]
    private val receiptsSheet = sheets[1]

    @Test
    fun itemsSheetOneRowPerItemOldestReceiptFirstUnitPriceFilledIn() {
        assertEquals("Items", itemsSheet.name)
        assertEquals(
            listOf(
                "Date",
                "Time",
                "Store",
                "Item",
                "Original name",
                "Size",
                "Qty",
                "Unit",
                "Unit price (Ft)",
                "Total (Ft)",
                "Category",
                "Card",
            ),
            itemsSheet.columns.map { it.header },
        )
        val expected: List<List<Cell?>> =
            listOf(
                listOf(
                    Cell.Date("2026-11-07"),
                    Cell.Text("18:05"),
                    Cell.Text("TESCO"),
                    Cell.Text("Milka"),
                    Cell.Text("MILKA ALPESI"),
                    Cell.Text("90g"),
                    Cell.Number(2.0),
                    Cell.Text("pcs"),
                    Cell.Number(699L),
                    Cell.Number(1398L),
                    Cell.Text("Snacks & Sweets"),
                    Cell.Text("4821"),
                ),
                listOf(
                    Cell.Date("2026-11-07"),
                    Cell.Text("18:05"),
                    Cell.Text("TESCO"),
                    Cell.Text("Banana"),
                    null,
                    null,
                    Cell.Number(0.792),
                    Cell.Text("kg"),
                    Cell.Number(1059L),
                    Cell.Number(839L),
                    Cell.Text("Fruit & Veg"),
                    Cell.Text("4821"),
                ),
            )
        assertEquals(expected, itemsSheet.rows)
    }

    @Test
    fun receiptsSheetTotalsAdjustmentsSplitOutManualEntriesIncluded() {
        assertEquals("Receipts", receiptsSheet.name)
        assertEquals(
            listOf(
                "Date",
                "Time",
                "Store",
                "Type",
                "Total (Ft)",
                "Printed total (Ft)",
                "Items",
                "Discounts (Ft)",
                "Charges (Ft)",
                "Points (Ft)",
                "Card",
                "Category",
                "Note",
            ),
            receiptsSheet.columns.map { it.header },
        )
        val expected: List<List<Cell?>> =
            listOf(
                listOf(
                    Cell.Date("2026-11-02"),
                    null,
                    Cell.Text("Yettel Recharge"),
                    Cell.Text("Manual"),
                    Cell.Number(3000L),
                    Cell.Number(3000L),
                    Cell.Number(0),
                    null,
                    null,
                    null,
                    null,
                    Cell.Text("Phone & Top-ups"),
                    Cell.Text("monthly"),
                ),
                listOf(
                    Cell.Date("2026-11-07"),
                    Cell.Text("18:05"),
                    Cell.Text("TESCO"),
                    Cell.Text("Scanned"),
                    Cell.Number(1366L),
                    Cell.Number(1366L),
                    Cell.Number(2),
                    Cell.Number(900L),
                    Cell.Number(29L),
                    Cell.Number(50L),
                    Cell.Text("4821"),
                    null,
                    null,
                ),
            )
        assertEquals(expected, receiptsSheet.rows)
    }

    @Test
    fun exportFileNameDatesTheFile() {
        assertEquals("snapspend-2026-11-28.xlsx", exportFileName("2026-11-28", ExportFileKind.XLSX))
        assertEquals("snapspend-backup-2026-11-28.json", exportFileName("2026-11-28", ExportFileKind.JSON))
    }

    @Test
    fun otherCurrenciesAndTransfersGetTheirOwnSheets() {
        val base = receipts[1]
        val euro = base.copy(store = "Billa", currency = Currency.EUR, printedTotal = 1250, note = null)
        val transfer =
            base.copy(
                kind = ReceiptKind.TRANSFER,
                store = "Family",
                printedTotal = 10_500,
                transferFee = 500,
                receivedAmount = 2_550,
                receivedCurrency = "EUR",
            )
        val sheets = buildExportSheets(receipts + euro + transfer)
        assertEquals(listOf("Items", "Receipts", "EUR and USD", "Transfers"), sheets.map { it.name })
        // The forint sheets stay as they are, so their columns can still be added up.
        assertEquals(buildExportSheets(receipts), sheets.take(2))
        val euroRow = sheets[2].rows.single()
        assertEquals(Cell.Text("EUR"), euroRow[4])
        assertEquals(Cell.Number(BigDecimal("12.50")), euroRow[5])
        val sent = sheets[3].rows.single()
        assertEquals(listOf<Cell?>(Cell.Number(10_000L), Cell.Number(500L), Cell.Number(10_500L)), sent.subList(3, 6))
        assertEquals(Cell.Number(BigDecimal("25.50")), sent[6])
    }
}
