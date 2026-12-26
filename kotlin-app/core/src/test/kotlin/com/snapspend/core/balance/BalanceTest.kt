package com.snapspend.core.balance

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalanceTest {
    // December 2026, device-local clock.
    private fun at(
        d: Int,
        h: Int,
        m: Int = 0,
    ): Long =
        LocalDateTime
            .of(2026, 12, d, h, m)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun set(
        id: String,
        amount: Long,
        moment: Long,
        deletedAt: Long? = null,
    ) = BalanceEntry(id = id, kind = BalanceKind.SET, amount = amount, note = null, at = moment, deletedAt = deletedAt)

    private fun add(
        id: String,
        amount: Long,
        moment: Long,
        note: String? = null,
    ) = BalanceEntry(id = id, kind = BalanceKind.ADD, amount = amount, note = note, at = moment, deletedAt = null)

    private fun exp(
        date: String,
        total: Long,
        time: String? = null,
        createdAt: Long = 0,
    ) = BalanceExpense(date = date, time = time, createdAt = createdAt, total = total)

    @Test
    fun isNullUntilTheBalanceIsSet() {
        assertNull(computeBalance(emptyList(), listOf(exp("2026-12-01", 500))))
        assertNull(computeBalance(listOf(add("a", 1000, at(1, 9))), emptyList()))
    }

    @Test
    fun setAmountPlusMoneyAddedSinceMinusExpensesSince() {
        val r =
            computeBalance(
                listOf(set("s", 78_000, at(1, 12)), add("a", 150_000, at(2, 9), "Salary")),
                listOf(exp("2026-12-02", 1_158, "10:01"), exp("2026-12-03", 3_000)),
            )!!
        assertEquals(
            BalanceSummary(
                balance = 78_000L + 150_000L - 1_158L - 3_000L,
                since = r.since,
                added = 150_000L,
                spent = 4_158L,
            ),
            r,
        )
        assertEquals("s", r.since.id)
    }

    @Test
    fun ignoresExpensesAndMoneyFromBeforeTheBalanceWasSet() {
        val r =
            computeBalance(
                listOf(add("old", 5_000, at(1, 8)), set("s", 78_000, at(1, 12))),
                listOf(exp("2026-11-30", 6_935), exp("2026-12-01", 958, "09:30")),
            )!!
        assertEquals(78_000L, r.balance)
    }

    @Test
    fun sameDayByTimeWhenThereIsOneElseByWhenItWasSaved() {
        val noon = at(1, 12)
        assertFalse(expenseAfter(exp("2026-12-01", 1, "11:59"), noon))
        assertTrue(expenseAfter(exp("2026-12-01", 1, "12:01"), noon))
        assertFalse(expenseAfter(exp("2026-12-01", 1, null, noon - 1), noon))
        assertTrue(expenseAfter(exp("2026-12-01", 1, null, noon + 1), noon))
        assertTrue(expenseAfter(exp("2026-12-02", 1, "00:01"), noon))
        assertFalse(expenseAfter(exp("2026-11-30", 1, "23:59", noon + 1), noon))
    }

    @Test
    fun theLatestLiveSetWinsADeletedOneIsSkipped() {
        val entries = listOf(set("a", 1, at(1, 9)), set("b", 2, at(3, 9)), set("c", 3, at(5, 9), at(6, 9)))
        assertEquals("b", latestSet(entries)?.id)
    }

    @Test
    fun localMomentsAndTypedAmounts() {
        assertEquals(at(1, 23, 30), localMoment("2026-12-01", "23:30"))
        assertEquals(78_000L, parseForints("78000"))
        assertEquals(78_000L, parseForints("78 000"))
        assertEquals(78_000L, parseForints("78,000"))
        assertEquals(1_250_000L, parseForints("1.250.000 Ft"))
        assertEquals(-2_500L, parseForints("-2,500"))
        assertNull(parseForints("12.5"))
        assertNull(parseForints("abc"))
        assertNull(parseForints(""))
    }

    @Test
    fun withinTheSameMinuteTheMomentItWasSavedDecides() {
        val set = at(1, 12) + 30_000
        assertTrue(expenseAfter(exp("2026-12-01", 1, "12:00", set + 5_000), set))
        assertFalse(expenseAfter(exp("2026-12-01", 1, "12:00", set - 5_000), set))
        assertFalse(expenseAfter(exp("2026-12-01", 1, "11:59", set + 5_000), set))
        assertTrue(expenseAfter(exp("2026-12-01", 1, "12:01", set - 5_000), set))
    }
}
