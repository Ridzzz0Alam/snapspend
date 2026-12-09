/**
 * Main balance entries in the database (D105). The arithmetic is pure (`src/lib/balance.ts`).
 */
import { randomUUID } from 'expo-crypto';
import { and, desc, eq, gte, isNull } from 'drizzle-orm';

import {
  computeBalance,
  latestSet,
  type BalanceEntry,
  type BalanceKind,
  type BalanceSummary,
} from '@/lib/balance';
import { isoFromDate } from '@/lib/dates';
import { receiptTotal } from '@/lib/totals';

import { listByDateRange, type RepoDeps } from './repository';
import { balanceEntries, type BalanceEntryRow } from './schema';
import type { AppDatabase } from './types';

type Db = Pick<AppDatabase, 'select' | 'insert' | 'update'>;

/** Live entries, newest first. */
export function listBalanceEntries(db: Pick<AppDatabase, 'select'>): BalanceEntryRow[] {
  return db
    .select()
    .from(balanceEntries)
    .where(isNull(balanceEntries.deletedAt))
    .orderBy(desc(balanceEntries.at), desc(balanceEntries.createdAt))
    .all();
}

/** Saves a "set" (bank balance now) or "add" (money in) entry; returns its id. */
export function addBalanceEntry(
  db: Db,
  entry: { kind: BalanceKind; amount: number; note?: string | null; at?: number },
  { now = Date.now, newId = randomUUID }: RepoDeps = {},
): string {
  if (!Number.isSafeInteger(entry.amount)) throw new Error('Amount must be whole forints');
  const ts = now();
  const id = newId();
  db.insert(balanceEntries)
    .values({
      id,
      kind: entry.kind,
      amount: entry.amount,
      note: entry.note?.trim() || null,
      at: entry.at ?? ts,
      createdAt: ts,
      updatedAt: ts,
      deletedAt: null,
    })
    .run();
  return id;
}

/** Soft-deletes an entry so the delete syncs. */
export function deleteBalanceEntry(
  db: Db,
  id: string,
  { now = Date.now }: Pick<RepoDeps, 'now'> = {},
): boolean {
  const ts = now();
  return (
    db
      .update(balanceEntries)
      .set({ deletedAt: ts, updatedAt: ts })
      .where(and(eq(balanceEntries.id, id), isNull(balanceEntries.deletedAt)))
      .returning({ id: balanceEntries.id })
      .all().length > 0
  );
}

/** The current balance, or null when it was never set. */
export function getBalance(db: AppDatabase): BalanceSummary | null {
  const entries: BalanceEntry[] = listBalanceEntries(db);
  const since = latestSet(entries);
  if (!since) return null;
  const expenses = listByDateRange(db, isoFromDate(new Date(since.at)), '9999-12-31', {
    // Transfers aren't spending, but the money did leave the account (D113).
    transfers: 'include',
  }).map((r) => ({
    date: r.date,
    time: r.time,
    createdAt: r.createdAt,
    total: receiptTotal(r),
  }));
  return computeBalance(entries, expenses);
}

/** Entries changed at or after `since` (epoch ms), deleted ones included, for sync and backup. */
export function balanceEntriesChangedSince(
  db: Pick<AppDatabase, 'select'>,
  since: number,
): BalanceEntryRow[] {
  return db
    .select()
    .from(balanceEntries)
    .where(since > 0 ? gte(balanceEntries.updatedAt, since) : undefined)
    .all();
}

/** Last write wins for one entry from sync or a backup. Returns true if it changed anything. */
export function applyBalanceEntry(db: Db, entry: BalanceEntryRow): boolean {
  const local = db
    .select({ updatedAt: balanceEntries.updatedAt })
    .from(balanceEntries)
    .where(eq(balanceEntries.id, entry.id))
    .get();
  if (local && local.updatedAt >= entry.updatedAt) return false;
  if (local) {
    const { id, ...fields } = entry;
    db.update(balanceEntries).set(fields).where(eq(balanceEntries.id, id)).run();
  } else {
    db.insert(balanceEntries).values(entry).run();
  }
  return true;
}
