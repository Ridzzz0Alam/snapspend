/**
 * Google Wallet payments in the database (D78, D94). Parsing and matching are pure
 * (`src/lib/wallet.ts`); this file saves payments, links them to receipts and attaches receipts.
 */
import { and, asc, desc, eq, isNotNull, isNull, or, sql } from 'drizzle-orm';

import { FALLBACK_CATEGORY } from '@/lib/categories';
import {
  exactMatches,
  nearMatches,
  parseWalletNotification,
  storeFromDescriptor,
  daysApart,
  type MatchableExpense,
  type RawWalletNotification,
  type WalletPayment,
} from '@/lib/wallet';

import { listStoreAliases, saveStoreAlias } from './lists';
import {
  bumpedUpdatedAt,
  createReceiptWithItems,
  deleteReceipt,
  getReceipt,
  listByDateRange,
  listStores,
  notDeleted,
  updateReceipt,
  type ReceiptInput,
  type RepoDeps,
  type StoredReceipt,
} from './repository';
import { items, receipts } from './schema';
import type { AppDatabase } from './types';

export type WalletImportOutcome =
  | { kind: 'added'; id: string; payment: WalletPayment }
  | { kind: 'linked'; id: string; payment: WalletPayment }
  | { kind: 'duplicate' | 'refund' | 'unreadable' };

/** The category last used for this store (receipt-level, else the first item of its newest receipt), else "Other". */
export function lastCategoryForStore(db: AppDatabase, store: string): string {
  const name = store.trim().toLowerCase();
  const own = db
    .select({ category: receipts.category })
    .from(receipts)
    .where(and(notDeleted, isNotNull(receipts.category), sql`lower(${receipts.store}) = ${name}`))
    .orderBy(desc(receipts.date), desc(receipts.createdAt))
    .get();
  if (own?.category) return own.category;
  const item = db
    .select({ category: items.category })
    .from(items)
    .innerJoin(receipts, eq(items.receiptId, receipts.id))
    .where(and(notDeleted, sql`lower(${receipts.store}) = ${name}`))
    .orderBy(desc(receipts.date), desc(receipts.createdAt), asc(items.position))
    .get();
  return item?.category || FALLBACK_CATEGORY;
}

function knownWalletKey(db: AppDatabase, key: string): boolean {
  // Deleted ones count too: a payment the owner deleted must not come back.
  return !!db.select({ id: receipts.id }).from(receipts).where(eq(receipts.walletKey, key)).get();
}

/** Live receipts with no Wallet link yet, as match candidates (scanned or manual; not transfers). */
function unlinkedReceipts(db: AppDatabase, fromDate: string, toDate: string): MatchableExpense[] {
  return db
    .select({
      id: receipts.id,
      store: receipts.store,
      date: receipts.date,
      time: receipts.time,
      total: receipts.printedTotal,
    })
    .from(receipts)
    .where(
      and(
        notDeleted,
        isNull(receipts.walletKey),
        // A card payment is never a transfer (D113).
        sql`${receipts.kind} <> 'transfer'`,
        sql`${receipts.date} between ${fromDate} and ${toDate}`,
      ),
    )
    .all();
}

function shiftDay(iso: string, delta: number): string {
  const [y = 0, m = 1, d = 1] = iso.split('-').map(Number);
  const t = new Date(Date.UTC(y, m - 1, d + delta));
  return t.toISOString().slice(0, 10);
}

/**
 * Saves one payment (D78): ignored if this notification was already saved (even if deleted since)
 * or is a refund; linked to an already-saved receipt if exactly one has the same amount within
 * ±1 day; otherwise saved as a new Wallet expense with no items.
 */
export function importWalletPayment(
  db: AppDatabase,
  raw: RawWalletNotification,
  deps: RepoDeps = {},
): WalletImportOutcome {
  const payment = parseWalletNotification(raw);
  if (!payment) return { kind: 'unreadable' };
  if (knownWalletKey(db, payment.walletKey)) return { kind: 'duplicate' };
  if (payment.refund) return { kind: 'refund' };

  const huf = payment.currency === 'HUF';
  if (huf) {
    const near = unlinkedReceipts(db, shiftDay(payment.date, -1), shiftDay(payment.date, 1));
    const matches = exactMatches(payment.amount, payment.date, near);
    if (matches.length === 1) {
      const id = matches[0]!.id;
      const now = (deps.now ?? Date.now)();
      db.update(receipts)
        .set({
          walletKey: payment.walletKey,
          walletDescriptor: payment.descriptor,
          updatedAt: bumpedUpdatedAt(now),
        })
        .where(eq(receipts.id, id))
        .run();
      return { kind: 'linked', id, payment };
    }
  }

  const store = storeFromDescriptor(payment.descriptor, {
    aliases: listStoreAliases(db),
    knownStores: listStores(db),
  });
  const input: ReceiptInput = {
    kind: 'manual',
    store,
    date: payment.date,
    time: payment.time,
    // Other currencies: no conversion yet (D94); the owner enters the forint amount.
    printedTotal: huf ? payment.amount : 0,
    cardLast4: payment.cardLast4,
    paymentMethod: 'card',
    note: huf
      ? null
      : `Paid ${payment.currency} ${payment.amount} by Google Wallet: enter the forint amount.`,
    category: lastCategoryForStore(db, store),
    items: [],
    adjustments: [],
  };
  const id = db.transaction((tx) => {
    const newId = createReceiptWithItems(tx as unknown as AppDatabase, input, deps);
    tx.update(receipts)
      .set({ walletKey: payment.walletKey, walletDescriptor: payment.descriptor })
      .where(eq(receipts.id, newId))
      .run();
    return newId;
  });
  return { kind: 'added', id, payment };
}

/** Imports queued notifications in order; returns one outcome per line (bad JSON = unreadable). */
export function importWalletQueue(
  db: AppDatabase,
  lines: readonly string[],
  deps: RepoDeps = {},
): WalletImportOutcome[] {
  return lines.map((line) => {
    let raw: RawWalletNotification;
    try {
      raw = JSON.parse(line) as RawWalletNotification;
    } catch {
      return { kind: 'unreadable' } as const;
    }
    if (typeof raw?.title !== 'string' || typeof raw?.text !== 'string') {
      return { kind: 'unreadable' } as const;
    }
    return importWalletPayment(db, { ...raw, when: Number(raw.when) }, deps);
  });
}

export interface WalletExpense extends MatchableExpense {
  walletDescriptor: string | null;
}

/** A Wallet expense with no receipt that the owner hasn't marked "No receipt" (D100). */
const waitingForReceipt = and(
  notDeleted,
  isNotNull(receipts.walletKey),
  eq(receipts.kind, 'manual'),
  or(isNull(receipts.walletNoReceipt), eq(receipts.walletNoReceipt, false)),
);

/** Wallet expenses still waiting for their receipt (D78 "Needs receipt"), newest first. */
export function listNeedsReceipt(db: AppDatabase): WalletExpense[] {
  return db
    .select({
      id: receipts.id,
      store: receipts.store,
      date: receipts.date,
      time: receipts.time,
      total: receipts.printedTotal,
      walletDescriptor: receipts.walletDescriptor,
    })
    .from(receipts)
    .where(waitingForReceipt)
    .orderBy(desc(receipts.date), desc(receipts.time))
    .all();
}

/**
 * "No receipt" on a Wallet payment (D100): it stays an expense but leaves Needs receipt and the
 * Home banner. `false` undoes it. Syncs like any edit. Returns false if it isn't a live Wallet
 * expense without a receipt.
 */
export function setWalletNoReceipt(
  db: AppDatabase,
  id: string,
  noReceipt: boolean,
  { now = Date.now }: Pick<RepoDeps, 'now'> = {},
): boolean {
  const changed = db
    .update(receipts)
    .set({ walletNoReceipt: noReceipt, updatedAt: bumpedUpdatedAt(now()) })
    .where(
      and(
        eq(receipts.id, id),
        notDeleted,
        isNotNull(receipts.walletKey),
        eq(receipts.kind, 'manual'),
      ),
    )
    .returning({ id: receipts.id })
    .all();
  return changed.length > 0;
}

/** A Wallet payment waiting for its receipt, and saved receipts that look like the same purchase. */
export interface WalletDuplicate {
  wallet: WalletExpense;
  /** Unlinked receipts with the same amount within ±1 day, closest day first. */
  receipts: MatchableExpense[];
}

/**
 * Wallet payments that were saved as their own expense although a receipt for the same purchase
 * is saved too (D100): e.g. the receipt was scanned on the other phone and arrived by sync, so the
 * "Attach?" question never came. Same amount within ±1 day, the receipt not linked to any payment.
 * `skip` holds `walletId|receiptId` pairs the owner answered "Keep both" for.
 */
export function findWalletDuplicates(
  db: AppDatabase,
  skip: ReadonlySet<string> = new Set(),
): WalletDuplicate[] {
  const out: WalletDuplicate[] = [];
  for (const wallet of listNeedsReceipt(db)) {
    if (wallet.total <= 0) continue;
    const near = unlinkedReceipts(db, shiftDay(wallet.date, -1), shiftDay(wallet.date, 1)).filter(
      (r) => r.id !== wallet.id && !skip.has(`${wallet.id}|${r.id}`),
    );
    const matches = exactMatches(wallet.total, wallet.date, near).sort(
      (a, b) => daysApart(a.date, wallet.date) - daysApart(b.date, wallet.date),
    );
    if (matches.length) out.push({ wallet, receipts: matches });
  }
  return out;
}

/**
 * Saved expenses a Wallet payment could be matched to by hand (D100, D103): live, not linked to a
 * payment, within `days` of the payment. Same amount first, then the closest day, then time.
 */
export function matchCandidates(db: AppDatabase, walletId: string, days = 1): StoredReceipt[] {
  const wallet = getReceipt(db, walletId);
  if (!wallet) return [];
  return listByDateRange(db, shiftDay(wallet.date, -days), shiftDay(wallet.date, days))
    .filter((r) => r.id !== walletId && r.walletKey == null)
    .sort(
      (a, b) =>
        Number(b.printedTotal === wallet.printedTotal) -
          Number(a.printedTotal === wallet.printedTotal) ||
        daysApart(a.date, wallet.date) - daysApart(b.date, wallet.date) ||
        (a.time ?? '').localeCompare(b.time ?? ''),
    );
}

/**
 * Merges a Wallet-only expense into a saved receipt for the same purchase (D100): the receipt keeps
 * its store, items and photos, gains the Wallet link and the payment time (the card time is
 * exact), and the Wallet-only expense is deleted (soft delete, so the delete syncs). The card
 * descriptor is saved as a store name for the receipt's store unless one exists, so later payments
 * there get the same name. Returns false if either is gone or the receipt is already linked.
 */
export function mergeWalletIntoReceipt(
  db: AppDatabase,
  walletId: string,
  receiptId: string,
  deps: Pick<RepoDeps, 'now'> = {},
): boolean {
  const wallet = getReceipt(db, walletId);
  const receipt = getReceipt(db, receiptId);
  if (!wallet?.walletKey || wallet.kind !== 'manual' || !receipt || receipt.walletKey) return false;
  const ts = (deps.now ?? Date.now)();
  const merged = db.transaction((tx) => {
    const linked = tx
      .update(receipts)
      .set({
        walletKey: wallet.walletKey,
        walletDescriptor: wallet.walletDescriptor,
        time: wallet.time ?? receipt.time,
        updatedAt: bumpedUpdatedAt(ts),
      })
      .where(and(eq(receipts.id, receiptId), notDeleted, isNull(receipts.walletKey)))
      .returning({ id: receipts.id })
      .all();
    if (!linked.length) return false;
    return deleteReceipt(tx as unknown as AppDatabase, walletId, { now: () => ts });
  });
  if (!merged) return false;
  const descriptor = wallet.walletDescriptor?.trim();
  if (
    descriptor &&
    descriptor.toLowerCase() !== receipt.store.trim().toLowerCase() &&
    !listStoreAliases(db).some((a) => a.raw.toLowerCase() === descriptor.toLowerCase())
  ) {
    saveStoreAlias(db, { raw: descriptor, canonical: receipt.store });
  }
  return true;
}

export interface WalletCandidates {
  /** Same amount within ±1 day. */
  exact: WalletExpense[];
  /** Same store, same day, different amount. */
  near: WalletExpense[];
}

/** Wallet expenses a receipt being saved could belong to. */
export function walletCandidatesFor(
  db: AppDatabase,
  receipt: { store: string; date: string; printedTotal: number },
): WalletCandidates {
  const open = listNeedsReceipt(db);
  const exact = exactMatches(receipt.printedTotal, receipt.date, open);
  const near = exact.length
    ? []
    : nearMatches(receipt.store, receipt.printedTotal, receipt.date, open);
  return { exact, near };
}

/**
 * Attaches a reviewed receipt to a Wallet expense (D78): the receipt gives store name, items,
 * adjustments and photos; the payment time is kept (the card time is exact), and so is the
 * Wallet link. Returns false if the Wallet expense is gone.
 */
export function attachReceiptToWallet(
  db: AppDatabase,
  walletId: string,
  input: ReceiptInput,
  deps: RepoDeps = {},
): boolean {
  const wallet = getReceipt(db, walletId);
  if (!wallet || !wallet.walletKey) return false;
  return updateReceipt(db, walletId, { ...input, time: wallet.time ?? input.time ?? null }, deps);
}

/** True for an expense that came from (or is linked to) a Google Wallet payment. */
export function isWalletExpense(r: { walletKey: string | null }): boolean {
  return r.walletKey != null;
}
