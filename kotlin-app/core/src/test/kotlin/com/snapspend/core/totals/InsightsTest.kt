package com.snapspend.core.totals

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import kotlin.test.Test
import kotlin.test.assertEquals

class InsightsTest {
    private fun item(
        nameEn: String,
        lineTotal: Long,
        category: String,
        sizeLabel: String? = null,
        quantity: Double = 1.0,
        unitPrice: Long? = null,
    ): LineItem =
        LineItem(
            nameEn = nameEn,
            sizeLabel = sizeLabel,
            quantity = quantity,
            unit = ItemUnit.PCS,
            unitPrice = unitPrice,
            lineTotal = lineTotal,
            category = category,
        )

    private val receipts: List<ReceiptData> =
        listOf(
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "ALDI",
                date = "2026-11-02",
                printedTotal = 847,
                cardLast4 = "4821",
                category = null,
                items =
                    listOf(
                        item("Sauce beans", 239, "Pantry", sizeLabel = "420g"),
                        item("Sauce beans", 239, "Pantry", sizeLabel = "420g"),
                        item("Toast bread", 369, "Bakery"),
                    ),
                adjustments = emptyList(),
            ),
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "TESCO",
                date = "2026-11-07",
                printedTotal = 1366,
                cardLast4 = null,
                category = null,
                items =
                    listOf(
                        item("Dates", 449, "Snacks & Sweets", sizeLabel = "200g"),
                        item("Milka", 1398, "Snacks & Sweets", quantity = 2.0, unitPrice = 699),
                        item("Bio bag", 19, "Household & Cleaning"),
                    ),
                adjustments =
                    listOf(
                        Adjustment(AdjustmentType.DISCOUNT, "Clubcard", 500),
                        Adjustment(AdjustmentType.POINTS, "Repont", 50),
                    ),
            ),
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "Yettel Recharge",
                date = "2026-10-13",
                printedTotal = 3000,
                cardLast4 = "4821",
                category = "Phone & Top-ups",
                items = emptyList(),
                adjustments = emptyList(),
            ),
            ReceiptData(
                kind = ReceiptKind.TOTAL_ONLY,
                store = "Kashmiri Bazar",
                date = "2026-11-06",
                printedTotal = 6490,
                cardLast4 = "1111",
                category = null,
                items = emptyList(),
                adjustments = emptyList(),
            ),
        )

    @Test
    fun lastNMonthsListsOldestFirstAcrossYearBoundary() {
        assertEquals(listOf("2025-11", "2025-12", "2026-01", "2026-02"), lastNMonths("2026-02-15", 4))
        assertEquals(12, lastNMonths("2026-11-28", 12).size)
        assertEquals("2025-12", lastNMonths("2026-11-28", 12)[0])
    }

    @Test
    fun monthLabelFormatsLongAndShort() {
        assertEquals("Nov 2026", monthLabel("2026-11"))
        assertEquals("Jan", monthLabel("2026-01", short = true))
    }

    @Test
    fun monthlyTotalsUseComputedForScannedAndPrintedForOthers() {
        assertEquals(
            listOf(
                MonthTotal("2026-10", 3000),
                MonthTotal("2026-11", 847L + (1866L - 500L) + 6490L),
                MonthTotal("2026-12", 0),
            ),
            monthlyTotals(receipts, listOf("2026-10", "2026-11", "2026-12")),
        )
    }

    @Test
    fun sumTotalsAddsEveryReceipt() {
        assertEquals(847L + 1366L + 3000L + 6490L, sumTotals(receipts))
    }

    @Test
    fun totalsByStoreLargestFirst() {
        assertEquals(
            listOf(
                LabelTotal("Kashmiri Bazar", 6490),
                LabelTotal("Yettel Recharge", 3000),
                LabelTotal("TESCO", 1366),
                LabelTotal("ALDI", 847),
            ),
            totalsByStore(receipts),
        )
    }

    @Test
    fun totalsByCategoryUsesItemsReceiptCategoryAndNetAdjustmentsRow() {
        val rows = totalsByCategory(receipts)
        assertEquals(
            listOf(
                LabelTotal("Other", 6490),
                LabelTotal("Phone & Top-ups", 3000),
                LabelTotal("Snacks & Sweets", 1847),
                LabelTotal("Pantry", 478),
                LabelTotal("Bakery", 369),
                LabelTotal("Household & Cleaning", 19),
                LabelTotal(ADJUSTMENTS_LABEL, -500),
            ),
            rows,
        )
        // Categories always add up to the overall total (points don't count, D14).
        assertEquals(sumTotals(receipts), rows.sumOf { it.total })
    }

    @Test
    fun totalsByCardGroupsLastFourDigitsAndNullCard() {
        assertEquals(
            listOf(
                CardTotal("1111", 6490, 1),
                CardTotal("4821", 3847, 2),
                CardTotal(null, 1366, 1),
            ),
            totalsByCard(receipts),
        )
    }

    @Test
    fun topItemsRanksByTimesBoughtWithAverageUnitPrice() {
        val top = topItems(receipts, 3)
        assertEquals(
            TopItem(
                key = "sauce beans 420g",
                name = "Sauce beans 420g",
                count = 2,
                averagePrice = 239,
                unit = ItemUnit.PCS,
                totalSpent = 478,
            ),
            top[0],
        )
        // Ties on count -> more money spent first.
        assertEquals(listOf("milka", "dates 200g"), top.drop(1).map { it.key })
        assertEquals(699L, top[1].averagePrice)
    }

    @Test
    fun topItemsLimitsTheList() {
        assertEquals(5, topItems(receipts, 10).size)
        assertEquals(emptyList<TopItem>(), topItems(emptyList(), 10))
    }
}
