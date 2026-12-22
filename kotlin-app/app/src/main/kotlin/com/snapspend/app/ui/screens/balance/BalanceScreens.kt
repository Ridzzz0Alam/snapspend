package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.deleteBalanceEntry
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.data.getMoneyRecords
import com.snapspend.app.data.listBalanceEntries
import com.snapspend.app.data.listCards
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.setCardRemoved
import com.snapspend.app.media.CardPhoto
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.Picker
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TimePickerOptions
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.MoneyRecord
import com.snapspend.core.balance.cardOrder
import com.snapspend.core.balance.cardOrderText
import com.snapspend.core.balance.cardProblem
import com.snapspend.core.balance.localMoment
import com.snapspend.core.balance.moveCard
import com.snapspend.core.balance.parseForints
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMoney
import com.snapspend.core.money.parseMoney
import com.snapspend.core.totals.formatClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class BalanceUiState(
    val cards: List<CardBalance>,
    val entries: List<BalanceEntryEntity>,
    /** The stack, back to front (D133). */
    val order: List<String>,
    val removed: List<BalanceCard>,
    /** The cards' own pictures on this phone (D135). */
    val photos: Map<String, CardPhoto>,
    /** Money added and balances set on all cards, newest first (D145). */
    val records: List<MoneyRecord> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class BalanceViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val db = container.database
    private val trigger =
        combine(
            db.receiptDao().liveVersionFlow(),
            db.balanceEntryDao().versionFlow(),
            db.cardDao().versionFlow(),
        ) { _, _, _ -> 1 }

    val state: StateFlow<BalanceUiState?> =
        combine(
            trigger.mapLatest { withContext(Dispatchers.IO) { load() } },
            container.preferences.stringFlow(PrefKeys.CARD_ORDER),
            container.cardPhotos.photos,
        ) { loaded, saved, photos ->
            val balances = loaded.cards
            loaded.copy(
                order = cardOrder(saved, balances.map { it.card.id }, balances.first { it.isDefault }.card.id),
                photos = photos,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What the database holds; the order and the photos come from elsewhere. */
    private fun load() =
        BalanceUiState(
            cards = getCardBalances(db),
            entries = listBalanceEntries(db),
            order = emptyList(),
            removed = listCards(db).filter { it.removed },
            photos = emptyMap(),
            records = getMoneyRecords(db),
        )

    fun saveOrder(order: List<String>) {
        viewModelScope.launch { container.preferences.setString(PrefKeys.CARD_ORDER, cardOrderText(order)) }
    }

    /** A new default card comes to the front, also in the owner's own order. */
    fun makeDefault(card: String) {
        viewModelScope.launch {
            container.preferences.getString(PrefKeys.CARD_ORDER)?.let { saved ->
                val order = cardOrder(saved, state.value?.order ?: listOf(card), card)
                container.preferences.setString(PrefKeys.CARD_ORDER, cardOrderText(moveCard(order, card, order.size)))
            }
            withContext(Dispatchers.IO) { addBalanceEntry(db, BalanceKind.DEFAULT, 0, card = card) }
        }
    }

    /** Hides a card, or brings a removed one back unless another card took its name or number. */
    fun setRemoved(
        card: BalanceCard,
        removed: Boolean,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val problem =
                withContext(Dispatchers.IO) {
                    val problem =
                        if (removed) null else cardProblem(card.id, card.title, card.numbers.joinToString(","), listCards(db))
                    if (problem == null) setCardRemoved(db, card.id, removed)
                    problem
                }
            if (problem == null) {
                onDone()
            } else {
                Dialogs.showAlert(title = "Can't bring ${card.title} back", message = "$problem Change that card first.")
            }
        }
    }

    fun deleteEntry(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { deleteBalanceEntry(db, id) }
        }
    }
}

private fun pad(n: Int): String = n.toString().padStart(2, '0')

internal fun whenText(at: Long): String {
    val dateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
    return "${formatLogDate(dateTime.toLocalDate().toString())} at ${pad(dateTime.hour)}:${pad(dateTime.minute)}"
}

@Composable
internal fun Loading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = LocalSnapPalette.current.primary)
    }
}

/** One card with its breakdown and history; swipe the card sideways for the others. */
@Composable
fun BalanceCardScreen(
    container: AppContainer,
    cardParam: String?,
    onBack: () -> Unit,
    onAddMoney: (String) -> Unit,
    onSetBalance: (String, Currency?) -> Unit,
    onEdit: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: BalanceViewModel = appViewModel { BalanceViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state
    if (current == null) {
        Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
            TopBar(title = "", onBack = onBack)
            Loading()
        }
        return
    }
    val pager =
        rememberPagerState(
            initialPage = current.cards.indexOfFirst { it.card.id == cardParam }.coerceAtLeast(0),
        ) { current.cards.size }
    // One card fewer after removing the last one, until the screen closes.
    val balance = current.cards[pager.currentPage.coerceAtMost(current.cards.lastIndex)]
    val card = balance.card
    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = card.title, onBack = onBack)
        val summary = balance.summary
        val entries = current.entries.filter { it.card == card.id }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp)
                    .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 24.dp),
                pageSpacing = 10.dp,
            ) { page -> CardFace(balance = current.cards[page], photo = current.photos[current.cards[page].card.id]) }
            Column(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SnapButton(
                        label = "Add money",
                        kind = if (summary != null) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                        disabled = summary == null,
                        onClick = { onAddMoney(card.id) },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Set balance",
                        kind = if (summary != null) ButtonKind.SECONDARY else ButtonKind.PRIMARY,
                        onClick = { onSetBalance(card.id, null) },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(c.card, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (summary != null) {
                        BreakdownLine(
                            label = "Set on ${whenText(summary.since.at)}",
                            value = formatMoney(summary.since.amount, balance.currency),
                        )
                        BreakdownLine(
                            label = "Money added since",
                            value = "+ ${formatMoney(summary.added, balance.currency)}",
                        )
                        BreakdownLine(
                            label = if (balance.isDefault) "Spent and sent since" else "Spent since",
                            value = "- ${formatMoney(summary.spent, balance.currency)}",
                        )
                        balance.notCounted.forEach { (currency, total) ->
                            BreakdownLine(
                                label = "Paid in ${currencyName(currency)}, not taken off",
                                value = formatMoney(total, currency),
                            )
                        }
                    }
                    SnapText(
                        text = cardHint(balance),
                        color = c.muted,
                        fontSize = 13f,
                        lineHeight = 19f,
                    )
                }
                CardOptions(
                    balance = balance,
                    onMakeDefault = { vm.makeDefault(card.id) },
                    onCurrency = { onSetBalance(card.id, it) },
                    onEdit = { onEdit(card.id) },
                    onRemove = { vm.setRemoved(card, true, onDone = onBack) },
                )
                if (entries.isNotEmpty()) History(entries, onDelete = vm::deleteEntry)
            }
        }
    }
}

internal fun parseAmount(
    text: String,
    currency: Currency,
): Long? = if (currency == Currency.HUF) parseForints(text) else parseMoney(text, currency)

internal fun amountProblem(currency: Currency): String =
    if (currency == Currency.HUF) {
        "Enter the amount in whole forints, for example 78000."
    } else {
        "Enter the amount in ${currency.name}, for example 120.50."
    }

internal fun currencyName(currency: Currency): String = if (currency == Currency.HUF) "Ft" else currency.name

private fun cardHint(b: CardBalance): String {
    val name = b.card.title
    val numbers = b.card.numbers
    val shown = numbers.joinToString(" or ") { "•••• $it" }
    return when {
        b.summary == null ->
            "Set the balance to the amount on this card now. Expenses after that lower it; money you add raises it." +
                if (numbers.isEmpty()) " Add the card's last 4 digits under Edit card." else ""
        b.isDefault && numbers.isEmpty() ->
            "Your default card: cash, transfers and expenses with no known card number lower it."
        b.isDefault ->
            "Your default card: expenses paid with $shown lower it, and so do cash, transfers and expenses with " +
                "no known card number."
        numbers.isEmpty() ->
            "No card number yet, so no expense lowers this balance. Add the last 4 digits under Edit card."
        else -> "Expenses paid with $shown lower this balance."
    }
}

/** Which card pays by default and the card's currency (D132); editing and removing it (D134). */
@Composable
private fun CardOptions(
    balance: CardBalance,
    onMakeDefault: () -> Unit,
    onCurrency: (Currency) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val name = balance.card.title
    SettingsGroup(title = "Card") {
        SettingsRow(
            icon = "credit_card",
            title = "Default card",
            subtitle =
                if (balance.isDefault) {
                    "Yes. Cash and unknown card numbers lower it"
                } else {
                    "No. Tap to use $name by default"
                },
            chevron = !balance.isDefault,
            onPress =
                if (balance.isDefault) {
                    null
                } else {
                    { askDefault(balance, onMakeDefault) }
                },
        )
        SettingsDivider()
        SettingsRow(
            icon = "currency_exchange",
            title = "Currency",
            subtitle = currencyName(balance.currency),
            onPress = { askCurrency(balance, onCurrency) },
        )
        SettingsDivider()
        SettingsRow(
            icon = "edit",
            title = "Edit card",
            subtitle = "Name, look, photo and last 4 digits",
            onPress = onEdit,
        )
        SettingsDivider()
        SettingsRow(
            icon = "delete",
            title = "Remove card",
            danger = true,
            chevron = false,
            onPress = { askRemove(balance, onRemove) },
        )
    }
}

private fun askRemove(
    balance: CardBalance,
    onRemove: () -> Unit,
) {
    val name = balance.card.title
    if (balance.isDefault) {
        Dialogs.showAlert(
            title = "$name is your default card",
            message = "Make another card the default first. Then you can remove $name.",
        )
        return
    }
    Dialogs.showAlert(
        title = "Remove $name?",
        message =
            "It leaves your cards, and its balance no longer counts in the main balance. Everything is kept, and you can " +
                "bring it back from the Cards screen.",
        buttons =
            listOf(
                AlertButton("Cancel", AlertButtonStyle.CANCEL),
                AlertButton("Remove", AlertButtonStyle.DESTRUCTIVE, onRemove),
            ),
    )
}

private fun askDefault(
    balance: CardBalance,
    onMakeDefault: () -> Unit,
) {
    val name = balance.card.title
    if (balance.summary == null) {
        Dialogs.showAlert(title = "Set the balance first", message = "$name needs a balance before it can be the default card.")
        return
    }
    val unit = currencyName(balance.currency)
    val foreign =
        if (balance.currency == Currency.HUF) "" else " $name is in $unit, so expenses and transfers in Ft are not taken off it."
    Dialogs.showAlert(
        title = "Use $name by default?",
        message =
            "From now on, cash, transfers and expenses with no known card number lower $name. " +
                "What you already paid stays where it is.$foreign",
        buttons =
            listOf(
                AlertButton("Cancel", AlertButtonStyle.CANCEL),
                AlertButton("Use $name", onPress = onMakeDefault),
            ),
    )
}

/** Amounts are never converted (D117), so a card in another currency starts from a new balance. */
private fun askCurrency(
    balance: CardBalance,
    onCurrency: (Currency) -> Unit,
) {
    Dialogs.showAlert(
        title = "${balance.card.title} currency",
        message =
            "Now ${currencyName(balance.currency)}. Nothing is converted: you enter the balance in the new currency next." +
                if (balance.isDefault) {
                    " This is your default card: in EUR or USD, expenses and transfers in Ft are not taken off it."
                } else {
                    ""
                },
        buttons =
            CURRENCIES.filter { it != balance.currency }.map { currency ->
                AlertButton(currencyName(currency)) { onCurrency(currency) }
            } + AlertButton("Cancel", AlertButtonStyle.CANCEL),
    )
}

internal fun askDelete(
    message: String,
    onDelete: () -> Unit,
) {
    Dialogs.showAlert(
        title = "Delete this entry?",
        message = message,
        buttons =
            listOf(
                AlertButton("Cancel", AlertButtonStyle.CANCEL),
                AlertButton("Delete", AlertButtonStyle.DESTRUCTIVE, onDelete),
            ),
    )
}

@Composable
private fun History(
    entries: List<BalanceEntryEntity>,
    onDelete: (String) -> Unit,
) {
    SettingsGroup(title = "History", footer = "Tap an entry to delete it.") {
        entries.forEachIndexed { index, entry ->
            if (index > 0) SettingsDivider()
            val amount = formatMoney(entry.amount, currencyOf(entry.currency))
            val title =
                when (entry.kind) {
                    "default" -> "Made the default card"
                    "set" -> "Balance set to $amount"
                    else -> "Added $amount${entry.note?.let { ", $it" } ?: ""}"
                }
            SettingsRow(
                icon =
                    when (entry.kind) {
                        "default" -> "credit_card"
                        "set" -> "account_balance"
                        else -> "add_card"
                    },
                title = title,
                subtitle = whenText(entry.at),
                chevron = false,
                onPress = {
                    askDelete(
                        message =
                            if (entry.kind == "default") {
                                "The card that was the default before is used again."
                            } else {
                                "$title. The balance is worked out again without it."
                            },
                        onDelete = { onDelete(entry.id) },
                    )
                },
            )
        }
    }
}

@Composable
internal fun BreakdownLine(
    label: String,
    value: String,
) {
    val c = LocalSnapPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SnapText(
            text = label,
            modifier = Modifier.weight(1f),
            color = c.muted,
            fontSize = 12f,
        )
        SnapText(
            text = value,
            color = c.text,
            fontSize = 13f,
            fontWeight = 600,
        )
    }
}

@Composable
fun BalanceEntryScreen(
    container: AppContainer,
    kindParam: String?,
    cardParam: String?,
    currencyParam: String?,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    // Money can only be added to a balance that is set, so without one this sets it.
    var hasBalance by remember { mutableStateOf(true) }
    val kind = if (kindParam == "add" && hasBalance) "add" else "set"
    // Add money from the + button names no card: it goes to the default one.
    var loaded by remember { mutableStateOf<BalanceCard?>(null) }
    var currency by remember { mutableStateOf(Currency.HUF) }
    LaunchedEffect(cardParam) {
        val balances = withContext(Dispatchers.IO) { getCardBalances(db) }
        val balance = balances.firstOrNull { it.card.id == cardParam } ?: balances.first { it.isDefault }
        currency = currencyParam?.let(::currencyOf) ?: balance.currency
        hasBalance = balance.summary != null
        loaded = balance.card
    }
    val now = remember { LocalTime.now() }
    val today = remember { LocalDate.now().toString() }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today) }
    var hour by remember { mutableStateOf(now.hour) }
    var minute by remember { mutableStateOf(now.minute) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun save(card: BalanceCard) {
        if (saving) return
        val value = parseAmount(amount, currency)
        if (value == null) {
            error = amountProblem(currency)
            return
        }
        if (kind == "add" && value <= 0L) {
            error = "Enter the amount of money that came in."
            return
        }
        val at = localMoment(date, formatClock(hour, minute))
        if (at > System.currentTimeMillis() + 60_000L) {
            error = "The time can’t be in the future."
            return
        }
        saving = true
        scope.launch {
            withContext(Dispatchers.IO) {
                addBalanceEntry(
                    db = db,
                    kind = if (kind == "add") BalanceKind.ADD else BalanceKind.SET,
                    amount = value,
                    note = if (kind == "add") note else null,
                    at = at,
                    card = card.id,
                    currency = currency,
                )
            }
            onBack()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = (if (kind == "add") "Add money" else "Set balance") + (loaded?.let { ", ${it.title}" } ?: ""), onBack = onBack)
        val card = loaded ?: return@Column
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SnapText(
                text =
                    if (kindParam == "add" && !hasBalance) {
                        "Set the balance of ${card.title} first: the amount on it right now, with the new money. After that you can add money."
                    } else if (kind == "add") {
                        "Salary, a transfer or a top-up. It raises this card's balance."
                    } else {
                        "The amount on your ${card.title} card right now. Expenses paid with it after this moment lower it."
                    },
                color = c.muted,
            )
            if (kind == "set") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SnapText(
                        text = "Currency",
                        modifier = Modifier.padding(start = 2.dp),
                        color = c.muted,
                        fontSize = 14f,
                        lineHeight = 20f,
                    )
                    Picker(
                        label = "Currency",
                        value = currency.name,
                        options = CURRENCIES.map { it.name },
                        onChange = { currency = currencyOf(it) },
                    )
                }
            }
            FormField(
                label = "Amount in ${currencyName(currency)}",
                value = amount,
                onChangeText = { amount = it },
                keyboardType = if (currency == Currency.HUF) "number-pad" else "decimal-pad",
                placeholder =
                    when {
                        currency != Currency.HUF -> "120.50"
                        kind == "add" -> "150000"
                        else -> "78000"
                    },
            )
            if (kind == "add") {
                FormField(
                    label = "Note (optional)",
                    value = note,
                    onChangeText = { note = it },
                    placeholder = "Salary",
                )
            }
            SettingsGroup(title = "When") {
                SettingsRow(
                    icon = "calendar_month",
                    title = "Date",
                    subtitle = formatLogDate(date),
                    onPress = {
                        Dialogs.openDatePicker(
                            DatePickerOptions(
                                value = date,
                                max = LocalDate.now().toString(),
                                onPick = { date = it },
                            ),
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    icon = "schedule",
                    title = "Time",
                    subtitle = formatClock(hour, minute),
                    onPress = {
                        Dialogs.openTimePicker(
                            TimePickerOptions(
                                hour = hour,
                                minute = minute,
                                onPick = { h, m ->
                                    hour = h
                                    minute = m
                                },
                            ),
                        )
                    },
                )
            }
            if (error != null) {
                Banner(tone = BannerTone.ERROR, text = error!!)
            }
            SnapButton(
                label = "Save",
                onClick = { save(card) },
                disabled = saving,
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
