package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase
import java.util.concurrent.Callable

fun <T> SnapSpendDatabase.inTx(block: () -> T): T = runInTransaction(Callable { block() })
