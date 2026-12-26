package com.snapspend.core.misc

import com.snapspend.core.llm.ExtractedReceipt
import com.snapspend.core.llm.GeminiError
import com.snapspend.core.llm.GeminiErrorKind
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.receipt.GeminiReceipt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ScanQueueTest {
    private fun idsFactory(): () -> String {
        var n = 0
        return { "job-${++n}" }
    }

    private val err = GeminiError(kind = GeminiErrorKind.SERVER, message = "Gemini had a server problem.")

    private val extracted =
        ExtractedReceipt(
            receipt =
                GeminiReceipt(
                    kind = ReceiptKind.SCANNED,
                    store = "SPAR",
                    date = "2026-12-01",
                    items = emptyList(),
                    adjustments = emptyList(),
                    printedTotal = 0,
                ),
            rawJson = "{}",
        )

    private fun withJobs(
        ids: () -> String,
        vararg pageSets: List<String>,
    ): QueueState = addJobs(initialQueue, pageSets.toList(), JobSource.GALLERY, ids, { 1000L })

    @Test
    fun addJobsAddsOneQueuedJobPerPageSet() {
        val s = addJobs(initialQueue, listOf(listOf("a.jpg", "b.jpg")), JobSource.SCANNER, idsFactory(), { 5L })
        assertEquals(
            listOf(
                ScanJob(
                    id = "job-1",
                    source = JobSource.SCANNER,
                    originalUris = listOf("a.jpg", "b.jpg"),
                    pages = emptyList(),
                    status = JobStatus.QUEUED,
                    createdAt = 5,
                ),
            ),
            s.jobs,
        )
    }

    @Test
    fun addJobsGalleryBatchMakesOneJobPerPhotoInOrder() {
        val s = withJobs(idsFactory(), listOf("1.jpg"), listOf("2.jpg"), listOf("3.jpg"))
        assertEquals(
            listOf(
                "job-1" to "1.jpg",
                "job-2" to "2.jpg",
                "job-3" to "3.jpg",
            ),
            s.jobs.map { it.id to it.originalUris[0] },
        )
    }

    @Test
    fun addJobsIgnoresEmptyPageSets() {
        assertEquals(1, withJobs(idsFactory(), emptyList(), listOf("x.jpg")).jobs.size)
    }

    @Test
    fun nextJobPicksTheOldestJobThatNeedsWorkOneAtATime() {
        val ids = idsFactory()
        var s = withJobs(ids, listOf("1.jpg"), listOf("2.jpg"))
        assertEquals("job-1", nextJob(s)?.id)

        s = queueReducer(s, QueueAction.Compressing("job-1"))
        assertNull(nextJob(s))

        s = queueReducer(s, QueueAction.Compressed("job-1", listOf(CompressedPage("c1", "b1"))))
        assertEquals("job-1", nextJob(s)?.id)

        s = queueReducer(s, QueueAction.Reading("job-1"))
        assertNull(nextJob(s))

        s = queueReducer(s, QueueAction.Read("job-1", extracted))
        assertEquals("job-2", nextJob(s)?.id)
    }

    @Test
    fun queueReducerRecordsAFailureAndLetsTheJobBeRetriedFromTheRightStep() {
        var s = withJobs(idsFactory(), listOf("1.jpg"))
        s = queueReducer(s, QueueAction.Compressing("job-1"))
        s = queueReducer(s, QueueAction.Compressed("job-1", listOf(CompressedPage("c1", "b1"))))
        s = queueReducer(s, QueueAction.Reading("job-1"))
        s = queueReducer(s, QueueAction.Failed("job-1", err))
        assertEquals(JobStatus.FAILED, s.jobs[0].status)
        assertEquals(err, s.jobs[0].error)
        assertNull(nextJob(s))

        s = queueReducer(s, QueueAction.Retry("job-1"))
        assertEquals(JobStatus.COMPRESSED, s.jobs[0].status)
        assertNull(s.jobs[0].error)
        assertEquals(1, s.jobs[0].pages.size)
    }

    @Test
    fun retryAfterACompressionFailureStartsOver() {
        var s = withJobs(idsFactory(), listOf("1.jpg"))
        s = queueReducer(s, QueueAction.Compressing("job-1"))
        s = queueReducer(s, QueueAction.Failed("job-1", err))
        s = queueReducer(s, QueueAction.Retry("job-1"))
        assertEquals(JobStatus.QUEUED, s.jobs[0].status)
    }

    @Test
    fun retryOnAReadyJobReReadsIt() {
        var s = withJobs(idsFactory(), listOf("1.jpg"))
        s = queueReducer(s, QueueAction.Compressed("job-1", listOf(CompressedPage("c1", "b1"))))
        s = queueReducer(s, QueueAction.Read("job-1", extracted))
        s = queueReducer(s, QueueAction.Retry("job-1"))
        assertEquals(JobStatus.COMPRESSED, s.jobs[0].status)
        assertNull(s.jobs[0].extracted)
    }

    @Test
    fun removesAJob() {
        val ids = idsFactory()
        var s = withJobs(ids, listOf("1.jpg"), listOf("2.jpg"))
        s = queueReducer(s, QueueAction.Remove("job-1"))
        assertEquals(listOf("job-2"), s.jobs.map { it.id })
    }

    @Test
    fun ignoresActionsForUnknownJobs() {
        val s = withJobs(idsFactory(), listOf("1.jpg"))
        assertSame(s, queueReducer(s, QueueAction.Reading("nope")))
    }

    @Test
    fun retakeStartsTheSameJobOverWithTheNewPhotos() {
        val start = addJobs(initialQueue, listOf(listOf("blurry.jpg")), JobSource.GALLERY, idsFactory(), { 5L }, "wallet-1")
        val read =
            listOf(
                QueueAction.Compressed("job-1", listOf(CompressedPage("small.jpg", "AAAA"))),
                QueueAction.Read("job-1", extracted),
            ).fold(start, ::queueReducer)
        val job = queueReducer(read, QueueAction.Retake("job-1", listOf("sharp.jpg"), JobSource.SCANNER)).jobs.single()
        assertEquals(
            ScanJob(
                id = "job-1",
                source = JobSource.SCANNER,
                originalUris = listOf("sharp.jpg"),
                createdAt = 5,
                attachTo = "wallet-1",
                attempt = 1,
            ),
            job,
        )
    }

    @Test
    fun anAnswerForPhotosThatWereRetakenIsIgnored() {
        val start = addJobs(initialQueue, listOf(listOf("old.jpg")), JobSource.GALLERY, idsFactory(), { 5L })
        val id = start.jobs.single().id
        val retaken = queueReducer(start, QueueAction.Retake(id, listOf("new.jpg"), JobSource.GALLERY))
        assertEquals(1, retaken.jobs.single().attempt)
        val late = listOf(CompressedPage("old-small.jpg", "x"))
        assertEquals(retaken, queueReducer(retaken, QueueAction.Compressed(id, late, 0)))
        assertEquals(retaken, queueReducer(retaken, QueueAction.Reading(id, 0)))
        val now = queueReducer(retaken, QueueAction.Compressed(id, late, 1))
        assertEquals(JobStatus.COMPRESSED, now.jobs.single().status)
    }
}
