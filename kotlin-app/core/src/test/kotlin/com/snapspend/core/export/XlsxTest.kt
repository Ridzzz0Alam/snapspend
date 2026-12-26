package com.snapspend.core.export

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XlsxTest {
    private fun files(bytes: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    @Test
    fun columnNames() {
        val names = listOf(0, 1, 25, 26, 27, 51, 52, 701, 702).map { columnName(it) }
        assertEquals(
            listOf("A", "B", "Z", "AA", "AB", "AZ", "BA", "ZZ", "AAA"),
            names,
        )
    }

    @Test
    fun excelDateSerials() {
        assertEquals(61L, excelSerial("1900-03-01"))
        assertEquals(46023L, excelSerial("2026-01-01"))
        assertEquals(46354L, excelSerial("2026-11-28"))
    }

    private val bytes =
        buildXlsx(
            listOf(
                SheetSpec(
                    name = "Items",
                    columns =
                        listOf(
                            Column("Date", CellFormat.DATE, 12),
                            Column("Item", width = 30),
                            Column("Qty", CellFormat.QTY),
                            Column("Total (Ft)", CellFormat.MONEY),
                        ),
                    rows =
                        listOf(
                            listOf(
                                Cell.Date("2026-11-28"),
                                Cell.Text("Milk & \"cheese\" <1L>"),
                                Cell.Number(0.792),
                                Cell.Number(1059L),
                            ),
                            listOf(
                                Cell.Date("2026-11-27"),
                                Cell.Text("Túró Rudi"),
                                Cell.Number(2.0),
                                null,
                            ),
                        ),
                ),
                SheetSpec(
                    name = "Receipts / all",
                    columns = listOf(Column("Store")),
                    rows = listOf(listOf(Cell.Text("ALDI"))),
                ),
            ),
        )

    private val f = files(bytes)

    @Test
    fun isZipWithThePartsExcelAndGoogleSheetsNeed() {
        assertEquals(
            listOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "docProps/app.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/styles.xml",
                "xl/workbook.xml",
                "xl/worksheets/sheet1.xml",
                "xl/worksheets/sheet2.xml",
            ).sorted(),
            f.keys.sorted(),
        )
        assertTrue(f.getValue("[Content_Types].xml").contains("/xl/worksheets/sheet2.xml"))
    }

    @Test
    fun namesSheetsRemovingCharactersExcelForbids() {
        assertTrue(f.getValue("xl/workbook.xml").contains("<sheet name=\"Items\" sheetId=\"1\" r:id=\"rId1\"/>"))
        assertTrue(f.getValue("xl/workbook.xml").contains("name=\"Receipts  all\""))
    }

    @Test
    fun writesBoldHeaderFrozenFirstRowAndFilter() {
        val s = f.getValue("xl/worksheets/sheet1.xml")
        assertTrue(s.contains("<c r=\"A1\" t=\"inlineStr\" s=\"1\"><is><t>Date</t></is></c>"))
        assertTrue(s.contains("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"))
        assertTrue(s.contains("<autoFilter ref=\"A1:D3\"/>"))
        assertTrue(s.contains("<col min=\"2\" max=\"2\" width=\"30\" customWidth=\"1\"/>"))
    }

    @Test
    fun writesDatesAsSerialsNumbersAsNumbersEscapesTextSkipsEmptyCells() {
        val s = f.getValue("xl/worksheets/sheet1.xml")
        assertTrue(s.contains("<c r=\"A2\" s=\"2\"><v>46354</v></c>"))
        assertTrue(
            s.contains(
                "<c r=\"B2\" t=\"inlineStr\"><is><t>Milk &amp; &quot;cheese&quot; &lt;1L&gt;</t></is></c>",
            ),
        )
        assertTrue(s.contains("<c r=\"C2\" s=\"4\"><v>0.792</v></c>"))
        assertTrue(s.contains("<c r=\"D2\" s=\"3\"><v>1059</v></c>"))
        assertTrue(s.contains("<t>Túró Rudi</t>"))
        assertFalse(s.contains("r=\"D3\""))
    }

    @Test
    fun definesNumberFormats() {
        assertTrue(f.getValue("xl/styles.xml").contains("formatCode=\"dd/mm/yyyy\""))
        assertTrue(f.getValue("xl/styles.xml").contains("numFmtId=\"3\""))
    }

    @Test
    fun anImpossibleDateStaysAsText() {
        assertEquals(null, excelSerial("2026-02-31"))
        val sheet = SheetSpec("S", listOf(Column("Date", CellFormat.DATE, 11)), listOf(listOf(Cell.Date("2026-02-31"))))
        val files = java.util.zip.ZipInputStream(buildXlsx(listOf(sheet)).inputStream())
        val xml =
            generateSequence { files.nextEntry }
                .map { it.name to files.readBytes().decodeToString() }
                .toMap()
                .getValue("xl/worksheets/sheet1.xml")
        assertTrue(xml.contains("2026-02-31"))
    }
}
