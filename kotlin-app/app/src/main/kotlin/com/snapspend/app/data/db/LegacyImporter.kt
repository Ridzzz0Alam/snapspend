package com.snapspend.app.data.db

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.snapspend.app.data.inTx
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.receipt.normalizedKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

private val legacyTables =
    listOf(
        "receipts",
        "items",
        "adjustments",
        "store_aliases",
        "categories",
        "sync_state",
        "photo_uploads",
        "balance_entries",
    )

private class ImportMismatchException(
    val detail: String,
) : Exception(detail)

private class LegacyData(
    val receipts: List<ReceiptEntity>,
    val items: List<ItemEntity>,
    val adjustments: List<AdjustmentEntity>,
    val storeAliases: List<StoreAliasEntity>,
    val categories: List<CategoryEntity>,
    val syncStates: List<SyncStateEntity>,
    val photoUploads: List<PhotoUploadEntity>,
    val balanceEntries: List<BalanceEntryEntity>,
    val counts: Map<String, Int>,
)

private fun Cursor.textOrNull(
    columns: Map<String, Int>,
    name: String,
): String? {
    val index = columns[name] ?: return null
    return if (isNull(index)) null else getString(index)
}

private fun Cursor.longOrNull(
    columns: Map<String, Int>,
    name: String,
): Long? {
    val index = columns[name] ?: return null
    return if (isNull(index)) null else getLong(index)
}

private fun Cursor.doubleOr(
    columns: Map<String, Int>,
    name: String,
    default: Double,
): Double {
    val index = columns[name] ?: return default
    return if (isNull(index)) default else getDouble(index)
}

private fun Cursor.boolOrNull(
    columns: Map<String, Int>,
    name: String,
): Boolean? {
    val index = columns[name] ?: return null
    return if (isNull(index)) null else getInt(index) != 0
}

private fun tableExists(
    db: SQLiteDatabase,
    table: String,
): Boolean =
    db
        .rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(table),
        ).use { it.moveToFirst() }

private fun readLegacyData(
    db: SQLiteDatabase,
    filesDir: File,
): LegacyData {
    fun query(
        table: String,
        map: (Cursor, Map<String, Int>) -> Unit,
    ): Int {
        if (!tableExists(db, table)) return 0
        var n = 0
        db.rawQuery("SELECT * FROM `$table`", null).use { cursor ->
            val columns = cursor.columnNames.withIndex().associate { (i, name) -> name to i }
            while (cursor.moveToNext()) {
                map(cursor, columns)
                n++
            }
        }
        return n
    }

    val receipts = mutableListOf<ReceiptEntity>()
    val receiptCount =
        query("receipts") { c, cols ->
            val imagePaths =
                c.textOrNull(cols, "image_paths")?.let { rewriteImagePaths(it, filesDir) }
            receipts.add(
                ReceiptEntity(
                    id = c.textOrNull(cols, "id") ?: "",
                    kind = c.textOrNull(cols, "kind") ?: "manual",
                    store = c.textOrNull(cols, "store") ?: "",
                    date = c.textOrNull(cols, "date") ?: "",
                    time = c.textOrNull(cols, "time"),
                    printedTotal = c.longOrNull(cols, "printed_total") ?: 0L,
                    computedTotal = c.longOrNull(cols, "computed_total") ?: 0L,
                    cardLast4 = c.textOrNull(cols, "card_last4"),
                    paymentMethod = c.textOrNull(cols, "payment_method"),
                    imagePaths = imagePaths,
                    photos = c.textOrNull(cols, "photos"),
                    walletKey = c.textOrNull(cols, "wallet_key"),
                    walletDescriptor = c.textOrNull(cols, "wallet_descriptor"),
                    walletNoReceipt = c.boolOrNull(cols, "wallet_no_receipt"),
                    rawGeminiJson = c.textOrNull(cols, "raw_gemini_json"),
                    note = c.textOrNull(cols, "note"),
                    category = c.textOrNull(cols, "category"),
                    transferFee = c.longOrNull(cols, "transfer_fee"),
                    receivedAmount = c.longOrNull(cols, "received_amount"),
                    receivedCurrency = c.textOrNull(cols, "received_currency"),
                    validFrom = c.textOrNull(cols, "valid_from"),
                    validUntil = c.textOrNull(cols, "valid_until"),
                    currency = c.textOrNull(cols, "currency") ?: "HUF",
                    createdAt = c.longOrNull(cols, "created_at") ?: 0L,
                    updatedAt = c.longOrNull(cols, "updated_at") ?: 0L,
                    deletedAt = c.longOrNull(cols, "deleted_at"),
                ),
            )
        }

    val items = mutableListOf<ItemEntity>()
    val itemCount =
        query("items") { c, cols ->
            val nameEn = c.textOrNull(cols, "name_en") ?: ""
            val sizeLabel = c.textOrNull(cols, "size_label")
            items.add(
                ItemEntity(
                    id = c.textOrNull(cols, "id") ?: "",
                    receiptId = c.textOrNull(cols, "receipt_id") ?: "",
                    position = (c.longOrNull(cols, "position") ?: 0L).toInt(),
                    nameEn = nameEn,
                    nameOriginal = c.textOrNull(cols, "name_original"),
                    sizeLabel = sizeLabel,
                    quantity = c.doubleOr(cols, "quantity", 0.0),
                    unit = c.textOrNull(cols, "unit") ?: "pcs",
                    unitPrice = c.longOrNull(cols, "unit_price"),
                    lineTotal = c.longOrNull(cols, "line_total") ?: 0L,
                    category = c.textOrNull(cols, "category") ?: FALLBACK_CATEGORY,
                    normalizedKey = c.textOrNull(cols, "normalized_key") ?: normalizedKey(nameEn, sizeLabel),
                ),
            )
        }

    val adjustments = mutableListOf<AdjustmentEntity>()
    val adjustmentCount =
        query("adjustments") { c, cols ->
            adjustments.add(
                AdjustmentEntity(
                    id = c.textOrNull(cols, "id") ?: "",
                    receiptId = c.textOrNull(cols, "receipt_id") ?: "",
                    type = c.textOrNull(cols, "type") ?: "discount",
                    label = c.textOrNull(cols, "label") ?: "",
                    amount = c.longOrNull(cols, "amount") ?: 0L,
                    appliesTo = c.textOrNull(cols, "applies_to"),
                ),
            )
        }

    val storeAliases = mutableListOf<StoreAliasEntity>()
    val aliasCount =
        query("store_aliases") { c, cols ->
            storeAliases.add(
                StoreAliasEntity(
                    raw = c.textOrNull(cols, "raw") ?: "",
                    canonical = c.textOrNull(cols, "canonical") ?: "",
                ),
            )
        }

    val categories = mutableListOf<CategoryEntity>()
    val categoryCount =
        query("categories") { c, cols ->
            categories.add(
                CategoryEntity(
                    name = c.textOrNull(cols, "name") ?: "",
                    position = (c.longOrNull(cols, "position") ?: 0L).toInt(),
                ),
            )
        }

    val syncStates = mutableListOf<SyncStateEntity>()
    val syncStateCount =
        query("sync_state") { c, cols ->
            syncStates.add(
                SyncStateEntity(
                    key = c.textOrNull(cols, "key") ?: "",
                    value = c.textOrNull(cols, "value") ?: "",
                ),
            )
        }

    val photoUploads = mutableListOf<PhotoUploadEntity>()
    val photoUploadCount =
        query("photo_uploads") { c, cols ->
            photoUploads.add(
                PhotoUploadEntity(
                    key = c.textOrNull(cols, "key") ?: "",
                    at = c.longOrNull(cols, "at") ?: 0L,
                ),
            )
        }

    val balanceEntries = mutableListOf<BalanceEntryEntity>()
    val balanceCount =
        query("balance_entries") { c, cols ->
            balanceEntries.add(
                BalanceEntryEntity(
                    id = c.textOrNull(cols, "id") ?: "",
                    kind = c.textOrNull(cols, "kind") ?: "set",
                    amount = c.longOrNull(cols, "amount") ?: 0L,
                    note = c.textOrNull(cols, "note"),
                    at = c.longOrNull(cols, "at") ?: 0L,
                    createdAt = c.longOrNull(cols, "created_at") ?: 0L,
                    updatedAt = c.longOrNull(cols, "updated_at") ?: 0L,
                    deletedAt = c.longOrNull(cols, "deleted_at"),
                ),
            )
        }

    val counts =
        mapOf(
            "receipts" to receiptCount,
            "items" to itemCount,
            "adjustments" to adjustmentCount,
            "store_aliases" to aliasCount,
            "categories" to categoryCount,
            "sync_state" to syncStateCount,
            "photo_uploads" to photoUploadCount,
            "balance_entries" to balanceCount,
        )
    return LegacyData(
        receipts = receipts,
        items = items,
        adjustments = adjustments,
        storeAliases = storeAliases,
        categories = categories,
        syncStates = syncStates,
        photoUploads = photoUploads,
        balanceEntries = balanceEntries,
        counts = counts,
    )
}

private fun clearAllTables(db: SnapSpendDatabase) {
    db.adjustmentDao().deleteAll()
    db.itemDao().deleteAll()
    db.receiptDao().deleteAll()
    db.storeAliasDao().deleteAll()
    db.categoryDao().deleteAll()
    db.syncStateDao().deleteAll()
    db.photoUploadDao().deleteAll()
    db.balanceEntryDao().deleteAll()
}

private fun actualCounts(db: SnapSpendDatabase): Map<String, Int> =
    mapOf(
        "receipts" to db.receiptDao().totalCount(),
        "items" to db.itemDao().count(),
        "adjustments" to db.adjustmentDao().count(),
        "store_aliases" to db.storeAliasDao().count(),
        "categories" to db.categoryDao().count(),
        "sync_state" to db.syncStateDao().count(),
        "photo_uploads" to db.photoUploadDao().count(),
        "balance_entries" to db.balanceEntryDao().count(),
    )

/**
 * Copies the old expo-sqlite database once into the new Room file, in one transaction, and
 * verifies every table's row count. On any failure nothing changes and the old file is kept.
 */
fun importLegacyIfNeeded(
    context: Context,
    db: SnapSpendDatabase,
): LegacyImportResult {
    val oldFile = File(context.filesDir, "SQLite/snapspend.db")
    val marker = File(oldFile.parentFile, "${oldFile.name}.imported")
    if (!oldFile.exists() || marker.exists()) return LegacyImportResult.NotNeeded

    val data =
        try {
            SQLiteDatabase
                .openDatabase(oldFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                .use { old -> readLegacyData(old, context.filesDir) }
        } catch (e: Exception) {
            return LegacyImportResult.Failed("${e.javaClass.simpleName}: ${e.message}")
        }

    try {
        db.inTx {
            clearAllTables(db)
            if (data.receipts.isNotEmpty()) db.receiptDao().insertAll(data.receipts)
            if (data.items.isNotEmpty()) db.itemDao().insertAll(data.items)
            if (data.adjustments.isNotEmpty()) db.adjustmentDao().insertAll(data.adjustments)
            data.storeAliases.forEach { db.storeAliasDao().upsert(it) }
            if (data.categories.isNotEmpty()) db.categoryDao().insertAll(data.categories)
            data.syncStates.forEach { db.syncStateDao().upsert(it) }
            data.photoUploads.forEach { db.photoUploadDao().insertIgnore(it) }
            data.balanceEntries.forEach { db.balanceEntryDao().insert(it) }
            val actual = actualCounts(db)
            val mismatch =
                legacyTables.firstOrNull { table -> actual[table] != data.counts[table] }
            if (mismatch != null) {
                throw ImportMismatchException(
                    "Row count mismatch in $mismatch: expected ${data.counts[mismatch]}, " +
                        "got ${actual[mismatch]}.",
                )
            }
        }
    } catch (e: ImportMismatchException) {
        return LegacyImportResult.Failed(e.detail)
    } catch (e: Exception) {
        return LegacyImportResult.Failed("${e.javaClass.simpleName}: ${e.message}")
    }

    try {
        marker.writeText("")
    } catch (_: Exception) {
        // The data is already committed; the marker only prevents a second copy next start.
    }
    return LegacyImportResult.Imported(data.counts)
}

private fun rewriteImagePath(
    path: String,
    filesDir: File,
): String {
    // expo stored `file:///data/user/0/<pkg>/files/...`. On some Android versions that path is a
    // link to /data/data, so a canonical-path-only check would rewrite every path of the same
    // app. A path under either spelling of our own files dir is kept as it is.
    val base = "file://" + filesDir.absolutePath
    val canonical = "file://" + runCatching { filesDir.canonicalPath }.getOrDefault(filesDir.absolutePath)
    for (root in listOf(base, canonical)) {
        if (path == root || path.startsWith("$root/")) return path
    }
    if (!path.startsWith("file://")) return path
    val marker = "/files/"
    val index = path.indexOf(marker)
    if (index < 0) return path
    val suffix = path.substring(index + "/files".length)
    return base + suffix
}

private val legacyJson = Json { ignoreUnknownKeys = true }

internal fun rewriteImagePaths(
    raw: String,
    filesDir: File,
): String {
    val element =
        try {
            legacyJson.parseToJsonElement(raw)
        } catch (_: Exception) {
            return raw
        }
    val array = element as? JsonArray ?: return raw
    val paths = mutableListOf<String>()
    for (entry in array) {
        val primitive = entry as? JsonPrimitive ?: return raw
        if (!primitive.isString) return raw
        paths.add(primitive.content)
    }
    val rewritten = paths.map { rewriteImagePath(it, filesDir) }
    if (rewritten == paths) return raw
    return JsonArray(rewritten.map { JsonPrimitive(it) }).toString()
}
