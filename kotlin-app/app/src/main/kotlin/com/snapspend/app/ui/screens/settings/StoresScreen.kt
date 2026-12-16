package com.snapspend.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.applyAliasToReceipts
import com.snapspend.app.data.countReceiptsWithStore
import com.snapspend.app.data.deleteStoreAlias
import com.snapspend.app.data.listStores
import com.snapspend.app.data.saveStoreAlias
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.IconButton
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.receipt.StoreAlias
import com.snapspend.core.receipt.StoreAliasErrors
import com.snapspend.core.receipt.checkStoreAlias
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class StoreMessage(
    val tone: BannerTone,
    val text: String,
)

private data class StoreForm(
    val raw: String = "",
    val canonical: String = "",
    val editing: String? = null,
)

private sealed interface SaveOutcome {
    data class Saved(
        val alias: StoreAlias,
        val receipts: Int,
    ) : SaveOutcome

    data class Error(
        val text: String,
    ) : SaveOutcome
}

private fun receiptsText(n: Int): String = "$n saved expense${if (n == 1) "" else "s"}"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoresScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val aliasRows by db.storeAliasDao().allOrderedFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val aliases = aliasRows.map { StoreAlias(it.raw, it.canonical) }
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf(StoreForm()) }
    var errors by remember { mutableStateOf<StoreAliasErrors?>(null) }
    var message by remember { mutableStateOf<StoreMessage?>(null) }
    val stores by
        produceState(initialValue = emptyList<String>(), version) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        listStores(db)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
        }
    val suggestions =
        remember(stores, aliases) {
            val used = aliases.flatMap { listOf(it.raw.lowercase(), it.canonical.lowercase()) }.toSet()
            stores.filter { it.lowercase() !in used }
        }

    fun setField(
        key: String,
        value: String,
    ) {
        form =
            if (key == "raw") {
                form.copy(raw = value)
            } else {
                form.copy(canonical = value)
            }
        errors =
            if (key == "raw") {
                errors?.copy(raw = null)
            } else {
                errors?.copy(canonical = null)
            }
    }

    fun reset() {
        form = StoreForm()
        errors = null
    }

    fun onSave() {
        val problems = checkStoreAlias(form.raw, form.canonical, aliases, form.editing)
        if (problems != null) {
            errors = problems
            return
        }
        val raw = form.raw
        val canonical = form.canonical
        val previousRaw = form.editing
        scope.launch {
            val outcome =
                withContext(Dispatchers.IO) {
                    try {
                        val saved = saveStoreAlias(db, StoreAlias(raw, canonical), previousRaw)
                        val n = countReceiptsWithStore(db, saved.raw)
                        SaveOutcome.Saved(saved, n)
                    } catch (e: Exception) {
                        SaveOutcome.Error(e.message ?: "Could not save.")
                    }
                }
            when (outcome) {
                is SaveOutcome.Error -> message = StoreMessage(BannerTone.ERROR, outcome.text)
                is SaveOutcome.Saved -> {
                    val saved = outcome.alias
                    val n = outcome.receipts
                    reset()
                    message =
                        StoreMessage(
                            BannerTone.OK,
                            "New expenses from \"${saved.raw}\" show as \"${saved.canonical}\".",
                        )
                    if (n > 0) {
                        Dialogs.showAlert(
                            title = "Rename saved expenses too?",
                            message =
                                "${receiptsText(n)} still say \"${saved.raw}\". " +
                                    "Change them to \"${saved.canonical}\"?",
                            buttons =
                                listOf(
                                    AlertButton("Leave them", AlertButtonStyle.CANCEL),
                                    AlertButton("Rename") {
                                        scope.launch {
                                            val changed =
                                                withContext(Dispatchers.IO) {
                                                    try {
                                                        applyAliasToReceipts(db, saved)
                                                    } catch (_: Exception) {
                                                        0
                                                    }
                                                }
                                            message =
                                                StoreMessage(
                                                    BannerTone.OK,
                                                    "Saved, and ${receiptsText(changed)} renamed to \"${saved.canonical}\".",
                                                )
                                        }
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }

    fun confirmDelete(alias: StoreAlias) {
        val wasEditing = form.editing == alias.raw
        Dialogs.showAlert(
            title = "Remove \"${alias.raw}\"?",
            message =
                "New expenses from \"${alias.raw}\" will keep the printed name. Saved expenses don't change.",
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Remove", AlertButtonStyle.DESTRUCTIVE) {
                        scope.launch {
                            val error =
                                withContext(Dispatchers.IO) {
                                    try {
                                        deleteStoreAlias(db, alias.raw)
                                        null
                                    } catch (e: Exception) {
                                        e.message ?: "Could not remove."
                                    }
                                }
                            if (wasEditing) reset()
                            message =
                                if (error != null) {
                                    StoreMessage(BannerTone.ERROR, error)
                                } else {
                                    StoreMessage(BannerTone.OK, "Removed \"${alias.raw}\".")
                                }
                        }
                    },
                ),
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Store names", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SnapText(
                text =
                    "When a receipt's store matches a printed name (ignoring capitals and spaces), it is " +
                        "saved under the display name. For example INTERSPAR becomes SPAR (Interspar).",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 18f,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(c.card, RoundedCornerShape(10.dp))
                        .border(1.dp, c.border, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SnapText(
                    text = if (form.editing != null) "Edit \"${form.editing}\"" else "Add a store name",
                    color = c.text,
                    fontSize = 16f,
                    fontWeight = 600,
                )
                FormField(
                    value = form.raw,
                    onChangeText = { setField("raw", it) },
                    label = "Printed name",
                    error = errors?.raw,
                    placeholder = "e.g. TESCO GLOBAL ÁRUHÁZAK",
                    autoCapitalize = "characters",
                )
                if (form.editing == null && suggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (s in suggestions.take(12)) {
                            Box(
                                modifier =
                                    Modifier
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(c.field, RoundedCornerShape(18.dp))
                                        .border(1.dp, c.border, RoundedCornerShape(18.dp))
                                        .clickable(role = Role.Button) { setField("raw", s) }
                                        .semantics { contentDescription = "Use $s as the printed name" }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                SnapText(
                                    text = s,
                                    color = c.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                FormField(
                    value = form.canonical,
                    onChangeText = { setField("canonical", it) },
                    label = "Show as",
                    error = errors?.canonical,
                    placeholder = "e.g. TESCO",
                    autoCapitalize = "words",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SnapButton(
                        label = if (form.editing != null) "Save" else "Add",
                        onClick = ::onSave,
                        disabled = form.raw.trim().isEmpty() || form.canonical.trim().isEmpty(),
                    )
                    if (form.editing != null || form.raw.isNotEmpty() || form.canonical.isNotEmpty()) {
                        SnapButton(
                            label = "Cancel",
                            kind = ButtonKind.SECONDARY,
                            onClick = ::reset,
                        )
                    }
                }
            }
            message?.let { Banner(tone = it.tone, text = it.text) }
            if (aliases.isEmpty()) {
                SnapText(
                    text = "No store names yet.",
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 18f,
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    for ((index, alias) in aliases.withIndex()) {
                        if (index > 0) {
                            Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.border))
                        }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                SnapText(
                                    text = alias.raw,
                                    color = c.muted,
                                    fontSize = 12f,
                                )
                                SnapText(
                                    text = "Shows as ${alias.canonical}",
                                    color = c.text,
                                    fontSize = 16f,
                                )
                            }
                            IconButton(
                                icon = "edit",
                                accessibilityLabel = "Edit ${alias.raw}",
                                onClick = {
                                    message = null
                                    errors = null
                                    form = StoreForm(alias.raw, alias.canonical, alias.raw)
                                },
                            )
                            IconButton(
                                icon = "close",
                                accessibilityLabel = "Remove ${alias.raw}",
                                danger = true,
                                onClick = { confirmDelete(alias) },
                            )
                        }
                    }
                }
            }
        }
    }
}
