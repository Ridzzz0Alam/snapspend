package com.snapspend.app.data

import com.snapspend.app.data.db.AdjustmentEntity
import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.db.CardEntity
import com.snapspend.app.data.db.ItemEntity
import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.StoreAliasEntity
import com.snapspend.core.backup.BACKUP_FORMAT
import com.snapspend.core.backup.BACKUP_VERSION
import com.snapspend.core.backup.Backup
import com.snapspend.core.backup.MergeOutcome
import com.snapspend.core.sync.AliasDoc
import com.snapspend.core.sync.BalanceDoc
import com.snapspend.core.sync.CardDoc
import com.snapspend.core.sync.ReceiptDoc
import com.snapspend.core.sync.mergePhotosColumns

data class MergeResult(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
)

fun BalanceEntryEntity.toDoc(): BalanceDoc =
    BalanceDoc(
        id = id,
        kind = kind,
        amount = amount,
        note = note,
        at = at,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        card = card,
        currency = currency,
    )

fun BalanceDoc.toEntity(): BalanceEntryEntity =
    BalanceEntryEntity(
        id = id,
        kind = kind,
        amount = amount,
        note = note,
        at = at,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        card = card,
        currency = currency,
    )

fun CardEntity.toDoc(): CardDoc = CardDoc(id, name, color, numbers, createdAt, updatedAt, removedAt, color2, ink)

fun CardDoc.toEntity(): CardEntity = CardEntity(id, name, color, numbers, createdAt, updatedAt, removedAt, color2, ink)

fun receiptDocs(
    db: SnapSpendDatabase,
    since: Long? = null,
): List<ReceiptDoc> {
    val rows =
        if (since != null) {
            db.receiptDao().updatedSinceOrdered(since)
        } else {
            db.receiptDao().allOrderedForDocs()
        }
    if (rows.isEmpty()) return emptyList()
    val itemsByReceipt = db.itemDao().allOrdered().groupBy { it.receiptId }
    val adjustmentsByReceipt = db.adjustmentDao().all().groupBy { it.receiptId }
    return rows.map { row ->
        row.toDoc(
            itemsByReceipt[row.id] ?: emptyList(),
            adjustmentsByReceipt[row.id] ?: emptyList(),
        )
    }
}

fun buildBackup(
    db: SnapSpendDatabase,
    now: Long = System.currentTimeMillis(),
): Backup =
    Backup(
        format = BACKUP_FORMAT,
        version = BACKUP_VERSION,
        exportedAt = now,
        receipts = receiptDocs(db),
        storeAliases = listStoreAliases(db).map { AliasDoc(it.raw, it.canonical) },
        categories = listCategories(db),
        balance = balanceEntriesChangedSince(db, 0).map { it.toDoc() },
        cards = cardsChangedSince(db, 0).map { it.toDoc() },
    )

fun applyReceiptDoc(
    db: SnapSpendDatabase,
    doc: ReceiptDoc,
    keepLocalImages: Boolean = false,
): MergeOutcome {
    val local = db.receiptDao().get(doc.id)
    if (local != null && local.updatedAt >= doc.updatedAt) return MergeOutcome.UNCHANGED
    val imagePaths =
        if (keepLocalImages) {
            local?.imagePaths
        } else {
            doc.imagePaths
        }
    val photos = mergePhotosColumns(local?.photos, doc.photos)
    val entity =
        ReceiptEntity(
            id = doc.id,
            kind = doc.kind,
            store = doc.store,
            date = doc.date,
            time = doc.time,
            printedTotal = doc.printedTotal,
            computedTotal = doc.computedTotal,
            cardLast4 = doc.cardLast4,
            paymentMethod = doc.paymentMethod,
            imagePaths = imagePaths,
            photos = photos,
            walletKey = doc.walletKey,
            walletDescriptor = doc.walletDescriptor,
            walletNoReceipt = doc.walletNoReceipt,
            rawGeminiJson = doc.rawGeminiJson,
            note = doc.note,
            category = doc.category,
            transferFee = doc.transferFee,
            receivedAmount = doc.receivedAmount,
            receivedCurrency = doc.receivedCurrency,
            validFrom = doc.validFrom,
            validUntil = doc.validUntil,
            currency = doc.currency,
            createdAt = doc.createdAt,
            updatedAt = doc.updatedAt,
            deletedAt = doc.deletedAt,
        )
    val outcome: MergeOutcome
    if (local != null) {
        db.receiptDao().update(entity)
        db.itemDao().deleteByReceiptId(doc.id)
        db.adjustmentDao().deleteByReceiptId(doc.id)
        outcome = MergeOutcome.UPDATED
    } else {
        db.receiptDao().insert(entity)
        outcome = MergeOutcome.ADDED
    }
    if (doc.items.isNotEmpty()) {
        db.itemDao().insertAll(
            doc.items.map { it ->
                ItemEntity(
                    id = it.id,
                    receiptId = doc.id,
                    position = it.position,
                    nameEn = it.nameEn,
                    nameOriginal = it.nameOriginal,
                    sizeLabel = it.sizeLabel,
                    quantity = it.quantity,
                    unit = it.unit,
                    unitPrice = it.unitPrice,
                    lineTotal = it.lineTotal,
                    category = it.category,
                    normalizedKey = it.normalizedKey,
                )
            },
        )
    }
    if (doc.adjustments.isNotEmpty()) {
        db.adjustmentDao().insertAll(
            doc.adjustments.map { it ->
                AdjustmentEntity(
                    id = it.id,
                    receiptId = doc.id,
                    type = it.type,
                    label = it.label,
                    amount = it.amount,
                    appliesTo = it.appliesTo,
                )
            },
        )
    }
    return outcome
}

fun mergeBackup(
    db: SnapSpendDatabase,
    backup: Backup,
): MergeResult {
    var added = 0
    var updated = 0
    var unchanged = 0
    db.inTx {
        for (doc in backup.receipts) {
            when (applyReceiptDoc(db, doc)) {
                MergeOutcome.ADDED -> added++
                MergeOutcome.UPDATED -> updated++
                MergeOutcome.UNCHANGED -> unchanged++
            }
        }
        for (entry in backup.balance ?: emptyList()) {
            applyBalanceEntry(db, entry.toEntity())
        }
        for (card in backup.cards ?: emptyList()) {
            applyCard(db, card.toEntity())
        }
        for (alias in backup.storeAliases) {
            db.storeAliasDao().insertIgnore(StoreAliasEntity(alias.raw, alias.canonical))
        }
        val used =
            backup.receipts.flatMap { r ->
                (r.category?.let { listOf(it) } ?: emptyList()) +
                    r.items.map { it.category }
            }
        addMissingCategories(db, (backup.categories ?: emptyList()) + used)
        setSyncNumber(db, SyncStateKey.PUSH_MARK, 0)
    }
    return MergeResult(added, updated, unchanged)
}
