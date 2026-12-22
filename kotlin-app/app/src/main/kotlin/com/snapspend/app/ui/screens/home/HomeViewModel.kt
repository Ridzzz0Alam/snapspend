package com.snapspend.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.CurrencyFilter
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.TransferFilter
import com.snapspend.app.data.findWalletDuplicates
import com.snapspend.app.data.getMainBalance
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.toReceiptData
import com.snapspend.core.balance.MainBalance
import com.snapspend.core.balance.TransferLike
import com.snapspend.core.balance.TransferSummary
import com.snapspend.core.balance.summarizeTransfers
import com.snapspend.core.misc.DuplicateCandidate
import com.snapspend.core.misc.buildNotifications
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.HOME_CURRENCY
import com.snapspend.core.money.currencyOf
import com.snapspend.core.totals.CalendarAmount
import com.snapspend.core.totals.HomeDay
import com.snapspend.core.totals.LabelTotal
import com.snapspend.core.totals.OtherTotal
import com.snapspend.core.totals.calendarAmounts
import com.snapspend.core.totals.groupDays
import com.snapspend.core.totals.monthGrid
import com.snapspend.core.totals.shiftMonth
import com.snapspend.core.totals.sumTotals
import com.snapspend.core.totals.totalsByCategory
import com.snapspend.core.wallet.MatchableExpense
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.ZoneId

private fun currentToday(): String = LocalDate.now(ZoneId.systemDefault()).toString()

data class FreshDay(
    val id: String,
    val date: String,
    val at: Int,
)

data class HomeUiState(
    val today: String,
    val thisMonth: String,
    val month: String,
    val days: List<HomeDay<StoredReceipt>>,
    val categories: List<LabelTotal>,
    val monthTotal: Long,
    val todayTotal: Long,
    val count: Int,
    val monthOthers: List<OtherTotal>,
    val transfers: TransferSummary,
    val balance: MainBalance?,
    val hideBalance: Boolean,
    val notifications: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val container: AppContainer,
) : ViewModel() {
    // The old app read `new Date()` on every render: the phone's own zone, and a new day shows up
    // without restarting. `refreshToday()` is called whenever Home comes back to the screen.
    private val todayFlow = MutableStateFlow(currentToday())
    private val thisMonth: String get() = todayFlow.value.take(7)

    private val month = MutableStateFlow(thisMonth)
    val openDate = MutableStateFlow<String?>(null)
    val fresh = MutableStateFlow<FreshDay?>(null)
    private var freshSeq = 0

    private val db = container.database
    private val prefs = container.preferences

    private val version: Flow<Int> =
        combine(
            db.receiptDao().liveVersionFlow(),
            db.balanceEntryDao().versionFlow(),
            db.cardDao().versionFlow(),
            prefs.stringFlow(PrefKeys.HOME_HIDE_BALANCE),
            prefs.stringFlow(PrefKeys.WALLET_KEEP_BOTH),
        ) { _, _, _, _, _ -> 1 }

    private val trigger = combine(month, version, todayFlow) { m, _, t -> m to t }

    val state: StateFlow<HomeUiState?> =
        trigger
            .mapLatest { (m, t) -> withContext(Dispatchers.IO) { load(m, t) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun parseKeepBoth(raw: String?): Set<String> {
        if (raw.isNullOrEmpty()) return emptySet()
        return try {
            val array = Json.parseToJsonElement(raw) as? JsonArray ?: return emptySet()
            array
                .mapNotNull { element ->
                    val primitive = element as? JsonPrimitive ?: return@mapNotNull null
                    if (primitive.isString) primitive.content else null
                }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private suspend fun load(
        m: String,
        today: String,
    ): HomeUiState {
        val all = listByDateRange(db, "$m-01", "$m-31", currencies = CurrencyFilter.ALL)
        val huf = all.filter { currencyOf(it.currency) == HOME_CURRENCY }
        val grouped = groupDays(all) { it.toReceiptData() }
        val monthOthers = otherTotalsFor(grouped.flatMap { it.others })
        val transferRows =
            listByDateRange(db, "$m-01", "$m-31", transfers = TransferFilter.ONLY)
        val transfers =
            summarizeTransfers(
                transferRows.map {
                    TransferLike(
                        printedTotal = it.printedTotal,
                        transferFee = it.transferFee,
                        receivedAmount = it.receivedAmount,
                        receivedCurrency = it.receivedCurrency,
                    )
                },
            )
        val balance =
            try {
                getMainBalance(db)
            } catch (_: Exception) {
                null
            }
        val hideRaw = prefs.getString(PrefKeys.HOME_HIDE_BALANCE)
        val keepRaw = prefs.getString(PrefKeys.WALLET_KEEP_BOTH)
        val notifications =
            try {
                val skip = parseKeepBoth(keepRaw)
                val needs =
                    listNeedsReceipt(db).map {
                        MatchableExpense(it.id, it.store, it.date, it.time, it.total)
                    }
                val duplicates =
                    findWalletDuplicates(db, skip).map { duplicate ->
                        DuplicateCandidate(
                            wallet =
                                MatchableExpense(
                                    duplicate.wallet.id,
                                    duplicate.wallet.store,
                                    duplicate.wallet.date,
                                    duplicate.wallet.time,
                                    duplicate.wallet.total,
                                ),
                            receipts = duplicate.receipts,
                        )
                    }
                buildNotifications(needs, duplicates).size
            } catch (_: Exception) {
                0
            }
        val hufData = huf.map { it.toReceiptData() }
        val categories = totalsByCategory(hufData).filter { it.total > 0L }
        return HomeUiState(
            today = today,
            thisMonth = today.take(7),
            month = m,
            days = grouped,
            categories = categories,
            monthTotal = sumTotals(hufData),
            todayTotal = sumTotals(huf.filter { it.date == today }.map { it.toReceiptData() }),
            count = all.size,
            monthOthers = monthOthers,
            transfers = transfers,
            balance = balance,
            hideBalance = hideRaw == "1",
            notifications = notifications,
        )
    }

    private fun otherTotalsFor(others: List<OtherTotal>): List<OtherTotal> =
        CURRENCIES
            .filter { it != HOME_CURRENCY }
            .mapNotNull { currency: Currency ->
                val matching = others.filter { it.currency == currency }
                if (matching.isEmpty()) null else OtherTotal(currency, matching.sumOf { it.total })
            }

    fun setMonth(m: String) {
        month.value = m
        openDate.value = null
        fresh.value = null
    }

    fun shiftMonth(delta: Int) {
        setMonth(shiftMonth(month.value, delta))
    }

    fun toggleDay(date: String) {
        openDate.value = if (openDate.value == date) null else date
    }

    fun clearFresh(at: Int) {
        if (fresh.value?.at == at) fresh.value = null
    }

    fun openDay(iso: String?) {
        if (iso == null) return
        viewModelScope.launch {
            val hasDay =
                withContext(Dispatchers.IO) {
                    listByDateRange(db, iso, iso).isNotEmpty()
                }
            month.value = iso.take(7)
            openDate.value = if (hasDay) iso else null
            fresh.value = if (hasDay) FreshDay("", iso, ++freshSeq) else null
        }
    }

    fun markDay(iso: String?) {
        if (iso == null) return
        openDate.value = iso
        fresh.value = FreshDay("", iso, ++freshSeq)
    }

    fun showSaved(
        id: String,
        date: String,
    ) {
        month.value = date.take(7)
        openDate.value = date
        fresh.value = FreshDay(id, date, ++freshSeq)
    }

    /** Also for the days of the months before and after that share the calendar page. */
    suspend fun dayAmounts(monthKey: String): Map<String, CalendarAmount> =
        withContext(Dispatchers.IO) {
            val cells = monthGrid(monthKey).flatten()
            val shown = listByDateRange(db, cells.first().iso, cells.last().iso, currencies = CurrencyFilter.ALL)
            calendarAmounts(groupDays(shown) { it.toReceiptData() })
        }

    fun setHideBalance(hidden: Boolean) {
        viewModelScope.launch {
            prefs.setString(PrefKeys.HOME_HIDE_BALANCE, if (hidden) "1" else "0")
        }
    }

    fun refreshToday() {
        val now = currentToday()
        if (now != todayFlow.value) todayFlow.value = now
    }

    fun backToThisMonth() {
        month.value = thisMonth
        openDate.value = null
        fresh.value = null
    }
}
