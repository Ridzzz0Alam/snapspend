package com.snapspend.core.receipt

import com.snapspend.core.balance.TransferLike
import com.snapspend.core.balance.TransferSummary
import com.snapspend.core.balance.amountSent
import com.snapspend.core.balance.receivedText
import com.snapspend.core.balance.summarizeTransfers
import com.snapspend.core.balance.transferDetail
import com.snapspend.core.items.PASS_CATEGORY
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatMinorUnits
import com.snapspend.core.money.formatMoney
import com.snapspend.core.money.parseMinorUnits
import com.snapspend.core.totals.passEndFor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NonShopTest {
    private fun ok(result: DraftValidation): DraftInput {
        assertTrue(result.ok, "expected ok, got ${result.errors}")
        return result.input!!
    }

    @Test
    fun minorUnitsParse() {
        assertEquals(2_500_050L, parseMinorUnits("25,000.50"))
        assertEquals(2_500_000L, parseMinorUnits("25000"))
        assertEquals(2_500_050L, parseMinorUnits("25 000,5"))
        assertEquals(15_000L, parseMinorUnits("150"))
        assertEquals(150L, parseMinorUnits("1.5"))
        assertEquals(25L, parseMinorUnits("0.25"))
        assertNull(parseMinorUnits("abc"))
        assertNull(parseMinorUnits(""))
        assertNull(parseMinorUnits("-5"))
    }

    @Test
    fun minorUnitsFormat() {
        assertEquals("25,000.50", formatMinorUnits(2_500_050))
        assertEquals("25,000", formatMinorUnits(2_500_000))
        assertEquals("0.05", formatMinorUnits(5))
    }

    @Test
    fun passEnds() {
        assertEquals("2027-01-08", passEndFor("2026-12-09"))
        assertEquals("2026-12-31", passEndFor("2026-12-01"))
        assertEquals("2026-02-27", passEndFor("2026-01-31"))
        assertEquals("2028-02-28", passEndFor("2028-01-30"))
    }

    @Test
    fun transferHelpers() {
        val transfer =
            TransferLike(
                printedTotal = 51_500,
                transferFee = 1_500,
                receivedAmount = 2_500_050,
                receivedCurrency = "BDT",
            )
        assertEquals(50_000L, amountSent(transfer))
        assertEquals("25,000.50 BDT", receivedText(transfer))
        assertEquals(
            "Sent 50,000.00 Ft, fee 1,500.00 Ft, 25,000.50 BDT received",
            transferDetail(transfer),
        )
        assertEquals(
            "Sent 10,000.00 Ft",
            transferDetail(TransferLike(10_000, null, null, null)),
        )
        assertEquals(
            TransferSummary(count = 2, sent = 60_000, fees = 1_500, total = 61_500),
            summarizeTransfers(listOf(transfer, TransferLike(10_000, null, null, null))),
        )
    }

    @Test
    fun transferSavesSentPlusFee() {
        val draft =
            withMode(emptyDraft(ReceiptKind.MANUAL, "2026-12-09"), ExpenseMode.TRANSFER, PASS_CATEGORY)
                .copy(
                    store = "Mum",
                    printedTotal = "50,000",
                    fee = "1500",
                    receivedAmount = "25,000.50",
                    receivedCurrency = "bdt",
                    category = "Other",
                )
        assertEquals(ExpenseMode.TRANSFER, draftMode(draft))
        val input = ok(validateDraft(draft))
        assertEquals(ReceiptKind.TRANSFER, input.kind)
        assertEquals("Mum", input.store)
        assertEquals(51_500L, input.printedTotal)
        assertEquals(1_500L, input.transferFee)
        assertEquals(2_500_050L, input.receivedAmount)
        assertEquals("BDT", input.receivedCurrency)
        assertNull(input.category)
        assertNull(input.validFrom)
        assertNull(input.validUntil)
    }

    @Test
    fun transferAsksForRecipientAndBothAmountAndCurrency() {
        val draft =
            withMode(emptyDraft(ReceiptKind.MANUAL, "2026-12-09"), ExpenseMode.TRANSFER, PASS_CATEGORY)
                .copy(printedTotal = "1000", receivedAmount = "25", fee = "x")
        val result = validateDraft(draft)
        assertEquals(false, result.ok)
        assertEquals("Enter who received it", result.errors["store"])
        assertEquals("Fee in Ft or empty", result.errors["fee"])
        assertEquals("Currency, e.g. BDT", result.errors["receivedCurrency"])
        val second =
            validateDraft(
                draft.copy(store = "Mum", fee = "", receivedAmount = "", receivedCurrency = "EURO"),
            )
        assertEquals(false, second.ok)
        assertEquals("3 letters, e.g. BDT", second.errors["receivedCurrency"])
    }

    @Test
    fun passStartsOnDateAndRunsAMonth() {
        val draft =
            withMode(
                emptyDraft(ReceiptKind.MANUAL, "2026-12-09").copy(store = "DKV monthly pass"),
                ExpenseMode.PASS,
                PASS_CATEGORY,
            )
        assertEquals(ReceiptKind.MANUAL, draft.kind)
        assertEquals(true, draft.pass)
        assertEquals(PASS_CATEGORY, draft.category)
        assertEquals("09/12/2026", draft.validFrom)
        assertEquals("08/01/2027", draft.validUntil)
        val input = ok(validateDraft(draft.copy(printedTotal = "4,950")))
        assertEquals(ReceiptKind.MANUAL, input.kind)
        assertEquals(4_950L, input.printedTotal)
        assertEquals(PASS_CATEGORY, input.category)
        assertEquals("2026-12-09", input.validFrom)
        assertEquals("2027-01-08", input.validUntil)
        assertNull(input.transferFee)
    }

    @Test
    fun passDaysAreChecked() {
        val draft =
            withMode(emptyDraft(ReceiptKind.MANUAL, "2026-12-09"), ExpenseMode.PASS, PASS_CATEGORY)
                .copy(
                    store = "Pass",
                    printedTotal = "100",
                    validFrom = "10/12/2026",
                    validUntil = "09/12/2026",
                )
        val result = validateDraft(draft)
        assertEquals(false, result.ok)
        assertEquals("On or after the first day", result.errors["validUntil"])
    }

    @Test
    fun switchingBackToExpenseDropsTransferAndPassFields() {
        val transfer =
            withMode(emptyDraft(ReceiptKind.MANUAL, "2026-12-09"), ExpenseMode.TRANSFER, PASS_CATEGORY)
                .copy(fee = "100", receivedCurrency = "EUR")
        val expense =
            withMode(
                withMode(transfer, ExpenseMode.PASS, PASS_CATEGORY),
                ExpenseMode.EXPENSE,
                PASS_CATEGORY,
            )
        assertEquals(ReceiptKind.MANUAL, expense.kind)
        assertEquals(false, expense.pass)
        assertEquals("", expense.fee)
        assertEquals("", expense.receivedCurrency)
        assertEquals("", expense.validFrom)
        assertEquals("", expense.validUntil)
        val input = ok(validateDraft(expense.copy(store = "Shop", printedTotal = "100")))
        assertNull(input.transferFee)
        assertNull(input.validUntil)
    }

    @Test
    fun scannedCurrencyBecomesCents() {
        val json =
            """
            {"kind":"scanned","store":"EDEKA","date":"2026-12-11","items":[{"nameEn":"Milk","quantity":1,"unit":"pcs","unitPrice":1.29,"lineTotal":1.29,"category":"Dairy & Eggs"}],"adjustments":[{"type":"discount","label":"Coupon","amount":0.1}],"printedTotal":1.19,"currency":"EUR"}
            """.trimIndent()
        val result = validateReceipt(Json.parseToJsonElement(json).jsonObject)
        assertTrue(result is ValidationResult.Ok)
        assertEquals(Currency.EUR, result.data.currency)
        assertEquals(119L, result.data.printedTotal)
        assertEquals(129L, result.data.items[0].lineTotal)
        assertEquals(129L, result.data.items[0].unitPrice)
        assertEquals(10L, result.data.adjustments[0].amount)
    }

    @Test
    fun missingCurrencyIsHufAndHufMustBeWhole() {
        val noCurrency =
            """
            {"kind":"total_only","store":"Shop","date":"2026-12-11","items":[],"adjustments":[],"printedTotal":890}
            """.trimIndent()
        val ok = validateReceipt(Json.parseToJsonElement(noCurrency).jsonObject)
        assertTrue(ok is ValidationResult.Ok)
        assertEquals(Currency.HUF, ok.data.currency)
        val hufDecimal =
            """
            {"kind":"scanned","store":"EDEKA","date":"2026-12-11","currency":"HUF","items":[{"nameEn":"Milk","quantity":1,"unit":"pcs","unitPrice":1.29,"lineTotal":1.29,"category":"Dairy & Eggs"}],"adjustments":[],"printedTotal":1.19}
            """.trimIndent()
        assertTrue(validateReceipt(Json.parseToJsonElement(hufDecimal).jsonObject) is ValidationResult.Invalid)
    }

    @Test
    fun simpleFormSavesCurrency() {
        val draft =
            emptyDraft(ReceiptKind.MANUAL, "2026-12-11").copy(
                simple = true,
                what = "Coffee",
                category = "Eating out",
                currency = Currency.EUR,
                printedTotal = "3.40",
                store = "Café",
            )
        val input = ok(validateDraft(draft))
        assertEquals(Currency.EUR, input.currency)
        assertEquals(340L, input.printedTotal)
        assertEquals(340L, input.items[0].lineTotal)
    }

    @Test
    fun transferIsAlwaysHuf() {
        val draft =
            emptyDraft(ReceiptKind.MANUAL, "2026-12-11").copy(
                simple = true,
                kind = ReceiptKind.TRANSFER,
                currency = Currency.EUR,
                what = "Mum",
                category = "",
                printedTotal = "20000",
            )
        val input = ok(validateDraft(draft))
        assertEquals(Currency.HUF, input.currency)
        assertEquals(20_000L, input.printedTotal)
    }

    @Test
    fun aTransferInEurosIsShownInEuros() {
        assertEquals("Sent ${formatMoney(1250, Currency.EUR)}", transferDetail(TransferLike(1250, null, null, null), Currency.EUR))
    }
}
