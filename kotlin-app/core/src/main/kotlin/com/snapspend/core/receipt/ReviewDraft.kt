package com.snapspend.core.receipt

import com.snapspend.core.format.formatLogDate
import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.cleanName
import com.snapspend.core.items.coerceCategory
import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMinorUnits
import com.snapspend.core.money.moneyInputText
import com.snapspend.core.money.parseHuf
import com.snapspend.core.money.parseMinorUnits
import com.snapspend.core.money.parseMoney
import com.snapspend.core.money.realCard
import com.snapspend.core.totals.SanityCheck
import com.snapspend.core.totals.parseDisplayDate
import com.snapspend.core.totals.parseTime
import com.snapspend.core.totals.passEndFor
import com.snapspend.core.totals.sanityCheck

data class ItemDraft(
    val key: String,
    val nameEn: String,
    val nameOriginal: String,
    val sizeLabel: String,
    val quantity: String,
    val unit: ItemUnit,
    val unitPrice: String,
    val lineTotal: String,
    val category: String,
)

data class AdjustmentDraft(
    val key: String,
    val type: AdjustmentType,
    val label: String,
    val amount: String,
    val appliesTo: String?,
)

data class ReceiptDraft(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String,
    val cardLast4: String,
    val paymentMethod: String?,
    val printedTotal: String,
    val note: String,
    val category: String,
    val items: List<ItemDraft>,
    val adjustments: List<AdjustmentDraft>,
    val rawGeminiJson: String?,
    val fee: String = "",
    val receivedAmount: String = "",
    val receivedCurrency: String = "",
    val pass: Boolean = false,
    val validFrom: String = "",
    val validUntil: String = "",
    val simple: Boolean = false,
    val what: String = "",
    val currency: Currency,
)

data class DraftInput(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String?,
    val printedTotal: Long,
    val cardLast4: String?,
    val paymentMethod: String?,
    val rawGeminiJson: String?,
    val note: String?,
    val category: String?,
    val transferFee: Long?,
    val receivedAmount: Long?,
    val receivedCurrency: String?,
    val validFrom: String?,
    val validUntil: String?,
    val currency: Currency,
    val items: List<LineItem>,
    val adjustments: List<Adjustment>,
)

data class DraftValidation(
    val ok: Boolean,
    val input: DraftInput? = null,
    val errors: Map<String, String> = emptyMap(),
)

enum class ExpenseMode {
    EXPENSE,
    TRANSFER,
    PASS,
}

const val TRANSFER_CHOICE = "Transfer"
const val PASS_CHOICE = "Pass"

private fun text(value: Double?): String =
    if (value == null) {
        ""
    } else if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        value.toString()
    }

private fun text(value: Long?): String = value?.toString() ?: ""

private fun quantityText(value: Double): String = text(value)

private fun moneyText(
    value: Long?,
    currency: Currency,
): String = if (value == null) "" else moneyInputText(value, currency)

fun blankItem(
    newKey: () -> String,
    category: String = FALLBACK_CATEGORY,
): ItemDraft =
    ItemDraft(
        key = newKey(),
        nameEn = "",
        nameOriginal = "",
        sizeLabel = "",
        quantity = "1",
        unit = ItemUnit.PCS,
        unitPrice = "",
        lineTotal = "",
        category = category,
    )

fun blankAdjustment(newKey: () -> String): AdjustmentDraft =
    AdjustmentDraft(
        key = newKey(),
        type = AdjustmentType.DISCOUNT,
        label = "",
        amount = "",
        appliesTo = null,
    )

fun draftFromExtracted(
    receipt: NormalizedReceipt,
    rawJson: String?,
    newKey: () -> String,
): ReceiptDraft =
    ReceiptDraft(
        kind = receipt.kind,
        store = receipt.store,
        date = formatLogDate(receipt.date),
        time = receipt.time ?: "",
        cardLast4 = realCard(receipt.cardLast4) ?: "",
        paymentMethod = receipt.paymentMethod,
        printedTotal = moneyText(receipt.printedTotal, receipt.currency),
        note = "",
        category = "",
        items =
            receipt.items.map {
                ItemDraft(
                    key = newKey(),
                    nameEn = it.line.nameEn,
                    nameOriginal = it.line.nameOriginal ?: "",
                    sizeLabel = it.line.sizeLabel ?: "",
                    quantity = quantityText(it.line.quantity),
                    unit = it.line.unit,
                    unitPrice = moneyText(it.line.unitPrice, receipt.currency),
                    lineTotal = moneyText(it.line.lineTotal, receipt.currency),
                    category = it.line.category,
                )
            },
        adjustments =
            receipt.adjustments.map {
                AdjustmentDraft(
                    key = newKey(),
                    type = it.type,
                    label = it.label,
                    amount = moneyText(it.amount, receipt.currency),
                    appliesTo = it.appliesTo,
                )
            },
        rawGeminiJson = rawJson,
        currency = receipt.currency,
    )

fun draftFromStored(
    receipt: ReceiptData,
    newKey: () -> String,
): ReceiptDraft {
    val currency = currencyOf(receipt.currency)
    val draft =
        ReceiptDraft(
            kind = receipt.kind,
            store = receipt.store,
            date = formatLogDate(receipt.date),
            time = receipt.time ?: "",
            cardLast4 = realCard(receipt.cardLast4) ?: "",
            paymentMethod = receipt.paymentMethod,
            printedTotal = moneyText(receipt.printedTotal, currency),
            note = receipt.note ?: "",
            category = receipt.category ?: "",
            items =
                receipt.items.map {
                    ItemDraft(
                        key = newKey(),
                        nameEn = it.nameEn,
                        nameOriginal = it.nameOriginal ?: "",
                        sizeLabel = it.sizeLabel ?: "",
                        quantity = quantityText(it.quantity),
                        unit = it.unit,
                        unitPrice = moneyText(it.unitPrice, currency),
                        lineTotal = moneyText(it.lineTotal, currency),
                        category = it.category ?: "",
                    )
                },
            adjustments =
                receipt.adjustments.map {
                    AdjustmentDraft(
                        key = newKey(),
                        type = it.type,
                        label = it.label,
                        amount = moneyText(it.amount, currency),
                        appliesTo = it.appliesTo,
                    )
                },
            rawGeminiJson = receipt.rawGeminiJson,
            fee = text(receipt.transferFee),
            receivedAmount =
                if (receipt.receivedAmount == null) "" else formatMinorUnits(receipt.receivedAmount),
            receivedCurrency = receipt.receivedCurrency ?: "",
            pass = receipt.validUntil != null,
            validFrom = if (receipt.validFrom != null) formatLogDate(receipt.validFrom) else "",
            validUntil = if (receipt.validUntil != null) formatLogDate(receipt.validUntil) else "",
            currency = currency,
        ).copy(
            printedTotal =
                if (receipt.kind == ReceiptKind.TRANSFER) {
                    (receipt.printedTotal - (receipt.transferFee ?: 0)).toString()
                } else {
                    moneyText(receipt.printedTotal, currency)
                },
        )
    return simpleFieldsFromStored(receipt, draft)
}

/** The simple form saves its item as one piece at the full amount, so only such an item may open in it. */
private fun fitsSimpleForm(
    item: LineItem,
    receipt: ReceiptData,
): Boolean =
    item.quantity == 1.0 &&
        item.unit == ItemUnit.PCS &&
        item.sizeLabel.isNullOrBlank() &&
        item.nameOriginal.isNullOrBlank() &&
        item.lineTotal == receipt.printedTotal &&
        (item.unitPrice == null || item.unitPrice == item.lineTotal)

private fun simpleFieldsFromStored(
    receipt: ReceiptData,
    draft: ReceiptDraft,
): ReceiptDraft {
    if (receipt.kind == ReceiptKind.SCANNED || receipt.adjustments.isNotEmpty()) return draft
    if (receipt.items.isEmpty()) return draft.copy(simple = true, what = receipt.store, store = "")
    val only = receipt.items.first()
    if (receipt.items.size == 1 && receipt.kind != ReceiptKind.TRANSFER && fitsSimpleForm(only, receipt)) {
        return draft.copy(
            simple = true,
            what = only.nameEn,
            store = receipt.store,
            category = receipt.category ?: only.category ?: "",
            items = emptyList(),
        )
    }
    return draft
}

fun emptyDraft(
    kind: ReceiptKind,
    todayIso: String,
): ReceiptDraft =
    ReceiptDraft(
        kind = kind,
        store = "",
        date = formatLogDate(todayIso),
        time = "",
        cardLast4 = "",
        paymentMethod = null,
        printedTotal = "",
        note = "",
        category = "",
        items = emptyList(),
        adjustments = emptyList(),
        rawGeminiJson = null,
        currency = Currency.HUF,
    )

fun draftMode(draft: ReceiptDraft): ExpenseMode =
    when {
        draft.kind == ReceiptKind.TRANSFER -> ExpenseMode.TRANSFER
        draft.pass -> ExpenseMode.PASS
        else -> ExpenseMode.EXPENSE
    }

fun withMode(
    draft: ReceiptDraft,
    mode: ExpenseMode,
    passCategory: String,
): ReceiptDraft {
    if (mode == ExpenseMode.TRANSFER) {
        return draft.copy(
            kind = ReceiptKind.TRANSFER,
            pass = false,
            category = "",
            currency = Currency.HUF,
        )
    }
    val base =
        draft.copy(
            kind = ReceiptKind.MANUAL,
            fee = "",
            receivedAmount = "",
            receivedCurrency = "",
        )
    if (mode == ExpenseMode.EXPENSE) {
        return base.copy(pass = false, validFrom = "", validUntil = "")
    }
    val fromIso = parseDisplayDate(draft.date)
    return base.copy(
        pass = true,
        category = if (draft.category.isNotEmpty()) draft.category else passCategory,
        validFrom = if (draft.validFrom.isNotEmpty()) draft.validFrom else draft.date,
        validUntil =
            if (draft.validUntil.isNotEmpty()) {
                draft.validUntil
            } else if (fromIso != null) {
                formatLogDate(passEndFor(fromIso))
            } else {
                ""
            },
    )
}

fun categoryChoice(draft: ReceiptDraft): String =
    when (draftMode(draft)) {
        ExpenseMode.TRANSFER -> TRANSFER_CHOICE
        ExpenseMode.PASS -> PASS_CHOICE
        ExpenseMode.EXPENSE -> draft.category
    }

fun withCategoryChoice(
    draft: ReceiptDraft,
    choice: String,
    passCategory: String,
): ReceiptDraft {
    if (choice == TRANSFER_CHOICE) return withMode(draft, ExpenseMode.TRANSFER, passCategory)
    if (choice == PASS_CHOICE) {
        val category = if (passCategory.isNotEmpty()) passCategory else FALLBACK_CATEGORY
        return withMode(draft.copy(category = ""), ExpenseMode.PASS, category)
    }
    return withMode(draft, ExpenseMode.EXPENSE, passCategory).copy(category = choice)
}

fun parseQuantity(input: String): Double? {
    val text = input.trim().replace(',', '.')
    if (!Regex("""^\d+(\.\d+)?$""").matches(text)) return null
    val value = text.toDoubleOrNull() ?: return null
    return if (value > 0) value else null
}

private fun moneyOrZero(
    value: String,
    currency: Currency,
): Long = parseMoney(value, currency) ?: 0

fun draftTotals(draft: ReceiptDraft): SanityCheck {
    val receipt =
        ReceiptData(
            kind = ReceiptKind.SCANNED,
            store = "",
            date = "",
            printedTotal = moneyOrZero(draft.printedTotal, draft.currency),
            items =
                draft.items.map {
                    LineItem(
                        nameEn = it.nameEn,
                        quantity = parseQuantity(it.quantity) ?: 0.0,
                        unit = it.unit,
                        lineTotal = moneyOrZero(it.lineTotal, draft.currency),
                    )
                },
            adjustments =
                draft.adjustments.map {
                    Adjustment(
                        type = it.type,
                        label = it.label,
                        amount = Math.abs(moneyOrZero(it.amount, draft.currency)),
                    )
                },
        )
    return sanityCheck(receipt)
}

fun validateDraft(
    draft: ReceiptDraft,
    aliases: List<StoreAlias> = DEFAULT_STORE_ALIASES,
    categories: List<String> = DEFAULT_CATEGORIES,
): DraftValidation {
    if (draft.simple) return validateSimple(draft, aliases, categories)
    val errors = linkedMapOf<String, String>()

    val store =
        if (draft.store.trim().isNotEmpty()) applyStoreAlias(draft.store, aliases) else ""
    if (store.isEmpty()) errors["store"] = "Enter the store or a label"

    val date = parseDisplayDate(draft.date)
    if (date == null) errors["date"] = "Use DD/MM/YYYY"

    val time = parseTime(draft.time)
    if (!time.ok) errors["time"] = "Use HH:MM or leave empty"

    val card = draft.cardLast4.trim()
    if (card.isNotEmpty() && !Regex("""^\d{4}$""").matches(card)) {
        errors["cardLast4"] = "4 digits or empty"
    }

    val transfer = draft.kind == ReceiptKind.TRANSFER
    if (transfer && store.isEmpty()) errors["store"] = "Enter who received it"

    val currency = if (transfer) Currency.HUF else draft.currency
    val unitName = if (currency == Currency.HUF) "Ft" else currency.name
    val printedTotal = parseMoney(draft.printedTotal, currency)
    if (printedTotal == null || printedTotal < 0) {
        errors["printedTotal"] =
            if (transfer) "Enter the amount sent in Ft" else "Enter the total in $unitName"
    }

    var transferFee: Long? = null
    var receivedAmount: Long? = null
    var receivedCurrency: String? = null
    if (transfer) {
        if (draft.fee.trim().isNotEmpty()) {
            transferFee = parseHuf(draft.fee)
            if (transferFee == null || transferFee < 0) errors["fee"] = "Fee in Ft or empty"
        }
        val code = draft.receivedCurrency.trim().uppercase()
        if (draft.receivedAmount.trim().isNotEmpty()) {
            receivedAmount = parseMinorUnits(draft.receivedAmount)
            if (receivedAmount == null) errors["receivedAmount"] = "Amount or empty"
            if (code.isEmpty()) errors["receivedCurrency"] = "Currency, e.g. BDT"
        }
        if (code.isNotEmpty()) {
            if (!Regex("""^[A-Z]{3}$""").matches(code)) {
                errors["receivedCurrency"] = "3 letters, e.g. BDT"
            } else if (draft.receivedAmount.trim().isEmpty()) {
                errors["receivedAmount"] = "Amount received"
            }
            receivedCurrency = code
        }
    }

    var validFrom: String? = null
    var validUntil: String? = null
    if (draft.pass && !transfer) {
        validFrom = parseDisplayDate(draft.validFrom)
        if (validFrom == null) errors["validFrom"] = "Use DD/MM/YYYY"
        validUntil = parseDisplayDate(draft.validUntil)
        if (validUntil == null) {
            errors["validUntil"] = "Use DD/MM/YYYY"
        } else if (validFrom != null && validUntil < validFrom) {
            errors["validUntil"] = "On or after the first day"
        }
    }

    val items = mutableListOf<LineItem>()
    for (item in draft.items) {
        fun path(field: String) = "items.${item.key}.$field"
        val nameEn = item.nameEn.trim()
        if (nameEn.isEmpty()) errors[path("nameEn")] = "Name needed"
        val quantity = parseQuantity(item.quantity)
        if (quantity == null) errors[path("quantity")] = "More than 0"
        val lineTotal = parseMoney(item.lineTotal, currency)
        if (lineTotal == null) errors[path("lineTotal")] = "Amount in $unitName"
        var unitPrice: Long? = null
        if (item.unitPrice.trim().isNotEmpty()) {
            unitPrice = parseMoney(item.unitPrice, currency)
            if (unitPrice == null || unitPrice < 0) {
                errors[path("unitPrice")] = "Price in $unitName or empty"
            }
        }
        items.add(
            LineItem(
                nameEn = nameEn,
                nameOriginal = item.nameOriginal.trim().ifEmpty { null },
                sizeLabel = item.sizeLabel.trim().ifEmpty { null },
                quantity = quantity ?: 0.0,
                unit = item.unit,
                unitPrice = unitPrice,
                lineTotal = lineTotal ?: 0,
                category = coerceCategory(item.category, categories),
            ),
        )
    }

    val adjustments = mutableListOf<Adjustment>()
    for (adjustment in draft.adjustments) {
        fun path(field: String) = "adjustments.${adjustment.key}.$field"
        val label = adjustment.label.trim()
        if (label.isEmpty()) errors[path("label")] = "Label needed"
        val amount = parseMoney(adjustment.amount, currency)
        if (amount == null || amount < 0) {
            errors[path("amount")] = "Positive amount in $unitName"
        }
        adjustments.add(
            Adjustment(
                type = adjustment.type,
                label = label,
                amount = amount ?: 0,
                appliesTo = adjustment.appliesTo,
            ),
        )
    }

    if (errors.isNotEmpty()) return DraftValidation(ok = false, errors = errors)

    val kind =
        if (draft.kind == ReceiptKind.SCANNED && items.isEmpty()) {
            ReceiptKind.TOTAL_ONLY
        } else {
            draft.kind
        }

    return DraftValidation(
        ok = true,
        input =
            DraftInput(
                kind = kind,
                store = store,
                date = requireNotNull(date),
                time = if (time.ok) time.value else null,
                printedTotal = requireNotNull(printedTotal) + (transferFee ?: 0),
                cardLast4 = card.ifEmpty { null },
                paymentMethod = draft.paymentMethod,
                rawGeminiJson = draft.rawGeminiJson,
                note = draft.note.trim().ifEmpty { null },
                category =
                    if (!transfer && draft.category.trim().isNotEmpty()) {
                        coerceCategory(draft.category, categories)
                    } else {
                        null
                    },
                transferFee = transferFee,
                receivedAmount = receivedAmount,
                receivedCurrency = receivedCurrency,
                validFrom = validFrom,
                validUntil = validUntil,
                currency = currency,
                items = items,
                adjustments = adjustments,
            ),
    )
}

private fun validateSimple(
    draft: ReceiptDraft,
    aliases: List<StoreAlias>,
    categories: List<String>,
): DraftValidation {
    val errors = linkedMapOf<String, String>()
    val transfer = draft.kind == ReceiptKind.TRANSFER
    val what = cleanName(draft.what)
    if (what.isEmpty()) {
        errors["what"] =
            if (transfer) {
                "Enter who received it"
            } else if (draft.pass) {
                "Enter the name of the pass"
            } else {
                "Enter the item"
            }
    }
    if (!transfer && draft.category.trim().isEmpty()) errors["category"] = "Pick a category"

    val shop = if (transfer || draft.pass) "" else cleanName(draft.store)
    val withItem = shop.isNotEmpty() && what.isNotEmpty()
    val full =
        draft.copy(
            simple = false,
            store = if (withItem) shop else what,
            items =
                if (withItem) {
                    listOf(
                        ItemDraft(
                            key = "what",
                            nameEn = what,
                            nameOriginal = "",
                            sizeLabel = "",
                            quantity = "1",
                            unit = ItemUnit.PCS,
                            unitPrice = draft.printedTotal,
                            lineTotal = draft.printedTotal,
                            category = draft.category,
                        ),
                    )
                } else {
                    emptyList()
                },
            adjustments = emptyList(),
        )
    val result = validateDraft(full, aliases, categories)
    if (!result.ok) {
        for ((key, message) in result.errors) {
            if (key == "store") {
                if (!errors.containsKey("what")) errors["what"] = message
            } else if (!key.startsWith("items.")) {
                errors[key] = message
            }
        }
    }
    if (errors.isNotEmpty() || !result.ok) {
        return DraftValidation(ok = false, errors = errors)
    }
    return result
}
