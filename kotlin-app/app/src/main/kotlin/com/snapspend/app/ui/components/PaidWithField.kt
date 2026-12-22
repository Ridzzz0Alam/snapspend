package com.snapspend.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.listBalanceEntries
import com.snapspend.app.data.listCards
import com.snapspend.app.data.toCore
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.defaultCard
import com.snapspend.core.balance.paidWithChoices
import com.snapspend.core.balance.paidWithLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The card whose balance an expense added by hand lowers (D143), stored as its last 4 digits. */
@Composable
internal fun PaidWithField(
    db: SnapSpendDatabase,
    last4: String,
    onChange: (String) -> Unit,
) {
    val loaded by produceState<Pair<List<BalanceCard>, String>?>(null) {
        value =
            withContext(Dispatchers.IO) {
                val cards = listCards(db)
                cards to defaultCard(listBalanceEntries(db).map { it.toCore() }, cards).id
            }
    }
    val (cards, default) = loaded ?: return
    val choices = paidWithChoices(cards, default)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SnapText(
            text = "Paid with",
            modifier = Modifier.padding(start = 2.dp),
            color = LocalSnapPalette.current.muted,
            fontSize = 14f,
            lineHeight = 20f,
        )
        Picker(
            label = "Paid with",
            value = paidWithLabel(last4, cards, default),
            options = choices.map { it.label },
            onChange = { label ->
                val number = choices.first { it.label == label }.last4
                if (number != null) {
                    onChange(number)
                } else {
                    Dialogs.showAlert(
                        title = "$label has no number yet",
                        message = "Add its last 4 digits first: tap the main balance, open $label, then Edit card.",
                    )
                }
            },
        )
    }
}
