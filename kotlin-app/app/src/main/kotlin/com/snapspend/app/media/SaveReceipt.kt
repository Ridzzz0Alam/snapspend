package com.snapspend.app.media

import android.content.Context
import com.snapspend.app.data.ItemInput
import com.snapspend.app.data.ReceiptInput
import com.snapspend.app.data.RepoDeps
import com.snapspend.app.data.attachReceiptToWallet
import com.snapspend.app.data.createReceiptWithItems
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.newId
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.receipt.DraftInput

sealed interface SaveResult {
    data class Ok(
        val id: String,
    ) : SaveResult

    data class Failed(
        val message: String,
    ) : SaveResult
}

fun DraftInput.toReceiptInput(imagePaths: List<String>?): ReceiptInput =
    ReceiptInput(
        kind = kind,
        store = store,
        date = date,
        time = time,
        printedTotal = printedTotal,
        cardLast4 = cardLast4,
        paymentMethod = paymentMethod,
        imagePaths = imagePaths,
        rawGeminiJson = rawGeminiJson,
        note = note,
        category = category,
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
        validFrom = validFrom,
        validUntil = validUntil,
        currency = currency.name,
        items =
            items.map {
                ItemInput(
                    nameEn = it.nameEn,
                    nameOriginal = it.nameOriginal,
                    sizeLabel = it.sizeLabel,
                    quantity = it.quantity,
                    unit = it.unit,
                    unitPrice = it.unitPrice,
                    lineTotal = it.lineTotal,
                    category = it.category,
                )
            },
        adjustments = adjustments,
    )

/**
 * Saves a reviewed receipt: copy the compressed pages into app storage under the new receipt id,
 * then insert the receipt, items and adjustments in one transaction. If the insert fails, the
 * copied images are removed again, so nothing is left half-saved.
 */
fun saveReceipt(
    context: Context,
    db: SnapSpendDatabase,
    input: DraftInput,
    pages: List<CompressedPage> = emptyList(),
    deps: RepoDeps = RepoDeps(),
): SaveResult {
    val id = newId()
    return try {
        val imagePaths = if (pages.isNotEmpty()) saveReceiptImages(context, id, pages) else null
        createReceiptWithItems(
            db = db,
            input = input.toReceiptInput(imagePaths),
            deps = deps.copy(receiptId = id),
        )
        SaveResult.Ok(id)
    } catch (e: Exception) {
        deleteReceiptImages(context, id)
        SaveResult.Failed(
            "Could not save the receipt. Nothing was saved." +
                (e.message?.let { "\n($it)" } ?: ""),
        )
    }
}

/**
 * Attaches a reviewed receipt to a Google Wallet expense (D78, D94): its pages are stored under the
 * Wallet expense's id, which then takes the receipt's store, items and photos and keeps the
 * payment time. Nothing changes if it fails.
 */
fun attachReceipt(
    context: Context,
    db: SnapSpendDatabase,
    walletId: String,
    input: DraftInput,
    pages: List<CompressedPage> = emptyList(),
    deps: RepoDeps = RepoDeps(),
): SaveResult {
    var imagePaths: List<String>? = null
    return try {
        imagePaths = if (pages.isNotEmpty()) saveReceiptImages(context, walletId, pages) else null
        if (!attachReceiptToWallet(db, walletId, input.toReceiptInput(imagePaths), deps)) {
            if (imagePaths != null) deleteTempFiles(imagePaths)
            SaveResult.Failed("That Google Wallet payment was deleted meanwhile.")
        } else {
            SaveResult.Ok(walletId)
        }
    } catch (e: Exception) {
        if (imagePaths != null) deleteTempFiles(imagePaths)
        SaveResult.Failed(
            "Could not attach the receipt. Nothing was changed." +
                (e.message?.let { "\n($it)" } ?: ""),
        )
    }
}
