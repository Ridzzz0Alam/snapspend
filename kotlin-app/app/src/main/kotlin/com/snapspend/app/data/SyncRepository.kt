package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.StoreAliasEntity
import com.snapspend.core.backup.MergeOutcome
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.sync.AliasDoc
import com.snapspend.core.sync.AliasesSyncDoc
import com.snapspend.core.sync.BalanceSyncDoc
import com.snapspend.core.sync.CardSyncDoc
import com.snapspend.core.sync.CategoriesSyncDoc
import com.snapspend.core.sync.LIST_DOC_ID
import com.snapspend.core.sync.MAX_PUSH
import com.snapspend.core.sync.ReceiptSyncDoc
import com.snapspend.core.sync.SyncDoc
import com.snapspend.core.sync.SyncRequest
import com.snapspend.core.sync.SyncResponse

typealias SendSync = suspend (SyncRequest) -> SyncResponse

data class SyncResult(
    val pushed: Int,
    val applied: Int,
    val requests: Int,
    /** The server had more than fits in one run. */
    val more: Boolean = false,
)

private const val MAX_REQUESTS = 50

fun collectOutgoing(db: SnapSpendDatabase): List<SyncDoc> {
    val mark = getSyncNumber(db, SyncStateKey.PUSH_MARK)
    val changed = receiptDocs(db, if (mark > 0) mark else null)
    return buildList {
        changed.forEach { body ->
            add(
                ReceiptSyncDoc(
                    id = body.id,
                    updatedAt = body.updatedAt,
                    body = body.copy(imagePaths = null),
                ),
            )
        }
        add(
            CategoriesSyncDoc(
                id = LIST_DOC_ID,
                updatedAt = getSyncNumber(db, SyncStateKey.CATEGORIES_UPDATED_AT),
                // The server refuses the whole request for one without a name.
                body = listCategories(db).filter { it.isNotBlank() },
            ),
        )
        add(
            AliasesSyncDoc(
                id = LIST_DOC_ID,
                updatedAt = getSyncNumber(db, SyncStateKey.ALIASES_UPDATED_AT),
                body = listStoreAliases(db).map { AliasDoc(it.raw, it.canonical) },
            ),
        )
        balanceEntriesChangedSince(db, mark).forEach { body ->
            add(
                BalanceSyncDoc(
                    id = body.id,
                    updatedAt = body.updatedAt,
                    body = body.toDoc(),
                ),
            )
        }
        cardsChangedSince(db, mark).forEach { card ->
            add(CardSyncDoc(id = card.id, updatedAt = card.updatedAt, body = card.toDoc()))
        }
    }
}

private fun replaceAliases(
    db: SnapSpendDatabase,
    aliases: List<AliasDoc>,
) {
    db.storeAliasDao().deleteAll()
    aliases.forEach { db.storeAliasDao().insertIgnore(StoreAliasEntity(it.raw, it.canonical)) }
}

private fun listUsedCategories(db: SnapSpendDatabase): List<String> =
    (
        db.itemDao().allOrdered().map { it.category } +
            db.receiptDao().allOrderedForDocs().mapNotNull { it.category }
    ).filter { it.isNotEmpty() }
        .distinct()

fun applyIncoming(
    db: SnapSpendDatabase,
    docs: List<SyncDoc>,
): Int {
    if (docs.isEmpty()) return 0
    var applied = 0
    db.inTx {
        val usedCategories = mutableListOf<String>()
        for (doc in docs) {
            when (doc) {
                is ReceiptSyncDoc -> {
                    if (applyReceiptDoc(db, doc.body, keepLocalImages = true) != MergeOutcome.UNCHANGED) {
                        applied += 1
                        doc.body.category?.let { usedCategories.add(it) }
                        usedCategories.addAll(doc.body.items.map { it.category })
                    }
                }
                is CategoriesSyncDoc -> {
                    if (doc.updatedAt > getSyncNumber(db, SyncStateKey.CATEGORIES_UPDATED_AT)) {
                        val list =
                            if (doc.body.contains(FALLBACK_CATEGORY)) {
                                doc.body
                            } else {
                                doc.body + FALLBACK_CATEGORY
                            }
                        writeOrder(db, list, doc.updatedAt)
                        applied += 1
                    }
                }
                is BalanceSyncDoc -> {
                    if (applyBalanceEntry(db, doc.body.toEntity())) applied += 1
                }
                is CardSyncDoc -> {
                    if (applyCard(db, doc.body.toEntity())) applied += 1
                }
                is AliasesSyncDoc -> {
                    if (doc.updatedAt > getSyncNumber(db, SyncStateKey.ALIASES_UPDATED_AT)) {
                        replaceAliases(db, doc.body)
                        touchList(db, "aliases", doc.updatedAt)
                        applied += 1
                    }
                }
            }
        }
        addMissingCategories(db, usedCategories + listUsedCategories(db), stamp = null)
    }
    return applied
}

suspend fun runSync(
    db: SnapSpendDatabase,
    send: SendSync,
    now: () -> Long = { System.currentTimeMillis() },
): SyncResult {
    val startedAt = now()
    val markAtStart = getSyncNumber(db, SyncStateKey.PUSH_MARK)
    val cursorAtStart = getSyncNumber(db, SyncStateKey.CURSOR)
    val outgoing = collectOutgoing(db)
    var pushed = 0
    var applied = 0
    var requests = 0
    var offset = 0
    var more = true
    // Pushing always runs to its end: a run that stops half-way starts again at the first document.
    while (offset < outgoing.size || (more && requests < MAX_REQUESTS)) {
        val end = minOf(offset + MAX_PUSH, outgoing.size)
        val batch = outgoing.subList(offset, end)
        val response = send(SyncRequest(cursor = getSyncNumber(db, SyncStateKey.CURSOR), docs = batch))
        requests += 1
        offset += batch.size
        pushed += response.accepted
        applied += applyIncoming(db, response.docs)
        setSyncNumber(db, SyncStateKey.CURSOR, response.cursor)
        more = response.more
    }
    if (offset >= outgoing.size && getSyncNumber(db, SyncStateKey.PUSH_MARK) == markAtStart) {
        setSyncNumber(db, SyncStateKey.PUSH_MARK, startedAt)
    }
    // Only when this run got further, so a confused server can't keep the phone syncing for ever.
    val moved = getSyncNumber(db, SyncStateKey.CURSOR) > cursorAtStart
    return SyncResult(pushed, applied, requests, more && moved)
}
