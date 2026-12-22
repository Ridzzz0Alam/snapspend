package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.sync.BalanceDoc
import com.snapspend.core.sync.CardDoc
import com.snapspend.core.sync.SyncJson
import com.snapspend.core.sync.balanceDocProblem
import com.snapspend.core.sync.cardDocProblem
import com.snapspend.core.totals.OtherTotal
import kotlinx.serialization.encodeToString
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WISE = "wise"
private const val REVOLUT = "revolut"

class BalanceCardsTest {
    private fun at(day: Int): Long =
        LocalDateTime
            .of(2026, 12, day, 12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun entry(
        card: String,
        amount: Long,
        day: Int = 1,
        kind: BalanceKind = BalanceKind.SET,
        currency: Currency = Currency.HUF,
    ) = BalanceEntry("$card$day$kind", kind, amount, null, at(day), null, card, currency)

    /** The built-in cards, with these numbers. */
    private fun cards(vararg numbers: Pair<String, String>) =
        balanceCards(numbers.map { (id, own) -> SavedCard(id, null, null, own, null, 1) })

    private fun paid(
        total: Long,
        last4: String? = null,
        currency: Currency = Currency.HUF,
        transfer: Boolean = false,
        day: Int = 5,
    ) = BalanceExpense("2026-12-%02d".format(day), "10:00", 0, total, last4, currency, transfer)

    private fun List<CardBalance>.of(card: String) = first { it.card.id == card }

    @Test
    fun withOnlyErsteEveryForintExpenseLowersItAsBefore() {
        val all =
            computeCardBalances(
                listOf(entry(ERSTE_ID, 100_000)),
                listOf(paid(1_000, "8061"), paid(2_000, "3588"), paid(3_000), paid(4_000, "9999"), paid(5_000, transfer = true)),
                cards(),
            )
        assertEquals(85_000L, all.of(ERSTE_ID).summary!!.balance)
        assertNull(all.of(WISE).summary)
        assertEquals(listOf("Skrill", "Wise", "Revolut", "Erste"), all.map { it.card.title })
    }

    @Test
    fun anExpenseLowersOnlyTheCardWithItsNumber() {
        val all =
            computeCardBalances(
                listOf(
                    entry(ERSTE_ID, 100_000),
                    entry(REVOLUT, 50_000),
                    entry(REVOLUT, 10_000, day = 2, kind = BalanceKind.ADD),
                ),
                listOf(paid(1_000, "1234"), paid(2_000, "5678"), paid(4_000, "8061"), paid(500, "1234", transfer = true)),
                cards(REVOLUT to "1234,5678"),
            )
        assertEquals(56_500L, all.of(REVOLUT).summary!!.balance)
        assertEquals(96_000L, all.of(ERSTE_ID).summary!!.balance)
    }

    @Test
    fun anotherCurrencyIsReportedAndNeverTakenOff() {
        val wise =
            computeCardBalances(
                listOf(
                    entry(ERSTE_ID, 100_000),
                    entry(WISE, 20_000, currency = Currency.EUR),
                ),
                listOf(paid(1_250, "4321", Currency.EUR), paid(3_000, "4321"), paid(700, "4321", day = 1)),
                cards(WISE to "4321"),
            )
        assertEquals(18_750L, wise.of(WISE).summary!!.balance)
        assertEquals(mapOf(Currency.HUF to 3_000L), wise.of(WISE).notCounted)
        assertEquals(100_000L, wise.of(ERSTE_ID).summary!!.balance)
    }

    @Test
    fun aNewDefaultCardPaysOnlyFromThenOn() {
        val entries =
            listOf(
                entry(ERSTE_ID, 100_000),
                entry(REVOLUT, 50_000),
                entry(REVOLUT, 0, day = 6, kind = BalanceKind.DEFAULT),
            )
        val all =
            computeCardBalances(
                entries,
                listOf(
                    paid(1_000),
                    paid(2_000, day = 7),
                    paid(3_000, transfer = true, day = 7),
                    paid(4_000, "9999", day = 7),
                    paid(500, "8061", day = 7),
                    paid(700, "3588", day = 7),
                ),
                cards(REVOLUT to "1234"),
            )
        assertEquals(41_000L, all.of(REVOLUT).summary!!.balance)
        assertEquals(97_800L, all.of(ERSTE_ID).summary!!.balance)
        assertEquals(listOf(REVOLUT), all.filter { it.isDefault }.map { it.card.id })
        // Deleting the change brings the earlier default back.
        val undone = entries.map { if (it.kind == BalanceKind.DEFAULT) it.copy(deletedAt = 9) else it }
        assertEquals(ERSTE_ID, defaultCard(undone, cards()).id)
    }

    @Test
    fun ersteCanBeInAnotherCurrencyToo() {
        val erste =
            computeCardBalances(
                listOf(entry(ERSTE_ID, 100_000), entry(ERSTE_ID, 25_000, day = 3, currency = Currency.EUR)),
                listOf(paid(1_000), paid(500, currency = Currency.EUR)),
                cards(),
            ).of(ERSTE_ID)
        assertEquals(24_500L, erste.summary!!.balance)
        assertEquals(mapOf(Currency.HUF to 1_000L), erste.notCounted)
    }

    @Test
    fun cardNumbersAreFourDigitsAndBelongToOneCard() {
        val cards = cards(REVOLUT to "1234")
        assertEquals(listOf("1234", "5678"), parseCardNumbers(" 1234, 5678 ,1234"))
        assertEquals(emptyList(), parseCardNumbers(""))
        assertNull(parseCardNumbers("12345"))
        assertNull(cardNumbersProblem(REVOLUT, "1234", cards))
        assertEquals("1234 is already your Revolut card.", cardNumbersProblem(WISE, "1234", cards))
        assertEquals("3588 is already your Erste card.", cardNumbersProblem(null, "3588", cards))
        assertNotNull(cardNumbersProblem(WISE, "12", cards))
    }

    @Test
    fun aSavedCardChangesABuiltInOneOrIsAddedAfterThem() {
        val cards =
            balanceCards(
                listOf(
                    SavedCard("b", "Cash card", "#000000", "", null, 20),
                    SavedCard("a", "OTP", "#15803D", "1111", null, 10),
                    SavedCard(WISE, "Wise EUR", null, null, 5, 30),
                ),
            )
        assertEquals(listOf("Skrill", "Wise EUR", "Revolut", "Erste", "OTP", "Cash card"), cards.map { it.title })
        assertEquals(listOf(WISE), cards.filter { it.removed }.map { it.id })
        assertEquals(listOf("8061"), cards.first { it.id == ERSTE_ID }.numbers)
        assertNotNull(cardProblem(null, " ", "", cards))
        assertEquals("You already have a card named otp.", cardProblem(null, "otp", "", cards))
        assertNull(cardProblem("a", "OTP", "1111", cards))
        assertNull(cardProblem(null, "Wise EUR", "", cards), "a removed card's name is free")
    }

    @Test
    fun aRemovedCardIsHiddenAndKeepsWhatItPaid() {
        val removed = balanceCards(listOf(SavedCard(REVOLUT, null, null, "1234", 9, 1)))
        val entries = listOf(entry(ERSTE_ID, 100_000), entry(REVOLUT, 50_000))
        val paid = listOf(paid(1_000, "1234"), paid(2_000))
        val all = computeCardBalances(entries, paid, removed)
        assertEquals(listOf("skrill", WISE, ERSTE_ID), all.map { it.card.id })
        assertEquals(98_000L, all.of(ERSTE_ID).summary!!.balance)
        // Back again, with the expense still on it.
        val back = computeCardBalances(entries, paid, cards(REVOLUT to "1234"))
        assertEquals(49_000L, back.of(REVOLUT).summary!!.balance)
    }

    @Test
    fun aNumberOfARemovedCardCanMoveToANewCard() {
        val cards =
            balanceCards(listOf(SavedCard(REVOLUT, null, null, "1234", 9, 1), SavedCard("new", "New", "#000000", "1234", null, 2)))
        val all = computeCardBalances(listOf(entry("new", 10_000)), listOf(paid(1_000, "1234")), cards)
        assertEquals(9_000L, all.of("new").summary!!.balance)
    }

    @Test
    fun thereIsAlwaysOneDefaultCardEvenWhenThePickedOneIsGone() {
        val entries =
            listOf(entry(ERSTE_ID, 100_000), entry(REVOLUT, 50_000), entry(REVOLUT, 0, day = 3, kind = BalanceKind.DEFAULT))
        val gone = balanceCards(listOf(SavedCard(REVOLUT, null, null, null, 9, 1)))
        val all = computeCardBalances(entries, listOf(paid(1_000)), gone)
        assertEquals(listOf(ERSTE_ID), all.filter { it.isDefault }.map { it.card.id })
        assertEquals(99_000L, all.of(ERSTE_ID).summary!!.balance)
        val unknown = entries + entry("not synced yet", 0, day = 4, kind = BalanceKind.DEFAULT)
        assertEquals(ERSTE_ID, defaultCard(unknown, cards()).id)
        val noneLeft = balanceCards(BUILT_IN_CARDS.map { SavedCard(it.id, null, null, null, 9, 1) })
        assertEquals(listOf(ERSTE_ID), computeCardBalances(entries, emptyList(), noneLeft).map { it.card.id })
    }

    @Test
    fun aRemovedDefaultCardKeepsWhatItPaidUntilThen() {
        val entries =
            listOf(entry(ERSTE_ID, 100_000), entry(REVOLUT, 50_000), entry(REVOLUT, 0, day = 3, kind = BalanceKind.DEFAULT))
        val gone = balanceCards(listOf(SavedCard(REVOLUT, null, null, null, at(6), 1)))
        val all = computeCardBalances(entries, listOf(paid(1_000), paid(200, day = 7)), gone)
        assertEquals(99_800L, all.of(ERSTE_ID).summary!!.balance)
    }

    @Test
    fun aCardDocumentIsChecked() {
        val doc = CardDoc("a", "OTP", "#15803D", "1234,5678", 1, 2, null)
        assertEquals(doc, SyncJson.decodeFromString(CardDoc.serializer(), SyncJson.encodeToString(doc)))
        assertNull(cardDocProblem(doc))
        assertNull(cardDocProblem(CardDoc(WISE, null, null, null, 1, 2, 3)))
        assertNotNull(cardDocProblem(doc.copy(color = "green")))
        assertNotNull(cardDocProblem(doc.copy(numbers = "12")))
        assertNotNull(cardDocProblem(doc.copy(name = " ")))
        assertFalse("color2" in SyncJson.encodeToString(doc) || "ink" in SyncJson.encodeToString(doc))
        val look = doc.copy(color2 = "#6D28D9", ink = INK_DARK)
        assertEquals(look, SyncJson.decodeFromString(CardDoc.serializer(), SyncJson.encodeToString(look)))
        assertNull(cardDocProblem(look))
        assertNotNull(cardDocProblem(look.copy(color2 = "red")))
        assertNotNull(cardDocProblem(look.copy(ink = "red")))
    }

    @Test
    fun theMainBalanceIsAllCardsTogether() {
        fun main(vararg entries: BalanceEntry) = mainBalance(computeCardBalances(entries.toList(), listOf(paid(1_000)), cards()))
        assertNull(main())
        val erste = entry(ERSTE_ID, 13_072)
        val revolut = entry(REVOLUT, 3_867)
        assertEquals(MainBalance(15_939, Currency.HUF, emptyList()), main(erste, revolut))
        // Money on a card in another currency isn't converted, and a balance below zero counts too.
        val wise = entry(WISE, 1_250, currency = Currency.EUR)
        val owed = entry("skrill", -939)
        assertEquals(
            MainBalance(15_000, Currency.HUF, listOf(OtherTotal(Currency.EUR, 1_250))),
            main(erste, revolut, wise, owed),
        )
        assertEquals(MainBalance(1_250, Currency.EUR, emptyList()), main(wise))
    }

    @Test
    fun theBreakdownAddsUpToTheMainBalance() {
        assertNull(mainBreakdown(computeCardBalances(emptyList(), emptyList(), cards())))
        val entries =
            listOf(
                entry(ERSTE_ID, 12_000),
                entry(REVOLUT, 4_000),
                entry(REVOLUT, 1_000, day = 2, kind = BalanceKind.ADD),
                entry(WISE, 1_250, currency = Currency.EUR),
            )
        val all = computeCardBalances(entries, listOf(paid(500)), cards())
        val breakdown = mainBreakdown(all)!!
        assertEquals(MainBreakdown(Currency.HUF, 16_000, 1_000, 500), breakdown)
        assertEquals(mainBalance(all)!!.total, breakdown.total)
    }

    @Test
    fun moneyRecordsSayWhatTheCardHeldBeforeAndAfter() {
        val entries =
            listOf(
                entry(ERSTE_ID, 700, kind = BalanceKind.ADD),
                entry(ERSTE_ID, 10_000, day = 2),
                entry(ERSTE_ID, 5_000, day = 6, kind = BalanceKind.ADD),
                entry(ERSTE_ID, 13_500, day = 8),
                entry(REVOLUT, 4_000, day = 7),
                entry(REVOLUT, 20, day = 9, currency = Currency.EUR),
                entry(REVOLUT, 0, day = 10, kind = BalanceKind.DEFAULT),
                entry(WISE, 900, day = 3),
            )
        // 1,000 before the money came in, 200 after it, and Revolut's own expense.
        val expenses = listOf(paid(1_000, day = 5), paid(200, day = 7), paid(300, "4321", day = 8))
        val own =
            cards(REVOLUT to "4321").map { if (it.id == WISE) it.copy(removedAt = 1) else it }
        val records = moneyRecords(entries, expenses, own).map { listOf(it.card.id, it.entry.amount, it.before, it.after) }
        assertEquals(
            listOf(
                listOf(REVOLUT, 20L, null, 20L),
                listOf(ERSTE_ID, 13_500L, 13_800L, 13_500L),
                listOf(REVOLUT, 4_000L, null, 4_000L),
                listOf(ERSTE_ID, 5_000L, 9_000L, 14_000L),
                listOf(ERSTE_ID, 10_000L, null, 10_000L),
                listOf(ERSTE_ID, 700L, null, null),
            ),
            records,
        )
    }

    @Test
    fun anExpenseLowersOnlyTheCardItWasPaidWith() {
        val own = cards(REVOLUT to "4321")
        val choices = paidWithChoices(own, ERSTE_ID)
        assertEquals(PaidWith("Erste (default)", "8061"), choices.first())
        assertEquals(PaidWith("Revolut", "4321"), choices.last())
        assertNull(choices.first { it.label == "Wise" }.last4, "Wise has no number yet")
        val labels = listOf("", "3588", "4321", "9999").map { paidWithLabel(it, own, ERSTE_ID) }
        assertEquals(listOf("Erste (default)", "Erste (default)", "Revolut", "Other card •••• 9999"), labels)

        val entries = listOf(entry(ERSTE_ID, 12_072), entry(REVOLUT, 3_867))
        val all = computeCardBalances(entries, listOf(paid(1_000, "4321"), paid(500, "4321", transfer = true)), own)
        assertEquals(12_072L, all.of(ERSTE_ID).summary!!.balance)
        assertEquals(2_367L, all.of(REVOLUT).summary!!.balance)
        assertEquals(14_439L, mainBalance(all)?.total)
    }

    @Test
    fun aRemovedCardLeavesTheMainBalance() {
        val removed = balanceCards(listOf(SavedCard(REVOLUT, null, null, null, 5, 1)))
        val entries = listOf(entry(ERSTE_ID, 12_072), entry(REVOLUT, 3_867))
        assertEquals(12_072L, mainBalance(computeCardBalances(entries, emptyList(), removed))?.total)
    }

    @Test
    fun aTypedColourMayLeaveOutTheHash() {
        assertEquals("#AB12CD", parseCardColor(" ab12cd "))
        assertEquals("#AB12CD", parseCardColor("#AB12CD"))
        assertNull(parseCardColor("ab12c"))
        assertNull(parseCardColor("##ab12c"))
    }

    @Test
    fun aMainCardDocumentLooksAsBeforeAndAnotherCardNamesItself() {
        val doc = BalanceDoc("a", "set", 1, null, 1, 1, 1, null)
        val plain = SyncJson.encodeToString(doc)
        assertFalse("card" in plain || "currency" in plain, plain)
        val wise = doc.copy(card = "wise", currency = "EUR")
        val text = SyncJson.encodeToString(wise)
        assertTrue("\"card\":\"wise\"" in text && "\"currency\":\"EUR\"" in text, text)
        assertEquals(wise, SyncJson.decodeFromString(BalanceDoc.serializer(), text))
        assertNull(balanceDocProblem(wise))
        assertNull(balanceDocProblem(doc.copy(card = "an added card")))
        assertNotNull(balanceDocProblem(doc.copy(card = "")))
        assertNotNull(balanceDocProblem(doc.copy(currency = "GBP")))
    }
}
