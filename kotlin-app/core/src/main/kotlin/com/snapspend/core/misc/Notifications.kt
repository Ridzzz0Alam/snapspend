package com.snapspend.core.misc

import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.formatMoney
import com.snapspend.core.wallet.MatchableExpense
import java.time.LocalDate
import java.time.temporal.ChronoUnit

interface Keyed {
    val key: String
}

enum class NotificationKind(
    val wire: String,
) {
    DUPLICATE("duplicate"),
    NEEDS_RECEIPT("needsReceipt"),
}

data class DuplicateCandidate(
    val wallet: MatchableExpense,
    val receipts: List<MatchableExpense>,
)

data class AppNotification(
    val kind: NotificationKind,
    override val key: String,
    val wallet: MatchableExpense,
    val receipts: List<MatchableExpense> = emptyList(),
) : Keyed

fun needsReceiptKey(id: String): String = "needs:$id"

fun buildNotifications(
    needsReceipt: List<MatchableExpense>,
    duplicates: List<DuplicateCandidate>,
): List<AppNotification> {
    val dupIds = duplicates.map { it.wallet.id }.toSet()
    val duplicateNotifications =
        duplicates.map { d ->
            AppNotification(
                kind = NotificationKind.DUPLICATE,
                key = "duplicate:${d.wallet.id}",
                wallet = d.wallet,
                receipts = d.receipts,
            )
        }
    val needsNotifications =
        needsReceipt
            .filter { it.id !in dupIds }
            .map { w ->
                AppNotification(
                    kind = NotificationKind.NEEDS_RECEIPT,
                    key = needsReceiptKey(w.id),
                    wallet = w,
                )
            }
    return duplicateNotifications + needsNotifications
}

/** The card above the list (D162): what waits for a receipt, and what may be counted twice. */
data class NotificationSummary(
    val label: String,
    val main: String,
    val sub: String,
)

/** `958.00 Ft + 12.50 EUR`: nothing is converted (D117). */
private fun totalsText(payments: List<MatchableExpense>): String =
    CURRENCIES
        .mapNotNull { currency -> payments.filter { it.currency == currency }.takeIf { it.isNotEmpty() } }
        .joinToString(" + ") { same -> formatMoney(same.sumOf { it.total }, same.first().currency) }

fun notificationSummary(list: List<AppNotification>): NotificationSummary? {
    if (list.isEmpty()) return null
    val waiting = list.filter { it.kind == NotificationKind.NEEDS_RECEIPT }
    val twice = list.size - waiting.size
    val payments = "${waiting.size} ${if (waiting.size == 1) "payment" else "payments"}"
    val check = "$twice ${if (twice == 1) "other" else "others"} may be counted twice"
    return if (waiting.isEmpty()) {
        NotificationSummary("Please check", "$twice ${if (twice == 1) "payment" else "payments"}", "May be counted twice")
    } else {
        NotificationSummary(
            label = "Waiting for a receipt",
            main = totalsText(waiting.map { it.wallet }),
            sub = if (twice > 0) "$payments, $check" else payments,
        )
    }
}

/** "3 days ago"; empty for today and yesterday, which [whenLabel] already names. */
fun daysAgo(
    date: String,
    today: String,
): String {
    val days = ChronoUnit.DAYS.between(LocalDate.parse(date), LocalDate.parse(today))
    return if (days < 2) "" else "$days days ago"
}

/** "Today at 13:02", "Yesterday", "08/12/2026 at 09:15". */
fun whenLabel(
    date: String,
    time: String?,
    today: String,
): String {
    val yesterday = shiftIso(today, -1)
    val dateParts = date.split('-')
    val y = dateParts.getOrNull(0) ?: ""
    val m = dateParts.getOrNull(1) ?: ""
    val d = dateParts.getOrNull(2) ?: ""
    val day =
        when (date) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> "$d/$m/$y"
        }
    return if (!time.isNullOrEmpty()) "$day at $time" else day
}

private fun shiftIso(
    iso: String,
    days: Long,
): String = LocalDate.parse(iso).plusDays(days).toString()

/** Notifications this phone hasn't popped up yet (D111), in list order. */
fun <T : Keyed> notShownYet(
    list: List<T>,
    shown: Set<String>,
): List<T> = list.filter { it.key !in shown }

private val POPUP_PATHS: Set<String> = setOf("/", "/log", "/items", "/insights", "/settings")

/** Whether the notification popup (D111) may appear on this screen (an Expo Router pathname). */
fun popupAllowedOn(pathname: String): Boolean = pathname in POPUP_PATHS

/** Keeps the shown list from growing forever: the newest `max` keys, oldest dropped first. */
fun rememberShown(
    previous: List<String>,
    keys: List<String>,
    max: Int = 300,
): List<String> {
    val next = previous.filter { it !in keys } + keys
    val start = maxOf(0, next.size - max)
    return next.subList(start, next.size)
}

/** The card at the top of the app about new notifications (D150). */
data class NoticeText(
    val title: String,
    val text: String,
    val warn: Boolean,
    /** The store, for its logo, when the card is about one payment. */
    val store: String? = null,
)

/** One card for everything new, or null when there is nothing. */
fun notificationNotice(list: List<AppNotification>): NoticeText? {
    val first = list.firstOrNull() ?: return null
    val duplicates = list.count { it.kind == NotificationKind.DUPLICATE }
    val payment = "${first.wallet.store}, ${formatMoney(first.wallet.total, first.wallet.currency)}"
    val stores = list.map { it.wallet.store }.distinct().joinToString(", ")
    return when {
        list.size == 1 && duplicates == 1 -> NoticeText("Counted twice?", payment, warn = true, store = first.wallet.store)
        list.size == 1 -> NoticeText("Receipt missing", payment, warn = false, store = first.wallet.store)
        duplicates == list.size -> NoticeText("$duplicates payments may be counted twice", stores, warn = true)
        duplicates == 0 -> NoticeText("${list.size} receipts missing", stores, warn = false)
        else -> NoticeText("${list.size} payments to check", stores, warn = true)
    }
}
