package com.snapspend.core.misc

import com.snapspend.core.llm.ExtractedReceipt
import com.snapspend.core.llm.GeminiError

enum class JobStatus(
    val wire: String,
) {
    QUEUED("queued"),
    COMPRESSING("compressing"),
    COMPRESSED("compressed"),
    READING("reading"),
    READY("ready"),
    FAILED("failed"),
}

enum class JobSource(
    val wire: String,
) {
    SCANNER("scanner"),
    GALLERY("gallery"),
}

data class CompressedPage(
    val uri: String,
    val base64: String,
)

data class ScanJob(
    val id: String,
    val source: JobSource,
    val originalUris: List<String>,
    val createdAt: Long,
    val pages: List<CompressedPage> = emptyList(),
    val status: JobStatus = JobStatus.QUEUED,
    val extracted: ExtractedReceipt? = null,
    val error: GeminiError? = null,
    val attachTo: String? = null,
)

data class QueueState(
    val jobs: List<ScanJob>,
)

val initialQueue: QueueState = QueueState(emptyList())

sealed interface QueueAction {
    data class Compressing(
        val id: String,
    ) : QueueAction

    data class Compressed(
        val id: String,
        val pages: List<CompressedPage>,
    ) : QueueAction

    data class Reading(
        val id: String,
    ) : QueueAction

    data class Read(
        val id: String,
        val extracted: ExtractedReceipt,
    ) : QueueAction

    data class Failed(
        val id: String,
        val error: GeminiError,
    ) : QueueAction

    data class Retry(
        val id: String,
    ) : QueueAction

    /** New photos for the same receipt: start over with them, keeping the id and Wallet link. */
    data class Retake(
        val id: String,
        val uris: List<String>,
        val source: JobSource,
    ) : QueueAction

    data class Remove(
        val id: String,
    ) : QueueAction
}

fun addJobs(
    state: QueueState,
    pageSets: List<List<String>>,
    source: JobSource,
    newId: () -> String,
    now: () -> Long,
    attachTo: String? = null,
): QueueState {
    val added =
        pageSets
            .filter { it.isNotEmpty() }
            .map { uris ->
                ScanJob(
                    id = newId(),
                    source = source,
                    originalUris = uris.toList(),
                    pages = emptyList(),
                    status = JobStatus.QUEUED,
                    createdAt = now(),
                    attachTo = attachTo?.takeIf { it.isNotEmpty() },
                )
            }
    return if (added.isNotEmpty()) QueueState(state.jobs + added) else state
}

private val BUSY: Set<JobStatus> = setOf(JobStatus.COMPRESSING, JobStatus.READING)
private val NEEDS_WORK: Set<JobStatus> = setOf(JobStatus.QUEUED, JobStatus.COMPRESSED)

/** The job to work on next, or null when one is already running or nothing is waiting. */
fun nextJob(state: QueueState): ScanJob? {
    if (state.jobs.any { it.status in BUSY }) return null
    return state.jobs.firstOrNull { it.status in NEEDS_WORK }
}

private fun update(
    state: QueueState,
    id: String,
    fn: (ScanJob) -> ScanJob?,
): QueueState {
    val index = state.jobs.indexOfFirst { it.id == id }
    if (index < 0) return state
    val next = fn(state.jobs[index])
    val jobs = state.jobs.toMutableList()
    if (next != null) jobs[index] = next else jobs.removeAt(index)
    return QueueState(jobs)
}

fun queueReducer(
    state: QueueState,
    action: QueueAction,
): QueueState =
    when (action) {
        is QueueAction.Compressing ->
            update(state, action.id) { it.copy(status = JobStatus.COMPRESSING, error = null) }
        is QueueAction.Compressed ->
            update(state, action.id) { it.copy(status = JobStatus.COMPRESSED, pages = action.pages) }
        is QueueAction.Reading ->
            update(state, action.id) { it.copy(status = JobStatus.READING, error = null) }
        is QueueAction.Read ->
            update(state, action.id) { it.copy(status = JobStatus.READY, extracted = action.extracted) }
        is QueueAction.Failed ->
            update(state, action.id) { it.copy(status = JobStatus.FAILED, error = action.error) }
        is QueueAction.Retry ->
            update(state, action.id) {
                it.copy(
                    status = if (it.pages.isNotEmpty()) JobStatus.COMPRESSED else JobStatus.QUEUED,
                    error = null,
                    extracted = null,
                )
            }
        is QueueAction.Retake ->
            update(state, action.id) {
                it.copy(
                    source = action.source,
                    originalUris = action.uris,
                    pages = emptyList(),
                    status = JobStatus.QUEUED,
                    extracted = null,
                    error = null,
                )
            }
        is QueueAction.Remove -> update(state, action.id) { null }
    }
