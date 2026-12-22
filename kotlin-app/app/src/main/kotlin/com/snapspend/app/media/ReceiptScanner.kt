package com.snapspend.app.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.snapspend.core.misc.describeNativeError
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val MAX_SCANNER_PAGES = 10
const val MAX_GALLERY = 20

fun scannerOptions(): GmsDocumentScannerOptions =
    GmsDocumentScannerOptions
        .Builder()
        .setGalleryImportAllowed(true)
        .setPageLimit(MAX_SCANNER_PAGES)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .build()

/** One side of one card, without the filters that would change its colours (D135). */
fun cardScannerOptions(): GmsDocumentScannerOptions =
    GmsDocumentScannerOptions
        .Builder()
        .setGalleryImportAllowed(true)
        .setPageLimit(1)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
        .build()

suspend fun startDocumentScanIntent(
    activity: Activity,
    options: GmsDocumentScannerOptions = scannerOptions(),
): IntentSender =
    suspendCancellableCoroutine { continuation ->
        GmsDocumentScanning
            .getClient(options)
            .getStartScanIntent(activity)
            .addOnSuccessListener { sender ->
                if (continuation.isActive) continuation.resume(sender)
            }.addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
    }

fun parseScannerResult(data: Intent?): List<String> =
    try {
        GmsDocumentScanningResult
            .fromActivityResultIntent(data)
            ?.pages
            ?.mapNotNull { page -> page.imageUri.toString().takeIf { it.isNotEmpty() } }
            ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

fun scannerErrorMessage(e: Throwable): String {
    val detail = describeNativeError(e)
    return "The document scanner couldn't start. Use \"Import from gallery\" instead." +
        if (!detail.isNullOrEmpty()) "\n($detail)" else ""
}

fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
