package com.snapspend.core.receipt

import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReviewDraftTest {
    private var counter = 0

    private fun key(): String {
        counter += 1
        return "k$counter"
    }

    @Before
    fun resetKeys() {
        counter = 0
    }

    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private fun scannedDraft(): ReceiptDraft {
        val parsed = validateReceipt(Json.parseToJsonElement(resource("/gemini/valid_scanned.json")).jsonObject)
        assertTrue(parsed is ValidationResult.Ok)
        return draftFromExtracted(normalizeReceipt(parsed.data), "{\"raw\":true}") { key() }
    }

    private fun ReceiptDraft.withItem(
        index: Int,
        update: (ItemDraft) -> ItemDraft,
    ): ReceiptDraft = copy(items = items.mapIndexed { i, item -> if (i == index) update(item) else item })

    private fun ReceiptDraft.withAdjustment(
        index: Int,
        update: (AdjustmentDraft) -> AdjustmentDraft,
    ): ReceiptDraft = copy(adjustments = adjustments.mapIndexed { i, item -> if (i == index) update(item) else item })

    private fun ok(result: DraftValidation): DraftInput {
        assertTrue(result.ok, "expected ok, got ${result.errors}")
        return result.input!!
    }

    @Test
    fun parseQuantityAcceptsDotOrComma() {
        assertEquals(0.792, parseQuantity("0,792"))
        assertEquals(2.0, parseQuantity(" 2 "))
        assertEquals(1.5, parseQuantity("1.5"))
    }

    @Test
    fun parseQuantityRejectsZeroNegativeJunk() {
        assertNull(parseQuantity("0"))
        assertNull(parseQuantity("-1"))
        assertNull(parseQuantity("two"))
        assertNull(parseQuantity(""))
    }

    @Test
    fun turnsGeminiReceiptIntoEditableText() {
        val draft = scannedDraft()
        assertEquals(ReceiptKind.SCANNED, draft.kind)
        assertEquals("SPAR (Interspar)", draft.store)
        assertEquals("02/11/2026", draft.date)
        assertEquals("17:40", draft.time)
        assertEquals("4821", draft.cardLast4)
        assertEquals("1070", draft.printedTotal)
        assertEquals("{\"raw\":true}", draft.rawGeminiJson)
        assertEquals(
            ItemDraft(
                key = "k2",
                nameEn = "Banana",
                nameOriginal = "BANÁN",
                sizeLabel = "",
                quantity = "1.294",
                unit = ItemUnit.KG,
                unitPrice = "449",
                lineTotal = "581",
                category = "Fruit & Veg",
            ),
            draft.items[1],
        )
        assertEquals("", draft.items[2].unitPrice)
        assertEquals("", draft.items[2].nameOriginal)
        assertEquals("", draft.items[2].sizeLabel)
        assertEquals(
            listOf(AdjustmentDraft("k4", AdjustmentType.POINTS, "Repont", "100", null)),
            draft.adjustments,
        )
    }

    @Test
    fun draftTotalsRunsSanityCheck() {
        val draft = scannedDraft()
        val totals = draftTotals(draft)
        assertEquals(1170L, totals.computed)
        assertEquals(1070L, totals.printed)
        assertTrue(totals.ok)
    }

    @Test
    fun draftTotalsTreatsHalfTypedFieldsAsZero() {
        var draft = scannedDraft()
        draft = draft.withItem(0) { it.copy(lineTotal = "") }
        draft = draft.copy(printedTotal = "abc")
        val totals = draftTotals(draft)
        assertEquals(600L, totals.computed)
        assertEquals(0L, totals.printed)
        assertEquals(false, totals.ok)
        assertEquals(-600L, totals.diff)
    }

    @Test
    fun validateDraftProducesInput() {
        val draft = scannedDraft().copy(note = "  weekly shop ")
        val input = ok(validateDraft(draft))
        assertEquals(ReceiptKind.SCANNED, input.kind)
        assertEquals("SPAR (Interspar)", input.store)
        assertEquals("2026-11-02", input.date)
        assertEquals("17:40", input.time)
        assertEquals(1070L, input.printedTotal)
        assertEquals("4821", input.cardLast4)
        assertEquals("card", input.paymentMethod)
        assertEquals("{\"raw\":true}", input.rawGeminiJson)
        assertEquals("weekly shop", input.note)
        assertNull(input.category)
        assertEquals(
            LineItem(
                nameEn = "Banana",
                nameOriginal = "BANÁN",
                sizeLabel = null,
                quantity = 1.294,
                unit = ItemUnit.KG,
                unitPrice = 449,
                lineTotal = 581,
                category = "Fruit & Veg",
            ),
            input.items[1],
        )
        assertEquals(listOf(Adjustment(AdjustmentType.POINTS, "Repont", 100, null)), input.adjustments)
    }

    @Test
    fun readsHungarianMoneyAndCommaQuantities() {
        var draft = scannedDraft().copy(printedTotal = "1.070 Ft")
        draft = draft.withItem(1) { it.copy(quantity = "1,294") }
        val input = ok(validateDraft(draft))
        assertEquals(1070L, input.printedTotal)
        assertEquals(1.294, input.items[1].quantity)
    }

    @Test
    fun appliesStoreAliasToTypedStore() {
        val draft = scannedDraft().copy(store = "  interspar ")
        assertEquals("SPAR (Interspar)", ok(validateDraft(draft)).store)
    }

    @Test
    fun reportsEveryBadField() {
        var draft = scannedDraft()
        draft =
            draft.copy(
                store = " ",
                date = "31/02/2026",
                time = "25:00",
                cardLast4 = "12",
                printedTotal = "",
            )
        draft = draft.withItem(0) { it.copy(nameEn = "", quantity = "0") }
        draft = draft.withItem(1) { it.copy(lineTotal = "x", unitPrice = "y") }
        draft = draft.withAdjustment(0) { it.copy(amount = "-5", label = "") }
        val result = validateDraft(draft)
        assertTrue(!result.ok)
        assertEquals(
            listOf(
                "store",
                "date",
                "time",
                "cardLast4",
                "printedTotal",
                "items.k1.nameEn",
                "items.k1.quantity",
                "items.k2.lineTotal",
                "items.k2.unitPrice",
                "adjustments.k4.amount",
                "adjustments.k4.label",
            ).sorted(),
            result.errors.keys.sorted(),
        )
    }

    @Test
    fun negativeLineTotalIsAllowed() {
        val draft = scannedDraft().withItem(0) { it.copy(lineTotal = "-570") }
        assertTrue(validateDraft(draft).ok)
    }

    @Test
    fun scannedWithNoItemsBecomesTotalOnly() {
        val draft = scannedDraft().copy(items = emptyList())
        assertEquals(ReceiptKind.TOTAL_ONLY, ok(validateDraft(draft)).kind)
    }

    @Test
    fun unknownCategoryBecomesOther() {
        val draft = scannedDraft().withItem(0) { it.copy(category = "Gadgets") }
        assertEquals("Other", ok(validateDraft(draft)).items[0].category)
    }

    @Test
    fun emptyDraftStartsManualDatedToday() {
        val draft = emptyDraft(ReceiptKind.MANUAL, "2026-11-28")
        assertEquals(ReceiptKind.MANUAL, draft.kind)
        assertEquals("", draft.store)
        assertEquals("28/11/2026", draft.date)
        assertEquals("", draft.printedTotal)
        assertEquals(emptyList(), draft.items)
        assertEquals(emptyList(), draft.adjustments)
        assertNull(draft.rawGeminiJson)
        val filled = draft.copy(store = "Yettel Recharge", printedTotal = "5000")
        val input = ok(validateDraft(filled))
        assertEquals(ReceiptKind.MANUAL, input.kind)
        assertEquals(5000L, input.printedTotal)
        assertEquals(emptyList(), input.items)
    }

    @Test
    fun keepsOptionalReceiptCategory() {
        val draft =
            emptyDraft(ReceiptKind.MANUAL, "2026-11-28").copy(
                store = "University Coffee Machine",
                printedTotal = "350",
            )
        assertNull(ok(validateDraft(draft)).category)
        assertEquals("Eating out", ok(validateDraft(draft.copy(category = "eating out"))).category)
    }

    @Test
    fun blankRowsHaveKeysAndDefaults() {
        assertEquals(
            ItemDraft("k1", "", "", "", "1", ItemUnit.PCS, "", "", "Other"),
            blankItem(newKey = { key() }),
        )
        assertEquals(
            AdjustmentDraft("k2", AdjustmentType.DISCOUNT, "", "", null),
            blankAdjustment { key() },
        )
    }

    @Test
    fun roundTripsSavedScannedReceipt() {
        val stored =
            ReceiptData(
                kind = ReceiptKind.SCANNED,
                store = "TESCO",
                date = "2026-11-07",
                time = "18:05",
                printedTotal = 1366,
                cardLast4 = "4821",
                paymentMethod = "card",
                note = "n",
                category = null,
                items =
                    listOf(
                        LineItem(
                            nameEn = "Dates",
                            nameOriginal = "DATOLYA",
                            sizeLabel = "200g",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            unitPrice = null,
                            lineTotal = 449,
                            category = "Snacks & Sweets",
                        ),
                    ),
                adjustments =
                    listOf(Adjustment(AdjustmentType.DISCOUNT, "Clubcard", 100, null)),
                rawGeminiJson = "{}",
            )
        val draft = draftFromStored(stored) { key() }
        assertEquals("07/11/2026", draft.date)
        assertEquals("18:05", draft.time)
        assertEquals("1366", draft.printedTotal)
        assertEquals("n", draft.note)
        val input = ok(validateDraft(draft))
        assertEquals(ReceiptKind.SCANNED, input.kind)
        assertEquals("TESCO", input.store)
        assertEquals("2026-11-07", input.date)
        assertEquals("18:05", input.time)
        assertEquals(1366L, input.printedTotal)
        assertEquals("4821", input.cardLast4)
        assertEquals("card", input.paymentMethod)
        assertEquals("{}", input.rawGeminiJson)
        assertEquals("n", input.note)
        assertNull(input.category)
        assertEquals(Currency.HUF, input.currency)
        assertNull(input.transferFee)
        assertNull(input.receivedAmount)
        assertNull(input.receivedCurrency)
        assertNull(input.validFrom)
        assertNull(input.validUntil)
        assertEquals(stored.items, input.items)
        assertEquals(stored.adjustments, input.adjustments)
    }

    @Test
    fun keepsManualEntryCategory() {
        val stored =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "Yettel Recharge",
                date = "2026-11-13",
                time = null,
                printedTotal = 3000,
                cardLast4 = null,
                paymentMethod = null,
                note = null,
                category = "Phone & Top-ups",
                items = emptyList(),
                adjustments = emptyList(),
            )
        val draft = draftFromStored(stored) { key() }
        assertEquals(ReceiptKind.MANUAL, draft.kind)
        assertEquals("Phone & Top-ups", draft.category)
        assertEquals("", draft.time)
        assertEquals("", draft.note)
    }

    @Test
    fun anItemWithDetailsOpensInTheFullForm() {
        val item = LineItem("Apple", null, null, 1.0, ItemUnit.PCS, null, 839, "Fruit & Veg")
        val stored =
            ReceiptData(
                kind = ReceiptKind.MANUAL,
                store = "Market",
                date = "2026-12-26",
                printedTotal = 839,
                items = listOf(item),
                adjustments = emptyList(),
            )

        fun simple(changed: LineItem) = draftFromStored(stored.copy(items = listOf(changed))) { key() }.simple
        assertTrue(simple(item))
        assertTrue(simple(item.copy(unitPrice = 839)))
        val detailed =
            listOf(
                item.copy(quantity = 0.792, unit = ItemUnit.KG, unitPrice = 1059),
                item.copy(quantity = 3.0),
                item.copy(sizeLabel = "1 kg"),
                item.copy(nameOriginal = "ALMA"),
                item.copy(lineTotal = 700),
            )
        for (d in detailed) {
            assertEquals(false, simple(d))
            val draft = draftFromStored(stored.copy(items = listOf(d))) { key() }
            val saved = validateDraft(draft, emptyList(), listOf("Fruit & Veg", "Other")).input?.items?.single()
            assertEquals(d.quantity, saved?.quantity)
            assertEquals(d.unit, saved?.unit)
            assertEquals(d.sizeLabel, saved?.sizeLabel)
            assertEquals(d.nameOriginal, saved?.nameOriginal)
        }
    }
}
