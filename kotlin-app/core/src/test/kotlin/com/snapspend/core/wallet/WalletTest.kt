package com.snapspend.core.wallet

import com.snapspend.core.money.Currency
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalletTest {
    private val zone: ZoneId = ZoneId.systemDefault()

    private fun at(
        y: Int,
        mo: Int,
        d: Int,
        h: Int = 12,
        mi: Int = 0,
    ): Long = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    private val tesco =
        RawWalletNotification(
            key = "0|com.google.android.apps.walletnfcrel|1001|1650307023|11840",
            `when` = at(2026, 11, 28, 17, 43),
            title = "TESCO 44081 O:NKISZOLG",
            text = "HUF 958.00 with VISA Classic \u2022\u20228061",
        )

    @Test
    fun parseAmount() {
        val cases =
            listOf(
                "958.00" to 958.0,
                "1,799.00" to 1799.0,
                "1 799,00" to 1799.0,
                "1 799" to 1799.0,
                "12.50" to 12.5,
                "1.234,56" to 1234.56,
                "25 000" to 25000.0,
                "1,234" to 1234.0,
                "7" to 7.0,
            )
        for ((raw, expected) in cases) assertEquals(expected, parseAmount(raw), raw)
    }

    @Test
    fun parseAmountRejectsNonNumbers() {
        assertNull(parseAmount("abc"))
        assertNull(parseAmount(""))
    }

    @Test
    fun parseWalletNotificationReadsTheRealTescoNotification() {
        val expected =
            WalletPayment(
                walletKey = tesco.key!!,
                descriptor = "TESCO 44081 O:NKISZOLG",
                currency = "HUF",
                amount = 958.0,
                cardLast4 = "8061",
                refund = false,
                date = "2026-11-28",
                time = "17:43",
                at = tesco.`when`,
            )
        assertEquals(expected, parseWalletNotification(tesco))
    }

    @Test
    fun parseWalletNotificationReadsThousandsAndTheHungarianLayout() {
        val thousands =
            parseWalletNotification(tesco.copy(text = "HUF 1,799.00 with Mastercard \u2022\u20221234"))
        assertEquals(1799.0, thousands?.amount)

        val hungarian =
            assertNotNull(parseWalletNotification(tesco.copy(text = "1 799,00 Ft \u00B7 VISA \u2022\u20228061")))
        assertEquals("HUF", hungarian.currency)
        assertEquals(1799.0, hungarian.amount)
        assertEquals("8061", hungarian.cardLast4)
    }

    @Test
    fun parseWalletNotificationKeepsOtherCurrencies() {
        val eur = assertNotNull(parseWalletNotification(tesco.copy(text = "EUR 12.50 with VISA \u2022\u20228061")))
        assertEquals("EUR", eur.currency)
        assertEquals(12.5, eur.amount)

        val symbol = assertNotNull(parseWalletNotification(tesco.copy(text = "\u20AC4.20 with VISA \u2022\u20228061")))
        assertEquals("EUR", symbol.currency)
        assertEquals(4.2, symbol.amount)
    }

    @Test
    fun parseWalletNotificationFlagsRefunds() {
        val refund =
            parseWalletNotification(tesco.copy(text = "Refund: HUF 958.00 to VISA \u2022\u20228061"))
        assertTrue(refund?.refund == true)
    }

    @Test
    fun parseWalletNotificationFallsBackToTimeAndTextAsTheKey() {
        assertEquals(
            "${tesco.`when`}|${tesco.title}|${tesco.text}",
            parseWalletNotification(tesco.copy(key = null))?.walletKey,
        )
    }

    @Test
    fun parseWalletNotificationIgnoresNotificationsThatAreNotPayments() {
        assertNull(parseWalletNotification(tesco.copy(text = "Your card is ready to use")))
        assertNull(parseWalletNotification(tesco.copy(title = "")))
        assertNull(parseWalletNotification(tesco.copy(`when` = 0)))
        assertNull(parseWalletNotification(tesco.copy(text = "HUF 0.00 with VISA \u2022\u20228061")))
    }

    @Test
    fun storeFromDescriptorUsesASavedAliasFirst() {
        assertEquals(
            "SPAR",
            storeFromDescriptor(
                "SPAR MO 1234 DEBRECEN",
                aliases = listOf(StoreAlias("spar mo 1234 debrecen", "SPAR")),
                knownStores = listOf("Spar Market"),
            ),
        )
    }

    @Test
    fun storeFromDescriptorUsesKnownStoreThatStartsWithTheDescriptor() {
        assertEquals(
            "Tesco",
            storeFromDescriptor("TESCO 44081 O:NKISZOLG", knownStores = listOf("Tesco", "ALDI")),
        )
        assertEquals(
            "Tesco Express",
            storeFromDescriptor("TESCO EXPRESS 41234", knownStores = listOf("Tesco", "Tesco Express")),
        )
    }

    @Test
    fun storeFromDescriptorOtherwiseTitleCasesTheWordsBeforeTheFirstNumberOrCode() {
        assertEquals("Burger King", storeFromDescriptor("BURGER KING 123 DEBRECEN"))
        assertEquals("Tesco", storeFromDescriptor("TESCO 44081 O:NKISZOLG"))
        assertEquals("12345", storeFromDescriptor("12345"))
    }

    private fun candidate(
        id: String,
        store: String,
        date: String,
        total: Long,
    ): MatchableExpense = MatchableExpense(id, store, date, null, total)

    @Test
    fun daysApartCountsWholeDaysAcrossMonthEnds() {
        assertEquals(1L, daysApart("2026-11-30", "2026-12-01"))
        assertEquals(2L, daysApart("2026-12-31", "2027-01-02"))
    }

    @Test
    fun exactMatchesMeansSameAmountWithinOneDay() {
        val list =
            listOf(
                candidate("a", "Tesco", "2026-11-28", 958),
                candidate("b", "Tesco", "2026-11-29", 958),
                candidate("c", "Tesco", "2026-11-30", 958),
                candidate("d", "Tesco", "2026-11-28", 959),
            )
        assertEquals(listOf("a", "b"), exactMatches(958.0, "2026-11-28", list).map { it.id })
    }

    @Test
    fun nearMatchesMeansSameStoreAndDayWithAnotherAmount() {
        val list =
            listOf(
                candidate("a", "SPAR", "2026-11-24", 2007),
                candidate("b", "Tesco", "2026-11-24", 2007),
                candidate("c", "SPAR", "2026-11-25", 2007),
            )
        assertEquals(listOf("a"), nearMatches("spar", 1957.0, "2026-11-24", list).map { it.id })
    }

    private val now: Long = Instant.parse("2026-12-09T12:00:00Z").toEpochMilli()

    private fun line(
        minutesAgo: Double,
        field: String = "postTime",
    ): String {
        val posted = now - Math.round(minutesAgo * 60_000.0)
        return """{"title":"TESCO","text":"HUF 958.00","$field":$posted}"""
    }

    @Test
    fun readyWalletLinesWaitsThreeMinutesByDefault() {
        assertEquals(180_000L, WALLET_IMPORT_DELAY_MS)
        assertEquals(1, readyWalletLines(listOf(line(3.0)), now))
        assertEquals(0, readyWalletLines(listOf(line(2.9)), now))
    }

    @Test
    fun readyWalletLinesTakesOnlyTheLeadingRunOfOldEnoughLines() {
        assertEquals(2, readyWalletLines(listOf(line(10.0), line(5.0), line(1.0), line(20.0)), now))
        assertEquals(0, readyWalletLines(listOf(line(1.0), line(10.0)), now))
        assertEquals(0, readyWalletLines(emptyList(), now))
    }

    @Test
    fun readyWalletLinesUsesWhenIfPostTimeIsMissing() {
        assertEquals(1, readyWalletLines(listOf(line(4.0, "when")), now))
        assertEquals(0, readyWalletLines(listOf(line(1.0, "when")), now))
    }

    @Test
    fun readyWalletLinesNeverLetsAnUnreadableLineHoldTheQueueUp() {
        assertEquals(3, readyWalletLines(listOf("not json", "{\"title\":\"x\"}", line(4.0)), now))
    }

    @Test
    fun readyWalletLinesAcceptsAnotherDelay() {
        assertEquals(1, readyWalletLines(listOf(line(1.0)), now, 0L))
        assertEquals(0, readyWalletLines(listOf(line(1.0)), now, 2 * 60_000L))
    }

    @Test
    fun theSameNumberInAnotherCurrencyIsNoMatch() {
        val huf = MatchableExpense("a", "SPAR", "2026-12-01", null, 1250)
        val eur = huf.copy(id = "b", currency = Currency.EUR)
        assertEquals(listOf(huf), exactMatches(1250.0, "2026-12-01", listOf(huf, eur)))
        assertEquals(listOf(eur), exactMatches(1250.0, "2026-12-01", listOf(huf, eur), Currency.EUR))
        assertEquals(listOf(eur), nearMatches("SPAR", 1300.0, "2026-12-01", listOf(huf, eur), Currency.EUR))
    }
}
