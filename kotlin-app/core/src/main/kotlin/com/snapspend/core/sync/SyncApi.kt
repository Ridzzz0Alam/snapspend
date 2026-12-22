package com.snapspend.core.sync

import com.snapspend.core.llm.parseJsonOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId

const val SYNC_URL = "https://snapspend-sync.snapspend-sync.workers.dev"
const val GOOGLE_WEB_CLIENT_ID =
    "134101368840-oe53qs8n4t18cdgvhvkavnou6khqfuqq.apps.googleusercontent.com"

enum class SyncErrorKind {
    SIGNED_OUT,
    NOT_ALLOWED,
    NETWORK,
    SERVER,
    BAD_RESPONSE,
}

class SyncApiError(
    val kind: SyncErrorKind,
    override val message: String,
) : Exception(message) {
    override fun toString(): String = "SyncApiError($kind, $message)"
}

@Serializable
data class LoginResult(
    val token: String,
    val device: String,
)

@Serializable
data class SignedInDevice(
    val id: String,
    val device: String,
    val createdAt: String,
    val lastUsed: String?,
    val current: Boolean,
)

interface SyncApi {
    suspend fun login(
        idToken: String,
        device: String,
    ): LoginResult

    suspend fun sync(
        token: String,
        request: SyncRequest,
    ): SyncResponse

    suspend fun devices(token: String): List<SignedInDevice>

    suspend fun revoke(
        token: String,
        id: String,
    ): Boolean

    suspend fun logout(token: String): Boolean

    suspend fun putPhoto(
        token: String,
        key: String,
        jpeg: ByteArray,
    )

    suspend fun getPhoto(
        token: String,
        key: String,
    ): ByteArray?
}

private class BadAnswer : Exception()

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
private const val HEX = "0123456789ABCDEF"

private fun encodeComponent(value: String): String {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val out = StringBuilder(bytes.size)
    for (byte in bytes) {
        val c = (byte.toInt() and 0xFF).toChar()
        if (c in UNRESERVED) {
            out.append(c)
        } else {
            out.append('%')
            out.append(HEX[(byte.toInt() shr 4) and 0xF])
            out.append(HEX[byte.toInt() and 0xF])
        }
    }
    return out.toString()
}

private fun JsonElement?.requiredRawString(): String {
    if (this !is JsonPrimitive || !isString) throw BadAnswer()
    return content
}

private fun JsonElement?.requiredBoolean(): Boolean {
    if (this !is JsonPrimitive || isString) throw BadAnswer()
    return when (content) {
        "true" -> true
        "false" -> false
        else -> throw BadAnswer()
    }
}

private fun JsonElement?.nonNegativeInt(): Long {
    if (this !is JsonPrimitive || isString) throw BadAnswer()
    val value = content.toDoubleOrNull() ?: throw BadAnswer()
    if (!value.isFinite() || value < 0.0 || value != Math.floor(value) || value > Long.MAX_VALUE) {
        throw BadAnswer()
    }
    return value.toLong()
}

private fun parseLogin(root: JsonElement?): LoginResult {
    val obj = root as? JsonObject ?: throw BadAnswer()
    val token = obj["token"].requiredRawString()
    val device = obj["device"].requiredRawString()
    if (token.length < 32) throw BadAnswer()
    return LoginResult(token, device)
}

private fun parseDevices(root: JsonElement?): List<SignedInDevice> {
    val obj = root as? JsonObject ?: throw BadAnswer()
    val array = obj["devices"] as? JsonArray ?: throw BadAnswer()
    return array.map { element ->
        val item = element as? JsonObject ?: throw BadAnswer()
        val id = item["id"].requiredRawString()
        val device = item["device"].requiredRawString()
        val createdAt = item["createdAt"].requiredRawString()
        val lastUsedElement = item["lastUsed"] ?: throw BadAnswer()
        val lastUsed =
            if (lastUsedElement is JsonNull) {
                null
            } else {
                lastUsedElement.requiredRawString()
            }
        val current = item["current"].requiredBoolean()
        SignedInDevice(id, device, createdAt, lastUsed, current)
    }
}

private fun parseRevoked(root: JsonElement?): Boolean {
    val obj = root as? JsonObject ?: throw BadAnswer()
    return obj["revoked"].requiredBoolean()
}

private fun validateResponse(root: JsonElement?): SyncResponse {
    if (root == null) throw BadAnswer()
    strictTypeProblem(root)?.let { throw BadAnswer() }
    val response =
        try {
            SyncJson.decodeFromString(SyncResponse.serializer(), root.toString())
        } catch (_: Exception) {
            throw BadAnswer()
        }
    if (response.accepted < 0 || response.stale < 0 || response.cursor < 0) throw BadAnswer()
    for (doc in response.docs) {
        if (doc.updatedAt < 0) throw BadAnswer()
        when (doc) {
            is ReceiptSyncDoc -> {
                if (doc.id.isEmpty()) throw BadAnswer()
                if (receiptDocProblem(doc.body) != null) throw BadAnswer()
            }
            is CategoriesSyncDoc -> {
                if (doc.id != LIST_DOC_ID) throw BadAnswer()
                if (doc.body.any { it.isEmpty() }) throw BadAnswer()
            }
            is AliasesSyncDoc -> {
                if (doc.id != LIST_DOC_ID) throw BadAnswer()
            }
            is BalanceSyncDoc -> {
                if (doc.id.isEmpty()) throw BadAnswer()
                if (balanceDocProblem(doc.body) != null) throw BadAnswer()
            }
            is CardSyncDoc -> {
                if (doc.id.isEmpty()) throw BadAnswer()
                if (cardDocProblem(doc.body) != null) throw BadAnswer()
            }
        }
    }
    return response
}

private fun serverMessage(root: JsonElement?): String? {
    val obj = root as? JsonObject ?: return null
    val error = obj["error"] as? JsonPrimitive ?: return null
    return if (error.isString) error.content else null
}

private fun requestProblem(request: SyncRequest): String? {
    request.docs.forEachIndexed { index, doc ->
        when (doc) {
            is ReceiptSyncDoc ->
                if (doc.body.id != doc.id || doc.body.updatedAt != doc.updatedAt) {
                    return "docs.$index: receipt id/updatedAt must match its body"
                }
            is BalanceSyncDoc ->
                if (doc.body.id != doc.id || doc.body.updatedAt != doc.updatedAt) {
                    return "docs.$index: balance id/updatedAt must match its body"
                }
            is CardSyncDoc ->
                if (doc.body.id != doc.id || doc.body.updatedAt != doc.updatedAt) {
                    return "docs.$index: card id/updatedAt must match its body"
                }
            else -> Unit
        }
    }
    return null
}

class HttpSyncApi(
    private val baseUrl: String = SYNC_URL,
    private val http: SyncHttp = OkHttpSyncHttp(),
    private val timeoutMs: Long = 30_000L,
    private val photoTimeoutMs: Long = 60_000L,
) : SyncApi {
    private suspend fun raw(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeout: Long,
    ): SyncHttpOutcome.Response {
        val outcome = http.execute(method, url, headers, body, timeout)
        return when (outcome) {
            is SyncHttpOutcome.Failure ->
                throw SyncApiError(SyncErrorKind.NETWORK, "No connection to the sync server.")
            is SyncHttpOutcome.Response -> outcome
        }
    }

    private suspend fun <T> callJson(
        method: String,
        path: String,
        token: String?,
        body: String?,
        parse: (JsonElement?) -> T,
    ): T {
        val headers =
            buildMap {
                if (body != null) put("content-type", "application/json")
                if (token != null) put("authorization", "Bearer $token")
            }
        val response =
            raw(
                method = method,
                url = "$baseUrl$path",
                headers = headers,
                body = body?.toByteArray(Charsets.UTF_8),
                timeout = timeoutMs,
            )
        val text = response.body.toString(Charsets.UTF_8)
        val root = parseJsonOrNull(text)
        val message = serverMessage(root)
        when {
            response.status == 401 ->
                throw SyncApiError(
                    SyncErrorKind.SIGNED_OUT,
                    message ?: "Signed out. Sign in again.",
                )
            response.status == 403 ->
                throw SyncApiError(
                    SyncErrorKind.NOT_ALLOWED,
                    message ?: "This account is not allowed to sync.",
                )
            response.status !in 200..299 ->
                throw SyncApiError(
                    SyncErrorKind.SERVER,
                    "Sync server error (${response.status})${if (message != null) ": $message" else ""}.",
                )
            else -> {
                return try {
                    parse(root)
                } catch (_: BadAnswer) {
                    throw SyncApiError(
                        SyncErrorKind.BAD_RESPONSE,
                        "The sync server sent an unexpected answer.",
                    )
                } catch (_: Exception) {
                    throw SyncApiError(
                        SyncErrorKind.BAD_RESPONSE,
                        "The sync server sent an unexpected answer.",
                    )
                }
            }
        }
    }

    override suspend fun login(
        idToken: String,
        device: String,
    ): LoginResult {
        val body =
            buildJsonObject {
                put("idToken", idToken)
                put("device", device)
            }.toString()
        return callJson("POST", "/v1/login", token = null, body = body, parse = ::parseLogin)
    }

    override suspend fun sync(
        token: String,
        request: SyncRequest,
    ): SyncResponse {
        requestProblem(request)?.let {
            throw SyncApiError(SyncErrorKind.BAD_RESPONSE, "The sync request is invalid.")
        }
        val body = SyncJson.encodeToString(SyncRequest.serializer(), request)
        return callJson("POST", "/v1/sync", token = token, body = body, parse = ::validateResponse)
    }

    override suspend fun devices(token: String): List<SignedInDevice> =
        callJson("GET", "/v1/devices", token = token, body = null, parse = ::parseDevices)

    override suspend fun revoke(
        token: String,
        id: String,
    ): Boolean {
        val body = buildJsonObject { put("id", id) }.toString()
        return callJson("POST", "/v1/devices/revoke", token = token, body = body, parse = ::parseRevoked)
    }

    override suspend fun logout(token: String): Boolean = callJson("POST", "/v1/logout", token = token, body = null, parse = ::parseRevoked)

    private suspend fun photo(
        method: String,
        key: String,
        token: String,
        body: ByteArray?,
    ): ByteArray? {
        val path = key.split('/').joinToString("/") { encodeComponent(it) }
        val headers =
            buildMap {
                put("authorization", "Bearer $token")
                if (body != null) put("content-type", "image/jpeg")
            }
        val response =
            raw(
                method = method,
                url = "$baseUrl/v1/photos/$path",
                headers = headers,
                body = body,
                timeout = photoTimeoutMs,
            )
        return when {
            response.status == 401 ->
                throw SyncApiError(SyncErrorKind.SIGNED_OUT, "Signed out. Sign in again.")
            method == "GET" && response.status == 404 -> null
            response.status !in 200..299 ->
                throw SyncApiError(SyncErrorKind.SERVER, "Photo transfer failed (${response.status}).")
            method == "PUT" -> null
            else -> response.body
        }
    }

    override suspend fun putPhoto(
        token: String,
        key: String,
        jpeg: ByteArray,
    ) {
        photo("PUT", key, token, jpeg)
    }

    override suspend fun getPhoto(
        token: String,
        key: String,
    ): ByteArray? = photo("GET", key, token, null)
}

/** "Synced just now / 5 min ago / today 14:03 / 28/11 14:03" for Settings. */
fun formatLastSynced(
    at: Long?,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (at == null || at == 0L) return "Never synced"
    val mins = Math.floorDiv(now - at, 60_000L)
    if (mins < 1L) return "Synced just now"
    if (mins < 60L) return "Synced $mins min ago"
    val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    fun pad(n: Int) = n.toString().padStart(2, '0')
    val hhmm = "${pad(date.hour)}:${pad(date.minute)}"
    return if (date.toLocalDate() == today) {
        "Synced today $hhmm"
    } else {
        "Synced ${pad(date.dayOfMonth)}/${pad(date.monthValue)} $hhmm"
    }
}
