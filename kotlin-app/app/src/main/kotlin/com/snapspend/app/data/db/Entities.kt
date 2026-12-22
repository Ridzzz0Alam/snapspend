package com.snapspend.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receipts",
    indices = [Index(value = ["date"], name = "receipts_date_idx")],
)
data class ReceiptEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val store: String,
    val date: String,
    val time: String?,
    @ColumnInfo(name = "printed_total") val printedTotal: Long,
    @ColumnInfo(name = "computed_total") val computedTotal: Long,
    @ColumnInfo(name = "card_last4") val cardLast4: String?,
    @ColumnInfo(name = "payment_method") val paymentMethod: String?,
    @ColumnInfo(name = "image_paths") val imagePaths: String?,
    val photos: String?,
    @ColumnInfo(name = "wallet_key") val walletKey: String?,
    @ColumnInfo(name = "wallet_descriptor") val walletDescriptor: String?,
    @ColumnInfo(name = "wallet_no_receipt") val walletNoReceipt: Boolean?,
    @ColumnInfo(name = "raw_gemini_json") val rawGeminiJson: String?,
    val note: String?,
    val category: String?,
    @ColumnInfo(name = "transfer_fee") val transferFee: Long?,
    @ColumnInfo(name = "received_amount") val receivedAmount: Long?,
    @ColumnInfo(name = "received_currency") val receivedCurrency: String?,
    @ColumnInfo(name = "valid_from") val validFrom: String?,
    @ColumnInfo(name = "valid_until") val validUntil: String?,
    @ColumnInfo(name = "currency", defaultValue = "'HUF'") val currency: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(
    tableName = "items",
    foreignKeys = [
        ForeignKey(
            entity = ReceiptEntity::class,
            parentColumns = ["id"],
            childColumns = ["receipt_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["receipt_id"], name = "items_receipt_id_idx"),
        Index(value = ["normalized_key"], name = "items_normalized_key_idx"),
        Index(value = ["category"], name = "items_category_idx"),
    ],
)
data class ItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "receipt_id") val receiptId: String,
    val position: Int,
    @ColumnInfo(name = "name_en") val nameEn: String,
    @ColumnInfo(name = "name_original") val nameOriginal: String?,
    @ColumnInfo(name = "size_label") val sizeLabel: String?,
    val quantity: Double,
    val unit: String,
    @ColumnInfo(name = "unit_price") val unitPrice: Long?,
    @ColumnInfo(name = "line_total") val lineTotal: Long,
    val category: String,
    @ColumnInfo(name = "normalized_key") val normalizedKey: String,
)

@Entity(
    tableName = "adjustments",
    foreignKeys = [
        ForeignKey(
            entity = ReceiptEntity::class,
            parentColumns = ["id"],
            childColumns = ["receipt_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["receipt_id"], name = "adjustments_receipt_id_idx")],
)
data class AdjustmentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "receipt_id") val receiptId: String,
    val type: String,
    val label: String,
    val amount: Long,
    @ColumnInfo(name = "applies_to") val appliesTo: String?,
)

@Entity(tableName = "store_aliases")
data class StoreAliasEntity(
    @PrimaryKey val raw: String,
    val canonical: String,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val position: Int,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "photo_uploads")
data class PhotoUploadEntity(
    @PrimaryKey val key: String,
    val at: Long,
)

@Entity(tableName = "balance_entries")
data class BalanceEntryEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val amount: Long,
    val note: String?,
    val at: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(defaultValue = "'erste'") val card: String = "erste",
    @ColumnInfo(defaultValue = "'HUF'") val currency: String = "HUF",
)

/** A card the owner added, or their changes to a built-in one (D134); see `SavedCard` in core. */
@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey val id: String,
    val name: String?,
    val color: String?,
    val numbers: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "removed_at") val removedAt: Long?,
    val color2: String? = null,
    val ink: String? = null,
)
