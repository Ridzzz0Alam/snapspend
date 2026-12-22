package com.snapspend.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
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
    version = 2,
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
                .addMigrations(MIGRATION_1_2)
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

/** A balance per card (D130). Everything saved so far belongs to the main card, Erste. */
val MIGRATION_1_2 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE balance_entries ADD COLUMN card TEXT NOT NULL DEFAULT 'erste'")
            db.execSQL("ALTER TABLE balance_entries ADD COLUMN currency TEXT NOT NULL DEFAULT 'HUF'")
            db.execSQL("ALTER TABLE balance_entries ADD COLUMN card_numbers TEXT")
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
