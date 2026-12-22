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
        CardEntity::class,
    ],
    version = 4,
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

    abstract fun cardDao(): CardDao

    companion object {
        const val NAME = "snapspend-room.db"

        fun build(context: Context): SnapSpendDatabase =
            Room
                .databaseBuilder(context.applicationContext, SnapSpendDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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

/** Cards the owner can add and edit (D134). A card's numbers move from its latest "set" entry to the card. */
val MIGRATION_2_3 =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE cards (id TEXT NOT NULL, name TEXT, color TEXT, numbers TEXT, " +
                    "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, removed_at INTEGER, PRIMARY KEY(id))",
            )
            db.execSQL(
                "INSERT INTO cards (id, numbers, created_at, updated_at) " +
                    "SELECT card, card_numbers, created_at, updated_at FROM balance_entries AS e " +
                    "WHERE card_numbers IS NOT NULL AND id = (SELECT id FROM balance_entries " +
                    "WHERE card = e.card AND kind = 'set' AND deleted_at IS NULL ORDER BY at DESC, created_at DESC LIMIT 1)",
            )
            // SQLite on older phones can't drop a column, so the table is made again without it.
            db.execSQL(
                "CREATE TABLE balance_entries_new (id TEXT NOT NULL, kind TEXT NOT NULL, amount INTEGER NOT NULL, " +
                    "note TEXT, at INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, " +
                    "deleted_at INTEGER, card TEXT NOT NULL DEFAULT 'erste', currency TEXT NOT NULL DEFAULT 'HUF', " +
                    "PRIMARY KEY(id))",
            )
            val columns = "id, kind, amount, note, at, created_at, updated_at, deleted_at, card, currency"
            db.execSQL("INSERT INTO balance_entries_new ($columns) SELECT $columns FROM balance_entries")
            db.execSQL("DROP TABLE balance_entries")
            db.execSQL("ALTER TABLE balance_entries_new RENAME TO balance_entries")
        }
    }

/** A second colour and the text colour of a card (D136). */
val MIGRATION_3_4 =
    object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE cards ADD COLUMN color2 TEXT")
            db.execSQL("ALTER TABLE cards ADD COLUMN ink TEXT")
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
