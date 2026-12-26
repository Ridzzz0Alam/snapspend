/**
 * Minimal .xlsx writer (D71): an Office Open XML workbook zipped with java.util.zip. Enough for a
 * readable export that Excel and Google Sheets open on a phone: several sheets, bold frozen
 * header with filter, column widths, real dates (dd/mm/yyyy), money as #,##0, quantities.
 * Text uses inline strings, so no shared-strings table is needed.
 */
package com.snapspend.core.export

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class CellFormat {
    TEXT,
    DATE,
    MONEY,

    /** Money with cents. */
    CENTS,
    QTY,
}

sealed interface Cell {
    data class Text(
        val value: String,
    ) : Cell

    data class Number(
        val value: kotlin.Number,
    ) : Cell

    data class Date(
        val iso: String,
    ) : Cell
}

data class Column(
    val header: String,
    val format: CellFormat? = null,
    /** Width in Excel character units. */
    val width: Int? = null,
)

data class SheetSpec(
    val name: String,
    val columns: List<Column>,
    val rows: List<List<Cell?>>,
)

/** 0 → A, 25 → Z, 26 → AA. */
fun columnName(index: Int): String {
    var n = index + 1
    val sb = StringBuilder()
    while (n > 0) {
        val r = (n - 1) % 26
        sb.append(('A'.code + r).toChar())
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

/** ISO date → Excel serial (days since 1899-12-30, the 1900 date system); null if there is no such day. */
fun excelSerial(iso: String): Long? {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return null
    return ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date)
}

private fun esc(s: String): String {
    val sb = StringBuilder(s.length)
    for (c in s) {
        val code = c.code
        // Characters XML 1.0 can't contain at all.
        if (code in 0..8 || code == 0x0B || code == 0x0C || code in 0x0E..0x1F) continue
        when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            else -> sb.append(c)
        }
    }
    return sb.toString()
}

/** Excel sheet names: max 31 chars, none of : \ / ? * [ ] */
private fun sheetName(
    name: String,
    index: Int,
): String {
    val clean = name.replace(Regex("[:\\\\/?*\\[\\]]"), "").take(31).trim()
    return clean.ifEmpty { "Sheet${index + 1}" }
}

// cellXfs indexes in styles.xml
private const val STYLE_HEADER = 1
private const val STYLE_DATE = 2
private const val STYLE_MONEY = 3
private const val STYLE_QTY = 4
private const val STYLE_CENTS = 5

private fun numberToString(n: kotlin.Number): String =
    when (n) {
        is Long, is Int, is Short, is Byte -> n.toLong().toString()
        is Double ->
            if (n.isFinite() && n == Math.floor(n) && Math.abs(n) < 1e15) {
                n.toLong().toString()
            } else {
                n.toString()
            }
        else -> n.toString()
    }

private fun cellXml(
    ref: String,
    value: Cell?,
    format: CellFormat?,
): String {
    if (value == null) return ""
    return when (value) {
        is Cell.Date -> {
            // An impossible date from an old backup stays readable as text.
            val serial = excelSerial(value.iso) ?: return cellXml(ref, Cell.Text(value.iso), null)
            "<c r=\"$ref\" s=\"$STYLE_DATE\"><v>$serial</v></c>"
        }
        is Cell.Number -> {
            val number = value.value
            if (number is Double && !number.isFinite()) return ""
            val style =
                when (format) {
                    CellFormat.MONEY -> " s=\"$STYLE_MONEY\""
                    CellFormat.CENTS -> " s=\"$STYLE_CENTS\""
                    CellFormat.QTY -> " s=\"$STYLE_QTY\""
                    else -> ""
                }
            "<c r=\"$ref\"$style><v>${numberToString(number)}</v></c>"
        }
        is Cell.Text -> {
            if (value.value.isEmpty()) return ""
            val t = esc(value.value)
            val space = if (t.isNotEmpty() && (t.first().isWhitespace() || t.last().isWhitespace())) " xml:space=\"preserve\"" else ""
            "<c r=\"$ref\" t=\"inlineStr\"><is><t$space>$t</t></is></c>"
        }
    }
}

private fun sheetXml(sheet: SheetSpec): String {
    val lastCol = columnName(maxOf(0, sheet.columns.size - 1))
    val lastRow = sheet.rows.size + 1
    val cols =
        sheet.columns
            .mapIndexed { i, c ->
                if (c.width != null) "<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"${c.width}\" customWidth=\"1\"/>" else ""
            }.joinToString("")
    val header =
        sheet.columns
            .mapIndexed { i, c ->
                "<c r=\"${columnName(i)}1\" t=\"inlineStr\" s=\"$STYLE_HEADER\"><is><t>${esc(c.header)}</t></is></c>"
            }.joinToString("")
    val body =
        sheet.rows
            .mapIndexed { r, row ->
                val cells =
                    sheet.columns
                        .mapIndexed { i, col -> cellXml("${columnName(i)}${r + 2}", row.getOrNull(i), col.format) }
                        .joinToString("")
                "<row r=\"${r + 2}\">$cells</row>"
            }.joinToString("")
    return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<sheetViews><sheetView workbookViewId=\"0\">" +
        "<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>" +
        "</sheetView></sheetViews>" +
        (if (cols.isNotEmpty()) "<cols>$cols</cols>" else "") +
        "<sheetData><row r=\"1\">$header</row>$body</sheetData>" +
        "<autoFilter ref=\"A1:$lastCol$lastRow\"/>" +
        "</worksheet>"
}

private const val STYLES_XML =
    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<numFmts count=\"2\">" +
        "<numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/>" +
        "<numFmt numFmtId=\"165\" formatCode=\"0.###\"/>" +
        "</numFmts>" +
        "<fonts count=\"2\">" +
        "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
        "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
        "</fonts>" +
        "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"6\">" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +
        "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"4\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "</cellXfs>" +
        "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
        "</styleSheet>"

fun buildXlsx(sheets: List<SheetSpec>): ByteArray {
    val names = sheets.mapIndexed { i, s -> sheetName(s.name, i) }
    val files = LinkedHashMap<String, ByteArray>()
    files["[Content_Types].xml"] =
        (
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" " +
                "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/styles.xml\" " +
                "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                "<Override PartName=\"/docProps/app.xml\" " +
                "ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>" +
                sheets
                    .mapIndexed { i, _ ->
                        "<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                    }.joinToString("") +
                "</Types>"
        ).toByteArray(Charsets.UTF_8)
    files["_rels/.rels"] =
        (
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" " +
                "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" " +
                "Target=\"xl/workbook.xml\"/>" +
                "<Relationship Id=\"rId2\" " +
                "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties\" " +
                "Target=\"docProps/app.xml\"/>" +
                "</Relationships>"
        ).toByteArray(Charsets.UTF_8)
    files["docProps/app.xml"] =
        (
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\"><Application>Snap Spend</Application></Properties>"
        ).toByteArray(Charsets.UTF_8)
    files["xl/workbook.xml"] =
        (
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                "<sheets>" +
                names
                    .mapIndexed { i, n -> "<sheet name=\"${esc(n)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }
                    .joinToString("") +
                "</sheets>" +
                "<definedNames>" +
                sheets
                    .mapIndexed { i, s ->
                        val ref = "\$A\$1:\$${columnName(maxOf(0, s.columns.size - 1))}\$${s.rows.size + 1}"
                        "<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${esc(
                            names[i],
                        ).replace("'", "''")}'!$ref</definedName>"
                    }.joinToString("") +
                "</definedNames>" +
                "</workbook>"
        ).toByteArray(Charsets.UTF_8)
    files["xl/_rels/workbook.xml.rels"] =
        (
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                sheets
                    .mapIndexed { i, _ ->
                        "<Relationship Id=\"rId${i + 1}\" " +
                            "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" " +
                            "Target=\"worksheets/sheet${i + 1}.xml\"/>"
                    }.joinToString("") +
                "<Relationship Id=\"rId${sheets.size + 1}\" " +
                "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" " +
                "Target=\"styles.xml\"/>" +
                "</Relationships>"
        ).toByteArray(Charsets.UTF_8)
    files["xl/styles.xml"] = STYLES_XML.toByteArray(Charsets.UTF_8)
    sheets.forEachIndexed { i, s ->
        files["xl/worksheets/sheet${i + 1}.xml"] = sheetXml(s).toByteArray(Charsets.UTF_8)
    }

    return zip(files)
}

private fun zip(files: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        zip.setLevel(6)
        for ((name, data) in files) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(data)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}
