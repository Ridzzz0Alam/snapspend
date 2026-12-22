package com.snapspend.app.data

import android.database.sqlite.SQLiteDatabase
import com.snapspend.app.dailytotal.DailyTotalNotifier
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Card balances (D130) in a real database file: the 1 to 2 migration and the 23:30 notification. */
@RunWith(RobolectricTestRunner::class)
class CardBalanceDbTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = context.getDatabasePath(SnapSpendDatabase.NAME)
    private var db: SnapSpendDatabase? = null

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(SnapSpendDatabase.NAME)
    }

    private fun at(day: Int): Long =
        ZonedDateTime
            .of(2026, 12, day, 12, 0, 0, 0, ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun paid(
        total: Long,
        last4: String?,
    ) = ReceiptInput(
        kind = ReceiptKind.MANUAL,
        store = "Shop",
        date = "2026-12-05",
        time = "10:00",
        printedTotal = total,
        cardLast4 = last4,
        paymentMethod = "card",
        note = null,
        category = "Other",
        items = emptyList(),
        adjustments = emptyList(),
    )

    /** The database exactly as version 1 made it, from Room's exported schema. */
    private fun createVersion1() {
        val schema =
            Json
                .parseToJsonElement(File("schemas/${SnapSpendDatabase::class.java.name}/1.json").readText())
                .jsonObject
                .getValue("database")
                .jsonObject
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                val sql =
                    listOf(entity.getValue("createSql")) +
                        (entity["indices"]?.jsonArray ?: emptyList()).map { it.jsonObject.getValue("createSql") }
                sql.forEach { old.execSQL(it.jsonPrimitive.content.replace("\${TABLE_NAME}", table)) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            old.execSQL(
                "INSERT INTO balance_entries (id, kind, amount, note, at, created_at, updated_at, deleted_at) " +
                    "VALUES ('old', 'set', 78000, 'Bank', ${at(1)}, 5, 6, NULL)",
            )
            old.version = 1
        }
    }

    /** The app's own builder doesn't allow queries on the main thread. */
    private fun offMainThread(block: () -> Unit) = runBlocking(Dispatchers.IO) { block() }

    @Test
    fun anExistingBalanceBecomesErstes() =
        offMainThread {
            createVersion1()
            // The notification may fire after an update, before the app has opened the database.
            assertEquals(78_000L, DailyTotalNotifier.mainBalance(context)?.summary?.balance)
            val opened = SnapSpendDatabase.build(context).also { db = it }
            val entry = opened.balanceEntryDao().all().single()
            assertEquals(listOf("erste", "HUF", null, "Bank"), listOf(entry.card, entry.currency, entry.cardNumbers, entry.note))
            assertEquals(78_000L, getBalance(opened)!!.balance)
        }

    @Test
    fun homeAndTheNotificationShowOnlyErste() =
        offMainThread {
            val opened = SnapSpendDatabase.build(context).also { db = it }
            val deps = testDeps(at(1))
            assertNull(DailyTotalNotifier.mainBalance(context))
            addBalanceEntry(opened, BalanceKind.SET, 100_000, at = at(1), deps = deps)
            addBalanceEntry(
                opened,
                BalanceKind.SET,
                20_000,
                at = at(2),
                deps = deps,
                card = BalanceCard.WISE,
                currency = Currency.EUR,
                cardNumbers = "4321",
            )
            createReceiptWithItems(opened, paid(1_000, "8061"), deps)
            createReceiptWithItems(opened, paid(9_000, "4321"), deps)
            createReceiptWithItems(opened, paid(1_250, "4321").copy(currency = "EUR"), deps)
            assertEquals(99_000L, getBalance(opened)!!.balance)
            assertEquals(99_000L, DailyTotalNotifier.mainBalance(context)?.summary?.balance)
            val wise = getCardBalances(opened).first { it.card == BalanceCard.WISE }
            assertEquals(18_750L, wise.summary!!.balance)
            assertEquals(mapOf(Currency.HUF to 9_000L), wise.notCounted)
            // Sync and backups carry the card with the entry.
            val doc =
                opened
                    .balanceEntryDao()
                    .all()
                    .first { it.card == "wise" }
                    .toDoc()
            assertEquals("4321", doc.cardNumbers)
            assertEquals("wise", doc.toEntity().card)
            assertEquals("EUR", doc.toEntity().currency)
            // Another default card: Home and the notification follow it.
            addBalanceEntry(opened, BalanceKind.DEFAULT, 0, at = at(6), deps = deps, card = BalanceCard.WISE)
            assertEquals(BalanceCard.WISE, getMainBalance(opened).card)
            assertEquals(18_750L, DailyTotalNotifier.mainBalance(context)?.summary?.balance)
            assertEquals(
                "default",
                opened
                    .balanceEntryDao()
                    .all()
                    .last { it.amount == 0L }
                    .toDoc()
                    .kind,
            )
        }
}
