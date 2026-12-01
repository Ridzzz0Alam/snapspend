/**
 * Fixing Wallet payments by hand (D100): review payments that look like a receipt already saved
 * (Merge / Keep both), match one payment to a saved receipt, and remember "Keep both" answers.
 * The questions use the in-app popup (D97); the database work is in `src/db/wallet.ts`.
 */
import Storage from 'expo-sqlite/kv-store';

import { showAlert } from '@/components/dialogs';
import { db } from '@/db/client';
import {
  findWalletDuplicates,
  matchCandidates,
  mergeWalletIntoReceipt,
  type WalletDuplicate,
} from '@/db/wallet';
import { formatFt } from '@/lib/money';
import { describeWalletMatch, type MatchableExpense } from '@/lib/wallet';

const KEEP_BOTH_KEY = 'wallet_keep_both';
/** The popup has room for a few choices; more is never realistic for one amount and day. */
const MAX_CHOICES = 3;

/** `walletId|receiptId` pairs the owner said are different purchases (this phone only). */
function keepBothPairs(): Set<string> {
  try {
    const raw = Storage.getItemSync(KEEP_BOTH_KEY);
    const list = raw ? (JSON.parse(raw) as unknown) : [];
    return new Set(Array.isArray(list) ? list.filter((x) => typeof x === 'string') : []);
  } catch {
    return new Set();
  }
}

function rememberKeepBoth(dup: WalletDuplicate) {
  const pairs = keepBothPairs();
  for (const r of dup.receipts) pairs.add(`${dup.wallet.id}|${r.id}`);
  try {
    Storage.setItemSync(KEEP_BOTH_KEY, JSON.stringify([...pairs]));
  } catch {
    // best effort: worst case the question comes again
  }
}

/** Wallet payments that look like a receipt already saved, minus the "Keep both" ones. */
export function listWalletDuplicates(): WalletDuplicate[] {
  try {
    return findWalletDuplicates(db, keepBothPairs());
  } catch {
    return [];
  }
}

const line = (e: MatchableExpense) => describeWalletMatch(e, formatFt);

/** `30/11 11:19 · Kohinoor Bazár Kft.` for a button. */
function shortLabel(e: MatchableExpense): string {
  const [, m, d] = e.date.split('-');
  return `${d}/${m}${e.time ? ` ${e.time}` : ''}, ${e.store}`;
}

/**
 * Asks about each duplicate in turn: Merge (keeps the receipt, marks it paid with Google Wallet,
 * removes the Wallet-only copy) or Keep both. Closing a popup stops the review; nothing changes.
 */
export function reviewWalletDuplicates(onDone?: (merged: number) => void): void {
  const queue = listWalletDuplicates();
  let merged = 0;
  const next = () => {
    const dup = queue.shift();
    if (!dup) return onDone?.(merged);
    const merge = (receiptId: string) => {
      if (mergeWalletIntoReceipt(db, dup.wallet.id, receiptId)) merged += 1;
      next();
    };
    const keepBoth = {
      text: 'Keep both',
      style: 'secondary' as const,
      onPress: () => {
        rememberKeepBoth(dup);
        next();
      },
    };
    const done = () => onDone?.(merged);
    if (dup.receipts.length === 1) {
      const r = dup.receipts[0]!;
      showAlert(
        'Same purchase?',
        `Google Wallet payment\n${line(dup.wallet)}\n\nSaved expense\n${line(r)}\n\nMerge them so it's counted once? The expense stays and is marked paid with Google Wallet.`,
        [keepBoth, { text: 'Merge', onPress: () => merge(r.id) }],
        { onDismiss: done },
      );
    } else {
      showAlert(
        'Which expense is this payment?',
        `Google Wallet payment\n${line(dup.wallet)}\n\n${dup.receipts.length} saved expenses have the same amount. Merge the payment with one of them?`,
        [
          ...dup.receipts.slice(0, MAX_CHOICES).map((r) => ({
            text: shortLabel(r),
            onPress: () => merge(r.id),
          })),
          keepBoth,
        ],
        { onDismiss: done },
      );
    }
  };
  next();
}

/**
 * "Match a saved receipt" on a Wallet payment: lists saved receipts within a day (same amount
 * first) and merges the payment into the one picked. `onMerged` gets the receipt's id.
 */
export function matchWalletToReceipt(walletId: string, onMerged: (receiptId: string) => void) {
  const candidates = matchCandidates(db, walletId).slice(0, 4);
  if (!candidates.length) {
    showAlert(
      'Nothing to match',
      'No saved expense within a day of this payment is free to match. Scan its receipt with Attach receipt instead.',
    );
    return;
  }
  showAlert(
    'Match a saved expense',
    'Pick the expense this payment belongs to. It stays and is marked paid with Google Wallet, and this payment is removed so the purchase is counted once.',
    [
      ...candidates.map((r) => ({
        text: `${shortLabel(r)}, ${formatFt(r.total)}`,
        onPress: () => {
          if (mergeWalletIntoReceipt(db, walletId, r.id)) onMerged(r.id);
          else showAlert('Could not match', 'The payment or the expense has changed. Try again.');
        },
      })),
      { text: 'Cancel', style: 'cancel' as const },
    ],
  );
}
