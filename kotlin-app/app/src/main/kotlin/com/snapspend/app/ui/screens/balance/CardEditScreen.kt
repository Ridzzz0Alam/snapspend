package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.data.inTx
import com.snapspend.app.data.listCards
import com.snapspend.app.data.saveCard
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.Picker
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.MAX_CARD_NAME
import com.snapspend.core.balance.cardProblem
import com.snapspend.core.balance.isBuiltInCard
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Adds a card, or changes the name, look and numbers of one (D134). */
@Composable
fun CardEditScreen(
    container: AppContainer,
    cardParam: String?,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val isNew = cardParam == null
    var cards by remember { mutableStateOf<List<BalanceCard>?>(null) }
    var balance by remember { mutableStateOf<CardBalance?>(null) }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf<String?>(CARD_COLORS.first()) }
    var numbers by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(Currency.HUF) }
    var amount by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(cardParam) {
        val (all, own) =
            withContext(Dispatchers.IO) { listCards(db) to getCardBalances(db).firstOrNull { it.card.id == cardParam } }
        if (own != null) {
            balance = own
            name = own.card.title
            color = own.card.color
            numbers = own.card.numbers.joinToString(", ")
            currency = own.currency
        }
        cards = all
    }

    fun save(all: List<BalanceCard>) {
        if (saving) return
        val value = if (isNew) parseAmount(amount, currency) else 0L
        error = cardProblem(cardParam, name, numbers, all) ?: if (value == null) amountProblem(currency) else null
        if (error != null || value == null) return
        saving = true
        scope.launch {
            withContext(Dispatchers.IO) {
                db.inTx {
                    val id = saveCard(db, cardParam, name, color, numbers)
                    if (isNew) addBalanceEntry(db, BalanceKind.SET, value, card = id, currency = currency)
                }
            }
            onBack()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = if (isNew) "Add card" else "Edit card", onBack = onBack)
        val all = cards ?: return@Column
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
            val card = BalanceCard(cardParam ?: "", name.ifBlank { "Card name" }, color)
            CardFace(
                balance = balance?.copy(card = card) ?: previewBalance(card, currency, parseAmount(amount, currency)),
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            FormField(
                label = "Name",
                value = name,
                onChangeText = { name = it.take(MAX_CARD_NAME) },
                placeholder = "OTP",
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("Look")
                Looks(
                    selected = color,
                    withDesign = cardParam != null && isBuiltInCard(cardParam),
                    onSelect = { color = it },
                )
            }
            if (isNew) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("Currency")
                    Picker(
                        label = "Currency",
                        value = currency.name,
                        options = CURRENCIES.map { it.name },
                        onChange = { currency = currencyOf(it) },
                    )
                }
                FormField(
                    label = "Balance now, in ${currencyName(currency)}",
                    value = amount,
                    onChangeText = { amount = it },
                    keyboardType = if (currency == Currency.HUF) "number-pad" else "decimal-pad",
                    placeholder = if (currency == Currency.HUF) "78000" else "120.50",
                )
            }
            FormField(
                label = "Last 4 digits (optional)",
                value = numbers,
                onChangeText = { numbers = it },
                placeholder = "1234, 5678",
            )
            SnapText(
                text =
                    "Expenses paid with these digits lower this card. Phone payments can print another number on the " +
                        "receipt: enter both, with a comma between them.",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 19f,
            )
            error?.let { Banner(text = it, tone = BannerTone.ERROR) }
            SnapButton(
                label = if (isNew) "Add card" else "Save",
                onClick = { save(all) },
                disabled = saving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** What the card will look like once it is saved. */
private fun previewBalance(
    card: BalanceCard,
    currency: Currency,
    amount: Long?,
): CardBalance {
    val since = BalanceEntry("", BalanceKind.SET, amount ?: 0, null, 0, null, card.id, currency)
    return CardBalance(card, currency, BalanceSummary(amount ?: 0, since, 0, 0), emptyMap())
}

@Composable
private fun Label(text: String) {
    SnapText(
        text = text,
        modifier = Modifier.padding(start = 2.dp),
        color = LocalSnapPalette.current.muted,
        fontSize = 14f,
        lineHeight = 20f,
    )
}

/** The colours to pick from; a built-in card can also keep its bank's design. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Looks(
    selected: String?,
    withDesign: Boolean,
    onSelect: (String?) -> Unit,
) {
    val c = LocalSnapPalette.current
    val looks = (if (withDesign) listOf(null) else emptyList()) + CARD_COLORS
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        looks.forEachIndexed { index, look ->
            val isSelected = look == selected
            val fill = look?.let(::cardColor) ?: c.card
            val icon =
                if (isSelected) {
                    "check"
                } else if (look == null) {
                    "credit_card"
                } else {
                    null
                }
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(fill)
                        .border(if (isSelected) 3.dp else 1.dp, if (isSelected) c.primary else c.border, CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(look) }
                        .semantics {
                            this.selected = isSelected
                            contentDescription = if (look == null) "Bank design" else "Colour ${if (withDesign) index else index + 1}"
                        },
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) MaterialSymbol(name = icon, tint = if (look == null) c.text else inkOn(fill), size = 22.dp)
            }
        }
    }
}
