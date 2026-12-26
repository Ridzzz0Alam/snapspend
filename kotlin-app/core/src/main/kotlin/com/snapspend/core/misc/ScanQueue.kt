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
    /** Goes up with every retake; an answer for an earlier attempt is about the old photos. */
    val attempt: Int = 0,
)

data class QueueState(
    val jobs: List<ScanJob>,
)

val initialQueue: QueueState = QueueState(emptyList())

sealed interface QueueAction {
    data class Compressing(
        val id: String,
        val attempt: Int = 0,
    ) : QueueAction

    data class Compressed(
        val id: String,
        val pages: List<CompressedPage>,
        val attempt: Int = 0,
    ) : QueueAction

    data class Reading(
        val id: String,
        val attempt: Int = 0,
    ) : QueueAction

    data class Read(
        val id: String,
        val extracted: ExtractedReceipt,
        val attempt: Int = 0,
    ) : QueueAction

    data class Failed(
        val id: String,
        val error: GeminiError,
        val attempt: Int = 0,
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

private fun updateAttempt(
    state: QueueState,
    id: String,
    attempt: Int,
    fn: (ScanJob) -> ScanJob,
): QueueState = update(state, id) { if (it.attempt == attempt) fn(it) else it }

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
            updateAttempt(state, action.id, action.attempt) { it.copy(status = JobStatus.COMPRESSING, error = null) }
        is QueueAction.Compressed ->
            updateAttempt(state, action.id, action.attempt) { it.copy(status = JobStatus.COMPRESSED, pages = action.pages) }
        is QueueAction.Reading ->
            updateAttempt(state, action.id, action.attempt) { it.copy(status = JobStatus.READING, error = null) }
        is QueueAction.Read ->
            updateAttempt(state, action.id, action.attempt) { it.copy(status = JobStatus.READY, extracted = action.extracted) }
        is QueueAction.Failed ->
            updateAttempt(state, action.id, action.attempt) { it.copy(status = JobStatus.FAILED, error = action.error) }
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
                    attempt = it.attempt + 1,
                )
            }
        is QueueAction.Remove -> update(state, action.id) { null }
    }
