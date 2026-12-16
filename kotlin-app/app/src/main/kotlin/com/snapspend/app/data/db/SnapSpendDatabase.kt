package com.snapspend.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.items.NON_SHOP_CATEGORIES

@Database(
    entities = [
        ReceiptEntity::class,
        ItemEntity::class,
        AdjustmentEntity::class,
        StoreAliasEntity::class,
        CategoryEntity::class,
        SyncStateEntity::class,
        PhotoUploadEntity::class,
        BalanceEntryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class SnapSpendDatabase : RoomDatabase() {
    abstract fun receiptDao(): ReceiptDao

    abstract fun itemDao(): ItemDao

    abstract fun adjustmentDao(): AdjustmentDao

    abstract fun storeAliasDao(): StoreAliasDao

    abstract fun categoryDao(): CategoryDao

    abstract fun syncStateDao(): SyncStateDao

    abstract fun photoUploadDao(): PhotoUploadDao

    abstract fun balanceEntryDao(): BalanceEntryDao

    companion object {
        const val NAME = "snapspend-room.db"

        fun build(context: Context): SnapSpendDatabase =
            Room
                .databaseBuilder(context.applicationContext, SnapSpendDatabase::class.java, NAME)
                .addCallback(SeedCallback)
                .build()

        fun inMemory(context: Context): SnapSpendDatabase =
            Room
                .inMemoryDatabaseBuilder(context.applicationContext, SnapSpendDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(SeedCallback)
                .build()
    }
}

/** New Room databases get the same initial list and alias as the old app's migrations. */
object SeedCallback : RoomDatabase.Callback() {
    private val initialCategories: List<String> =
        DEFAULT_CATEGORIES.filter { it !in NON_SHOP_CATEGORIES }

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        initialCategories.forEachIndexed { position, name ->
            db.execSQL(
                "INSERT INTO categories (name, position) VALUES (?, ?)",
                arrayOf<Any>(name, position),
            )
        }
        db.execSQL(
            "INSERT OR IGNORE INTO store_aliases (raw, canonical) VALUES (?, ?)",
            arrayOf<Any>("INTERSPAR", "SPAR (Interspar)"),
        )
    }
}
