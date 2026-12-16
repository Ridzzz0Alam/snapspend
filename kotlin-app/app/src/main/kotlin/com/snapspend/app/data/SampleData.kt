package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase

const val SEED_NOTE = "[sample data]"

fun seedSampleData(
    db: SnapSpendDatabase,
    deps: RepoDeps = RepoDeps(),
): Int {
    if (countSampleReceipts(db) > 0) return 0
    db.inTx {
        seedReceipts.forEach { r ->
            createReceiptWithItemsInTx(db, r.copy(note = SEED_NOTE), deps)
        }
    }
    return seedReceipts.size
}

fun clearSampleData(db: SnapSpendDatabase): Int =
    db.inTx {
        db.receiptDao().deleteByNote(SEED_NOTE)
    }

fun countSampleReceipts(db: SnapSpendDatabase): Int = db.receiptDao().liveByNote(SEED_NOTE).size
