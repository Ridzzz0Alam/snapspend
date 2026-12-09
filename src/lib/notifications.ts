/**
 * In-app notifications (D109): what the bell on Home counts and the notification box lists.
 * Pure: the screen passes in what the database returned.
 *
 * - `duplicate`: a Google Wallet payment that looks like an expense already saved (D100).
 *   Listed first, because it may be counting money twice.
 * - `needsReceipt`: a Google Wallet payment still waiting for its receipt (D94), newest first.
 *   A payment that is already listed as a duplicate isn't listed again.
 */
import type { MatchableExpense } from './wallet';

export type AppNotification<W extends MatchableExpense, R extends MatchableExpense> =
  | { kind: 'duplicate'; key: string; wallet: W; receipts: R[] }
  | { kind: 'needsReceipt'; key: string; wallet: W };

export function buildNotifications<W extends MatchableExpense, R extends MatchableExpense>(
  needsReceipt: readonly W[],
  duplicates: readonly { wallet: W; receipts: R[] }[],
): AppNotification<W, R>[] {
  const dupIds = new Set(duplicates.map((d) => d.wallet.id));
  return [
    ...duplicates.map((d) => ({
      kind: 'duplicate' as const,
      key: `duplicate:${d.wallet.id}`,
      wallet: d.wallet,
      receipts: d.receipts,
    })),
    ...needsReceipt
      .filter((w) => !dupIds.has(w.id))
      .map((w) => ({ kind: 'needsReceipt' as const, key: `needs:${w.id}`, wallet: w })),
  ];
}

/** "Today at 13:02", "Yesterday", "08/12/2026 at 09:15" (D102: words, no separator dots). */
export function whenLabel(date: string, time: string | null, today: string): string {
  const yesterday = shiftIso(today, -1);
  const [y, m, d] = date.split('-');
  const day = date === today ? 'Today' : date === yesterday ? 'Yesterday' : `${d}/${m}/${y}`;
  return time ? `${day} at ${time}` : day;
}

function shiftIso(iso: string, days: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  const t = new Date(Date.UTC(y!, m! - 1, d! + days));
  return t.toISOString().slice(0, 10);
}
