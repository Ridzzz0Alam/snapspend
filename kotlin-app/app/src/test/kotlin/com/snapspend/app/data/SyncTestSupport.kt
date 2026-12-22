package com.snapspend.app.data

import com.snapspend.core.sync.AliasesSyncDoc
import com.snapspend.core.sync.BalanceSyncDoc
import com.snapspend.core.sync.CardSyncDoc
import com.snapspend.core.sync.CategoriesSyncDoc
import com.snapspend.core.sync.MAX_PULL
import com.snapspend.core.sync.ReceiptSyncDoc
import com.snapspend.core.sync.SyncDoc
import com.snapspend.core.sync.SyncJson
import com.snapspend.core.sync.SyncRequest
import com.snapspend.core.sync.SyncResponse
import com.snapspend.core.sync.shouldReplace
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

data class StoredDoc(
    val doc: SyncDoc,
    val seq: Long,
)

private fun docKey(doc: SyncDoc): String =
    when (doc) {
        is ReceiptSyncDoc -> "receipt:${doc.id}"
        is CategoriesSyncDoc -> "categories:${doc.id}"
        is AliasesSyncDoc -> "aliases:${doc.id}"
        is BalanceSyncDoc -> "balance:${doc.id}"
        is CardSyncDoc -> "card:${doc.id}"
    }

class MemorySyncStore {
    private val rows = mutableMapOf<String, StoredDoc>()
    private var seq = 0L

    fun versions(docs: List<SyncDoc>): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        for (doc in docs) {
            val key = docKey(doc)
            rows[key]?.let { out[key] = it.doc.updatedAt }
        }
        return out
    }

    fun write(docs: List<SyncDoc>): Int {
        var n = 0
        for (doc in docs) {
            val key = docKey(doc)
            val row = rows[key]
            if (!shouldReplace(row?.doc?.updatedAt, doc.updatedAt)) continue
            seq += 1
            rows[key] = StoredDoc(doc, seq)
            n += 1
        }
        return n
    }

    fun since(
        cursor: Long,
        limit: Int,
    ): List<StoredDoc> =
        rows.values
            .filter { it.seq > cursor }
            .sortedBy { it.seq }
            .take(limit)
}

fun handleSync(
    store: MemorySyncStore,
    request: SyncRequest,
): SyncResponse {
    val newest = LinkedHashMap<String, SyncDoc>()
    for (doc in request.docs) {
        val key = docKey(doc)
        val prev = newest[key]
        if (prev == null || doc.updatedAt > prev.updatedAt) newest[key] = doc
    }
    val unique = newest.values.toList()
    val current = store.versions(unique)
    val toWrite = unique.filter { doc -> shouldReplace(current[docKey(doc)], doc.updatedAt) }
    val accepted = if (toWrite.isNotEmpty()) store.write(toWrite) else 0
    val rows = store.since(request.cursor, MAX_PULL + 1)
    val more = rows.size > MAX_PULL
    val page = if (more) rows.take(MAX_PULL) else rows
    val last = page.lastOrNull()
    return SyncResponse(
        accepted = accepted,
        stale = request.docs.size - accepted,
        docs = page.map { it.doc },
        cursor = last?.seq ?: request.cursor,
        more = more,
    )
}

class TestSyncServer {
    private val store = MemorySyncStore()

    suspend fun send(request: SyncRequest): SyncResponse {
        val decoded =
            SyncJson.decodeFromString<SyncRequest>(
                SyncJson.encodeToString(SyncRequest.serializer(), request),
            )
        val response = handleSync(store, decoded)
        return SyncJson.decodeFromString<SyncResponse>(
            SyncJson.encodeToString(SyncResponse.serializer(), response),
        )
    }
}
