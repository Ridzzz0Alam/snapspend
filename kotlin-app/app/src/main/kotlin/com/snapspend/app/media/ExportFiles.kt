package com.snapspend.app.media

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.snapspend.app.data.CurrencyFilter
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.TransferFilter
import com.snapspend.app.data.adjustmentTypeOf
import com.snapspend.app.data.buildBackup
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.itemUnitOf
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.data.mergeBackup
import com.snapspend.app.data.receiptKindOf
import com.snapspend.core.backup.ParseBackupResult
import com.snapspend.core.backup.encodeBackup
import com.snapspend.core.backup.parseBackup
import com.snapspend.core.export.ExportAdjustment
import com.snapspend.core.export.ExportFileKind
import com.snapspend.core.export.ExportItem
import com.snapspend.core.export.ExportReceipt
import com.snapspend.core.export.buildExportSheets
import com.snapspend.core.export.buildXlsx
import com.snapspend.core.export.exportFileName
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.currencyOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

data class FileResult(
    val ok: Boolean,
    val message: String,
)

private fun writeCacheFile(
    context: Context,
    name: String,
    bytes: ByteArray,
): File {
    // The only folder other apps can be given a file from (`file_paths.xml`).
    val file = File(File(context.cacheDir, "exports"), name)
    file.writeAtomically { it.write(bytes) }
    return file
}

private fun share(
    context: Context,
    file: File,
    mimeType: String,
    dialogTitle: String,
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    if (intent.resolveActivity(context.packageManager) == null) {
        throw IOException("Sharing is not available on this phone.")
    }
    val chooser = Intent.createChooser(intent, dialogTitle)
    if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

private fun StoredReceipt.toExportReceipt(): ExportReceipt =
    ExportReceipt(
        kind = receiptKindOf(kind) ?: ReceiptKind.SCANNED,
        store = store,
        date = date,
        time = time,
        printedTotal = printedTotal,
        cardLast4 = cardLast4,
        category = category,
        note = note,
        currency = currencyOf(currency),
        transferFee = transferFee,
        receivedAmount = receivedAmount,
        receivedCurrency = receivedCurrency,
        items =
            items.map {
                ExportItem(
                    nameEn = it.nameEn,
                    nameOriginal = it.nameOriginal,
                    sizeLabel = it.sizeLabel,
                    quantity = it.quantity,
                    unit = itemUnitOf(it.unit) ?: ItemUnit.PCS,
                    unitPrice = it.unitPrice,
                    lineTotal = it.lineTotal,
                    category = it.category,
                )
            },
        adjustments =
            adjustments.map {
                ExportAdjustment(
                    type = adjustmentTypeOf(it.type) ?: AdjustmentType.DISCOUNT,
                    label = it.label,
                    amount = it.amount,
                )
            },
    )

internal data class Workbook(
    val file: File,
    val expenses: Int,
    val items: Int,
)

/** Every live expense and transfer, in every currency; null when there is nothing. */
internal fun writeWorkbook(
    context: Context,
    db: SnapSpendDatabase,
): Workbook? {
    val all =
        listByDateRange(
            db,
            "0000-01-01",
            "9999-12-31",
            transfers = TransferFilter.INCLUDE,
            currencies = CurrencyFilter.ALL,
        )
    if (all.isEmpty()) return null
    val bytes = buildXlsx(buildExportSheets(all.map { it.toExportReceipt() }))
    val file = writeCacheFile(context, exportFileName(LocalDate.now().toString(), ExportFileKind.XLSX), bytes)
    return Workbook(file, all.size, all.sumOf { it.items.size })
}

/** All live receipts -> .xlsx (see `buildExportSheets`) -> share sheet. */
suspend fun exportExcel(
    context: Context,
    db: SnapSpendDatabase,
): FileResult =
    try {
        val made = withContext(Dispatchers.IO) { writeWorkbook(context, db) }
        if (made == null) {
            FileResult(false, "Nothing to export yet.")
        } else {
            share(context, made.file, XLSX_MIME, "Export Snap Spend to Excel")
            FileResult(true, "Exported ${made.expenses} expenses and ${made.items} items.")
        }
    } catch (e: Exception) {
        FileResult(false, "Export failed. ${e.message ?: ""}".trim())
    }

/** Full JSON backup (incl. deleted receipts, without photos) -> share sheet. */
suspend fun exportBackup(
    context: Context,
    db: SnapSpendDatabase,
): FileResult =
    try {
        val (file, count) =
            withContext(Dispatchers.IO) {
                val backup = buildBackup(db)
                val name = exportFileName(LocalDate.now().toString(), ExportFileKind.JSON)
                writeCacheFile(context, name, encodeBackup(backup).toByteArray(Charsets.UTF_8)) to backup.receipts.size
            }
        share(context, file, "application/json", "Save Snap Spend backup")
        FileResult(true, "Backup of $count expenses ready.")
    } catch (e: Exception) {
        FileResult(false, "Backup failed. ${e.message ?: ""}".trim())
    }

/** Reads a chosen backup file and merges it in (D44). */
suspend fun importBackupFromUri(
    context: Context,
    db: SnapSpendDatabase,
    uri: Uri,
    onImported: () -> Unit,
): FileResult =
    withContext(Dispatchers.IO) {
        try {
            val text =
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } ?: throw IOException("Could not open the file.")
            when (val parsed = parseBackup(text)) {
                is ParseBackupResult.Error -> FileResult(false, parsed.error)
                is ParseBackupResult.Ok -> {
                    val merge = mergeBackup(db, parsed.backup)
                    onImported()
                    FileResult(
                        true,
                        "Imported. ${merge.added} added, ${merge.updated} updated, ${merge.unchanged} already up to date.",
                    )
                }
            }
        } catch (e: Exception) {
            FileResult(false, "Import failed. ${e.message ?: ""}".trim())
        }
    }
