package com.snapspend.app.sync

import android.content.Context
import android.util.Log
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.listCategories
import com.snapspend.app.data.newId
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.readReaderConfig
import com.snapspend.app.media.compressPage
import com.snapspend.app.media.deleteTempFiles
import com.snapspend.core.llm.ExtractedReceipt
import com.snapspend.core.llm.GeminiError
import com.snapspend.core.llm.GeminiErrorKind
import com.snapspend.core.llm.GeminiResult
import com.snapspend.core.llm.HttpReceiptReader
import com.snapspend.core.llm.ReaderConfig
import com.snapspend.core.llm.ReceiptReader
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.misc.JobSource
import com.snapspend.core.misc.JobStatus
import com.snapspend.core.misc.QueueAction
import com.snapspend.core.misc.QueueState
import com.snapspend.core.misc.ScanJob
import com.snapspend.core.misc.addJobs
import com.snapspend.core.misc.initialQueue
import com.snapspend.core.misc.nextJob
import com.snapspend.core.misc.queueReducer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "ScanQueue"

/**
 * The app-level scan queue: one job at a time, compress its pages, then read them with the LLM.
 * Pure transitions are in core `ScanQueue.kt`.
 */
class ScanQueueManager(
    context: Context,
    private val db: SnapSpendDatabase,
    private val preferences: AppPreferences,
    private val secrets: SecretStore,
    private val reader: ReceiptReader = HttpReceiptReader(),
    private val compress: suspend (String) -> CompressedPage = { uri -> compressPage(context, uri) },
    private val deleteTemp: (List<String>) -> Unit = ::deleteTempFiles,
    private val configProvider: suspend () -> ReaderConfig = { readReaderConfig(preferences, secrets) },
    private val categoriesProvider: () -> List<String> = { listCategories(db) },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(initialQueue)
    val state: StateFlow<QueueState> = _state
    private val lock = Any()
    private var pumping = false

    fun getJob(id: String): ScanJob? = _state.value.jobs.find { it.id == id }

    private fun dispatch(action: QueueAction) {
        _state.update { queueReducer(it, action) }
        pump()
    }

    private fun pump() {
        val job =
            synchronized(lock) {
                if (pumping) return
                val next = nextJob(_state.value) ?: return
                pumping = true
                next
            }
        scope.launch {
            try {
                step(job)
            } finally {
                synchronized(lock) { pumping = false }
                pump()
            }
        }
    }

    private suspend fun step(job: ScanJob) {
        if (job.status == JobStatus.QUEUED) {
            dispatch(QueueAction.Compressing(job.id))
            try {
                val pages = mutableListOf<CompressedPage>()
                for (uri in job.originalUris) pages.add(compress(uri))
                if (job.source == JobSource.SCANNER) deleteTemp(job.originalUris)
                if (getJob(job.id) != null) {
                    dispatch(QueueAction.Compressed(job.id, pages))
                } else {
                    deleteTemp(pages.map { it.uri })
                }
            } catch (e: Exception) {
                if (getJob(job.id) != null) {
                    dispatch(
                        QueueAction.Failed(
                            job.id,
                            GeminiError(
                                kind = GeminiErrorKind.IMAGE,
                                message = "This photo could not be opened or compressed.",
                                detail = e.message,
                            ),
                        ),
                    )
                }
            }
            return
        }

        dispatch(QueueAction.Reading(job.id))
        val config = configProvider()
        val current = getJob(job.id) ?: return
        val startedAt = System.currentTimeMillis()
        val result: GeminiResult<ExtractedReceipt> =
            try {
                reader.read(config, current.pages.map { it.base64 }, categoriesProvider())
            } catch (e: Exception) {
                GeminiResult.Err(
                    GeminiError(
                        kind = GeminiErrorKind.NETWORK,
                        message = "Could not reach the AI service. Check your connection and try again.",
                        detail = e.message,
                    ),
                )
            }
        if (result is GeminiResult.Err) {
            // For adb logcat only. Kind and status, never the key or the receipt.
            val seconds = (System.currentTimeMillis() - startedAt) / 1000
            val error = result.error
            Log.w(TAG, "Read failed: ${error.kind} status=${error.status} model=${config.model} after ${seconds}s")
        }
        if (getJob(job.id) == null) return
        when (result) {
            is GeminiResult.Ok -> dispatch(QueueAction.Read(job.id, result.value))
            is GeminiResult.Err -> dispatch(QueueAction.Failed(job.id, result.error))
        }
    }

    /** Adds receipts to the queue: each inner list is one receipt's pages. */
    fun enqueue(
        pageSets: List<List<String>>,
        source: JobSource,
        attachTo: String? = null,
    ) {
        _state.update { queue ->
            addJobs(
                state = queue,
                pageSets = pageSets,
                source = source,
                newId = ::newId,
                now = { System.currentTimeMillis() },
                attachTo = attachTo,
            )
        }
        pump()
    }

    /** Failed -> try again from the step that failed; Ready -> read with the LLM again. */
    fun retry(id: String) {
        dispatch(QueueAction.Retry(id))
    }

    /** Replaces a finished or failed job's photos and reads them again (blurry photo). */
    fun retake(
        id: String,
        uris: List<String>,
        source: JobSource,
    ) {
        val job = getJob(id)
        if (job == null) {
            enqueue(listOf(uris), source)
            return
        }
        deleteTemp(job.pages.map { it.uri })
        if (job.source == JobSource.SCANNER) deleteTemp(job.originalUris)
        dispatch(QueueAction.Retake(id, uris, source))
    }

    /** Drops a job and deletes its temporary files (cancel / discard / after saving). */
    fun remove(
        id: String,
        keepFiles: Boolean = false,
    ) {
        val job = getJob(id) ?: return
        if (!keepFiles) {
            deleteTemp(job.pages.map { it.uri })
            if (job.source == JobSource.SCANNER) deleteTemp(job.originalUris)
        }
        dispatch(QueueAction.Remove(id))
    }
}
