package com.snapspend.core.format

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DailyLogFormatTest {
    private fun resource(name: String): String = assertNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    @Test
    fun goldenTest1() {
        assertEquals(
            resource("/golden/golden1.txt"),
            formatDailyLog(GoldenFixtures.golden1(), DailyLogOptions(grandTotal = false)),
        )
    }

    @Test
    fun goldenTest2() {
        assertEquals(
            resource("/golden/golden2.txt"),
            formatDailyLog(GoldenFixtures.golden2(), DailyLogOptions(grandTotal = true)),
        )
    }

    @Test
    fun goldenTest3() {
        assertEquals(
            resource("/golden/golden3.txt"),
            formatDailyLog(GoldenFixtures.golden3(), DailyLogOptions(grandTotal = false)),
        )
    }

    @Test
    fun usesMultiplicationSignAndMinusSign() {
        val out = formatDailyLog(GoldenFixtures.golden3(), DailyLogOptions(grandTotal = false))
        assertTrue(out.contains("2Db\u00D7699Ft/Db"))
        assertTrue(out.contains("19Ft \u2212 Clubcard"))
    }

    @Test
    fun emptyLog() {
        assertEquals("", formatDailyLog(emptyList(), DailyLogOptions(grandTotal = true)))
    }

    @Test
    fun ordersByTimeUntimedLastThenCreatedAt() {
        fun receipt(
            store: String,
            time: String?,
            createdAt: Long,
        ): ReceiptData =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = store,
                date = "2026-11-01",
                time = time,
                printedTotal = 1,
                items = emptyList(),
                adjustments = emptyList(),
                createdAt = createdAt,
            )
        val out =
            formatDailyLog(
                listOf(
                    receipt("D", null, 2),
                    receipt("C", null, 1),
                    receipt("B", "15:00", 0),
                    receipt("A", "08:00", 9),
                ),
                DailyLogOptions(grandTotal = false),
            )
        assertEquals(listOf('A', 'B', 'C', 'D'), out.split("\n").subList(1, 5).map { it[0] })
    }

    @Test
    fun grandTotalForSingleDayWhenAsked() {
        assertEquals(
            "${resource("/golden/golden3.txt")}\n\nGRAND TOTAL - 1,366 Ft",
            formatDailyLog(GoldenFixtures.golden3(), DailyLogOptions(grandTotal = true)),
        )
    }

    @Test
    fun derivesUnitPriceWhenMissing() {
        assertEquals(
            "Egg 3Db\u00D767Ft/Db 200Ft",
            formatItemToken(
                LineItem(
                    nameEn = "Egg",
                    quantity = 3.0,
                    unit = ItemUnit.PCS,
                    unitPrice = null,
                    lineTotal = 200,
                ),
            ),
        )
    }

    @Test
    fun printsNonIntegerPcsQuantity() {
        assertEquals(
            "Cake 1.5Db\u00D7400Ft/Db 600Ft",
            formatItemToken(
                LineItem(
                    nameEn = "Cake",
                    quantity = 1.5,
                    unit = ItemUnit.PCS,
                    unitPrice = 400,
                    lineTotal = 600,
                ),
            ),
        )
    }

    @Test
    fun padsKgAndGroupsUnitPrice() {
        assertEquals(
            "Cheese 0.500Kg\u00D74,590Ft/Kg 2,295Ft",
            formatItemToken(
                LineItem(
                    nameEn = "Cheese",
                    quantity = 0.5,
                    unit = ItemUnit.KG,
                    unitPrice = 4590,
                    lineTotal = 2295,
                ),
            ),
        )
    }

    @Test
    fun appendsChargesAndSkipsPoints() {
        val receipt =
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "Kohinoor",
                date = "2026-11-01",
                printedTotal = 1650,
                items =
                    listOf(
                        LineItem(
                            nameEn = "Curry",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            lineTotal = 1500,
                        ),
                    ),
                adjustments =
                    listOf(
                        Adjustment(AdjustmentType.CHARGE, "Service charge 10%", 150),
                        Adjustment(AdjustmentType.POINTS, "Repont", 100),
                    ),
            )
        assertEquals(
            "Kohinoor => Curry 1,500Ft + Service charge 10% 150Ft = 1,650 Ft",
            formatReceiptLine(receipt),
        )
    }

    @Test
    fun logDate() {
        assertEquals("09/01/2026", formatLogDate("2026-01-09"))
    }

    private fun specBlock(heading: String): String {
        val specFile = File(System.getProperty("repoRoot"), "docs/SPEC.md")
        assertTrue(specFile.exists(), "docs/SPEC.md not found at ${specFile.absolutePath}")
        val spec = specFile.readText()
        val start = spec.indexOf(heading)
        val open = spec.indexOf("```\n", start) + 4
        val close = spec.indexOf("\n```", open)
        return spec.substring(open, close)
    }

    @Test
    fun fixturesMatchSpec() {
        assertEquals(specBlock("### Golden test 1"), resource("/golden/golden1.txt"))
        assertEquals(specBlock("### Golden test 2"), resource("/golden/golden2.txt"))
        assertEquals(specBlock("### Golden test 3"), resource("/golden/golden3.txt"))
    }
}
