package com.snapspend.core.backup

import com.snapspend.core.sync.AliasDoc
import com.snapspend.core.sync.BalanceDoc
import com.snapspend.core.sync.CardDoc
import com.snapspend.core.sync.ReceiptDoc
import com.snapspend.core.sync.balanceDocProblem
import com.snapspend.core.sync.cardDocProblem
import com.snapspend.core.sync.receiptDocProblem
import com.snapspend.core.sync.shouldReplace
import com.snapspend.core.sync.strictTypeProblem
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Backup(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val receipts: List<ReceiptDoc>,
    val storeAliases: List<AliasDoc>,
    val categories: List<String>? = null,
    val balance: List<BalanceDoc>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val cards: List<CardDoc>? = null,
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
    strictTypeProblem(element)?.let { return damaged(it) }
    val backup =
        try {
            backupJson.decodeFromString(Backup.serializer(), text)
        } catch (_: Exception) {
            return damaged("invalid")
        }
    // What zod's backupSchema checks beyond JSON types (version is the literal 1).
    if (backup.version != BACKUP_VERSION) return damaged("version: Invalid input")
    backup.receipts.forEachIndexed { i, doc -> receiptDocProblem(doc)?.let { return damaged("receipts.$i.$it") } }
    backup.balance?.forEachIndexed { i, doc -> balanceDocProblem(doc)?.let { return damaged("balance.$i.$it") } }
    backup.cards?.forEachIndexed { i, doc -> cardDocProblem(doc)?.let { return damaged("cards.$i.$it") } }
    // The sync server refuses a category without a name.
    return ParseBackupResult.Ok(backup.copy(categories = backup.categories?.filter { it.isNotBlank() }))
}

private fun damaged(detail: String) = ParseBackupResult.Error("The backup file is damaged ($detail).")

/** The backup JSON as the old app writes it (same field order, nulls and defaults included). */
fun encodeBackup(backup: Backup): String = backupJson.encodeToString(Backup.serializer(), backup)
