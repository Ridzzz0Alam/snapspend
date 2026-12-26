package com.snapspend.core.misc

import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatFt
import com.snapspend.core.money.formatMoney
import com.snapspend.core.wallet.MatchableExpense
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationsTest {
    private fun pay(
        id: String,
        date: String = "2026-12-09",
        time: String? = "13:02",
    ) = MatchableExpense(id = id, store = "Store $id", date = date, time = time, total = 958)

    @Test
    fun buildNotificationsIsEmptyWhenNothingIsWaiting() {
        assertEquals(emptyList(), buildNotifications(emptyList(), emptyList()))
    }

    @Test
    fun listsOneBlockPerPaymentThatNeedsAReceiptInTheGivenOrder() {
        val out = buildNotifications(listOf(pay("a"), pay("b"), pay("c")), emptyList())
        assertEquals(
            listOf(
                NotificationKind.NEEDS_RECEIPT to "needs:a",
                NotificationKind.NEEDS_RECEIPT to "needs:b",
                NotificationKind.NEEDS_RECEIPT to "needs:c",
            ),
            out.map { it.kind to it.key },
        )
    }

    @Test
    fun listsPossibleDuplicatesFirstAndDoesNotListTheirPaymentTwice() {
        val a = pay("a")
        val b = pay("b")
        val saved = pay("r1")
        val out = buildNotifications(listOf(a, b), listOf(DuplicateCandidate(wallet = b, receipts = listOf(saved))))
        assertEquals(
            listOf(
                AppNotification(
                    kind = NotificationKind.DUPLICATE,
                    key = "duplicate:b",
                    wallet = b,
                    receipts = listOf(saved),
                ),
                AppNotification(
                    kind = NotificationKind.NEEDS_RECEIPT,
                    key = "needs:a",
                    wallet = a,
                ),
            ),
            out,
        )
    }

    @Test
    fun whenLabelSaysTodayAndYesterday() {
        val today = "2026-12-09"
        assertEquals("Today at 13:02", whenLabel("2026-12-09", "13:02", today))
        assertEquals("Yesterday at 09:15", whenLabel("2026-12-08", "09:15", today))
    }

    @Test
    fun whenLabelGivesTheDateOtherwiseAndLeavesOutAMissingTime() {
        val today = "2026-12-09"
        assertEquals("07/12/2026 at 09:15", whenLabel("2026-12-07", "09:15", today))
        assertEquals("Today", whenLabel("2026-12-09", null, today))
    }

    @Test
    fun whenLabelHandlesYesterdayAcrossAMonthAndAYear() {
        assertEquals("Yesterday", whenLabel("2026-11-30", null, "2026-12-01"))
        assertEquals("Yesterday", whenLabel("2025-12-31", null, "2026-01-01"))
    }

    @Test
    fun notShownYetKeepsOnlyTheOnesNotPoppedUpYetInOrder() {
        val list = listOf(KeyedItem("a"), KeyedItem("b"), KeyedItem("c"))
        assertEquals(listOf(KeyedItem("a"), KeyedItem("c")), notShownYet(list, setOf("b")))
        assertEquals(emptyList(), notShownYet(list, setOf("a", "b", "c")))
    }

    @Test
    fun popupAllowedOnAllowsTheMainTabs() {
        for (p in listOf("/", "/log", "/items", "/insights", "/settings")) {
            assertEquals(true, popupAllowedOn(p))
        }
    }

    @Test
    fun popupAllowedOnNeverCoversAReviewAFormADetailOrTheBoxItself() {
        for (p in listOf("/review/abc", "/expense/new", "/receipt/x1", "/notifications", "/balance")) {
            assertEquals(false, popupAllowedOn(p))
        }
    }

    @Test
    fun rememberShownAddsNewKeysAtTheEndWithoutDuplicates() {
        assertEquals(listOf("a", "b", "c"), rememberShown(listOf("a", "b"), listOf("b", "c")))
    }

    @Test
    fun rememberShownDropsTheOldestBeyondTheLimit() {
        assertEquals(listOf("b", "c", "d"), rememberShown(listOf("a", "b", "c"), listOf("d"), 3))
    }

    private data class KeyedItem(
        override val key: String,
    ) : Keyed

    @Test
    fun oneNoticeForEverythingNew() {
        fun needs(id: String) = AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:$id", pay(id))

        fun twice(id: String) = AppNotification(NotificationKind.DUPLICATE, "duplicate:$id", pay(id))
        assertEquals(null, notificationNotice(emptyList()))
        assertEquals("Receipt missing", notificationNotice(listOf(needs("a")))?.title)
        assertEquals("Store a, ${formatFt(958)}", notificationNotice(listOf(needs("a")))?.text)
        assertEquals("Store a", notificationNotice(listOf(needs("a")))?.store)
        assertEquals("Counted twice?", notificationNotice(listOf(twice("a")))?.title)
        assertEquals(NoticeText("2 receipts missing", "Store a, Store b", false), notificationNotice(listOf(needs("a"), needs("b"))))
        assertEquals("2 payments may be counted twice", notificationNotice(listOf(twice("a"), twice("b")))?.title)
        assertEquals(NoticeText("2 payments to check", "Store a, Store b", true), notificationNotice(listOf(twice("a"), needs("b"))))
    }

    @Test
    fun summaryAddsUpWhatWaitsForAReceipt() {
        fun needs(id: String) = AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:$id", pay(id))

        fun twice(id: String) = AppNotification(NotificationKind.DUPLICATE, "duplicate:$id", pay(id))
        assertEquals(null, notificationSummary(emptyList()))
        assertEquals(NotificationSummary("Waiting for a receipt", formatFt(958), "1 payment"), notificationSummary(listOf(needs("a"))))
        assertEquals(
            NotificationSummary("Waiting for a receipt", formatFt(1916), "2 payments, 1 other may be counted twice"),
            notificationSummary(listOf(twice("c"), needs("a"), needs("b"))),
        )
        assertEquals(NotificationSummary("Please check", "1 payment", "May be counted twice"), notificationSummary(listOf(twice("a"))))
    }

    @Test
    fun daysAgoStartsAtTwoDays() {
        assertEquals("", daysAgo("2026-12-26", "2026-12-26"))
        assertEquals("", daysAgo("2026-12-25", "2026-12-26"))
        assertEquals("3 days ago", daysAgo("2026-12-23", "2026-12-26"))
        assertEquals("", daysAgo("2026-12-28", "2026-12-26"))
    }

    @Test
    fun `euros aren't shown or added as forints`() {
        val forints = AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:a", pay("a"))
        val euros = AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:b", pay("b").copy(total = 1250, currency = Currency.EUR))
        val main = notificationSummary(listOf(forints, euros))?.main
        assertEquals("${formatFt(958)} + ${formatMoney(1250, Currency.EUR)}", main)
        assertEquals("Store b, ${formatMoney(1250, Currency.EUR)}", notificationNotice(listOf(euros))?.text)
    }
}
