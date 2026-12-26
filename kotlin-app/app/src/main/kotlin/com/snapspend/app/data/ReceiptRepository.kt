package com.snapspend.app.data

import com.snapspend.app.data.db.AdjustmentEntity
import com.snapspend.app.data.db.ItemEntity
import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.matchesSearch
import com.snapspend.core.model.Adjustment
import com.snapspend.core.model.LineItem
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.receipt.normalizedKey
import com.snapspend.core.sync.mergePhotosColumns
import com.snapspend.core.sync.photoNamesFromPaths
import com.snapspend.core.sync.photosColumn
import com.snapspend.core.text.JS_SPACES
import com.snapspend.core.text.jsTrim
import com.snapspend.core.totals.computedTotal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

enum class TransferFilter {
    EXCLUDE,
    ONLY,
    INCLUDE,
}

enum class CurrencyFilter {
    HUF,
    ALL,
}

data class DuplicateProbe(
    val store: String,
    val date: String,
    val printedTotal: Long,
    val currency: Currency = Currency.HUF,
)

enum class ItemSortKey {
    DATE,
    AMOUNT,
    NAME,
    STORE,
    CATEGORY,
}

data class ItemFilters(
    val from: String? = null,
    val to: String? = null,
    val stores: List<String>? = null,
    val categories: List<String>? = null,
    val search: String? = null,
    val normalizedKey: String? = null,
)

data class ItemSort(
    val by: ItemSortKey = ItemSortKey.DATE,
    val dir: String? = null,
)

data class ItemListRow(
    val id: String,
    val receiptId: String,
    val position: Int,
    val nameEn: String,
    val nameOriginal: String?,
    val sizeLabel: String?,
    val quantity: Double,
    val unit: String,
    val unitPrice: Long?,
    val lineTotal: Long,
    val category: String,
    val normalizedKey: String,
    val date: String,
    val time: String?,
    val store: String,
)

data class ReceiptImagePaths(
    val id: String,
    val imagePaths: String,
)

fun bumpedUpdatedAt(
    now: Long,
    currentUpdatedAt: Long,
): Long = maxOf(now, currentUpdatedAt + 1)

private fun itemRows(
    receiptId: String,
    input: List<ItemInput>,
    newId: () -> String,
): List<ItemEntity> =
    input.mapIndexed { position, it ->
        ItemEntity(
            id = newId(),
            receiptId = receiptId,
            position = position,
            nameEn = it.nameEn,
            nameOriginal = it.nameOriginal,
            sizeLabel = it.sizeLabel,
            quantity = it.quantity,
            unit = it.unit.wire(),
            unitPrice = it.unitPrice,
            lineTotal = it.lineTotal,
            category = it.category?.takeIf { c -> c.isNotEmpty() } ?: FALLBACK_CATEGORY,
            normalizedKey = normalizedKey(it.nameEn, it.sizeLabel),
        )
    }

private fun adjustmentRows(
    receiptId: String,
    input: List<Adjustment>,
    newId: () -> String,
): List<AdjustmentEntity> =
    input.map { a ->
        AdjustmentEntity(
            id = newId(),
            receiptId = receiptId,
            type = a.type.wire(),
            label = a.label,
            amount = a.amount,
            appliesTo = a.appliesTo,
        )
    }

private fun computedInputTotal(input: ReceiptInput): Long =
    computedTotal(
        input.items.map { it ->
            LineItem(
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
        input.adjustments,
    )

private fun receiptFields(input: ReceiptInput): ReceiptEntity =
    ReceiptEntity(
        id = "",
        kind = input.kind.wire(),
        store = input.store,
        date = input.date,
        time = input.time,
        printedTotal = input.printedTotal,
        computedTotal = computedInputTotal(input),
        cardLast4 = input.cardLast4,
        paymentMethod = input.paymentMethod,
        imagePaths =
            input.imagePaths?.let { paths ->
                JsonArray(paths.map { JsonPrimitive(it) }).toString()
            },
        photos = photosColumn(photoNamesFromPaths(input.imagePaths ?: emptyList())),
        walletKey = null,
        walletDescriptor = null,
        walletNoReceipt = null,
        rawGeminiJson = input.rawGeminiJson,
        note = input.note,
        category = input.category,
        transferFee = input.transferFee,
        receivedAmount = input.receivedAmount,
        receivedCurrency = input.receivedCurrency,
        validFrom = input.validFrom,
        validUntil = input.validUntil,
        currency = currencyOf(input.currency).name,
        createdAt = 0,
        updatedAt = 0,
        deletedAt = null,
    )

private fun insertChildren(
    db: SnapSpendDatabase,
    receiptId: String,
    input: ReceiptInput,
    newId: () -> String,
) {
    val itemValues = itemRows(receiptId, input.items, newId)
    if (itemValues.isNotEmpty()) db.itemDao().insertAll(itemValues)
    val adjValues = adjustmentRows(receiptId, input.adjustments, newId)
    if (adjValues.isNotEmpty()) db.adjustmentDao().insertAll(adjValues)
}

internal fun createReceiptWithItemsInTx(
    db: SnapSpendDatabase,
    input: ReceiptInput,
    deps: RepoDeps = RepoDeps(),
): String {
    val id = deps.receiptId ?: deps.newId()
    val ts = deps.now()
    val row =
        receiptFields(input).copy(
            id = id,
            createdAt = ts,
            updatedAt = ts,
        )
    db.receiptDao().insert(row)
    insertChildren(db, id, input, deps.newId)
    return id
}

fun createReceiptWithItems(
    db: SnapSpendDatabase,
    input: ReceiptInput,
    deps: RepoDeps = RepoDeps(),
): String {
    var id = ""
    db.inTx {
        id = createReceiptWithItemsInTx(db, input, deps)
    }
    return id
}

fun updateReceipt(
    db: SnapSpendDatabase,
    id: String,
    input: ReceiptInput,
    deps: RepoDeps = RepoDeps(),
): Boolean =
    db.inTx {
        val existing = db.receiptDao().getLive(id)
        if (existing == null) {
            false
        } else {
            val fields = receiptFields(input)
            val updated =
                existing.copy(
                    kind = fields.kind,
                    store = fields.store,
                    date = fields.date,
                    time = fields.time,
                    printedTotal = fields.printedTotal,
                    computedTotal = fields.computedTotal,
                    cardLast4 = fields.cardLast4,
                    paymentMethod = fields.paymentMethod,
                    imagePaths = fields.imagePaths,
                    photos = mergePhotosColumns(existing.photos, fields.photos),
                    rawGeminiJson = fields.rawGeminiJson,
                    note = fields.note,
                    category = fields.category,
                    transferFee = fields.transferFee,
                    receivedAmount = fields.receivedAmount,
                    receivedCurrency = fields.receivedCurrency,
                    validFrom = fields.validFrom,
                    validUntil = fields.validUntil,
                    currency = fields.currency,
                    updatedAt = bumpedUpdatedAt(deps.now(), existing.updatedAt),
                )
            db.receiptDao().update(updated)
            db.itemDao().deleteByReceiptId(id)
            db.adjustmentDao().deleteByReceiptId(id)
            insertChildren(db, id, input, deps.newId)
            true
        }
    }

internal fun deleteReceiptInTx(
    db: SnapSpendDatabase,
    id: String,
    now: Long,
): Boolean {
    val existing = db.receiptDao().getLive(id) ?: return false
    db.receiptDao().update(
        existing.copy(
            deletedAt = now,
            updatedAt = bumpedUpdatedAt(now, existing.updatedAt),
        ),
    )
    return true
}

fun deleteReceipt(
    db: SnapSpendDatabase,
    id: String,
    now: () -> Long = { System.currentTimeMillis() },
): Boolean {
    var deleted = false
    db.inTx {
        deleted = deleteReceiptInTx(db, id, now())
    }
    return deleted
}

private fun transferName(filter: TransferFilter): String =
    when (filter) {
        TransferFilter.EXCLUDE -> "exclude"
        TransferFilter.ONLY -> "only"
        TransferFilter.INCLUDE -> "include"
    }

fun listByDateRange(
    db: SnapSpendDatabase,
    from: String,
    to: String,
    transfers: TransferFilter = TransferFilter.EXCLUDE,
    currencies: CurrencyFilter = CurrencyFilter.HUF,
): List<StoredReceipt> {
    val transferArg = transferName(transfers)
    val hufOnly = if (currencies == CurrencyFilter.HUF) 1 else 0
    val rows = db.receiptDao().listByDateRange(from, to, transferArg, hufOnly)
    if (rows.isEmpty()) return emptyList()
    val itemsByReceipt =
        db.itemDao().forRange(from, to, transferArg, hufOnly).groupBy { it.receiptId }
    val adjustmentsByReceipt =
        db.adjustmentDao().forRange(from, to, transferArg, hufOnly).groupBy { it.receiptId }
    return rows.map { row ->
        StoredReceipt(
            receipt = row,
            items = itemsByReceipt[row.id] ?: emptyList(),
            adjustments = adjustmentsByReceipt[row.id] ?: emptyList(),
        )
    }
}

fun findDuplicates(
    db: SnapSpendDatabase,
    probe: DuplicateProbe,
    excludeId: String? = null,
): List<ReceiptEntity> {
    val store =
        probe.store
            .jsTrim()
            .replace(JS_SPACES, " ")
            .lowercase()
    return db.receiptDao().findDuplicates(store, probe.date, probe.printedTotal, probe.currency.name, excludeId)
}

private const val ITEM_SELECT =
    "SELECT items.id AS id, items.receipt_id AS receipt_id, items.position AS position, " +
        "items.name_en AS name_en, items.name_original AS name_original, " +
        "items.size_label AS size_label, items.quantity AS quantity, items.unit AS unit, " +
        "items.unit_price AS unit_price, items.line_total AS line_total, " +
        "items.category AS category, items.normalized_key AS normalized_key, " +
        "receipts.date AS r_date, receipts.time AS r_time, receipts.store AS r_store " +
        "FROM items INNER JOIN receipts ON items.receipt_id = receipts.id "

private fun itemArgs(filters: ItemFilters): Pair<String, MutableList<Any>> {
    val where = mutableListOf("receipts.deleted_at IS NULL", "receipts.currency = 'HUF'")
    val args = mutableListOf<Any>()
    if (!filters.from.isNullOrEmpty()) {
        where.add("receipts.date >= ?")
        args.add(filters.from)
    }
    if (!filters.to.isNullOrEmpty()) {
        where.add("receipts.date <= ?")
        args.add(filters.to)
    }
    if (!filters.stores.isNullOrEmpty()) {
        where.add("receipts.store IN (${filters.stores.joinToString(",") { "?" }})")
        args.addAll(filters.stores)
    }
    if (!filters.categories.isNullOrEmpty()) {
        where.add("items.category IN (${filters.categories.joinToString(",") { "?" }})")
        args.addAll(filters.categories)
    }
    if (!filters.normalizedKey.isNullOrEmpty()) {
        where.add("items.normalized_key = ?")
        args.add(filters.normalizedKey)
    }
    return where.joinToString(" AND ") to args
}

fun listItems(
    db: SnapSpendDatabase,
    filters: ItemFilters = ItemFilters(),
    sort: ItemSort = ItemSort(),
): List<ItemListRow> {
    val (where, args) = itemArgs(filters)
    val dir = sort.dir ?: if (sort.by == ItemSortKey.DATE || sort.by == ItemSortKey.AMOUNT) "desc" else "asc"
    val order = if (dir == "asc") "ASC" else "DESC"
    val primary =
        when (sort.by) {
            ItemSortKey.DATE -> emptyList()
            ItemSortKey.AMOUNT -> listOf("items.line_total $order")
            ItemSortKey.NAME -> listOf("items.name_en COLLATE NOCASE $order")
            ItemSortKey.STORE -> listOf("receipts.store COLLATE NOCASE $order")
            ItemSortKey.CATEGORY -> listOf("items.category $order")
        }
    val dateOrder = if (sort.by == ItemSortKey.DATE) order else "DESC"
    val tieBreak =
        listOf(
            "receipts.date $dateOrder",
            "receipts.time $dateOrder",
            "receipts.created_at $dateOrder",
            "items.position ASC",
        )
    val sql = ITEM_SELECT + "WHERE $where ORDER BY " + (primary + tieBreak).joinToString(", ")
    val cursor = db.openHelper.readableDatabase.query(sql, args.toTypedArray())
    val rows = mutableListOf<ItemListRow>()
    cursor.use {
        val idIdx = it.getColumnIndex("id")
        val receiptIdx = it.getColumnIndex("receipt_id")
        val positionIdx = it.getColumnIndex("position")
        val nameEnIdx = it.getColumnIndex("name_en")
        val nameOriginalIdx = it.getColumnIndex("name_original")
        val sizeLabelIdx = it.getColumnIndex("size_label")
        val quantityIdx = it.getColumnIndex("quantity")
        val unitIdx = it.getColumnIndex("unit")
        val unitPriceIdx = it.getColumnIndex("unit_price")
        val lineTotalIdx = it.getColumnIndex("line_total")
        val categoryIdx = it.getColumnIndex("category")
        val normalizedIdx = it.getColumnIndex("normalized_key")
        val dateIdx = it.getColumnIndex("r_date")
        val timeIdx = it.getColumnIndex("r_time")
        val storeIdx = it.getColumnIndex("r_store")
        while (it.moveToNext()) {
            rows.add(
                ItemListRow(
                    id = it.getString(idIdx),
                    receiptId = it.getString(receiptIdx),
                    position = it.getInt(positionIdx),
                    nameEn = it.getString(nameEnIdx),
                    nameOriginal = if (it.isNull(nameOriginalIdx)) null else it.getString(nameOriginalIdx),
                    sizeLabel = if (it.isNull(sizeLabelIdx)) null else it.getString(sizeLabelIdx),
                    quantity = it.getDouble(quantityIdx),
                    unit = it.getString(unitIdx),
                    unitPrice = if (it.isNull(unitPriceIdx)) null else it.getLong(unitPriceIdx),
                    lineTotal = it.getLong(lineTotalIdx),
                    category = it.getString(categoryIdx),
                    normalizedKey = it.getString(normalizedIdx),
                    date = it.getString(dateIdx),
                    time = if (it.isNull(timeIdx)) null else it.getString(timeIdx),
                    store = it.getString(storeIdx),
                ),
            )
        }
    }
    val search = filters.search?.jsTrim()
    return if (!search.isNullOrEmpty()) {
        rows.filter { matchesSearch(listOf(it.nameEn, it.nameOriginal), search) }
    } else {
        rows
    }
}

fun listStores(db: SnapSpendDatabase): List<String> = db.receiptDao().listStores()

fun getReceipt(
    db: SnapSpendDatabase,
    id: String,
): StoredReceipt? {
    val row = db.receiptDao().getLive(id) ?: return null
    return StoredReceipt(
        receipt = row,
        items = db.itemDao().byReceiptId(id),
        adjustments = db.adjustmentDao().byReceiptId(id),
    )
}

fun listRecent(
    db: SnapSpendDatabase,
    limit: Int,
): List<ReceiptEntity> = db.receiptDao().listRecent(limit)

fun listReceiptsWithImagesBefore(
    db: SnapSpendDatabase,
    cutoff: String,
): List<ReceiptImagePaths> =
    db.receiptDao().withImagesBefore(cutoff).mapNotNull { row ->
        row.imagePaths?.let { ReceiptImagePaths(row.id, it) }
    }

fun clearImagePaths(
    db: SnapSpendDatabase,
    ids: List<String>,
) {
    if (ids.isEmpty()) return
    db.inTx { ids.chunked(MAX_SQL_IDS).forEach { db.receiptDao().clearImagePaths(it) } }
}
