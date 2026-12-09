/** Sync bookkeeping in the `sync_state` table (D83). */
import { eq } from 'drizzle-orm';

import { syncState } from './schema';
import type { AppDatabase } from './types';

type Reader = Pick<AppDatabase, 'select'>;
type Writer = Pick<AppDatabase, 'insert' | 'select'>;

export type SyncStateKey =
  /** Server sequence number of the last document pulled. */
  | 'cursor'
  /** Local clock (epoch ms) when the last successful push started; receipts changed since are pushed. */
  | 'push_mark'
  /** When the category list last changed (local edit, or the remote list's time when applied). */
  | 'categories_updated_at'
  /** Same for the store-name alias list. */
  | 'aliases_updated_at'
  /** 1 once the non-shop categories (D113) were added to this phone's list. */
  | 'non_shop_categories_added';

export function getSyncNumber(db: Reader, key: SyncStateKey): number {
  const row = db.select().from(syncState).where(eq(syncState.key, key)).get();
  const n = row ? Number(row.value) : 0;
  return Number.isFinite(n) ? n : 0;
}

export function setSyncNumber(db: Writer, key: SyncStateKey, value: number): void {
  db.insert(syncState)
    .values({ key, value: String(value) })
    .onConflictDoUpdate({ target: syncState.key, set: { value: String(value) } })
    .run();
}

/**
 * Records that a list changed. `at` defaults to now (a local edit); pass the remote document's
 * time when applying a synced list, so it isn't sent back as a newer change.
 */
export function touchList(db: Writer, list: 'categories' | 'aliases', at?: number): void {
  const key = list === 'categories' ? 'categories_updated_at' : 'aliases_updated_at';
  // A local edit is always newer than the list it was made from, even with a slow clock.
  setSyncNumber(db, key, at ?? Math.max(Date.now(), getSyncNumber(db, key) + 1));
}
