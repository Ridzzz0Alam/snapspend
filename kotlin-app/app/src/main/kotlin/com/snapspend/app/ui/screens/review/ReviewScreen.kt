package com.snapspend.app.ui.screens.review

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.newId
import com.snapspend.app.data.toMatchable
import com.snapspend.app.data.walletCandidatesFor
import com.snapspend.app.media.SaveResult
import com.snapspend.app.media.attachReceipt
import com.snapspend.app.media.saveReceipt
import com.snapspend.app.ui.LiveLists
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.LocalImage
import com.snapspend.app.ui.components.ReceiptForm
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.rememberLiveLists
import com.snapspend.app.ui.rememberReceiptMediaController
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.JobStatus
import com.snapspend.core.misc.ScanJob
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.formatMoney
import com.snapspend.core.receipt.DraftInput
import com.snapspend.core.receipt.ReceiptDraft
import com.snapspend.core.receipt.draftFromExtracted
import com.snapspend.core.receipt.emptyDraft
import com.snapspend.core.receipt.normalizeReceipt
import com.snapspend.core.receipt.validateDraft
import com.snapspend.core.wallet.daysApart
import com.snapspend.core.wallet.describeWalletMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun ReviewScreen(
    container: AppContainer,
    jobId: String,
    onBack: () -> Unit,
    onSaved: (String, String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val queue by container.scanQueue.state.collectAsStateWithLifecycle()
    val job = queue.jobs.find { it.id == jobId }
    val lists = rememberLiveLists(container.database)
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Review receipt", onBack = onBack)
        when {
            job == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SnapText(text = "This receipt is no longer in the queue.")
                    SnapButton(
                        label = "Back",
                        onClick = onBack,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
            job.status != JobStatus.READY && job.status != JobStatus.FAILED -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = c.primary)
                    SnapText(text = "Reading the receipt with Gemini…", color = c.muted)
                }
            }
            !lists.loaded -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.primary)
                }
            }
            else -> {
                key(job.extracted?.rawJson ?: "failed-${job.id}") {
                    ReviewForm(
                        container = container,
                        job = job,
                        lists = lists,
                        onBack = onBack,
                        onSaved = onSaved,
                    )
                }
            }
        }
    }
}

private fun initialDraft(
    job: ScanJob,
    lists: LiveLists,
): ReceiptDraft {
    val extracted = job.extracted
    if (extracted != null) {
        val normalized =
            normalizeReceipt(
                receipt = extracted.receipt,
                aliases = lists.aliases,
                categories = lists.categories,
            )
        return draftFromExtracted(normalized, extracted.rawJson) { newId() }
    }
    return emptyDraft(ReceiptKind.SCANNED, LocalDate.now().toString()).copy(
        rawGeminiJson = job.error?.rawText,
    )
}

@Composable
private fun ReviewForm(
    container: AppContainer,
    job: ScanJob,
    lists: LiveLists,
    onBack: () -> Unit,
    onSaved: (String, String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = container.database
    val media = rememberReceiptMediaController(container)
    var draft by remember { mutableStateOf(initialDraft(job, lists)) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val busy = saving || checking

    fun runSave(
        input: DraftInput,
        walletId: String?,
    ) {
        if (saving) return
        // Stays on after a save: the screen closes.
        saving = true
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    if (walletId != null) {
                        attachReceipt(context, db, walletId, input, job.pages)
                    } else {
                        saveReceipt(context, db, input, job.pages)
                    }
                }
            when (result) {
                is SaveResult.Failed -> {
                    saveError = result.message
                    saving = false
                }
                is SaveResult.Ok -> {
                    container.scanQueue.remove(job.id)
                    onSaved(result.id, input.date)
                }
            }
        }
    }

    fun onSave() {
        if (saving || checking) return
        val result = validateDraft(draft, lists.aliases, lists.categories)
        if (!result.ok) {
            errors = result.errors
            saveError = "Fix ${result.errors.size} highlighted field(s) first."
            return
        }
        errors = emptyMap()
        val input = requireNotNull(result.input)
        val separate = { runSave(input, null) }
        val attach = { walletId: String -> runSave(input, walletId) }

        val attachTo = job.attachTo
        if (attachTo != null) {
            attach(attachTo)
            return
        }
        checking = true
        scope.launch {
            val candidates =
                try {
                    withContext(Dispatchers.IO) {
                        walletCandidatesFor(db, input.store, input.date, input.printedTotal, input.currency)
                    }
                } finally {
                    checking = false
                }

            fun line(w: WalletExpense): String = describeWalletMatch(w.toMatchable())
            if (candidates.exact.size == 1) {
                val w = candidates.exact[0]
                Dialogs.showAlert(
                    title = "Attach to Wallet payment?",
                    message = "${line(w)}. Attach this receipt so it isn't counted twice?",
                    buttons =
                        listOf(
                            AlertButton("Save as separate", AlertButtonStyle.SECONDARY) { separate() },
                            AlertButton("Attach") { attach(w.id) },
                        ),
                    cancelable = true,
                )
            } else if (candidates.exact.size > 1) {
                val closest =
                    candidates.exact
                        .sortedBy { daysApart(it.date, input.date) }
                        .take(4)
                val buttons =
                    closest.map { w ->
                        val day =
                            w.date
                                .drop(5)
                                .split("-")
                                .reversed()
                                .joinToString("/") +
                                (if (w.time != null) " ${w.time}" else "")
                        AlertButton("$day, ${w.store}") { attach(w.id) }
                    } + AlertButton("Save as separate", AlertButtonStyle.SECONDARY) { separate() }
                Dialogs.showAlert(
                    title = "Which Wallet payment?",
                    message =
                        "${candidates.exact.size} payments of ${formatMoney(
                            input.printedTotal,
                            input.currency,
                        )} match. Pick one to attach.",
                    buttons = buttons,
                    cancelable = true,
                )
            } else if (candidates.near.isNotEmpty()) {
                val w = candidates.near[0]
                Dialogs.showAlert(
                    title = "Possible match",
                    message =
                        "Wallet paid ${formatMoney(w.total, w.currency)} at ${w.store}. Receipt says " +
                            "${formatMoney(input.printedTotal, input.currency)}. Attach anyway?",
                    buttons =
                        listOf(
                            AlertButton("Save as separate", AlertButtonStyle.SECONDARY) { separate() },
                            AlertButton("Attach") { attach(w.id) },
                        ),
                    cancelable = true,
                )
            } else {
                separate()
            }
        }
    }

    fun confirm(
        title: String,
        message: String,
        action: String,
        run: () -> Unit,
    ) {
        if (!dirty) {
            run()
            return
        }
        Dialogs.showAlert(
            title = title,
            message = message,
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton(action, AlertButtonStyle.DESTRUCTIVE) { run() },
                ),
        )
    }

    val receipt = job.extracted?.receipt
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (job.attachTo != null) {
            Banner(tone = BannerTone.OK, text = "Will attach to the Google Wallet payment.")
        }
        if (job.pages.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                job.pages.forEachIndexed { index, page ->
                    LocalImage(
                        uri = page.uri,
                        modifier = Modifier.width(220.dp).height(300.dp),
                        contentScale = ContentScale.Fit,
                        contentDescription = "Receipt page ${index + 1}",
                        cornerRadius = 6,
                        maxEdge = 900,
                    )
                }
            }
        }
        val error = job.error
        if (error != null) {
            Banner(tone = BannerTone.ERROR) {
                SnapText(
                    text = error.message,
                    color = c.error,
                    fontWeight = 600,
                )
                error.issues?.take(5)?.forEach { issue ->
                    SnapText(text = "• $issue", color = c.error, fontSize = 12f)
                }
            }
        }
        if (receipt != null && receipt.notes.isNotEmpty()) {
            Banner(
                tone = BannerTone.WARN,
                text = "AI notes. ${receipt.notes.joinToString(". ")}",
            )
        }
        ReceiptForm(
            db = db,
            lists = lists,
            draft = draft,
            onChange = {
                draft = it
                dirty = true
            },
            errors = errors,
        )
        if (saveError != null) {
            Banner(tone = BannerTone.ERROR, text = saveError!!)
        }
        SnapButton(
            label = "Save",
            onClick = ::onSave,
            disabled = busy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SnapButton(
                label = "Retry with Gemini",
                kind = ButtonKind.SECONDARY,
                disabled = busy,
                onClick = {
                    confirm(
                        "Read again?",
                        "Your edits on this screen will be replaced.",
                        "Read again",
                    ) { container.scanQueue.retry(job.id) }
                },
                modifier = Modifier.weight(1f),
            )
            SnapButton(
                label = "Discard",
                kind = ButtonKind.DANGER,
                disabled = busy,
                onClick = {
                    confirm("Discard receipt?", "Nothing will be saved.", "Discard") {
                        container.scanQueue.remove(job.id)
                        onBack()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        SnapButton(
            label = "Retake photo",
            kind = ButtonKind.SECONDARY,
            disabled = busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                confirm(
                    "Retake photo?",
                    "Your edits on this screen will be replaced.",
                    "Retake",
                ) { media.retake(job.id) { saveError = it } }
            },
        )
    }
}
