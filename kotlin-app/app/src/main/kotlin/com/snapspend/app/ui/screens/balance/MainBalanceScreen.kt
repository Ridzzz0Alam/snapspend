package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.MainBalanceChange
import com.snapspend.core.balance.adjustMainBalance
import com.snapspend.core.balance.mainBalance
import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatMoney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sets the money on all cards together (D142); the default card takes the difference. */
@Composable
fun MainBalanceScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val loaded by produceState<List<CardBalance>?>(null) { value = withContext(Dispatchers.IO) { getCardBalances(db) } }
    var amount by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = "Adjust main balance", onBack = onBack)
        val cards = loaded ?: return@Column
        val main = mainBalance(cards)
        val default = cards.first { it.isDefault }
        val currency = main?.currency ?: default.currency

        fun save() {
            val total = parseAmount(amount, currency)
            if (total == null) {
                error = amountProblem(currency)
                return
            }
            if (saving) return
            saving = true
            scope.launch {
                // Worked out again: an expense may have been saved in the meantime.
                val problem =
                    withContext(Dispatchers.IO) {
                        when (val change = adjustMainBalance(getCardBalances(db), total)) {
                            is MainBalanceChange.Problem -> change.text
                            is MainBalanceChange.Set -> {
                                addBalanceEntry(db, BalanceKind.SET, change.amount, card = change.card, currency = change.currency)
                                null
                            }
                        }
                    }
                saving = false
                error = problem
                if (problem == null) onBack()
            }
        }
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
                    "The money on all your cards together right now" +
                        (if (main != null) ". The app has ${formatMoney(main.total, currency)}" else "") +
                        ". The difference goes on ${default.card.title}, your default card; the other cards stay as they are.",
                color = c.muted,
            )
            FormField(
                label = "Main balance in ${currencyName(currency)}",
                value = amount,
                onChangeText = { amount = it },
                keyboardType = if (currency == Currency.HUF) "number-pad" else "decimal-pad",
                placeholder = if (currency == Currency.HUF) "78000" else "120.50",
            )
            error?.let { Banner(tone = BannerTone.ERROR, text = it) }
            SnapButton(
                label = "Save",
                onClick = ::save,
                disabled = saving,
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
