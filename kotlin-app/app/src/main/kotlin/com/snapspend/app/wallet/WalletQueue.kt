package com.snapspend.app.wallet

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * On-device queue of Google Wallet payment notifications (D78, D94): one JSON object per line in
 * `files/wallet_queue.jsonl`. The listener appends (even while the app is closed); the app reads
 * the lines, saves them, then drops exactly the lines it handled.
 */
object WalletQueue {
    private const val FILE = "wallet_queue.jsonl"

    /** Never let a stuck queue grow without bound. */
    private const val MAX_LINES = 500
    private val lock = Any()

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun append(
        context: Context,
        entry: JSONObject,
    ) {
        synchronized(lock) {
            val f = file(context)
            val line = entry.toString().replace("\n", " ")
            val existing = if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()
            if (existing.contains(line)) return
            val kept = (existing + line).takeLast(MAX_LINES)
            f.writeText(kept.joinToString("\n", postfix = "\n"))
        }
    }

    fun read(context: Context): List<String> {
        synchronized(lock) {
            val f = file(context)
            return if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()
        }
    }

    /** Drops the first `count` lines (the ones the app has saved). */
    fun drop(
        context: Context,
        count: Int,
    ) {
        synchronized(lock) {
            val f = file(context)
            if (!f.exists()) return
            val rest = f.readLines().filter { it.isNotBlank() }.drop(count)
            if (rest.isEmpty()) f.delete() else f.writeText(rest.joinToString("\n", postfix = "\n"))
        }
    }
}
