package com.snapspend.app.data.prefs

sealed interface KvImportResult {
    data object NotNeeded : KvImportResult

    data class Imported(
        val keys: Int,
    ) : KvImportResult

    data class Failed(
        val detail: String,
    ) : KvImportResult
}
