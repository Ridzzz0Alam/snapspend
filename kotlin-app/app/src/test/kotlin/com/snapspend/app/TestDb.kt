package com.snapspend.app

import com.snapspend.app.data.ItemInput
import com.snapspend.app.data.ReceiptInput
import com.snapspend.app.data.RepoDeps
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.adjustmentTypeOf
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.itemUnitOf
import com.snapspend.app.data.receiptKindOf
import org.robolectric.RuntimeEnvironment
import java.io.File

fun createTestDb(): SnapSpendDatabase = SnapSpendDatabase.inMemory(RuntimeEnvironment.getApplication())

fun testDeps(start: Long = 1_000L): RepoDeps {
    var n = 0
    var t = start
    return RepoDeps(
        newId = { "id-${(++n).toString().padStart(3, '0')}" },
        now = { t++ },
    )
}

fun repoRoot(): File = File(requireNotNull(System.getProperty("repoRoot")))

fun StoredReceipt.toInput(): ReceiptInput =
    ReceiptInput(
        kind = receiptKindOf(kind) ?: com.snapspend.core.model.ReceiptKind.SCANNED,
        store = store,
        date = date,
        time = time,
        printedTotal = printedTotal,
        cardLast4 = cardLast4,
        paymentMethod = paymentMethod,
        imagePaths =
            imagePaths?.let {
                com.snapspend.core.sync
                    .parseImagePathList(it)
            },
        rawGeminiJson = rawGeminiJson,
        note = note,
        category = category,
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
        validFrom = validFrom,
        validUntil = validUntil,
        currency = currency,
        items =
            items.map { item ->
                ItemInput(
                    nameEn = item.nameEn,
                    nameOriginal = item.nameOriginal,
                    sizeLabel = item.sizeLabel,
                    quantity = item.quantity,
                    unit = itemUnitOf(item.unit) ?: com.snapspend.core.model.ItemUnit.PCS,
                    unitPrice = item.unitPrice,
                    lineTotal = item.lineTotal,
                    category = item.category,
                )
            },
        adjustments =
            adjustments.map { adjustment ->
                com.snapspend.core.model.Adjustment(
                    type =
                        adjustmentTypeOf(adjustment.type)
                            ?: com.snapspend.core.model.AdjustmentType.DISCOUNT,
                    label = adjustment.label,
                    amount = adjustment.amount,
                    appliesTo = adjustment.appliesTo,
                )
            },
    )
