package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase
import java.util.concurrent.Callable

/** SQLite before Android 11 takes at most 999 values in one statement; split longer id lists. */
const val MAX_SQL_IDS = 500

fun <T> SnapSpendDatabase.inTx(block: () -> T): T = runInTransaction(Callable { block() })
