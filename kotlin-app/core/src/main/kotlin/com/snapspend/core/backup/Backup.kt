package com.snapspend.core.backup

import com.snapspend.core.sync.AliasDoc
import com.snapspend.core.sync.BalanceDoc
import com.snapspend.core.sync.ReceiptDoc
import com.snapspend.core.sync.shouldReplace
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

const val BACKUP_FORMAT = "snapspend-backup"
const val BACKUP_VERSION = 1

private val backupJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = true
    }

@Serializable
data class Backup(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val receipts: List<ReceiptDoc>,
    val storeAliases: List<AliasDoc>,
    val categories: List<String>? = null,
    val balance: List<BalanceDoc>? = null,
)

sealed interface ParseBackupResult {
    data class Ok(
        val backup: Backup,
    ) : ParseBackupResult

    data class Error(
        val error: String,
    ) : ParseBackupResult
}

enum class MergeOutcome {
    ADDED,
    UPDATED,
    UNCHANGED,
}

fun mergeOutcome(
    localUpdatedAt: Long?,
    incomingUpdatedAt: Long,
): MergeOutcome =
    when {
        localUpdatedAt == null -> MergeOutcome.ADDED
        shouldReplace(localUpdatedAt, incomingUpdatedAt) -> MergeOutcome.UPDATED
        else -> MergeOutcome.UNCHANGED
    }

fun parseBackup(text: String): ParseBackupResult {
    val element =
        try {
            backupJson.parseToJsonElement(text)
        } catch (_: Exception) {
            return ParseBackupResult.Error("This file is not valid JSON.")
        }
    val obj = element as? JsonObject
    val format = (obj?.get("format") as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (format != BACKUP_FORMAT) {
        return ParseBackupResult.Error("This file is not a Snap Spend backup.")
    }
    val version = (obj["version"] as? JsonPrimitive)?.intOrNull
    if (version != null && version > BACKUP_VERSION) {
        return ParseBackupResult.Error("This backup was made by a newer version of Snap Spend.")
    }
    return try {
        ParseBackupResult.Ok(backupJson.decodeFromString(Backup.serializer(), text))
    } catch (_: Exception) {
        ParseBackupResult.Error("The backup file is damaged (invalid).")
    }
}
