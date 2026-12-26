package com.snapspend.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.snapspend.app.AppContainer
import com.snapspend.app.media.MAX_GALLERY
import com.snapspend.app.media.MAX_SCANNER_PAGES
import com.snapspend.app.media.findActivity
import com.snapspend.app.media.parseScannerResult
import com.snapspend.app.media.scannerErrorMessage
import com.snapspend.app.media.startDocumentScanIntent
import com.snapspend.core.misc.JobSource
import kotlinx.coroutines.launch

class ReceiptMediaController(
    private val launchScan: (attachTo: String?, retakeJobId: String?, onError: (String) -> Unit) -> Unit,
    private val launchGalleryBatch: () -> Unit,
    private val launchGalleryAttach: (attachTo: String) -> Unit,
) {
    fun scan(
        attachTo: String?,
        onError: (String) -> Unit,
    ) = launchScan(attachTo, null, onError)

    /** Photographs a receipt in the scan queue again, replacing its photos. */
    fun retake(
        jobId: String,
        onError: (String) -> Unit,
    ) = launchScan(null, jobId, onError)

    fun galleryBatch() = launchGalleryBatch()

    fun galleryAttach(attachTo: String) = launchGalleryAttach(attachTo)
}

@Composable
fun rememberReceiptMediaController(
    container: AppContainer,
    onEnqueued: () -> Unit = {},
): ReceiptMediaController {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val currentEnqueued by rememberUpdatedState(onEnqueued)
    // Saved, because Android may stop the app while the camera or the gallery is open.
    var pendingScanAttach by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRetake by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingScanError by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var pendingGalleryAttach by rememberSaveable { mutableStateOf<String?>(null) }

    val scanLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val attach = pendingScanAttach
            val retake = pendingRetake
            val onError = pendingScanError
            pendingScanAttach = null
            pendingRetake = null
            pendingScanError = null
            try {
                if (result.resultCode == Activity.RESULT_OK) {
                    val uris = parseScannerResult(result.data)
                    if (uris.isNotEmpty()) {
                        if (retake != null) {
                            container.scanQueue.retake(retake, uris, JobSource.SCANNER)
                        } else {
                            container.scanQueue.enqueue(listOf(uris), JobSource.SCANNER, attach)
                        }
                        currentEnqueued()
                    }
                }
            } catch (e: Exception) {
                onError?.invoke(scannerErrorMessage(e))
            }
        }

    val galleryBatchLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(MAX_GALLERY),
        ) { uris ->
            val list = uris.map { it.toString() }.filter { it.isNotEmpty() }
            if (list.isNotEmpty()) {
                container.scanQueue.enqueue(list.map { listOf(it) }, JobSource.GALLERY, null)
                currentEnqueued()
            }
        }

    val galleryAttachLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(MAX_SCANNER_PAGES),
        ) { uris ->
            val attach = pendingGalleryAttach
            pendingGalleryAttach = null
            val list = uris.map { it.toString() }.filter { it.isNotEmpty() }
            if (attach != null && list.isNotEmpty()) {
                container.scanQueue.enqueue(listOf(list), JobSource.GALLERY, attach)
                currentEnqueued()
            }
        }

    return remember(context, container, activity) {
        ReceiptMediaController(
            launchScan = { attachTo, retakeJobId, onError ->
                if (activity == null) {
                    onError("The document scanner couldn't start. Use \"Import from gallery\" instead.")
                } else {
                    pendingScanAttach = attachTo
                    pendingRetake = retakeJobId
                    pendingScanError = onError
                    scope.launch {
                        try {
                            val sender = startDocumentScanIntent(activity)
                            scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        } catch (e: Exception) {
                            pendingScanAttach = null
                            pendingRetake = null
                            pendingScanError = null
                            onError(scannerErrorMessage(e))
                        }
                    }
                }
            },
            launchGalleryBatch = {
                galleryBatchLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            launchGalleryAttach = { attachTo ->
                pendingGalleryAttach = attachTo
                galleryAttachLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )
    }
}
