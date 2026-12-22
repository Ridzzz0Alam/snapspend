package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.sync.BalanceDoc
import com.snapspend.core.sync.SyncJson
import com.snapspend.core.sync.balanceDocProblem
import kotlinx.serialization.encodeToString
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalanceCardsTest {
    private fun at(day: Int): Long =
        LocalDateTime
            .of(2026, 12, day, 12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun entry(
        card: BalanceCard,
        amount: Long,
        day: Int = 1,
        kind: BalanceKind = BalanceKind.SET,
        currency: Currency = Currency.HUF,
        numbers: String? = null,
    ) = BalanceEntry("${card.id}$day$kind", kind, amount, null, at(day), null, card, currency, numbers)

    private fun paid(
        total: Long,
        last4: String? = null,
        currency: Currency = Currency.HUF,
        transfer: Boolean = false,
        day: Int = 5,
    ) = BalanceExpense("2026-12-%02d".format(day), "10:00", 0, total, last4, currency, transfer)

    private fun List<CardBalance>.of(card: BalanceCard) = first { it.card == card }

    @Test
    fun withOnlyErsteEveryForintExpenseLowersItAsBefore() {
        val all =
            computeCardBalances(
                listOf(entry(BalanceCard.ERSTE, 100_000)),
                listOf(paid(1_000, "8061"), paid(2_000, "3588"), paid(3_000), paid(4_000, "9999"), paid(5_000, transfer = true)),
            )
        assertEquals(85_000L, all.of(BalanceCard.ERSTE).summary!!.balance)
        assertNull(all.of(BalanceCard.WISE).summary)
        assertEquals(listOf("Skrill", "Wise", "Revolut", "Erste"), all.map { it.card.title })
    }

    @Test
    fun anExpenseLowersOnlyTheCardWithItsNumber() {
        val all =
            computeCardBalances(
                listOf(
                    entry(BalanceCard.ERSTE, 100_000),
                    entry(BalanceCard.REVOLUT, 50_000, numbers = "1234,5678"),
                    entry(BalanceCard.REVOLUT, 10_000, day = 2, kind = BalanceKind.ADD),
                ),
                listOf(paid(1_000, "1234"), paid(2_000, "5678"), paid(4_000, "8061"), paid(500, "1234", transfer = true)),
            )
        assertEquals(57_000L, all.of(BalanceCard.REVOLUT).summary!!.balance)
        assertEquals(95_500L, all.of(BalanceCard.ERSTE).summary!!.balance)
    }

    @Test
    fun anotherCurrencyIsReportedAndNeverTakenOff() {
        val wise =
            computeCardBalances(
                listOf(
                    entry(BalanceCard.ERSTE, 100_000),
                    entry(BalanceCard.WISE, 20_000, currency = Currency.EUR, numbers = "4321"),
                ),
                listOf(paid(1_250, "4321", Currency.EUR), paid(3_000, "4321"), paid(700, "4321", day = 1)),
            )
        assertEquals(18_750L, wise.of(BalanceCard.WISE).summary!!.balance)
        assertEquals(mapOf(Currency.HUF to 3_000L), wise.of(BalanceCard.WISE).notCounted)
        assertEquals(100_000L, wise.of(BalanceCard.ERSTE).summary!!.balance)
    }

    @Test
    fun aNewDefaultCardPaysOnlyFromThenOn() {
        val entries =
            listOf(
                entry(BalanceCard.ERSTE, 100_000),
                entry(BalanceCard.REVOLUT, 50_000, numbers = "1234"),
                entry(BalanceCard.REVOLUT, 0, day = 6, kind = BalanceKind.DEFAULT),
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
            )
        assertEquals(41_000L, all.of(BalanceCard.REVOLUT).summary!!.balance)
        assertEquals(97_800L, all.of(BalanceCard.ERSTE).summary!!.balance)
        assertEquals(listOf(BalanceCard.REVOLUT), all.filter { it.isDefault }.map { it.card })
        // Deleting the change brings the earlier default back.
        assertEquals(BalanceCard.ERSTE, defaultCard(entries.map { if (it.kind == BalanceKind.DEFAULT) it.copy(deletedAt = 9) else it }))
    }

    @Test
    fun ersteCanBeInAnotherCurrencyToo() {
        val erste =
            computeCardBalances(
                listOf(entry(BalanceCard.ERSTE, 100_000), entry(BalanceCard.ERSTE, 25_000, day = 3, currency = Currency.EUR)),
                listOf(paid(1_000), paid(500, currency = Currency.EUR)),
            ).of(BalanceCard.ERSTE)
        assertEquals(24_500L, erste.summary!!.balance)
        assertEquals(mapOf(Currency.HUF to 1_000L), erste.notCounted)
    }

    @Test
    fun cardNumbersAreFourDigitsAndBelongToOneCard() {
        val entries = listOf(entry(BalanceCard.REVOLUT, 0, numbers = "1234"))
        assertEquals(listOf("1234", "5678"), parseCardNumbers(" 1234, 5678 ,1234"))
        assertEquals(emptyList(), parseCardNumbers(""))
        assertNull(parseCardNumbers("12345"))
        assertNull(cardNumbersProblem(BalanceCard.REVOLUT, "1234", entries))
        assertEquals("1234 is already your Revolut card.", cardNumbersProblem(BalanceCard.WISE, "1234", entries))
        assertEquals("That number is your Erste card.", cardNumbersProblem(BalanceCard.WISE, "3588", entries))
        assertNotNull(cardNumbersProblem(BalanceCard.WISE, "12", entries))
    }

    @Test
    fun aMainCardDocumentLooksAsBeforeAndAnotherCardNamesItself() {
        val doc = BalanceDoc("a", "set", 1, null, 1, 1, 1, null)
        val plain = SyncJson.encodeToString(doc)
        assertFalse("card" in plain || "currency" in plain, plain)
        val wise = doc.copy(card = "wise", currency = "EUR", cardNumbers = "4321")
        val text = SyncJson.encodeToString(wise)
        assertTrue("\"card\":\"wise\"" in text && "\"currency\":\"EUR\"" in text, text)
        assertEquals(wise, SyncJson.decodeFromString(BalanceDoc.serializer(), text))
        assertNull(balanceDocProblem(wise))
        assertNotNull(balanceDocProblem(doc.copy(card = "other")))
        assertNotNull(balanceDocProblem(doc.copy(currency = "GBP")))
    }
}
