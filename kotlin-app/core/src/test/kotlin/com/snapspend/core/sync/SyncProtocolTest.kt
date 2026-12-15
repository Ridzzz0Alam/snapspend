package com.snapspend.core.sync

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncProtocolTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private fun tree(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun dropNulls(element: JsonElement): JsonElement =
        when (element) {
            is JsonObject ->
                JsonObject(
                    element.entries
                        .filter { it.value != JsonNull }
                        .associate { it.key to dropNulls(it.value) },
                )
            is JsonArray -> JsonArray(element.map { dropNulls(it) })
            else -> element
        }

    private fun roundTrip(
        path: String,
        expected: String = resource(path),
    ) {
        val doc = SyncJson.decodeFromString<SyncDoc>(resource(path))
        val encoded = SyncJson.encodeToString(SyncDoc.serializer(), doc)
        assertEquals(dropNulls(tree(expected)), dropNulls(tree(encoded)), path)
    }

    @Test
    fun roundTripsEveryDocumentKind() {
        roundTrip("/sync/receipt_full.json")
        // An old doc has no currency; it goes back out as HUF, never as null (zod rejects null).
        roundTrip(
            "/sync/receipt_old.json",
            resource("/sync/receipt_old.json").replace("\"createdAt\"", "\"currency\":\"HUF\",\"createdAt\""),
        )
        roundTrip("/sync/categories.json")
        roundTrip("/sync/aliases.json")
        roundTrip("/sync/balance.json")
    }

    @Test
    fun decodesFullReceipt() {
        val doc = SyncJson.decodeFromString<SyncDoc>(resource("/sync/receipt_full.json"))
        assertTrue(doc is ReceiptSyncDoc)
        assertEquals("6f0a2f4e-2b7e-4a1a-9c2d-1e3f4a5b6c7d", doc.body.id)
        assertEquals("EUR", doc.body.currency)
        assertEquals(2, doc.body.items.size)
        assertEquals(129L, doc.body.items[0].unitPrice)
        assertEquals("[\"page-1.jpg\"]", doc.body.photos)
    }

    @Test
    fun decodesOldReceiptWithoutOptionalFields() {
        val doc = SyncJson.decodeFromString<SyncDoc>(resource("/sync/receipt_old.json"))
        assertTrue(doc is ReceiptSyncDoc)
        assertNull(doc.body.photos)
        assertNull(doc.body.walletKey)
        assertEquals("HUF", doc.body.currency)
        assertEquals("manual", doc.body.kind)
        assertEquals(6490L, doc.body.printedTotal)
    }

    @Test
    fun decodesSyncResponse() {
        val response =
            SyncJson.decodeFromString<SyncResponse>(resource("/sync/sync_response.json"))
        assertEquals(5, response.accepted)
        assertEquals(0, response.stale)
        assertEquals(42L, response.cursor)
        assertEquals(false, response.more)
        assertEquals(5, response.docs.size)
        assertEquals(2, response.docs.filterIsInstance<ReceiptSyncDoc>().size)
        assertTrue(response.docs.any { it is CategoriesSyncDoc })
        assertTrue(response.docs.any { it is AliasesSyncDoc })
        assertTrue(response.docs.any { it is BalanceSyncDoc })
    }

    @Test
    fun lastWriteWins() {
        assertEquals(true, shouldReplace(null, 5))
        assertEquals(true, shouldReplace(4, 5))
        assertEquals(false, shouldReplace(5, 5))
        assertEquals(false, shouldReplace(6, 5))
    }

    @Test
    fun roundTripsRequestAndResponseWrappers() {
        val docs =
            listOf(
                SyncJson.decodeFromString<SyncDoc>(resource("/sync/receipt_full.json")),
                SyncJson.decodeFromString<SyncDoc>(resource("/sync/categories.json")),
            )
        val request = SyncRequest(cursor = 0, docs = docs)
        val requestText = SyncJson.encodeToString(request)
        assertEquals(request, SyncJson.decodeFromString<SyncRequest>(requestText))
        val response = SyncResponse(accepted = 2, stale = 0, docs = docs, cursor = 9, more = false)
        val responseText = SyncJson.encodeToString(response)
        assertEquals(response, SyncJson.decodeFromString<SyncResponse>(responseText))
    }

    @Test
    fun neverSendsNullCurrency() {
        val doc = SyncJson.decodeFromString<SyncDoc>(resource("/sync/receipt_old.json"))
        val encoded = SyncJson.encodeToString(SyncDoc.serializer(), doc)
        assertTrue("\"currency\":\"HUF\"" in encoded, encoded)
        assertTrue("\"currency\":null" !in encoded, encoded)
    }
}
