package com.snapspend.core.misc

import com.snapspend.core.wallet.MatchableExpense
import java.time.LocalDate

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
                    key = "needs:${w.id}",
                    wallet = w,
                )
            }
    return duplicateNotifications + needsNotifications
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
