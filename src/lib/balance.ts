/**
 * Main balance (D105), pure. The balance is the latest "set" (the bank's figure at a moment), plus
 * money added after that moment, minus expenses made after it. Integer forints throughout.
 *
 * "After the moment" for an expense: a later day counts, an earlier day doesn't; on the same day
 * an expense with a time counts if its time is later, one without a time counts if it was saved
 * later. So setting the balance in the evening doesn't subtract that morning's shopping again.
 */
import { isoFromDate } from './dates';

export type BalanceKind = 'set' | 'add';

export interface BalanceEntry {
  id: string;
  kind: BalanceKind;
  amount: number;
  note: string | null;
  /** Epoch ms the entry applies from. */
  at: number;
  deletedAt: number | null;
}

export interface BalanceExpense {
  date: string;
  time: string | null;
  createdAt: number;
  /** What the expense counts for in totals (`receiptTotal`). */
  total: number;
}

export interface BalanceSummary {
  /** The current balance. */
  balance: number;
  /** The "set" entry it starts from. */
  since: BalanceEntry;
  /** Money added after it. */
  added: number;
  /** Expenses after it. */
  spent: number;
}

/** Epoch ms of an ISO date and `HH:MM` on the device clock. */
export function localMoment(date: string, time: string): number {
  const [y = 1970, m = 1, d = 1] = date.split('-').map(Number);
  const [h = 0, min = 0] = time.split(':').map(Number);
  return new Date(y, m - 1, d, h, min).getTime();
}

/** Whether an expense happened after `at` (see the file comment). */
export function expenseAfter(e: BalanceExpense, at: number): boolean {
  const day = isoFromDate(new Date(at));
  if (e.date !== day) return e.date > day;
  return e.time ? localMoment(e.date, e.time) > at : e.createdAt > at;
}

/** The latest live "set" entry, or null when the balance was never set. */
export function latestSet(entries: readonly BalanceEntry[]): BalanceEntry | null {
  let best: BalanceEntry | null = null;
  for (const e of entries) {
    if (e.deletedAt != null || e.kind !== 'set') continue;
    if (!best || e.at > best.at) best = e;
  }
  return best;
}

/** The balance now, or null when it was never set. */
export function computeBalance(
  entries: readonly BalanceEntry[],
  expenses: readonly BalanceExpense[],
): BalanceSummary | null {
  const since = latestSet(entries);
  if (!since) return null;
  const added = entries
    .filter((e) => e.deletedAt == null && e.kind === 'add' && e.at > since.at)
    .reduce((sum, e) => sum + e.amount, 0);
  const spent = expenses
    .filter((e) => expenseAfter(e, since.at))
    .reduce((sum, e) => sum + e.total, 0);
  return { balance: since.amount + added - spent, since, added, spent };
}

/**
 * Parses a forint amount typed by the owner: digits with optional spaces, commas or dots as
 * thousands separators ("78 000", "78,000", "78.000"). Whole forints only. Null if not a number.
 */
export function parseForints(input: string): number | null {
  const s = input.trim().replace(/\s*Ft$/i, '');
  if (!/^-?\d{1,3}([ ,.]?\d{3})*$|^-?\d+$/.test(s)) return null;
  const n = Number(s.replace(/[ ,.]/g, ''));
  return Number.isSafeInteger(n) ? n : null;
}
