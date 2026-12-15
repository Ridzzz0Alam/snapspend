package com.snapspend.core.receipt

import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency

data class GeminiLineItem(
    val nameEn: String,
    val nameOriginal: String? = null,
    val sizeLabel: String? = null,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long? = null,
    val lineTotal: Long,
    val category: String,
)

data class GeminiAdjustment(
    val type: AdjustmentType,
    val label: String,
    val amount: Long,
    val appliesTo: String? = null,
)

data class GeminiReceipt(
    val kind: ReceiptKind,
    val store: String,
    val date: String,
    val time: String? = null,
    val cardLast4: String? = null,
    val paymentMethod: String? = null,
    val currency: Currency = Currency.HUF,
    val items: List<GeminiLineItem>,
    val adjustments: List<GeminiAdjustment>,
    val printedTotal: Long,
    val confidence: Double? = null,
    val notes: List<String> = emptyList(),
)
