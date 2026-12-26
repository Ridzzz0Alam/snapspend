package com.snapspend.app.wallet

import android.content.Context
import com.snapspend.app.data.WalletImportOutcome
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.importWalletQueue
import com.snapspend.core.wallet.readyWalletLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PERIOD_MS = 30_000L

/**
 * Google Wallet payments on the phone (D78, D94, D108): moves queued notifications from the
 * native listener into Room. Runs at start, when the app comes to the front, and every 30 seconds
 * while it is open. A payment waits 3 minutes in the queue first.
 */
class WalletImportManager(
    context: Context,
    private val db: SnapSpendDatabase,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var timerJob: Job? = null

    @Volatile private var foreground = false

    /** Whether the app is open in front. */
    val isForeground: Boolean get() = foreground

    private suspend fun runImport(all: Boolean): List<WalletImportOutcome> =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    val queued = WalletQueue.read(appContext)
                    val lines =
                        if (all) {
                            queued
                        } else {
                            queued.take(readyWalletLines(queued, now()))
                        }
                    if (lines.isEmpty()) return@withContext emptyList()
                    val out = importWalletQueue(db, lines)
                    WalletQueue.drop(appContext, lines.size)
                    out
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }

    suspend fun importNow(all: Boolean = false): List<WalletImportOutcome> = runImport(all)

    fun importAsync(all: Boolean = false) {
        scope.launch { runImport(all) }
    }

    fun setForeground(active: Boolean) {
        foreground = active
        timerJob?.cancel()
        timerJob = null
        if (active) {
            importAsync()
            timerJob =
                scope.launch {
                    while (isActive) {
                        delay(PERIOD_MS)
                        if (foreground) runImport(false)
                    }
                }
        }
    }
}
