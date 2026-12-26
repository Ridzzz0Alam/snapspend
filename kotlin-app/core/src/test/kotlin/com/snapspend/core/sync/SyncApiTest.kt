package com.snapspend.core.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val emptySync = """{"accepted":0,"stale":0,"docs":[],"cursor":0,"more":false}"""

private suspend fun kindOf(block: suspend () -> Unit): SyncErrorKind? =
    try {
        block()
        null
    } catch (e: SyncApiError) {
        e.kind
    }

private fun withServer(block: suspend (MockWebServer, String) -> Unit) {
    val server = MockWebServer()
    server.start()
    try {
        val base = server.url("/").toString().removeSuffix("/")
        runBlocking { block(server, base) }
    } finally {
        server.shutdown()
    }
}

class SyncApiTest {
    @Test
    fun sendsBearerTokenAndJsonBodyAndValidatesAnswer() =
        withServer { server, base ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(emptySync))
            val api = HttpSyncApi(baseUrl = base)
            val res = api.sync("tok".repeat(12), SyncRequest(cursor = 0, docs = emptyList()))
            assertEquals(0, res.accepted)
            assertEquals(0, res.stale)
            assertEquals(0, res.cursor)
            assertEquals(false, res.more)
            assertEquals(emptyList(), res.docs)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/sync", request.path)
            assertEquals("Bearer ${"tok".repeat(12)}", request.getHeader("authorization"))
            assertEquals(
                Json.parseToJsonElement("""{"cursor":0,"docs":[]}"""),
                Json.parseToJsonElement(request.body.readUtf8()),
            )
        }

    @Test
    fun logsInWithoutToken() =
        withServer { server, base ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"token":"${"a".repeat(43)}","device":"S23"}"""))
            val api = HttpSyncApi(baseUrl = base)
            val out = api.login("id", "S23")
            assertEquals("S23", out.device)
            val request = server.takeRequest()
            assertNull(request.getHeader("authorization"))
            assertEquals(
                Json.parseToJsonElement("""{"idToken":"id","device":"S23"}"""),
                Json.parseToJsonElement(request.body.readUtf8()),
            )
        }

    @Test
    fun mapsHttpErrorsToKinds() =
        withServer { server, base ->
            val token = "a".repeat(43)
            val api = HttpSyncApi(baseUrl = base)
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"signed out"}"""))
            assertEquals(
                SyncErrorKind.SIGNED_OUT,
                kindOf { api.sync(token, SyncRequest(0, emptyList())) },
            )
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"no"}"""))
            assertEquals(SyncErrorKind.NOT_ALLOWED, kindOf { api.login("x", "y") })
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"server error"}"""))
            assertEquals(SyncErrorKind.SERVER, kindOf { api.devices(token) })
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"nonsense":true}"""))
            assertEquals(SyncErrorKind.BAD_RESPONSE, kindOf { api.devices(token) })
            server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))
            assertEquals(SyncErrorKind.BAD_RESPONSE, kindOf { api.devices(token) })
        }

    @Test
    fun rejectsPulledDocumentsThatFailValidation() =
        withServer { server, base ->
            val bad =
                """{"accepted":0,"stale":0,"docs":[{"kind":"receipt","id":"r","updatedAt":1,"body":{}}],"cursor":0,"more":false}"""
            server.enqueue(MockResponse().setResponseCode(200).setBody(bad))
            val api = HttpSyncApi(baseUrl = base)
            assertEquals(
                SyncErrorKind.BAD_RESPONSE,
                kindOf { api.sync("a".repeat(43), SyncRequest(0, emptyList())) },
            )
        }

    @Test
    fun reportsNetworkFailures() {
        val server = MockWebServer()
        server.start()
        val base = server.url("/").toString().removeSuffix("/")
        server.shutdown()
        val api = HttpSyncApi(baseUrl = base)
        runBlocking {
            assertEquals(SyncErrorKind.NETWORK, kindOf { api.devices("a".repeat(43)) })
        }
    }

    @Test
    fun devicesAndRevoke() =
        withServer { server, base ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"devices":[{"id":"d1","device":"OnePlus 7","createdAt":"2026-11-28T10:00:00Z","lastUsed":null,"current":true}]}""",
                ),
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"revoked":true}"""))
            val api = HttpSyncApi(baseUrl = base)
            val devices = api.devices("tok")
            assertEquals(1, devices.size)
            assertEquals("OnePlus 7", devices[0].device)
            assertNull(devices[0].lastUsed)
            assertTrue(devices[0].current)
            assertTrue(api.revoke("tok", "d1"))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v1/devices", request.path)
        }

    @Test
    fun formatLastSyncedMatchesOldText() {
        val zone = ZoneId.systemDefault()

        fun at(
            day: Int,
            hour: Int,
            minute: Int,
        ): Long =
            LocalDateTime
                .of(2026, 11, day, hour, minute)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        val now = at(28, 15, 0)
        assertEquals("Never synced", formatLastSynced(null, now, zone))
        assertEquals("Synced just now", formatLastSynced(now - 20_000, now, zone))
        assertEquals("Synced 5 min ago", formatLastSynced(now - 5 * 60_000, now, zone))
        assertEquals("Synced today 09:05", formatLastSynced(at(28, 9, 5), now, zone))
        assertEquals("Synced 27/11 22:30", formatLastSynced(at(27, 22, 30), now, zone))
    }

    @Test
    fun photoTransferUploadsAndDownloads() =
        withServer { server, base ->
            val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2)
            val api = HttpSyncApi(baseUrl = base)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"stored":true}"""))
            api.putPhoto("tok", "r1/page-1.jpg", jpeg)
            val upload = server.takeRequest()
            assertEquals("PUT", upload.method)
            assertEquals("/v1/photos/r1/page-1.jpg", upload.path)
            assertEquals("Bearer tok", upload.getHeader("authorization"))
            assertEquals("image/jpeg", upload.getHeader("content-type"))
            assertContentEquals(jpeg, upload.body.readByteArray())

            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(jpeg)))
            assertContentEquals(jpeg, api.getPhoto("tok", "r1/page-1.jpg"))
            val download = server.takeRequest()
            assertEquals("GET", download.method)
            assertEquals("/v1/photos/r1/page-1.jpg", download.path)

            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"no such photo"}"""))
            assertNull(api.getPhoto("tok", "r1/page-1.jpg"))
        }

    @Test
    fun photoErrorsAndNetworkFailures() =
        withServer { server, base ->
            val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2)
            val api = HttpSyncApi(baseUrl = base)
            server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
            assertEquals(SyncErrorKind.SIGNED_OUT, kindOf { api.getPhoto("tok", "r1/page-1.jpg") })
            server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
            assertEquals(SyncErrorKind.SERVER, kindOf { api.putPhoto("tok", "r1/page-1.jpg", jpeg) })
            server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
            assertEquals(SyncErrorKind.SERVER, kindOf { api.putPhoto("tok", "r1/page-1.jpg", jpeg) })
        }

    @Test
    fun photoNetworkFailure() {
        val server = MockWebServer()
        server.start()
        val base = server.url("/").toString().removeSuffix("/")
        server.shutdown()
        val api = HttpSyncApi(baseUrl = base)
        runBlocking {
            assertEquals(
                SyncErrorKind.NETWORK,
                kindOf { api.getPhoto("tok", "r1/page-1.jpg") },
            )
        }
    }

    @Test
    fun logoutSendsAnEmptyPost() =
        withServer { server, url ->
            server.enqueue(MockResponse().setBody("{\"revoked\":true}"))
            assertTrue(HttpSyncApi(baseUrl = url).logout("tok".repeat(12)))
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/logout", request.path)
            assertEquals(0L, request.bodySize)
        }
}
