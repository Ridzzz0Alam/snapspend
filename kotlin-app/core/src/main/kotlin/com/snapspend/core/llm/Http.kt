package com.snapspend.core.llm

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed interface HttpOutcome {
    data class Response(
        val status: Int,
        val body: String,
    ) : HttpOutcome

    data class Failure(
        val timedOut: Boolean,
        val message: String?,
    ) : HttpOutcome
}

private val JSON_MEDIA_TYPE = "application/json".toMediaType()

object DefaultHttpClient {
    val instance: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

class HttpTransport(
    private val client: OkHttpClient = DefaultHttpClient.instance,
) {
    suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Long,
    ): HttpOutcome {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) -> builder.header(name, value) }
        val requestBody = if (body == null) null else body.toRequestBody(JSON_MEDIA_TYPE)
        builder.method(method, requestBody)
        val call = client.newCall(builder.build())
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        resumeIfActive(continuation, HttpOutcome.Failure(isTimeout(e), e.message))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val outcome =
                            try {
                                response.use { resp ->
                                    val text = resp.body.string()
                                    HttpOutcome.Response(resp.code, text)
                                }
                            } catch (e: IOException) {
                                HttpOutcome.Failure(isTimeout(e), e.message)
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

    private fun isTimeout(e: IOException): Boolean = e is SocketTimeoutException || e is InterruptedIOException
}
