package com.snapspend.core.model

enum class ReceiptKind {
    SCANNED,
    TOTAL_ONLY,
    MANUAL,
    TRANSFER,
}

enum class ItemUnit {
    PCS,
    KG,
}

enum class AdjustmentType {
    DISCOUNT,
    CHARGE,
    POINTS,
}

data class LineItem(
    val nameEn: String,
    val nameOriginal: String? = null,
    val sizeLabel: String? = null,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long? = null,
    val lineTotal: Long,
    val category: String? = null,
)

data class Adjustment(
    val type: AdjustmentType,
    val label: String,
    val amount: Long,
    val appliesTo: String? = null,
)

data class ReceiptData(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String? = null,
    val printedTotal: Long,
    val items: List<LineItem>,
    val adjustments: List<Adjustment>,
    val createdAt: Long? = null,
    val currency: String? = null,
    val cardLast4: String? = null,
    val paymentMethod: String? = null,
    val note: String? = null,
    val category: String? = null,
    val transferFee: Long? = null,
    val receivedAmount: Long? = null,
    val receivedCurrency: String? = null,
    val validFrom: String? = null,
    val validUntil: String? = null,
    val rawGeminiJson: String? = null,
)
