package com.snapspend.app.data

import com.snapspend.app.data.db.AdjustmentEntity
import com.snapspend.app.data.db.ItemEntity
import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.LineItem
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.sync.AdjustmentDoc
import com.snapspend.core.sync.ItemDoc
import com.snapspend.core.sync.ReceiptDoc
import java.util.UUID

data class ItemInput(
    val nameEn: String,
    val nameOriginal: String? = null,
    val sizeLabel: String? = null,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long? = null,
    val lineTotal: Long,
    val category: String? = null,
)

data class ReceiptInput(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String? = null,
    val printedTotal: Long,
    val cardLast4: String? = null,
    val paymentMethod: String? = null,
    val imagePaths: List<String>? = null,
    val rawGeminiJson: String? = null,
    val note: String? = null,
    val category: String? = null,
    val transferFee: Long? = null,
    val receivedAmount: Long? = null,
    val receivedCurrency: String? = null,
    val validFrom: String? = null,
    val validUntil: String? = null,
    val currency: String? = null,
    val items: List<ItemInput>,
    val adjustments: List<Adjustment>,
)

fun newId(): String = UUID.randomUUID().toString()

data class RepoDeps(
    val newId: () -> String = { UUID.randomUUID().toString() },
    val now: () -> Long = { System.currentTimeMillis() },
    val receiptId: String? = null,
)

data class StoredReceipt(
    val receipt: ReceiptEntity,
    val items: List<ItemEntity>,
    val adjustments: List<AdjustmentEntity>,
) {
    val id: String get() = receipt.id
    val kind: String get() = receipt.kind
    val store: String get() = receipt.store
    val date: String get() = receipt.date
    val time: String? get() = receipt.time
    val printedTotal: Long get() = receipt.printedTotal
    val computedTotal: Long get() = receipt.computedTotal
    val cardLast4: String? get() = receipt.cardLast4
    val paymentMethod: String? get() = receipt.paymentMethod
    val imagePaths: String? get() = receipt.imagePaths
    val photos: String? get() = receipt.photos
    val walletKey: String? get() = receipt.walletKey
    val walletDescriptor: String? get() = receipt.walletDescriptor
    val walletNoReceipt: Boolean? get() = receipt.walletNoReceipt
    val rawGeminiJson: String? get() = receipt.rawGeminiJson
    val note: String? get() = receipt.note
    val category: String? get() = receipt.category
    val transferFee: Long? get() = receipt.transferFee
    val receivedAmount: Long? get() = receipt.receivedAmount
    val receivedCurrency: String? get() = receipt.receivedCurrency
    val validFrom: String? get() = receipt.validFrom
    val validUntil: String? get() = receipt.validUntil
    val currency: String get() = receipt.currency
    val createdAt: Long get() = receipt.createdAt
    val updatedAt: Long get() = receipt.updatedAt
    val deletedAt: Long? get() = receipt.deletedAt
}

fun ReceiptKind.wire(): String =
    when (this) {
        ReceiptKind.SCANNED -> "scanned"
        ReceiptKind.TOTAL_ONLY -> "total_only"
        ReceiptKind.MANUAL -> "manual"
        ReceiptKind.TRANSFER -> "transfer"
    }

fun receiptKindOf(wire: String): ReceiptKind? =
    when (wire) {
        "scanned" -> ReceiptKind.SCANNED
        "total_only" -> ReceiptKind.TOTAL_ONLY
        "manual" -> ReceiptKind.MANUAL
        "transfer" -> ReceiptKind.TRANSFER
        else -> null
    }

fun ItemUnit.wire(): String = if (this == ItemUnit.KG) "kg" else "pcs"

fun itemUnitOf(wire: String): ItemUnit? =
    when (wire) {
        "pcs" -> ItemUnit.PCS
        "kg" -> ItemUnit.KG
        else -> null
    }

fun AdjustmentType.wire(): String =
    when (this) {
        AdjustmentType.DISCOUNT -> "discount"
        AdjustmentType.CHARGE -> "charge"
        AdjustmentType.POINTS -> "points"
    }

fun adjustmentTypeOf(wire: String): AdjustmentType? =
    when (wire) {
        "discount" -> AdjustmentType.DISCOUNT
        "charge" -> AdjustmentType.CHARGE
        "points" -> AdjustmentType.POINTS
        else -> null
    }

fun StoredReceipt.toReceiptData(): ReceiptData =
    ReceiptData(
        kind = receiptKindOf(kind) ?: ReceiptKind.SCANNED,
        store = store,
        date = date,
        time = time,
        printedTotal = printedTotal,
        items =
            items.map { item ->
                LineItem(
                    nameEn = item.nameEn,
                    nameOriginal = item.nameOriginal,
                    sizeLabel = item.sizeLabel,
                    quantity = item.quantity,
                    unit = itemUnitOf(item.unit) ?: ItemUnit.PCS,
                    unitPrice = item.unitPrice,
                    lineTotal = item.lineTotal,
                    category = item.category,
                )
            },
        adjustments =
            adjustments.map { adjustment ->
                Adjustment(
                    type = adjustmentTypeOf(adjustment.type) ?: AdjustmentType.DISCOUNT,
                    label = adjustment.label,
                    amount = adjustment.amount,
                    appliesTo = adjustment.appliesTo,
                )
            },
        createdAt = createdAt,
        currency = currency,
        cardLast4 = cardLast4,
        paymentMethod = paymentMethod,
        note = note,
        category = category,
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
        validFrom = validFrom,
        validUntil = validUntil,
        rawGeminiJson = rawGeminiJson,
    )

fun ReceiptEntity.toDoc(
    items: List<ItemEntity>,
    adjustments: List<AdjustmentEntity>,
): ReceiptDoc =
    ReceiptDoc(
        id = id,
        kind = kind,
        store = store,
        date = date,
        time = time,
        printedTotal = printedTotal,
        computedTotal = computedTotal,
        cardLast4 = cardLast4,
        paymentMethod = paymentMethod,
        imagePaths = imagePaths,
        photos = photos,
        walletKey = walletKey,
        walletDescriptor = walletDescriptor,
        walletNoReceipt = walletNoReceipt,
        rawGeminiJson = rawGeminiJson,
        note = note,
        category = category,
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
        validFrom = validFrom,
        validUntil = validUntil,
        currency = currency,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        items =
            items.map { it ->
                ItemDoc(
                    id = it.id,
                    position = it.position,
                    nameEn = it.nameEn,
                    nameOriginal = it.nameOriginal,
                    sizeLabel = it.sizeLabel,
                    quantity = it.quantity,
                    unit = it.unit,
                    unitPrice = it.unitPrice,
                    lineTotal = it.lineTotal,
                    category = it.category,
                    normalizedKey = it.normalizedKey,
                )
            },
        adjustments =
            adjustments.map { it ->
                AdjustmentDoc(
                    id = it.id,
                    type = it.type,
                    label = it.label,
                    amount = it.amount,
                    appliesTo = it.appliesTo,
                )
            },
    )
