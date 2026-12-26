package com.snapspend.app.data

import com.snapspend.app.createTestDb
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.testDeps
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.receipt.StoreAlias
import com.snapspend.core.wallet.RawWalletNotification
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WalletDbTest {
    private lateinit var db: SnapSpendDatabase
    private lateinit var deps: RepoDeps

    private fun at(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int = 0,
    ): Long =
        ZonedDateTime
            .of(year, month, day, hour, minute, 0, 0, ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private val tesco =
        RawWalletNotification(
            key = "0|com.google.android.apps.walletnfcrel|1001|1650307023|11840",
            `when` = at(2026, 11, 28, 17, 43),
            title = "TESCO 44081 O:NKISZOLG",
            text = "HUF 958.00 with VISA Classic ••8061",
        )

    private fun scanned(over: ReceiptInput? = null): ReceiptInput =
        over
            ?: ReceiptInput(
                kind = ReceiptKind.SCANNED,
                store = "Tesco",
                date = "2026-11-28",
                time = "17:40",
                printedTotal = 958,
                cardLast4 = "3588",
                paymentMethod = "card",
                items =
                    listOf(
                        ItemInput(
                            nameEn = "Peanuts",
                            nameOriginal = "TS PIR.SOS FOLDIMOGY",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            unitPrice = 659,
                            lineTotal = 659,
                            category = "Snacks & Sweets",
                        ),
                        ItemInput(
                            nameEn = "Croissant",
                            nameOriginal = "7DAYS",
                            quantity = 1.0,
                            unit = ItemUnit.PCS,
                            unitPrice = 299,
                            lineTotal = 299,
                            category = "Bakery",
                        ),
                    ),
                adjustments = emptyList(),
            )

    @Before
    fun setUp() {
        db = createTestDb()
        deps = testDeps()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun savesAPaymentAsAnExpenseWithStoreTimeWalletLinkAndLastCategory() {
        createReceiptWithItems(db, scanned().copy(date = "2026-11-01", printedTotal = 500), deps)
        val out = importWalletPayment(db, tesco, deps)
        assertEquals(WalletImportKind.ADDED, out.kind)
        val r = getReceipt(db, out.id!!)!!
        assertEquals("manual", r.kind)
        assertEquals("Tesco", r.store)
        assertEquals("2026-11-28", r.date)
        assertEquals("17:43", r.time)
        assertEquals(958L, r.printedTotal)
        assertEquals("8061", r.cardLast4)
        assertEquals(tesco.key, r.walletKey)
        assertEquals("TESCO 44081 O:NKISZOLG", r.walletDescriptor)
        assertEquals("Snacks & Sweets", r.category)
        assertTrue(r.items.isEmpty())
        assertEquals(
            "28/11/2026\nTesco => 958 Ft\nTOTAL - 958 Ft",
            formatDailyLog(listOf(r.toReceiptData()), DailyLogOptions(grandTotal = false)),
        )
    }

    @Test
    fun savesEachNotificationOnceEvenAfterTheExpenseWasDeleted() {
        val first = importWalletPayment(db, tesco, deps)
        assertEquals(WalletImportKind.DUPLICATE, importWalletPayment(db, tesco, deps).kind)
        deleteReceipt(db, first.id!!, now = deps.now)
        assertEquals(WalletImportKind.DUPLICATE, importWalletPayment(db, tesco, deps).kind)
    }

    @Test
    fun linksToAnAlreadyScannedReceiptWithTheSameAmountWithinADay() {
        val id = createReceiptWithItems(db, scanned().copy(date = "2026-11-27"), deps)
        val out = importWalletPayment(db, tesco, deps)
        assertEquals(WalletImportKind.LINKED, out.kind)
        assertEquals(id, out.id)
        val r = getReceipt(db, id)!!
        assertEquals(tesco.key, r.walletKey)
        assertEquals(2, r.items.size)
        assertTrue(listNeedsReceipt(db).isEmpty())
    }

    @Test
    fun doesNotGuessWhenTwoReceiptsCouldMatch() {
        createReceiptWithItems(db, scanned(), deps)
        createReceiptWithItems(db, scanned().copy(store = "SPAR"), deps)
        assertEquals(WalletImportKind.ADDED, importWalletPayment(db, tesco, deps).kind)
    }

    @Test
    fun ignoresRefundsAndUnreadableLines() {
        val lines =
            listOf(
                walletJson(tesco.copy(key = "r", text = "Refund: HUF 958.00 to VISA ••8061")),
                "not json",
                """{"when":1}""",
                walletJson(tesco),
            )
        val out = importWalletQueue(db, lines, deps)
        assertEquals(
            listOf(
                WalletImportKind.REFUND,
                WalletImportKind.UNREADABLE,
                WalletImportKind.UNREADABLE,
                WalletImportKind.ADDED,
            ),
            out.map { it.kind },
        )
    }

    private fun payEuros(amount: String = "4.20"): String =
        importWalletPayment(
            db,
            tesco.copy(key = "eur", title = "CAFE WIEN 12", text = "EUR $amount with VISA ••8061"),
            deps,
        ).id!!

    @Test
    fun savesEurosInCents() {
        val r = getReceipt(db, payEuros())!!
        assertEquals(420L, r.printedTotal)
        assertEquals("EUR", r.currency)
        assertEquals(null, r.note)
        assertEquals(Currency.EUR, listNeedsReceipt(db).single().currency)
    }

    @Test
    fun savesUnknownCurrenciesWithZeroForintsAndANoteToFillIn() {
        val out = importWalletPayment(db, tesco.copy(key = "gbp", text = "GBP 4.20 with VISA ••8061"), deps)
        val r = getReceipt(db, out.id!!)!!
        assertEquals(0L, r.printedTotal)
        assertEquals("HUF", r.currency)
        assertTrue(Regex("GBP 4\\.2").containsMatchIn(r.note ?: ""))
    }

    @Test
    fun aEuroExpenseWithTheSameNumberIsNoDuplicateOfAForintPayment() {
        createReceiptWithItems(db, scanned().copy(currency = "EUR", printedTotal = 958), deps)
        val forints = importWalletPayment(db, tesco, deps)
        assertEquals("manual", getReceipt(db, forints.id!!)!!.kind)
        assertTrue(findWalletDuplicates(db, emptySet()).isEmpty())
        assertTrue(matchCandidates(db, forints.id, 7).isEmpty())
        val euro = listByDateRange(db, "0000-01-01", "9999-12-31", currencies = CurrencyFilter.ALL).single { it.currency == "EUR" }
        assertEquals(false, mergeWalletIntoReceipt(db, forints.id, euro.id))
    }

    @Test
    fun usesTheAliasTheOwnerSavedForADescriptor() {
        saveStoreAlias(db, StoreAlias("TESCO 44081 O:NKISZOLG", "Tesco Extra"))
        val out = importWalletPayment(db, tesco, deps)
        assertEquals("Tesco Extra", getReceipt(db, out.id!!)!!.store)
    }

    @Test
    fun findsTheWalletExpenseANewReceiptBelongsToAndNearMatches() {
        val w = importWalletPayment(db, tesco, deps)
        val exact = walletCandidatesFor(db, "Tesco", "2026-11-29", 958)
        assertEquals(listOf(w.id), exact.exact.map { it.id })
        assertEquals(958L, exact.exact.single().total)
        assertTrue(exact.near.isEmpty())
        val near = walletCandidatesFor(db, "Tesco", "2026-11-28", 1000)
        assertEquals(listOf(w.id), near.near.map { it.id })
        val none = walletCandidatesFor(db, "SPAR", "2026-11-28", 1000)
        assertTrue(none.exact.isEmpty())
        assertTrue(none.near.isEmpty())
    }

    @Test
    fun attachingAReceiptFillsTheWalletExpenseAndKeepsPaymentTimeAndLink() {
        val w = importWalletPayment(db, tesco, deps)
        assertTrue(attachReceiptToWallet(db, w.id!!, scanned().copy(store = "Tesco Extra"), deps))
        val r = getReceipt(db, w.id)!!
        assertEquals("scanned", r.kind)
        assertEquals("Tesco Extra", r.store)
        assertEquals("17:43", r.time)
        assertEquals(tesco.key, r.walletKey)
        assertEquals(958L, r.printedTotal)
        assertEquals(2, r.items.size)
        assertTrue(listNeedsReceipt(db).isEmpty())
        assertEquals("Other", lastCategoryForStore(db, "nowhere"))
    }

    @Test
    fun willNotAttachToSomethingThatIsNotAWalletExpense() {
        val id = createReceiptWithItems(db, scanned(), deps)
        assertFalse(attachReceiptToWallet(db, id, scanned(), deps))
    }

    private fun paymentThenReceipt(): Pair<String, String> {
        val w =
            importWalletPayment(
                db,
                tesco.copy(
                    key = "k550",
                    title = "Kohinoor Debrecen",
                    text = "HUF 550.00 with VISA ••8061",
                ),
                deps,
            )
        assertEquals(WalletImportKind.ADDED, w.kind)
        val receiptId =
            createReceiptWithItems(
                db,
                scanned().copy(
                    store = "Kohinoor Bazár Kft.",
                    time = "11:19",
                    printedTotal = 550,
                    items =
                        listOf(
                            ItemInput(
                                nameEn = "Apna baba orange",
                                nameOriginal = null,
                                quantity = 1.0,
                                unit = ItemUnit.PCS,
                                unitPrice = 550,
                                lineTotal = 550,
                                category = "Drinks",
                            ),
                        ),
                ),
                deps,
            )
        return w.id!! to receiptId
    }

    @Test
    fun noReceiptTakesAPaymentOffNeedsReceiptSyncsAndCanBeUndone() {
        val w = importWalletPayment(db, tesco, deps)
        val before = getReceipt(db, w.id!!)!!.updatedAt
        assertTrue(setWalletNoReceipt(db, w.id, true, now = deps.now))
        assertTrue(listNeedsReceipt(db).isEmpty())
        val r = getReceipt(db, w.id)!!
        assertEquals(true, r.walletNoReceipt)
        assertTrue(r.updatedAt > before)
        assertEquals(true, receiptDocs(db).first { it.id == w.id }.walletNoReceipt)
        assertTrue(setWalletNoReceipt(db, w.id, false, now = deps.now))
        assertEquals(1, listNeedsReceipt(db).size)
    }

    @Test
    fun noReceiptOnlyAppliesToWalletExpensesWithoutAReceipt() {
        val id = createReceiptWithItems(db, scanned(), deps)
        assertFalse(setWalletNoReceipt(db, id, true, now = deps.now))
    }

    @Test
    fun findsAPaymentWhoseReceiptWasSavedWithoutBeingLinked() {
        val (walletId, receiptId) = paymentThenReceipt()
        val dups = findWalletDuplicates(db)
        assertEquals(1, dups.size)
        assertEquals(walletId, dups[0].wallet.id)
        assertEquals(listOf(receiptId), dups[0].receipts.map { it.id })
        assertTrue(findWalletDuplicates(db, setOf("$walletId|$receiptId")).isEmpty())
        setWalletNoReceipt(db, walletId, true, now = deps.now)
        assertTrue(findWalletDuplicates(db).isEmpty())
    }

    @Test
    fun ignoresReceiptsWithAnotherAmountOrMoreThanADayAway() {
        importWalletPayment(db, tesco, deps)
        createReceiptWithItems(db, scanned().copy(printedTotal = 959), deps)
        createReceiptWithItems(db, scanned().copy(date = "2026-11-26"), deps)
        assertTrue(findWalletDuplicates(db).isEmpty())
    }

    @Test
    fun mergingKeepsTheReceiptAddsTheWalletLinkAndTimeDeletesTheCopyOnce() {
        val (walletId, receiptId) = paymentThenReceipt()
        assertTrue(mergeWalletIntoReceipt(db, walletId, receiptId, now = deps.now))
        val r = getReceipt(db, receiptId)!!
        assertEquals("scanned", r.kind)
        assertEquals("Kohinoor Bazár Kft.", r.store)
        assertEquals("17:43", r.time)
        assertEquals("k550", r.walletKey)
        assertEquals("Kohinoor Debrecen", r.walletDescriptor)
        assertEquals(550L, r.printedTotal)
        assertEquals(1, r.items.size)
        assertNull(getReceipt(db, walletId))
        assertTrue(listNeedsReceipt(db).isEmpty())
        assertTrue(findWalletDuplicates(db).isEmpty())
        assertTrue(listStoreAliases(db).contains(StoreAlias("Kohinoor Debrecen", "Kohinoor Bazár Kft.")))
        val again =
            importWalletPayment(
                db,
                tesco.copy(
                    key = "k550",
                    title = "Kohinoor Debrecen",
                    text = "HUF 550.00 with VISA ••8061",
                ),
                deps,
            )
        assertEquals(WalletImportKind.DUPLICATE, again.kind)
        assertFalse(mergeWalletIntoReceipt(db, walletId, receiptId, now = deps.now))
    }

    @Test
    fun willNotMergeIntoAReceiptThatAlreadyHasAWalletPayment() {
        val linkedId = createReceiptWithItems(db, scanned(), deps)
        importWalletPayment(db, tesco, deps)
        val w =
            importWalletPayment(
                db,
                tesco.copy(key = "other", text = "HUF 958.00 with VISA ••8061"),
                deps,
            )
        assertEquals(WalletImportKind.ADDED, w.kind)
        assertFalse(mergeWalletIntoReceipt(db, w.id!!, linkedId, now = deps.now))
    }

    @Test
    fun matchCandidatesWithinChosenDaysSameAmountFirstWithItemsAndPhotos() {
        val (walletId, receiptId) = paymentThenReceipt()
        val other = createReceiptWithItems(db, scanned().copy(store = "SPAR", printedTotal = 1985), deps)
        val weekAgo = createReceiptWithItems(db, scanned().copy(date = "2026-11-22"), deps)
        assertEquals(listOf(receiptId, other), matchCandidates(db, walletId).map { it.id })
        val week = matchCandidates(db, walletId, 7)
        assertEquals(listOf(receiptId, other, weekAgo), week.map { it.id })
        assertEquals(1, week[0].items.size)
        assertFalse(week.any { it.walletKey != null })
    }

    private fun walletJson(raw: RawWalletNotification): String =
        JsonObject(
            mapOf(
                "key" to JsonPrimitive(raw.key ?: ""),
                "when" to JsonPrimitive(raw.`when`),
                "title" to JsonPrimitive(raw.title),
                "text" to JsonPrimitive(raw.text),
            ),
        ).toString()
}
