package com.snapspend.core.sync

import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.FIRST_DEFAULT_CARD
import com.snapspend.core.balance.isCardColor
import com.snapspend.core.balance.isCardInk
import com.snapspend.core.balance.parseCardNumbers
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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
    /**
     * Never null on the wire: the Worker's zod schema allows `currency` to be missing but not
     * `null`, and one rejected doc fails the whole push. Missing in older docs means HUF (D117).
     */
    val currency: String = "HUF",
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

/**
 * The card fields (D130) are left out when they have their default value, so a main balance entry
 * looks the same as before and older documents still parse.
 */
@OptIn(ExperimentalSerializationApi::class)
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
    @EncodeDefault(EncodeDefault.Mode.NEVER) val card: String = FIRST_DEFAULT_CARD,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val currency: String = "HUF",
)

/** A card the owner added, or their changes to a built-in one (D134). */
@Serializable
data class CardDoc(
    val id: String,
    val name: String?,
    val color: String?,
    val numbers: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val removedAt: Long?,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val color2: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val ink: String? = null,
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
@SerialName("card")
data class CardSyncDoc(
    override val id: String,
    override val updatedAt: Long,
    val body: CardDoc,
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

private val DOC_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
private val RECEIPT_KINDS = setOf("scanned", "total_only", "manual", "transfer")
private val UNITS = setOf("pcs", "kg")
private val ADJUSTMENT_TYPES = setOf("discount", "charge", "points")
private val CURRENCIES = setOf("HUF", "EUR", "USD")
private val BALANCE_KINDS = BalanceKind.entries.map { it.id }

/**
 * The checks zod's `receiptDocSchema` makes beyond JSON types (which the decoder already
 * enforces): ids not empty, enums known, date shape. Returns the first problem as
 * `path: message` (path relative to the doc), or null when the doc is fine. Use it on every doc
 * that comes from outside (backup file, sync pull) before it touches the database.
 */
fun receiptDocProblem(doc: ReceiptDoc): String? {
    if (doc.id.isEmpty()) return "id: Too small"
    if (doc.kind !in RECEIPT_KINDS) return "kind: Invalid option"
    if (!DOC_DATE.matches(doc.date)) return "date: Invalid string"
    if (doc.currency !in CURRENCIES) return "currency: Invalid option"
    doc.items.forEachIndexed { i, item ->
        if (item.id.isEmpty()) return "items.$i.id: Too small"
        if (item.unit !in UNITS) return "items.$i.unit: Invalid option"
        if (!item.quantity.isFinite()) return "items.$i.quantity: Invalid number"
    }
    doc.adjustments.forEachIndexed { i, adjustment ->
        if (adjustment.id.isEmpty()) return "adjustments.$i.id: Too small"
        if (adjustment.type !in ADJUSTMENT_TYPES) return "adjustments.$i.type: Invalid option"
    }
    return null
}

/** Same as [receiptDocProblem] for a main balance entry (`balanceDocSchema`). */
fun balanceDocProblem(doc: BalanceDoc): String? {
    if (doc.id.isEmpty()) return "id: Too small"
    if (doc.kind !in BALANCE_KINDS) return "kind: Invalid option"
    if (doc.card.isEmpty()) return "card: Too small"
    if (doc.currency !in CURRENCIES) return "currency: Invalid option"
    return null
}

/** Same as [receiptDocProblem] for a card (`cardDocSchema`). */
fun cardDocProblem(doc: CardDoc): String? {
    if (doc.id.isEmpty()) return "id: Too small"
    if (doc.name?.isBlank() == true) return "name: Too small"
    if (doc.color?.let(::isCardColor) == false) return "color: Invalid string"
    if (doc.color2?.let(::isCardColor) == false) return "color2: Invalid string"
    if (doc.ink?.let(::isCardInk) == false) return "ink: Invalid option"
    if (parseCardNumbers(doc.numbers) == null) return "numbers: Invalid string"
    return null
}

private val NUMBER_KEYS =
    setOf(
        "version",
        "exportedAt",
        "printedTotal",
        "computedTotal",
        "createdAt",
        "updatedAt",
        "deletedAt",
        "removedAt",
        "transferFee",
        "receivedAmount",
        "position",
        "quantity",
        "unitPrice",
        "lineTotal",
        "amount",
        "at",
        "cursor",
        "accepted",
        "stale",
    )
private val BOOLEAN_KEYS = setOf("walletNoReceipt", "more")
private val TEXT_KEYS =
    setOf(
        "format",
        "id",
        "kind",
        "store",
        "date",
        "time",
        "cardLast4",
        "card",
        "name",
        "color",
        "color2",
        "ink",
        "numbers",
        "paymentMethod",
        "imagePaths",
        "photos",
        "walletKey",
        "walletDescriptor",
        "rawGeminiJson",
        "note",
        "category",
        "receivedCurrency",
        "validFrom",
        "validUntil",
        "currency",
        "nameEn",
        "nameOriginal",
        "sizeLabel",
        "unit",
        "normalizedKey",
        "type",
        "label",
        "appliesTo",
        "raw",
        "canonical",
    )

/**
 * kotlinx.serialization accepts `"2"` for a number and `"true"` for a boolean; zod doesn't. Walks
 * the raw JSON and returns the first value of the wrong JSON type as `path: message`, or null.
 */
fun strictTypeProblem(
    element: kotlinx.serialization.json.JsonElement,
    path: String = "",
): String? {
    fun at(key: String) = if (path.isEmpty()) key else "$path.$key"
    when (element) {
        is kotlinx.serialization.json.JsonObject ->
            for ((key, value) in element) {
                val where = at(key)
                if (value is JsonPrimitive && value !is kotlinx.serialization.json.JsonNull) {
                    val isBool = !value.isString && (value.content == "true" || value.content == "false")
                    val isNumber = !value.isString && !isBool
                    when (key) {
                        in NUMBER_KEYS -> if (!isNumber) return "$where: Invalid input: expected number"
                        in BOOLEAN_KEYS -> if (!isBool) return "$where: Invalid input: expected boolean"
                        in TEXT_KEYS -> if (!value.isString) return "$where: Invalid input: expected string"
                    }
                } else {
                    strictTypeProblem(value, where)?.let { return it }
                }
            }
        is kotlinx.serialization.json.JsonArray ->
            element.forEachIndexed { i, value ->
                if (value is JsonPrimitive && path.endsWith("categories") && !value.isString) {
                    return "$path.$i: Invalid input: expected string"
                }
                strictTypeProblem(value, if (path.isEmpty()) "$i" else "$path.$i")?.let { return it }
            }
        else -> Unit
    }
    return null
}
