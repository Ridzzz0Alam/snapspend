package com.snapspend.core.format

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind

private fun pcs(
    nameEn: String,
    sizeLabel: String?,
    quantity: Double,
    unitPrice: Long,
    lineTotal: Long,
    category: String,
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

private fun kg(
    nameEn: String,
    sizeLabel: String?,
    quantity: Double,
    unitPrice: Long,
    lineTotal: Long,
    category: String,
): LineItem =
    LineItem(
        nameEn = nameEn,
        sizeLabel = sizeLabel,
        quantity = quantity,
        unit = ItemUnit.KG,
        unitPrice = unitPrice,
        lineTotal = lineTotal,
        category = category,
    )

object GoldenFixtures {
    fun golden1(): List<ReceiptData> =
        listOf(
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "ALDI",
                date = "2026-11-02",
                time = "10:15",
                printedTotal = 847,
                items =
                    listOf(
                        pcs("Sauce beans", "420g", 1.0, 239, 239, "Pantry"),
                        pcs("Sauce beans", "420g", 1.0, 239, 239, "Pantry"),
                        pcs("Toast bread", "500g", 1.0, 369, 369, "Bakery"),
                    ),
                adjustments = emptyList(),
            ),
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "SPAR (Interspar)",
                date = "2026-11-02",
                time = "17:40",
                printedTotal = 3894,
                items =
                    listOf(
                        pcs("Corn snack", "100g", 2.0, 155, 310, "Snacks & Sweets"),
                        pcs("Peeled tomatoes", "400g", 1.0, 259, 259, "Pantry"),
                        kg("Banana", null, 1.294, 449, 581, "Fruit & Veg"),
                        pcs("Metal scourers", "3pcs", 1.0, 299, 299, "Household & Cleaning"),
                        pcs("Red onion", "1kg", 2.0, 277, 554, "Fruit & Veg"),
                        pcs("Milk chocolate bar", "100g", 2.0, 459, 918, "Snacks & Sweets"),
                        pcs("UHT milk 2.8%", "1L", 2.0, 285, 570, "Dairy & Eggs"),
                        pcs("Natural yogurt 3%", "175g", 1.0, 85, 85, "Dairy & Eggs"),
                        pcs("Chocolate donut", null, 2.0, 159, 318, "Bakery"),
                    ),
                adjustments = emptyList(),
            ),
        )

    fun golden2(): List<ReceiptData> =
        listOf(
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "Yettel Recharge",
                date = "2026-11-13",
                time = null,
                printedTotal = 3000,
                items = emptyList(),
                adjustments = emptyList(),
            ),
            ReceiptData(
                kind = ReceiptKind.TOTAL_ONLY,
                store = "Kashmiri Bazar",
                date = "2026-11-06",
                time = "18:30",
                printedTotal = 6490,
                items = emptyList(),
                adjustments = emptyList(),
            ),
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "SPAR",
                date = "2026-11-06",
                time = "09:05",
                printedTotal = 889,
                items =
                    listOf(
                        pcs("Sweet corn", "285g", 1.0, 299, 299, "Pantry"),
                        pcs("Chopped tomatoes", null, 2.0, 295, 590, "Pantry"),
                    ),
                adjustments = emptyList(),
            ),
        )

    fun golden3(): List<ReceiptData> =
        listOf(
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "TESCO",
                date = "2026-11-07",
                time = "12:00",
                printedTotal = 1366,
                items =
                    listOf(
                        pcs("Dates", "200g", 1.0, 449, 449, "Snacks & Sweets"),
                        pcs("Milka Alpine milk chocolate", "90g", 2.0, 699, 1398, "Snacks & Sweets"),
                        pcs("Bio bag", null, 1.0, 19, 19, "Household & Cleaning"),
                    ),
                adjustments =
                    listOf(
                        Adjustment(AdjustmentType.DISCOUNT, "Clubcard discount", 100),
                        Adjustment(AdjustmentType.DISCOUNT, "Clubcard discount", 400),
                    ),
            ),
        )
}
