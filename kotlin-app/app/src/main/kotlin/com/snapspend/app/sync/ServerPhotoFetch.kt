package com.snapspend.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

const val SYNC_URL = "https://snapspend-sync.snapspend-sync.workers.dev"

private val photoClient =
    OkHttpClient
        .Builder()
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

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

/** One receipt photo from the sync server, or null when this phone isn't signed in or it's absent. */
suspend fun fetchServerPhoto(
    token: String,
    key: String,
): ByteArray? =
    withContext(Dispatchers.IO) {
        val path = key.split('/').joinToString("/") { encodeComponent(it) }
        val request =
            Request
                .Builder()
                .url("$SYNC_URL/v1/photos/$path")
                .header("authorization", "Bearer $token")
                .get()
                .build()
        photoClient.newCall(request).execute().use { response ->
            when {
                response.code == 404 -> null
                response.code == 401 -> throw IOException("Signed out. Sign in again.")
                !response.isSuccessful -> throw IOException("Photo transfer failed (${response.code}).")
                else -> response.body.bytes()
            }
        }
    }
