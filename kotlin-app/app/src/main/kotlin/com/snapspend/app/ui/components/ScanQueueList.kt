package com.snapspend.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.llm.GeminiErrorKind
import com.snapspend.core.misc.JobSource
import com.snapspend.core.misc.JobStatus
import com.snapspend.core.misc.ScanJob
import com.snapspend.core.money.formatMoney

private val STATUS_TEXT =
    mapOf(
        JobStatus.QUEUED to "Waiting…",
        JobStatus.COMPRESSING to "Preparing image…",
        JobStatus.COMPRESSED to "Waiting to be read…",
        JobStatus.READING to "Reading the receipt…",
        JobStatus.READY to "Ready to review",
        JobStatus.FAILED to "Failed",
    )

@Composable
fun ScanQueueList(
    jobs: List<ScanJob>,
    onReview: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    if (jobs.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (job in jobs) {
            JobRow(job, onReview, onRetry, onRemove)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobRow(
    job: ScanJob,
    onReview: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val thumb = job.pages.firstOrNull()?.uri ?: job.originalUris.firstOrNull()
    val busy = job.status != JobStatus.READY && job.status != JobStatus.FAILED
    val receipt = job.extracted?.receipt
    val error = job.error
    val canOpen = job.status == JobStatus.READY || error?.kind == GeminiErrorKind.INVALID_RECEIPT
    val pagesLabel = if (job.originalUris.size > 1) ", ${job.originalUris.size} pages" else ""
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .cardSurface(c, RoundedCornerShape(16.dp))
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .let { base ->
                        if (canOpen) {
                            base
                                .clickable(role = Role.Button) { onReview(job.id) }
                                .semantics { contentDescription = "Open review" }
                        } else {
                            base
                        }
                    },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (thumb != null) {
                LocalImage(
                    uri = thumb,
                    modifier = Modifier.size(width = 44.dp, height = 58.dp),
                    cornerRadius = 8,
                    maxEdge = 200,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SnapText(
                    text =
                        if (receipt != null) {
                            "${receipt.store}, ${formatMoney(receipt.printedTotal, receipt.currency)}"
                        } else {
                            (
                                if (job.attachTo != null) {
                                    "Receipt for a Google Wallet payment"
                                } else if (job.source == JobSource.SCANNER) {
                                    "Scanned receipt"
                                } else {
                                    "Gallery photo"
                                }
                            ) + pagesLabel
                        },
                    color = c.text,
                    fontSize = 14f,
                    fontWeight = 600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = c.primary,
                        )
                    }
                    SnapText(
                        text =
                            if (job.status == JobStatus.FAILED && error != null) {
                                error.message
                            } else {
                                STATUS_TEXT[job.status] ?: ""
                            },
                        color =
                            when (job.status) {
                                JobStatus.FAILED -> c.error
                                JobStatus.READY -> c.ok
                                else -> c.muted
                            },
                    )
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (job.status == JobStatus.READY) {
                SnapButton(label = "Review", onClick = { onReview(job.id) })
            }
            if (job.status == JobStatus.FAILED) {
                SnapButton(label = "Retry", onClick = { onRetry(job.id) })
            }
            if (job.error?.kind == GeminiErrorKind.INVALID_RECEIPT) {
                SnapButton(
                    label = "Edit by hand",
                    kind = ButtonKind.SECONDARY,
                    onClick = { onReview(job.id) },
                )
            }
            SnapButton(
                label = if (busy) "Cancel" else "Discard",
                kind = ButtonKind.SECONDARY,
                onClick = { onRemove(job.id) },
            )
        }
    }
}
