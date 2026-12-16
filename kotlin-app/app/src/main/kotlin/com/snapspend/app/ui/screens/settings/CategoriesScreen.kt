package com.snapspend.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addCategory
import com.snapspend.app.data.categoryUsage
import com.snapspend.app.data.deleteCategory
import com.snapspend.app.data.moveCategory
import com.snapspend.app.data.renameCategory
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.IconButton
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.checkCategoryName
import com.snapspend.core.items.cleanName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class EditState(
    val from: String,
    val to: String,
    val error: String? = null,
)

private data class ScreenMessage(
    val tone: BannerTone,
    val text: String,
)

private fun receiptsText(n: Int): String = "$n saved expense${if (n == 1) "" else "s"}"

@Composable
fun CategoriesScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val list by db.categoryDao().namesFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    var newError by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<EditState?>(null) }
    var message by remember { mutableStateOf<ScreenMessage?>(null) }
    val usage by
        produceState<Map<String, Pair<Int, Int>>>(initialValue = emptyMap(), list, version) {
            value =
                withContext(Dispatchers.IO) {
                    list.associateWith { name ->
                        try {
                            categoryUsage(db, name)
                        } catch (_: Exception) {
                            0 to 0
                        }
                    }
                }
        }

    fun run(
        task: () -> String,
        onSuccess: () -> Unit = {},
    ) {
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { task() }
                onSuccess()
                message = ScreenMessage(BannerTone.OK, text)
            } catch (e: Exception) {
                message = ScreenMessage(BannerTone.ERROR, e.message ?: "Something went wrong.")
            }
        }
    }

    fun onAdd() {
        val error = checkCategoryName(newName, list)
        newError = error
        if (error != null) return
        val name = newName
        run({ "Added \"${addCategory(db, name)}\"." }) { newName = "" }
    }

    fun onRename() {
        val current = editing ?: return
        val error = checkCategoryName(current.to, list, current.from)
        if (error != null) {
            editing = current.copy(error = error)
            return
        }
        val from = current.from
        val to = cleanName(current.to)
        editing = null
        if (to == from) return
        run {
            val n = renameCategory(db, from, to)
            "Renamed \"$from\" to \"$to\"${if (n > 0) "; ${receiptsText(n)} updated" else ""}."
        }
    }

    fun confirmDelete(name: String) {
        val used = usage[name]
        val detail =
            if (used != null && used.first > 0) {
                "${used.second} item${if (used.second == 1) "" else "s"} on ${receiptsText(
                    used.first,
                )} will move to \"$FALLBACK_CATEGORY\"."
            } else {
                "No saved expenses use it."
            }
        Dialogs.showAlert(
            title = "Delete \"$name\"?",
            message = detail,
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Delete", AlertButtonStyle.DESTRUCTIVE) {
                        run {
                            val n = deleteCategory(db, name)
                            "Deleted \"$name\"${if (n > 0) "; ${receiptsText(n)} moved to \"$FALLBACK_CATEGORY\"" else ""}."
                        }
                    },
                ),
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Categories", onBack = onBack)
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
                    "Gemini sorts every item into one of these. The order here is the order in pickers and " +
                        "filters. Renaming or deleting also changes saved items.",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 18f,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                FormField(
                    value = newName,
                    onChangeText = {
                        newName = it
                        newError = null
                    },
                    label = "New category",
                    error = newError,
                    autoCapitalize = "sentences",
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "Add",
                    onClick = ::onAdd,
                    disabled = newName.trim().isEmpty(),
                    modifier = Modifier.padding(bottom = 1.dp),
                )
            }
            message?.let { Banner(tone = it.tone, text = it.text) }
            Column(modifier = Modifier.fillMaxWidth()) {
                val currentEditing = editing
                for ((index, name) in list.withIndex()) {
                    // Old list: a hairline above the list and under every row.
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.border))
                    if (currentEditing?.from == name) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(c.card)
                                    .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FormField(
                                value = currentEditing.to,
                                onChangeText = { to -> editing = EditState(currentEditing.from, to) },
                                label = "Rename \"${currentEditing.from}\"",
                                error = currentEditing.error,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SnapButton(
                                    label = "Save",
                                    onClick = ::onRename,
                                    disabled = currentEditing.to.trim().isEmpty(),
                                )
                                SnapButton(
                                    label = "Cancel",
                                    kind = com.snapspend.app.ui.components.ButtonKind.SECONDARY,
                                    onClick = { editing = null },
                                )
                            }
                        }
                    } else {
                        val isFallback = name == FALLBACK_CATEGORY
                        val items = usage[name]?.second ?: 0
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(0.dp),
                            ) {
                                SnapText(text = name, color = c.text, fontSize = 16f)
                                SnapText(
                                    text = "$items item${if (items == 1) "" else "s"}${if (isFallback) " (always kept)" else ""}",
                                    color = c.muted,
                                    fontSize = 12f,
                                )
                            }
                            IconButton(
                                icon = "arrow_upward",
                                accessibilityLabel = "Move $name up",
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            try {
                                                moveCategory(db, name, -1)
                                            } catch (_: Exception) {
                                            }
                                        }
                                    }
                                },
                                enabled = index != 0,
                            )
                            IconButton(
                                icon = "arrow_downward",
                                accessibilityLabel = "Move $name down",
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            try {
                                                moveCategory(db, name, 1)
                                            } catch (_: Exception) {
                                            }
                                        }
                                    }
                                },
                                enabled = index != list.size - 1,
                            )
                            if (!isFallback) {
                                IconButton(
                                    icon = "edit",
                                    accessibilityLabel = "Rename $name",
                                    onClick = {
                                        message = null
                                        editing = EditState(name, name)
                                    },
                                )
                                IconButton(
                                    icon = "close",
                                    accessibilityLabel = "Delete $name",
                                    danger = true,
                                    onClick = { confirmDelete(name) },
                                )
                            }
                        }
                    }
                }
                if (list.isNotEmpty()) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.border))
            }
        }
    }
}
