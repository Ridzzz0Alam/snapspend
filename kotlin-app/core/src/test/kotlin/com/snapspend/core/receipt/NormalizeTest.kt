package com.snapspend.core.receipt

import com.snapspend.core.items.coerceCategory
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NormalizeTest {
    @Test
    fun normalizedKeys() {
        val cases =
            listOf(
                Triple("UHT milk 2.8%", "1L", "uht milk 2.8% 1l"),
                Triple("  UHT   milk 2.8% ", " 1L ", "uht milk 2.8% 1l"),
                Triple("Banana", null, "banana"),
                Triple("Chocolate donut", "", "chocolate donut"),
                Triple("Toast bread 500g", "500g", "toast bread 500g"),
                Triple("Milka Alpine milk chocolate", "90g", "milka alpine milk chocolate 90g"),
            )
        for ((name, size, expected) in cases) assertEquals(expected, normalizedKey(name, size))
    }

    @Test
    fun sizesAreDifferentProducts() {
        assertNotEquals(normalizedKey("Sauce beans", "420g"), normalizedKey("Sauce beans", "200g"))
    }

    @Test
    fun appliesDefaultAliasIgnoringCaseAndSpacing() {
        assertEquals("SPAR (Interspar)", applyStoreAlias("INTERSPAR"))
        assertEquals("SPAR (Interspar)", applyStoreAlias(" interspar "))
    }

    @Test
    fun leavesUnknownStoresAlone() {
        assertEquals("ALDI", applyStoreAlias("  ALDI  "))
    }

    @Test
    fun usesCustomAliases() {
        val aliases = listOf(StoreAlias("TESCO GLOBAL ZRT", "TESCO"))
        assertEquals("TESCO", applyStoreAlias("Tesco  Global Zrt", aliases))
        assertEquals("INTERSPAR", applyStoreAlias("INTERSPAR", aliases))
    }

    @Test
    fun coerceCategoryCaseInsensitive() {
        assertEquals("Dairy & Eggs", coerceCategory("dairy & eggs"))
        assertEquals("Other", coerceCategory("Groceries"))
        assertEquals("Misc", coerceCategory("Toys", listOf("Food", "Misc")))
    }

    @Test
    fun normalizeReceiptAppliesEverything() {
        val milk =
            GeminiLineItem(
                nameEn = "UHT milk 2.8%",
                nameOriginal = "UHT TEJ 2,8% 1L",
                sizeLabel = "1L",
                quantity = 2.0,
                unit = ItemUnit.PCS,
                unitPrice = 285,
                lineTotal = 570,
                category = "Dairy & Eggs",
            )
        val receipt =
            GeminiReceipt(
                kind = ReceiptKind.SCANNED,
                store = "INTERSPAR",
                date = "2026-11-02",
                time = "17:40",
                cardLast4 = "4821",
                paymentMethod = "card",
                currency = Currency.HUF,
                items =
                    listOf(
                        milk,
                        GeminiLineItem(
                            nameEn = "Banana",
                            nameOriginal = "BANÁN",
                            sizeLabel = null,
                            quantity = 1.294,
                            unit = ItemUnit.KG,
                            unitPrice = 449,
                            lineTotal = 581,
                            category = "Fruit & Veg",
                        ),
                        GeminiLineItem(
                            nameEn = "Bio bag",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            lineTotal = 19,
                            category = "Household & Cleaning",
                        ),
                        milk.copy(category = "Milk stuff"),
                    ),
                adjustments =
                    listOf(
                        GeminiAdjustment(AdjustmentType.POINTS, "Repont", 100, null),
                    ),
                printedTotal = 1070,
                confidence = 0.93,
                notes = emptyList(),
            )

        val normalized = normalizeReceipt(receipt)
        assertEquals("SPAR (Interspar)", normalized.store)
        assertEquals(
            listOf(
                Triple(0, "uht milk 2.8% 1l", "Dairy & Eggs"),
                Triple(1, "banana", "Fruit & Veg"),
                Triple(2, "bio bag", "Household & Cleaning"),
                Triple(3, "uht milk 2.8% 1l", "Other"),
            ),
            normalized.items.map { Triple(it.position, it.normalizedKey, it.category) },
        )
        assertEquals(1740L, normalized.computedTotal)
    }

    @Test
    fun checkStoreAliasAcceptsValidAndEditedNames() {
        val existing = listOf(StoreAlias("INTERSPAR", "SPAR (Interspar)"))
        assertNull(checkStoreAlias("TESCO GLOBAL", "TESCO", existing))
        assertNull(checkStoreAlias("interspar", "SPAR", existing, "INTERSPAR"))
    }

    @Test
    fun checkStoreAliasReportsMissingSameAndDuplicate() {
        val existing = listOf(StoreAlias("INTERSPAR", "SPAR (Interspar)"))
        val missing = checkStoreAlias(" ", "", existing)
        assertNotNull(missing)
        assertNotNull(missing.raw)
        assertNotNull(missing.canonical)
        assertEquals(
            StoreAliasErrors(canonical = "Same as the printed name"),
            checkStoreAlias("SPAR", "spar", existing),
        )
        assertEquals(
            StoreAliasErrors(raw = "Already mapped to \"SPAR (Interspar)\""),
            checkStoreAlias(" interspar ", "X", existing),
        )
    }
}
