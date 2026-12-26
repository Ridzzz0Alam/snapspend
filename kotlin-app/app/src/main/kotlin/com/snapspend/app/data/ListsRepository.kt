package com.snapspend.app.data

import com.snapspend.app.data.db.CategoryEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.StoreAliasEntity
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.NON_SHOP_CATEGORIES
import com.snapspend.core.items.cleanName
import com.snapspend.core.receipt.StoreAlias

private const val DEFAULT_STAMP = Long.MIN_VALUE

fun listCategories(db: SnapSpendDatabase): List<String> = db.categoryDao().names()

/**
 * Rewrites the whole list in this order and records the change for sync (D83).
 * `stamp == null` leaves the time alone; the default uses now.
 */
fun writeOrder(
    db: SnapSpendDatabase,
    names: List<String>,
    stamp: Long? = DEFAULT_STAMP,
) {
    if (stamp != null) {
        touchList(db, "categories", if (stamp == DEFAULT_STAMP) null else stamp)
    }
    db.categoryDao().deleteAll()
    if (names.isNotEmpty()) {
        db.categoryDao().insertAll(
            names.mapIndexed { position, name -> CategoryEntity(name, position) },
        )
    }
}

private fun receiptsUsing(
    db: SnapSpendDatabase,
    name: String,
): List<String> =
    (db.itemDao().receiptIdsUsingCategory(name) + db.receiptDao().receiptIdsByCategory(name))
        .distinct()

private fun reassign(
    db: SnapSpendDatabase,
    from: String,
    to: String,
    now: Long,
): Int {
    val ids = receiptsUsing(db, from)
    if (ids.isEmpty()) return 0
    db.itemDao().reassignCategory(from, to)
    db.receiptDao().reassignReceiptCategory(from, to)
    return ids.chunked(MAX_SQL_IDS).sumOf { part ->
        db.receiptDao().bumpUpdatedAt(part, now)
        db.receiptDao().liveCountByIds(part)
    }
}

fun categoryUsage(
    db: SnapSpendDatabase,
    name: String,
): Pair<Int, Int> {
    val items = db.itemDao().liveCountUsingCategory(name)
    val receipts = db.receiptDao().liveReceiptCountUsingCategory(name)
    return receipts to items
}

fun addCategory(
    db: SnapSpendDatabase,
    name: String,
): String {
    val cleaned = cleanName(name)
    db.inTx {
        val list = listCategories(db)
        val at = list.lastIndexOf(FALLBACK_CATEGORY)
        val next =
            if (at == -1) {
                list + cleaned
            } else {
                list.take(at) + cleaned + list.drop(at)
            }
        writeOrder(db, next)
    }
    return cleaned
}

fun renameCategory(
    db: SnapSpendDatabase,
    from: String,
    to: String,
    now: () -> Long = { System.currentTimeMillis() },
): Int {
    if (from == FALLBACK_CATEGORY) {
        throw IllegalArgumentException("\"$FALLBACK_CATEGORY\" can't be renamed")
    }
    val cleaned = cleanName(to)
    return db.inTx {
        val list = listCategories(db)
        if (from !in list) return@inTx 0
        writeOrder(db, list.map { if (it == from) cleaned else it })
        if (cleaned == from) 0 else reassign(db, from, cleaned, now())
    }
}

fun deleteCategory(
    db: SnapSpendDatabase,
    name: String,
    now: () -> Long = { System.currentTimeMillis() },
): Int {
    if (name == FALLBACK_CATEGORY) {
        throw IllegalArgumentException("\"$FALLBACK_CATEGORY\" can't be deleted")
    }
    return db.inTx {
        val list = listCategories(db)
        if (name !in list) return@inTx 0
        val rest = list.filter { it != name }
        val next = if (rest.contains(FALLBACK_CATEGORY)) rest else rest + FALLBACK_CATEGORY
        writeOrder(db, next)
        reassign(db, name, FALLBACK_CATEGORY, now())
    }
}

fun moveCategory(
    db: SnapSpendDatabase,
    name: String,
    delta: Int,
): Boolean =
    db.inTx {
        val list = listCategories(db).toMutableList()
        val i = list.indexOf(name)
        val j = i + delta
        if (i == -1 || j < 0 || j >= list.size) {
            false
        } else {
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
            writeOrder(db, list)
            true
        }
    }

fun addMissingCategories(
    db: SnapSpendDatabase,
    names: List<String>,
    stamp: Long? = DEFAULT_STAMP,
): Int {
    val list = listCategories(db)
    val known = list.map { it.lowercase() }.toMutableSet()
    val extra = mutableListOf<String>()
    for (raw in names) {
        val n = cleanName(raw)
        if (n.isNotEmpty() && !known.contains(n.lowercase())) {
            known.add(n.lowercase())
            extra.add(n)
        }
    }
    if (extra.isEmpty()) return 0
    val at = list.lastIndexOf(FALLBACK_CATEGORY)
    val next =
        if (at == -1) {
            list + extra
        } else {
            list.take(at) + extra + list.drop(at)
        }
    writeOrder(db, next, stamp)
    return extra.size
}

fun addNewDefaultCategories(db: SnapSpendDatabase): Int =
    db.inTx {
        if (getSyncNumber(db, SyncStateKey.NON_SHOP_CATEGORIES_ADDED) == 1L) {
            return@inTx 0
        }
        val added = addMissingCategories(db, NON_SHOP_CATEGORIES)
        setSyncNumber(db, SyncStateKey.NON_SHOP_CATEGORIES_ADDED, 1)
        added
    }

fun listStoreAliases(db: SnapSpendDatabase): List<StoreAlias> = db.storeAliasDao().allOrdered().map { StoreAlias(it.raw, it.canonical) }

fun saveStoreAlias(
    db: SnapSpendDatabase,
    alias: StoreAlias,
    previousRaw: String? = null,
): StoreAlias {
    val row = StoreAlias(cleanName(alias.raw), cleanName(alias.canonical))
    db.inTx {
        if (previousRaw != null) db.storeAliasDao().delete(previousRaw)
        db.storeAliasDao().upsert(StoreAliasEntity(row.raw, row.canonical))
        touchList(db, "aliases")
    }
    return row
}

fun deleteStoreAlias(
    db: SnapSpendDatabase,
    raw: String,
) {
    db.inTx {
        db.storeAliasDao().delete(raw)
        touchList(db, "aliases")
    }
}

private fun receiptsWithStore(
    db: SnapSpendDatabase,
    raw: String,
): List<String> {
    val key = cleanName(raw).lowercase()
    return db
        .receiptDao()
        .allLive()
        .filter { cleanName(it.store).lowercase() == key }
        .map { it.id }
}

fun countReceiptsWithStore(
    db: SnapSpendDatabase,
    raw: String,
): Int = receiptsWithStore(db, raw).size

fun applyAliasToReceipts(
    db: SnapSpendDatabase,
    alias: StoreAlias,
    now: () -> Long = { System.currentTimeMillis() },
): Int =
    db.inTx {
        val ids = receiptsWithStore(db, alias.raw)
        val at = now()
        ids.chunked(MAX_SQL_IDS).forEach { db.receiptDao().updateStoreForIds(it, cleanName(alias.canonical), at) }
        ids.size
    }
