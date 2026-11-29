/**
 * Google Wallet payments in the database (D78, D94). Parsing and matching are pure
 * (`src/lib/wallet.ts`); this file saves payments, links them to receipts and attaches receipts.
 */
import { and, asc, desc, eq, isNotNull, isNull, sql } from 'drizzle-orm';

import { FALLBACK_CATEGORY } from '@/lib/categories';
import {
  exactMatches,
  nearMatches,
  parseWalletNotification,
  storeFromDescriptor,
  type MatchableExpense,
  type RawWalletNotification,
  type WalletPayment,
} from '@/lib/wallet';

import { listStoreAliases } from './lists';
import {
  bumpedUpdatedAt,
  createReceiptWithItems,
  getReceipt,
  listStores,
  notDeleted,
  updateReceipt,
  type ReceiptInput,
  type RepoDeps,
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

/** Live receipts with no Wallet link yet, as match candidates (scanned or manual, any kind). */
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
    .where(and(notDeleted, isNotNull(receipts.walletKey), eq(receipts.kind, 'manual')))
    .orderBy(desc(receipts.date), desc(receipts.time))
    .all();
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
