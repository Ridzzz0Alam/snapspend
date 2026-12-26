package com.snapspend.app.wallet

import android.content.Context
import com.snapspend.app.media.writeAtomically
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
            write(f, kept)
        }
    }

    fun read(context: Context): List<String> {
        synchronized(lock) {
            val f = file(context)
            return if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()
        }
    }

    private fun write(
        file: File,
        lines: List<String>,
    ) = file.writeAtomically { it.write(lines.joinToString("\n", postfix = "\n").toByteArray()) }

    /**
     * Drops the lines the app has saved. By their text, not their number: a full queue may have lost
     * its oldest lines since they were read. No two lines are the same.
     */
    fun drop(
        context: Context,
        handled: Collection<String>,
    ) {
        synchronized(lock) {
            val f = file(context)
            if (!f.exists()) return
            val done = handled.toSet()
            val rest = f.readLines().filter { it.isNotBlank() }.filter { it !in done }
            if (rest.isEmpty()) f.delete() else write(f, rest)
        }
    }
}
