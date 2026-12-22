package com.snapspend.app.data

import android.database.sqlite.SQLiteDatabase
import com.snapspend.app.dailytotal.DailyTotalNotifier
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.balance.BUILT_IN_CARDS
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.INK_DARK
import com.snapspend.core.balance.MainBalance
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.totals.OtherTotal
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

/** Card balances (D130) in a real database file: the migrations and the 23:30 notification. */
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

    /** The database exactly as an older version made it, from Room's exported schema. */
    private fun createVersion(
        version: Int,
        fill: (SQLiteDatabase) -> Unit,
    ) {
        val schema =
            Json
                .parseToJsonElement(File("schemas/${SnapSpendDatabase::class.java.name}/$version.json").readText())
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
            fill(old)
            old.version = version
        }
    }

    /** The app's own builder doesn't allow queries on the main thread. */
    private fun offMainThread(block: () -> Unit) = runBlocking(Dispatchers.IO) { block() }

    @Test
    fun anExistingBalanceBecomesErstes() =
        offMainThread {
            createVersion(1) { old ->
                old.execSQL(
                    "INSERT INTO balance_entries (id, kind, amount, note, at, created_at, updated_at, deleted_at) " +
                        "VALUES ('old', 'set', 78000, 'Bank', ${at(1)}, 5, 6, NULL)",
                )
            }
            // The notification may fire after an update, before the app has opened the database.
            assertEquals(78_000L, DailyTotalNotifier.mainBalance(context)?.total)
            val opened = SnapSpendDatabase.build(context).also { db = it }
            val entry = opened.balanceEntryDao().all().single()
            assertEquals(listOf("erste", "HUF", "Bank", at(1)), listOf(entry.card, entry.currency, entry.note, entry.at))
            assertEquals(78_000L, getBalance(opened)!!.balance)
        }

    @Test
    fun cardNumbersMoveFromTheLatestBalanceToTheCard() =
        offMainThread {
            createVersion(2) { old ->
                listOf(
                    "('a', 'set', 100, ${at(1)}, 1, 1, NULL, 'wise', 'EUR', '1111')",
                    "('b', 'set', 200, ${at(2)}, 2, 2, NULL, 'wise', 'EUR', '4321')",
                    "('c', 'set', 300, ${at(3)}, 3, 3, 9, 'wise', 'EUR', '9999')",
                    "('d', 'set', 400, ${at(1)}, 4, 4, NULL, 'erste', 'HUF', NULL)",
                ).forEach {
                    old.execSQL(
                        "INSERT INTO balance_entries (id, kind, amount, at, created_at, updated_at, deleted_at, " +
                            "card, currency, card_numbers) VALUES $it",
                    )
                }
            }
            val opened = SnapSpendDatabase.build(context).also { db = it }
            assertEquals(listOf("wise" to "4321"), opened.cardDao().all().map { it.id to it.numbers })
            assertEquals(4, opened.balanceEntryDao().all().size)
            assertEquals(listOf("8061"), listCards(opened).first { it.id == "erste" }.numbers)
        }

    @Test
    fun aCardFromBeforeTheTextColourKeepsItsLook() =
        offMainThread {
            createVersion(3) { old ->
                old.execSQL(
                    "INSERT INTO cards (id, name, color, numbers, created_at, updated_at) " +
                        "VALUES ('a', 'OTP', '#15803D', '1234', 1, 2)",
                )
            }
            val opened = SnapSpendDatabase.build(context).also { db = it }
            val card = listCards(opened).first { it.id == "a" }
            assertEquals(listOf("OTP", "#15803D", null, null), listOf(card.title, card.color, card.color2, card.ink))
        }

    @Test
    fun anAddedCardIsPaidWithEditedRemovedAndSynced() =
        offMainThread {
            val opened = SnapSpendDatabase.build(context).also { db = it }
            val deps = testDeps(at(1))
            val id = saveCard(opened, null, " OTP ", "#15803D", "1234, 5678", deps)
            addBalanceEntry(opened, BalanceKind.SET, 50_000, at = at(1), deps = deps, card = id)
            createReceiptWithItems(opened, paid(9_000, "5678"), deps)

            fun otp() = getCardBalances(opened).firstOrNull { it.card.id == id }
            assertEquals(listOf("OTP", 41_000L), listOf(otp()?.card?.title, otp()?.summary?.balance))
            // The notification knows the card too.
            addBalanceEntry(opened, BalanceKind.DEFAULT, 0, at = at(6), deps = deps, card = id)
            assertEquals(41_000L, DailyTotalNotifier.mainBalance(context)?.total)

            saveCard(opened, id, "OTP Junior", "#1D4ED8", "5678", testDeps(at(7)), color2 = "#6D28D9", ink = INK_DARK)
            assertEquals(listOf("#6D28D9", INK_DARK), listOf(otp()?.card?.color2, otp()?.card?.ink))
            assertEquals("OTP Junior", otp()?.card?.title)
            setCardRemoved(opened, id, true) { at(8) }
            assertNull(otp())
            assertEquals("erste", getDefaultCard(opened).card.id)
            assertNull(DailyTotalNotifier.mainBalance(context), "Erste has no balance yet")

            // Another phone gets the same cards from sync or from a backup.
            val docs = collectOutgoing(opened)
            val backup = buildBackup(opened)
            for (fill in listOf<(SnapSpendDatabase) -> Unit>({ applyIncoming(it, docs) }, { mergeBackup(it, backup) })) {
                val other = SnapSpendDatabase.inMemory(context)
                fill(other)
                assertEquals(listCards(opened), listCards(other))
                setCardRemoved(other, id, false) { at(9) }
                assertEquals(41_000L, getMainBalance(other)?.total)
                // An older copy doesn't undo it.
                applyIncoming(other, docs)
                assertEquals(id, getDefaultCard(other).card.id)
                other.close()
            }
        }

    @Test
    fun aBuiltInCardCanBeRenamedAndKeepsItsDesignAndNumbers() =
        offMainThread {
            val opened = SnapSpendDatabase.build(context).also { db = it }
            setCardRemoved(opened, "wise", true)
            setCardRemoved(opened, "wise", false)
            assertEquals(BUILT_IN_CARDS, listCards(opened))
            saveCard(opened, "erste", "Erste", null, "8061")
            assertNull(opened.cardDao().get("erste")!!.name)
            saveCard(opened, "erste", "Main", null, "8061")
            assertEquals(listOf("Main", null), listCards(opened).first { it.id == "erste" }.let { listOf(it.title, it.color) })
        }

    @Test
    fun homeAndTheNotificationShowAllCardsTogether() =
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
                card = "wise",
                currency = Currency.EUR,
            )
            saveCard(opened, "wise", "Wise", null, "4321", deps)
            createReceiptWithItems(opened, paid(1_000, "8061"), deps)
            createReceiptWithItems(opened, paid(9_000, "4321"), deps)
            createReceiptWithItems(opened, paid(1_250, "4321").copy(currency = "EUR"), deps)
            assertEquals(99_000L, getBalance(opened)!!.balance)
            val main = MainBalance(99_000, Currency.HUF, listOf(OtherTotal(Currency.EUR, 18_750)))
            assertEquals(main, getMainBalance(opened))
            assertEquals(main, DailyTotalNotifier.mainBalance(context))
            val wise = getCardBalances(opened).first { it.card.id == "wise" }
            assertEquals(18_750L, wise.summary!!.balance)
            assertEquals(mapOf(Currency.HUF to 9_000L), wise.notCounted)
            // Sync and backups carry the card with the entry.
            val doc =
                opened
                    .balanceEntryDao()
                    .all()
                    .first { it.card == "wise" }
                    .toDoc()
            assertEquals("wise", doc.toEntity().card)
            assertEquals("EUR", doc.toEntity().currency)
            // Another default card holds the same money. One that got its balance earlier than Erste counts in full.
            addBalanceEntry(opened, BalanceKind.DEFAULT, 0, at = at(6), deps = deps, card = "wise")
            assertEquals("wise", getDefaultCard(opened).card.id)
            assertEquals(main, DailyTotalNotifier.mainBalance(context))
            addBalanceEntry(opened, BalanceKind.SET, 10_000, at = at(1) - 86_400_000L, deps = deps, card = "revolut")
            assertEquals(109_000L, getMainBalance(opened)?.total)
            assertEquals(getMainBalance(opened), DailyTotalNotifier.mainBalance(context))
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
