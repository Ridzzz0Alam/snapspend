package com.snapspend.app.media

import android.content.Context
import android.net.Uri
import com.snapspend.app.data.MAX_SQL_IDS
import com.snapspend.app.data.clearImagePaths
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.listReceiptsWithImagesBefore
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.core.misc.Retention
import com.snapspend.core.misc.parseRetention
import com.snapspend.core.misc.retentionCutoff
import com.snapspend.core.sync.parseImagePathList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

data class RetentionPreview(
    val receipts: Int,
    val bytes: Long,
    val cutoff: String?,
)

suspend fun getRetention(preferences: AppPreferences): Retention =
    try {
        parseRetention(preferences.getString(PrefKeys.IMAGE_RETENTION))
    } catch (_: Exception) {
        parseRetention(null)
    }

suspend fun setRetention(
    preferences: AppPreferences,
    option: Retention,
) {
    preferences.setString(PrefKeys.IMAGE_RETENTION, option.wire)
}

private fun fileSize(uri: String): Long =
    try {
        val parsed = Uri.parse(toFileUri(uri))
        val file = parsed.path?.let(::File)
        if (file != null && file.exists() && file.isFile) file.length() else 0L
    } catch (_: Exception) {
        0L
    }

private fun receiptDirSize(dir: File): Long =
    try {
        if (!dir.exists()) 0L else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Exception) {
        0L
    }

/** Bytes used by saved receipt photos on this phone. */
fun photoStorageBytes(context: Context): Long = receiptDirSize(File(context.filesDir, "receipts"))

suspend fun previewRetention(
    db: SnapSpendDatabase,
    option: Retention,
    today: String = LocalDate.now().toString(),
): RetentionPreview =
    withContext(Dispatchers.IO) {
        val cutoff = retentionCutoff(option, today)
        val rows = if (cutoff == null) emptyList() else listReceiptsWithImagesBefore(db, cutoff)
        val bytes =
            rows.sumOf { row ->
                parseImagePathList(row.imagePaths).sumOf { uri -> fileSize(uri) }
            }
        RetentionPreview(rows.size, bytes, cutoff)
    }

/**
 * Deletes photos of receipts dated before the cutoff and forgets their paths. Receipts and items
 * stay. Returns how many receipts lost their photos. Never throws.
 */
suspend fun applyRetention(
    context: Context,
    db: SnapSpendDatabase,
    preferences: AppPreferences,
    option: Retention? = null,
    today: String = LocalDate.now().toString(),
): Int =
    withContext(Dispatchers.IO) {
        try {
            val chosen = option ?: getRetention(preferences)
            val cutoff = retentionCutoff(chosen, today) ?: return@withContext 0
            val rows = listReceiptsWithImagesBefore(db, cutoff)
            if (rows.isEmpty()) return@withContext 0
            // In parts, so a crash half-way leaves few receipts with paths to deleted files.
            for (part in rows.chunked(MAX_SQL_IDS)) {
                for (row in part) {
                    deleteTempFiles(parseImagePathList(row.imagePaths))
                    deleteReceiptImages(context, row.id)
                }
                clearImagePaths(db, part.map { it.id })
            }
            rows.size
        } catch (_: Exception) {
            0
        }
    }
