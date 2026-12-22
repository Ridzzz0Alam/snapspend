package com.snapspend.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceiptDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(receipt: ReceiptEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertAll(receipts: List<ReceiptEntity>)

    @Update
    fun update(receipt: ReceiptEntity)

    @Query("DELETE FROM receipts WHERE id = :id")
    fun deleteById(id: String)

    @Query("DELETE FROM receipts WHERE id IN (:ids)")
    fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM receipts WHERE note = :note")
    fun deleteByNote(note: String): Int

    @Query("DELETE FROM receipts")
    fun deleteAll()

    @Query("SELECT * FROM receipts WHERE id = :id")
    fun get(id: String): ReceiptEntity?

    @Query("SELECT * FROM receipts WHERE id = :id AND deleted_at IS NULL")
    fun getLive(id: String): ReceiptEntity?

    @Query("SELECT * FROM receipts WHERE id IN (:ids)")
    fun byIds(ids: List<String>): List<ReceiptEntity>

    @Query("SELECT * FROM receipts ORDER BY date ASC, created_at ASC")
    fun allOrderedForDocs(): List<ReceiptEntity>

    @Query(
        "SELECT * FROM receipts WHERE updated_at >= :since ORDER BY date ASC, created_at ASC",
    )
    fun updatedSinceOrdered(since: Long): List<ReceiptEntity>

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL AND date >= :from AND date <= :to
          AND (
            :transfers = 'include'
            OR (:transfers = 'exclude' AND kind <> 'transfer')
            OR (:transfers = 'only' AND kind = 'transfer')
          )
          AND (:hufOnly = 0 OR currency = 'HUF')
        ORDER BY date ASC, time IS NULL ASC, time ASC, created_at ASC
        """,
    )
    fun listByDateRange(
        from: String,
        to: String,
        transfers: String,
        hufOnly: Int,
    ): List<ReceiptEntity>

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL
        ORDER BY date DESC, time IS NULL ASC, time DESC, created_at DESC
        LIMIT :limit
        """,
    )
    fun listRecent(limit: Int): List<ReceiptEntity>

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL AND date = :date AND printed_total = :printedTotal
          AND LOWER(TRIM(store)) = :store
          AND (:excludeId IS NULL OR id <> :excludeId)
        """,
    )
    fun findDuplicates(
        store: String,
        date: String,
        printedTotal: Long,
        excludeId: String?,
    ): List<ReceiptEntity>

    @Query(
        """
        SELECT DISTINCT store FROM receipts
        WHERE deleted_at IS NULL AND kind <> 'transfer'
        ORDER BY store COLLATE NOCASE
        """,
    )
    fun listStores(): List<String>

    @Query("SELECT * FROM receipts WHERE wallet_key = :key LIMIT 1")
    fun findByWalletKey(key: String): ReceiptEntity?

    @Query("SELECT * FROM receipts WHERE deleted_at IS NULL")
    fun allLive(): List<ReceiptEntity>

    @Query("SELECT * FROM receipts WHERE deleted_at IS NULL AND note = :note")
    fun liveByNote(note: String): List<ReceiptEntity>

    @Query("SELECT * FROM receipts WHERE note = :note")
    fun allByNote(note: String): List<ReceiptEntity>

    @Query("SELECT * FROM receipts WHERE date < :cutoff AND image_paths IS NOT NULL")
    fun withImagesBefore(cutoff: String): List<ReceiptEntity>

    @Query("UPDATE receipts SET image_paths = NULL WHERE id IN (:ids)")
    fun clearImagePaths(ids: List<String>)

    @Query("SELECT * FROM receipts WHERE image_paths IS NOT NULL OR photos IS NOT NULL")
    fun photoRows(): List<ReceiptEntity>

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL AND (image_paths IS NOT NULL OR photos IS NOT NULL)
        """,
    )
    fun galleryRows(): List<ReceiptEntity>

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL AND wallet_key IS NOT NULL AND kind = 'manual'
          AND (wallet_no_receipt IS NULL OR wallet_no_receipt = 0)
        ORDER BY date DESC, time DESC
        """,
    )
    fun needsReceipt(): List<ReceiptEntity>

    @Query("SELECT COUNT(*) FROM receipts WHERE deleted_at IS NULL")
    fun liveCount(): Int

    @Query("SELECT COUNT(*) FROM receipts WHERE deleted_at IS NULL")
    fun liveCountFlow(): Flow<Int>

    @Query(
        "SELECT COUNT(*) || '|' || COALESCE(MAX(updated_at), 0) FROM receipts WHERE deleted_at IS NULL",
    )
    fun liveVersionFlow(): Flow<String>

    @Query("SELECT COUNT(*) FROM receipts")
    fun totalCount(): Int

    @Query("SELECT * FROM receipts WHERE kind <> 'transfer' AND deleted_at IS NULL")
    fun liveNonTransfer(): List<ReceiptEntity>

    @Query("SELECT id FROM receipts WHERE category = :name")
    fun receiptIdsByCategory(name: String): List<String>

    @Query("UPDATE receipts SET category = :to WHERE category = :from")
    fun reassignReceiptCategory(
        from: String,
        to: String,
    )

    @Query("UPDATE receipts SET updated_at = MAX(:now, updated_at + 1) WHERE id IN (:ids)")
    fun bumpUpdatedAt(
        ids: List<String>,
        now: Long,
    )

    @Query("SELECT COUNT(*) FROM receipts WHERE deleted_at IS NULL AND id IN (:ids)")
    fun liveCountByIds(ids: List<String>): Int

    @Query(
        """
        SELECT COUNT(*) FROM receipts
        WHERE deleted_at IS NULL
          AND (category = :name OR id IN (SELECT receipt_id FROM items WHERE category = :name))
        """,
    )
    fun liveReceiptCountUsingCategory(name: String): Int

    @Query(
        """
        UPDATE receipts SET store = :store, updated_at = MAX(:now, updated_at + 1)
        WHERE id IN (:ids)
        """,
    )
    fun updateStoreForIds(
        ids: List<String>,
        store: String,
        now: Long,
    )

    @Query(
        """
        SELECT category FROM receipts
        WHERE deleted_at IS NULL AND category IS NOT NULL AND LOWER(store) = :name
        ORDER BY date DESC, created_at DESC LIMIT 1
        """,
    )
    fun lastReceiptCategory(name: String): String?

    @Query(
        """
        SELECT items.category FROM items
        INNER JOIN receipts ON items.receipt_id = receipts.id
        WHERE receipts.deleted_at IS NULL AND LOWER(receipts.store) = :name
        ORDER BY receipts.date DESC, receipts.created_at DESC, items.position ASC LIMIT 1
        """,
    )
    fun lastItemCategory(name: String): String?

    @Query(
        """
        SELECT * FROM receipts
        WHERE deleted_at IS NULL AND wallet_key IS NULL AND kind <> 'transfer'
          AND date BETWEEN :fromDate AND :toDate
        """,
    )
    fun unlinkedBetween(
        fromDate: String,
        toDate: String,
    ): List<ReceiptEntity>
}

@Dao
interface ItemDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(item: ItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertAll(items: List<ItemEntity>)

    @Query("DELETE FROM items WHERE receipt_id = :receiptId")
    fun deleteByReceiptId(receiptId: String)

    @Query("SELECT * FROM items WHERE receipt_id = :receiptId ORDER BY position ASC")
    fun byReceiptId(receiptId: String): List<ItemEntity>

    @Query("SELECT * FROM items ORDER BY receipt_id ASC, position ASC")
    fun allOrdered(): List<ItemEntity>

    @Query(
        """
        SELECT items.* FROM items
        INNER JOIN receipts ON items.receipt_id = receipts.id
        WHERE receipts.deleted_at IS NULL AND receipts.date >= :from AND receipts.date <= :to
          AND (
            :transfers = 'include'
            OR (:transfers = 'exclude' AND receipts.kind <> 'transfer')
            OR (:transfers = 'only' AND receipts.kind = 'transfer')
          )
          AND (:hufOnly = 0 OR receipts.currency = 'HUF')
        ORDER BY items.receipt_id ASC, items.position ASC
        """,
    )
    fun forRange(
        from: String,
        to: String,
        transfers: String,
        hufOnly: Int,
    ): List<ItemEntity>

    @Query("UPDATE items SET category = :to WHERE category = :from")
    fun reassignCategory(
        from: String,
        to: String,
    )

    @Query("SELECT DISTINCT receipt_id FROM items WHERE category = :category")
    fun receiptIdsUsingCategory(category: String): List<String>

    @Query(
        """
        SELECT COUNT(*) FROM items
        WHERE category = :category
          AND receipt_id IN (SELECT id FROM receipts WHERE deleted_at IS NULL)
        """,
    )
    fun liveCountUsingCategory(category: String): Int

    @Query("SELECT DISTINCT category FROM items")
    fun distinctCategories(): List<String>

    @Query("SELECT * FROM items WHERE receipt_id IN (:receiptIds) ORDER BY position ASC")
    fun byReceiptIds(receiptIds: List<String>): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM items")
    fun count(): Int

    @Query("DELETE FROM items")
    fun deleteAll()
}

@Dao
interface AdjustmentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertAll(adjustments: List<AdjustmentEntity>)

    @Query("DELETE FROM adjustments WHERE receipt_id = :receiptId")
    fun deleteByReceiptId(receiptId: String)

    @Query("SELECT * FROM adjustments WHERE receipt_id = :receiptId")
    fun byReceiptId(receiptId: String): List<AdjustmentEntity>

    @Query("SELECT * FROM adjustments")
    fun all(): List<AdjustmentEntity>

    @Query(
        """
        SELECT adjustments.* FROM adjustments
        INNER JOIN receipts ON adjustments.receipt_id = receipts.id
        WHERE receipts.deleted_at IS NULL AND receipts.date >= :from AND receipts.date <= :to
          AND (
            :transfers = 'include'
            OR (:transfers = 'exclude' AND receipts.kind <> 'transfer')
            OR (:transfers = 'only' AND receipts.kind = 'transfer')
          )
          AND (:hufOnly = 0 OR receipts.currency = 'HUF')
        """,
    )
    fun forRange(
        from: String,
        to: String,
        transfers: String,
        hufOnly: Int,
    ): List<AdjustmentEntity>

    @Query("SELECT COUNT(*) FROM adjustments")
    fun count(): Int

    @Query("DELETE FROM adjustments")
    fun deleteAll()
}

@Dao
interface StoreAliasDao {
    @Query("SELECT * FROM store_aliases ORDER BY raw COLLATE NOCASE")
    fun allOrdered(): List<StoreAliasEntity>

    @Query("SELECT * FROM store_aliases ORDER BY raw COLLATE NOCASE")
    fun allOrderedFlow(): Flow<List<StoreAliasEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIgnore(alias: StoreAliasEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(alias: StoreAliasEntity)

    @Query("DELETE FROM store_aliases WHERE raw = :raw")
    fun delete(raw: String)

    @Query("DELETE FROM store_aliases")
    fun deleteAll()

    @Query("SELECT COUNT(*) FROM store_aliases")
    fun count(): Int
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position ASC")
    fun allOrdered(): List<CategoryEntity>

    @Query("SELECT name FROM categories ORDER BY position ASC")
    fun names(): List<String>

    @Query("SELECT name FROM categories ORDER BY position ASC")
    fun namesFlow(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertAll(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories")
    fun deleteAll()

    @Query("SELECT COUNT(*) FROM categories")
    fun count(): Int
}

@Dao
interface SyncStateDao {
    @Query("SELECT value FROM sync_state WHERE key = :key")
    fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(state: SyncStateEntity)

    @Query("DELETE FROM sync_state WHERE key = :key")
    fun delete(key: String)

    @Query("DELETE FROM sync_state")
    fun deleteAll()

    @Query("SELECT COUNT(*) FROM sync_state")
    fun count(): Int
}

@Dao
interface PhotoUploadDao {
    @Query("SELECT key FROM photo_uploads")
    fun keys(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIgnore(upload: PhotoUploadEntity)

    @Query("DELETE FROM photo_uploads")
    fun deleteAll()

    @Query("SELECT COUNT(*) FROM photo_uploads")
    fun count(): Int
}

@Dao
interface BalanceEntryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entry: BalanceEntryEntity)

    @Update
    fun update(entry: BalanceEntryEntity)

    @Query("SELECT * FROM balance_entries WHERE deleted_at IS NULL ORDER BY at DESC, created_at DESC")
    fun liveOrdered(): List<BalanceEntryEntity>

    @Query("SELECT * FROM balance_entries WHERE id = :id")
    fun get(id: String): BalanceEntryEntity?

    @Query("SELECT * FROM balance_entries")
    fun all(): List<BalanceEntryEntity>

    @Query("SELECT * FROM balance_entries WHERE updated_at >= :since")
    fun updatedSince(since: Long): List<BalanceEntryEntity>

    @Query("DELETE FROM balance_entries")
    fun deleteAll()

    @Query("SELECT COUNT(*) FROM balance_entries")
    fun count(): Int

    @Query(
        "SELECT COUNT(*) || '|' || COALESCE(MAX(updated_at), 0) FROM balance_entries",
    )
    fun versionFlow(): Flow<String>
}

@Dao
interface CardDao {
    @Upsert
    fun save(card: CardEntity)

    @Query("SELECT * FROM cards WHERE id = :id")
    fun get(id: String): CardEntity?

    @Query("SELECT * FROM cards")
    fun all(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE updated_at >= :since")
    fun updatedSince(since: Long): List<CardEntity>

    @Query("SELECT COUNT(*) || '|' || COALESCE(MAX(updated_at), 0) FROM cards")
    fun versionFlow(): Flow<String>
}
