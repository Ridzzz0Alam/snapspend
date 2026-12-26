package com.snapspend.app.data

import com.snapspend.app.data.db.CardEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.balance.BUILT_IN_CARDS
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.SavedCard
import com.snapspend.core.balance.balanceCards
import com.snapspend.core.balance.parseCardNumbers

fun CardEntity.toSaved(): SavedCard = SavedCard(id, name, color, numbers, removedAt, createdAt, color2, ink)

/** Every card, removed ones too (D134). */
fun listCards(db: SnapSpendDatabase): List<BalanceCard> = balanceCards(db.cardDao().all().map { it.toSaved() })

/** Adds a card ([id] null) or changes one; returns its id. Check the input with `cardProblem` first. */
fun saveCard(
    db: SnapSpendDatabase,
    id: String?,
    name: String,
    color: String?,
    numbers: String,
    deps: RepoDeps = RepoDeps(),
    color2: String? = null,
    ink: String? = null,
): String {
    val ts = deps.now()
    val cardId = id ?: deps.newId()
    val existing = db.cardDao().get(cardId)
    val title = name.trim()
    db.cardDao().save(
        CardEntity(
            id = cardId,
            name = title.takeIf { it != BUILT_IN_CARDS.firstOrNull { card -> card.id == cardId }?.title },
            color = color,
            numbers = parseCardNumbers(numbers).orEmpty().joinToString(","),
            createdAt = existing?.createdAt ?: ts,
            updatedAt = existing?.let { bumpedUpdatedAt(ts, it.updatedAt) } ?: ts,
            removedAt = existing?.removedAt,
            // The bank's design has no second colour.
            color2 = color2.takeIf { color != null },
            ink = ink,
        ),
    )
    return cardId
}

/** Hides a card or brings it back. Its balance entries and expenses stay as they are. */
fun setCardRemoved(
    db: SnapSpendDatabase,
    id: String,
    removed: Boolean,
    now: () -> Long = { System.currentTimeMillis() },
) {
    val ts = now()
    val existing = db.cardDao().get(id)
    val card = existing ?: CardEntity(id, null, null, null, ts, ts, null)
    val updatedAt = existing?.let { bumpedUpdatedAt(ts, it.updatedAt) } ?: ts
    db.cardDao().save(card.copy(updatedAt = updatedAt, removedAt = if (removed) ts else null))
}

fun cardsChangedSince(
    db: SnapSpendDatabase,
    since: Long,
): List<CardEntity> = if (since > 0) db.cardDao().updatedSince(since) else db.cardDao().all()

/** A card from sync or a backup; the newer one wins. */
fun applyCard(
    db: SnapSpendDatabase,
    card: CardEntity,
): Boolean {
    val local = db.cardDao().get(card.id)
    if (local != null && local.updatedAt >= card.updatedAt) return false
    db.cardDao().save(card)
    return true
}
