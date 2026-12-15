package com.snapspend.core.sync

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive

const val LIST_DOC_ID = "all"
const val MAX_PUSH = 200
const val MAX_PULL = 200

object QuantitySerializer : KSerializer<Double> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("Quantity", PrimitiveKind.DOUBLE)

    override fun serialize(
        encoder: Encoder,
        value: Double,
    ) {
        if (encoder is JsonEncoder) {
            encoder.encodeJsonElement(
                if (value % 1.0 == 0.0) JsonPrimitive(value.toLong()) else JsonPrimitive(value),
            )
        } else {
            encoder.encodeDouble(value)
        }
    }

    override fun deserialize(decoder: Decoder): Double {
        if (decoder is JsonDecoder) return decoder.decodeJsonElement().jsonPrimitive.double
        return decoder.decodeDouble()
    }
}

val SyncJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = true
        classDiscriminator = "kind"
    }

@Serializable
data class ItemDoc(
    val id: String,
    val position: Int,
    val nameEn: String,
    val nameOriginal: String?,
    val sizeLabel: String?,
    @Serializable(with = QuantitySerializer::class) val quantity: Double,
    val unit: String,
    val unitPrice: Long?,
    val lineTotal: Long,
    val category: String,
    val normalizedKey: String,
)

@Serializable
data class AdjustmentDoc(
    val id: String,
    val type: String,
    val label: String,
    val amount: Long,
    val appliesTo: String?,
)

@Serializable
data class ReceiptDoc(
    val id: String,
    val kind: String,
    val store: String,
    val date: String,
    val time: String?,
    val printedTotal: Long,
    val computedTotal: Long,
    val cardLast4: String?,
    val paymentMethod: String?,
    val imagePaths: String?,
    val photos: String? = null,
    val walletKey: String? = null,
    val walletDescriptor: String? = null,
    val walletNoReceipt: Boolean? = null,
    val rawGeminiJson: String?,
    val note: String?,
    val category: String?,
    val transferFee: Long? = null,
    val receivedAmount: Long? = null,
    val receivedCurrency: String? = null,
    val validFrom: String? = null,
    val validUntil: String? = null,
    val currency: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val items: List<ItemDoc>,
    val adjustments: List<AdjustmentDoc>,
)

@Serializable
data class AliasDoc(
    val raw: String,
    val canonical: String,
)

@Serializable
data class BalanceDoc(
    val id: String,
    val kind: String,
    val amount: Long,
    val note: String?,
    val at: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

@Serializable
sealed class SyncDoc {
    abstract val id: String
    abstract val updatedAt: Long
}

@Serializable
@SerialName("receipt")
data class ReceiptSyncDoc(
    override val id: String,
    override val updatedAt: Long,
    val body: ReceiptDoc,
) : SyncDoc()

@Serializable
@SerialName("categories")
data class CategoriesSyncDoc(
    override val id: String,
    override val updatedAt: Long,
    val body: List<String>,
) : SyncDoc()

@Serializable
@SerialName("aliases")
data class AliasesSyncDoc(
    override val id: String,
    override val updatedAt: Long,
    val body: List<AliasDoc>,
) : SyncDoc()

@Serializable
@SerialName("balance")
data class BalanceSyncDoc(
    override val id: String,
    override val updatedAt: Long,
    val body: BalanceDoc,
) : SyncDoc()

@Serializable
data class SyncRequest(
    val cursor: Long,
    val docs: List<SyncDoc>,
)

@Serializable
data class SyncResponse(
    val accepted: Int,
    val stale: Int,
    val docs: List<SyncDoc>,
    val cursor: Long,
    val more: Boolean,
)

fun shouldReplace(
    existingUpdatedAt: Long?,
    incomingUpdatedAt: Long,
): Boolean = existingUpdatedAt == null || incomingUpdatedAt > existingUpdatedAt
