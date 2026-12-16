package com.snapspend.app.data.db

sealed interface LegacyImportResult {
    data object NotNeeded : LegacyImportResult

    data class Imported(
        val counts: Map<String, Int>,
    ) : LegacyImportResult

    data class Failed(
        val detail: String,
    ) : LegacyImportResult
}
