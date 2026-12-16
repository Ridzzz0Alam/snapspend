package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.SyncStateEntity
import com.snapspend.core.text.jsTrim

enum class SyncStateKey(
    val wire: String,
) {
    CURSOR("cursor"),
    PUSH_MARK("push_mark"),
    CATEGORIES_UPDATED_AT("categories_updated_at"),
    ALIASES_UPDATED_AT("aliases_updated_at"),
    NON_SHOP_CATEGORIES_ADDED("non_shop_categories_added"),
}

fun getSyncNumber(
    db: SnapSpendDatabase,
    key: SyncStateKey,
): Long {
    val value = db.syncStateDao().get(key.wire) ?: return 0L
    val number = value.jsTrim().toDoubleOrNull() ?: return 0L
    return if (number.isFinite()) number.toLong() else 0L
}

fun setSyncNumber(
    db: SnapSpendDatabase,
    key: SyncStateKey,
    value: Long,
) {
    db.syncStateDao().upsert(SyncStateEntity(key.wire, value.toString()))
}

fun touchList(
    db: SnapSpendDatabase,
    list: String,
    at: Long? = null,
) {
    val key =
        if (list == "categories") {
            SyncStateKey.CATEGORIES_UPDATED_AT
        } else {
            SyncStateKey.ALIASES_UPDATED_AT
        }
    val value = at ?: maxOf(System.currentTimeMillis(), getSyncNumber(db, key) + 1)
    setSyncNumber(db, key, value)
}
