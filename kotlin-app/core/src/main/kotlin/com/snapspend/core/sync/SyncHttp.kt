package com.snapspend.core.sync

import com.snapspend.core.llm.DefaultHttpClient
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed interface SyncHttpOutcome {
    data class Response(
        val status: Int,
        val body: ByteArray,
    ) : SyncHttpOutcome

    data class Failure(
        val timedOut: Boolean,
        val message: String?,
    ) : SyncHttpOutcome
}

interface SyncHttp {
    suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Long,
    ): SyncHttpOutcome
}

private val NEEDS_BODY = setOf("POST", "PUT", "PATCH")
private const val INVALID_SYNC_REQUEST = "Invalid sync server address."

class OkHttpSyncHttp(
    private val client: OkHttpClient = DefaultHttpClient.instance,
) : SyncHttp {
    override suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Long,
    ): SyncHttpOutcome {
        val request =
            try {
                val builder = Request.Builder().url(url)
                val mediaType = headers["content-type"]?.toMediaTypeOrNull()
                headers.forEach { (name, value) -> if (name != "content-type") builder.header(name, value) }
                // OkHttp refuses these methods without a body, also when there is nothing to send.
                val bytes = body ?: ByteArray(0).takeIf { method in NEEDS_BODY }
                val requestBody = bytes?.toRequestBody(mediaType)
                builder.method(method, requestBody)
                builder.build()
            } catch (_: IllegalArgumentException) {
                return SyncHttpOutcome.Failure(timedOut = false, message = INVALID_SYNC_REQUEST)
            }
        val call = client.newCall(request)
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        resumeIfActive(
                            continuation,
                            SyncHttpOutcome.Failure(
                                timedOut = e is SocketTimeoutException || e is InterruptedIOException,
                                message = e.message,
                            ),
                        )
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val outcome =
                            try {
                                response.use { resp ->
                                    val bytes = resp.body.bytes()
                                    SyncHttpOutcome.Response(resp.code, bytes)
                                }
                            } catch (e: IOException) {
                                SyncHttpOutcome.Failure(
                                    timedOut = e is SocketTimeoutException || e is InterruptedIOException,
                                    message = e.message,
                                )
                            }
                        resumeIfActive(continuation, outcome)
                    }
                },
            )
        }
    }

    private fun <T> resumeIfActive(
        continuation: CancellableContinuation<T>,
        value: T,
    ) {
        if (continuation.isActive) continuation.resume(value)
    }
}
