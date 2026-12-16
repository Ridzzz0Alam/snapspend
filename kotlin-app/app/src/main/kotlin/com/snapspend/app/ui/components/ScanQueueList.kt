package com.snapspend.app.ui.components

import androidx.compose.runtime.Composable
import com.snapspend.core.misc.ScanJob

@Composable
fun ScanQueueList(
    jobs: List<ScanJob> = emptyList(),
    onReview: (String) -> Unit = {},
    onRetry: (String) -> Unit = {},
    onRemove: (String) -> Unit = {},
) {
    if (jobs.isEmpty()) return
    ScanQueueRows(jobs, onReview, onRetry, onRemove)
}

@Composable
private fun ScanQueueRows(
    jobs: List<ScanJob>,
    onReview: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
}
