package com.snapspend.app.ui.screens.balance

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.deleteBalanceEntry
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.data.listBalanceEntries
import com.snapspend.app.data.toCore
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
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.balanceCardOf
import com.snapspend.core.balance.cardNumbersProblem
import com.snapspend.core.balance.computeCardBalances
import com.snapspend.core.balance.localMoment
import com.snapspend.core.balance.parseCardNumbers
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
        ) { _, _ -> 1 }

    val state: StateFlow<BalanceUiState?> =
        trigger
            .mapLatest {
                withContext(Dispatchers.IO) {
                    BalanceUiState(
                        cards = getCardBalances(db),
                        entries = listBalanceEntries(db),
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun makeDefault(card: BalanceCard) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { addBalanceEntry(db, BalanceKind.DEFAULT, 0, card = card) }
        }
    }

    fun deleteEntry(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { deleteBalanceEntry(db, id) }
        }
    }
}

private fun pad(n: Int): String = n.toString().padStart(2, '0')

private fun whenText(at: Long): String {
    val dateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
    return "${formatLogDate(dateTime.toLocalDate().toString())} at ${pad(dateTime.hour)}:${pad(dateTime.minute)}"
}

/**
 * The cards as in Google Wallet (D130, D131): closed at first, with the default card in front and only the
 * edges of the others behind it. A tap or "Show all" opens the stack; then a tap opens a card.
 */
@Composable
fun BalanceScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenCard: (BalanceCard) -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: BalanceViewModel = appViewModel { BalanceViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state
    // Saved, so the stack is still open after coming back from a card.
    var open by rememberSaveable { mutableStateOf(false) }
    val opened by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "stack",
    )
    BackHandler(enabled = open) { open = false }
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Cards", onBack = { if (open) open = false else onBack() })
        if (current == null) {
            Loading()
            return@Column
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val u = (maxWidth - STACK_PADDING * 2) / CARD_WIDTH
            // The default card lies in front, the others keep their order.
            val stack = current.cards.sortedBy { it.isDefault }
            val covered = stack.size - 1
            // As in the picture, or a little tighter when that lets the whole stack fit the screen.
            val room = (maxHeight - STACK_PADDING * 2 - u * CARD_HEIGHT) / covered
            val openStrip = room.coerceIn(u * MIN_STRIP, u * CARD_STRIP)
            val strip = lerp(u * CLOSED_STRIP, openStrip, opened)
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(STACK_PADDING),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(strip * covered + u * CARD_HEIGHT)) {
                    stack.forEachIndexed { index, balance ->
                        val tap = { if (open) onOpenCard(balance.card) else open = true }
                        val label =
                            "${balance.card.title}, ${balanceText(balance)}. ${if (open) "Open" else "Show all cards"}"
                        CardFace(
                            balance = balance,
                            visible = if (index < covered) openStrip else null,
                            modifier =
                                Modifier
                                    .offset(y = strip * index)
                                    .graphicsLayer {
                                        // Closed, the cards further back are a little narrower.
                                        scaleX = 1f - (covered - index) * CLOSED_NARROWER * (1f - opened)
                                    }.clip(RoundedCornerShape(u * 26f))
                                    .clickable(role = Role.Button, onClick = tap)
                                    .clearAndSetSemantics {
                                        role = Role.Button
                                        contentDescription = label
                                        onClick {
                                            tap()
                                            true
                                        }
                                    },
                        )
                    }
                }
                if (!open) {
                    SnapButton(
                        label = "Show all",
                        kind = ButtonKind.SECONDARY,
                        onClick = { open = true },
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** How much of each card shows behind the front one while the stack is closed: no logos yet. */
private const val CLOSED_STRIP = 18f
private const val CLOSED_NARROWER = 0.035f

private val STACK_PADDING = 16.dp

/** The least of a covered card that still has room for its logo and balance. */
private const val MIN_STRIP = 180f

@Composable
private fun Loading() {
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
    onAddMoney: (BalanceCard) -> Unit,
    onSetBalance: (BalanceCard, Currency?) -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: BalanceViewModel = appViewModel { BalanceViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val pager = rememberPagerState(initialPage = balanceCardOf(cardParam).ordinal) { BalanceCard.entries.size }
    val current = state
    val card = BalanceCard.entries[pager.currentPage]
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = card.title, onBack = onBack)
        if (current == null) {
            Loading()
            return@Column
        }
        val balance = current.cards.first { it.card == card }
        val summary = balance.summary
        val entries = current.entries.filter { balanceCardOf(it.card) == card }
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
            ) { page -> CardFace(balance = current.cards[page]) }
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
                        onClick = { onAddMoney(card) },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Set balance",
                        kind = if (summary != null) ButtonKind.SECONDARY else ButtonKind.PRIMARY,
                        onClick = { onSetBalance(card, null) },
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
                    onMakeDefault = { vm.makeDefault(card) },
                    onCurrency = { onSetBalance(card, it) },
                )
                if (entries.isNotEmpty()) History(entries, onDelete = vm::deleteEntry)
            }
        }
    }
}

private fun currencyName(currency: Currency): String = if (currency == Currency.HUF) "Ft" else currency.name

private fun cardHint(b: CardBalance): String {
    val name = b.card.title
    val numbers = if (b.card == BalanceCard.ERSTE) listOf("8061") else b.numbers
    val shown = numbers.joinToString(" or ") { "•••• $it" }
    return when {
        b.summary == null && b.card == BalanceCard.ERSTE ->
            "Set the balance to the amount in your bank account now. Expenses after that lower it; money you add raises it."
        b.summary == null ->
            "Set the balance and the card's last 4 digits. Expenses paid with that number then lower $name."
        b.isDefault && numbers.isEmpty() ->
            "Your default card: cash, transfers and expenses with no known card number lower it."
        b.isDefault ->
            "Your default card: expenses paid with $shown lower it, and so do cash, transfers and expenses with " +
                "no known card number."
        numbers.isEmpty() ->
            "No card number yet, so no expense lowers this balance. Add the last 4 digits under Set balance."
        else -> "Expenses paid with $shown lower this balance."
    }
}

/** Which card pays by default, and the card's currency (D132). */
@Composable
private fun CardOptions(
    balance: CardBalance,
    onMakeDefault: () -> Unit,
    onCurrency: (Currency) -> Unit,
) {
    val name = balance.card.title
    SettingsGroup(title = "Card") {
        SettingsRow(
            icon = "credit_card",
            title = "Default card",
            subtitle =
                if (balance.isDefault) {
                    "Yes. It is the main balance on Home"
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
    }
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
            "From now on, cash, transfers and expenses with no known card number lower $name, and Home shows its " +
                "balance. What you already paid stays where it is.$foreign",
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
        message = "Now ${currencyName(balance.currency)}. Nothing is converted: you enter the balance in the new currency next.",
        buttons =
            CURRENCIES.filter { it != balance.currency }.map { currency ->
                AlertButton(currencyName(currency)) { onCurrency(currency) }
            } + AlertButton("Cancel", AlertButtonStyle.CANCEL),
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
                    Dialogs.showAlert(
                        title = "Delete this entry?",
                        message =
                            if (entry.kind == "default") {
                                "The card that was the default before is used again."
                            } else {
                                "$title. The balance is worked out again without it."
                            },
                        buttons =
                            listOf(
                                AlertButton("Cancel", AlertButtonStyle.CANCEL),
                                AlertButton("Delete", AlertButtonStyle.DESTRUCTIVE) { onDelete(entry.id) },
                            ),
                    )
                },
            )
        }
    }
}

@Composable
private fun BreakdownLine(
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
    val kind = if (kindParam == "add") "add" else "set"
    // Add money from the + button names no card: it goes to the default one.
    var card by remember { mutableStateOf(balanceCardOf(cardParam)) }
    var loaded by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<BalanceEntry>()) }
    var currency by remember { mutableStateOf(Currency.HUF) }
    var numbers by remember { mutableStateOf("") }
    LaunchedEffect(cardParam) {
        val saved = withContext(Dispatchers.IO) { listBalanceEntries(db).map { it.toCore() } }
        val balance = computeCardBalances(saved, emptyList()).first { if (cardParam == null) it.isDefault else it.card.id == cardParam }
        card = balance.card
        entries = saved
        currency = currencyParam?.let(::currencyOf) ?: balance.currency
        numbers = balance.numbers.joinToString(", ")
        loaded = true
    }
    val now = remember { LocalTime.now() }
    val today = remember { LocalDate.now().toString() }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today) }
    var hour by remember { mutableStateOf(now.hour) }
    var minute by remember { mutableStateOf(now.minute) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        val value = if (currency == Currency.HUF) parseForints(amount) else parseMoney(amount, currency)
        if (value == null) {
            error =
                if (currency == Currency.HUF) {
                    "Enter the amount in whole forints, for example 78000."
                } else {
                    "Enter the amount in ${currency.name}, for example 120.50."
                }
            return
        }
        val withNumbers = kind == "set" && card != BalanceCard.ERSTE
        if (withNumbers) {
            cardNumbersProblem(card, numbers, entries)?.let {
                error = it
                return
            }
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
        scope.launch {
            withContext(Dispatchers.IO) {
                addBalanceEntry(
                    db = db,
                    kind = if (kind == "add") BalanceKind.ADD else BalanceKind.SET,
                    amount = value,
                    note = if (kind == "add") note else null,
                    at = at,
                    card = card,
                    currency = currency,
                    cardNumbers = if (withNumbers) parseCardNumbers(numbers)?.joinToString(",") else null,
                )
            }
            onBack()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = (if (kind == "add") "Add money" else "Set balance") + if (loaded) ", ${card.title}" else "", onBack = onBack)
        if (!loaded) return@Column
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SnapText(
                text =
                    if (kind == "add") {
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
            if (kind == "set" && card != BalanceCard.ERSTE) {
                FormField(
                    label = "Card's last 4 digits",
                    value = numbers,
                    onChangeText = { numbers = it },
                    placeholder = "1234, 5678",
                )
                SnapText(
                    text =
                        "Phone payments can print another number on the receipt. Enter both, with a comma between them.",
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 19f,
                )
            }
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
                onClick = ::save,
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
