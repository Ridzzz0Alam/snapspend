/**
 * Home screen day list (owner's request 2026-11-29, D86): one row per day with its total; expanded,
 * each receipt reads like a Daily Log line (SPEC §6), so Home looks like the owner's notes.
 */
import { compareInDay, formatDailyLog, formatReceiptBody } from './format';
import { receiptTotal } from './totals';
import type { ReceiptData } from './types';

export interface HomeReceiptLine<R> {
  receipt: R;
  /** Items and adjustments as in the Daily Log; '' for manual / total-only entries. */
  body: string;
  total: number;
}

export interface HomeDay<R> {
  /** ISO `YYYY-MM-DD`. */
  date: string;
  total: number;
  receipts: HomeReceiptLine<R>[];
  /** Store names in the day's order, each once ("Rossmann", "Tesco"). */
  stores: string[];
  /** The day's Daily Log block (date, lines, TOTAL), for copying. */
  logText: string;
}

/** Groups receipts by day, newest day first; receipts inside a day in Daily Log order. */
export function groupDays<R extends ReceiptData>(receipts: readonly R[]): HomeDay<R>[] {
  const byDay = new Map<string, R[]>();
  for (const r of receipts) {
    const list = byDay.get(r.date);
    if (list) list.push(r);
    else byDay.set(r.date, [r]);
  }
  return [...byDay.keys()]
    .sort()
    .reverse()
    .map((date) => {
      const list = [...(byDay.get(date) ?? [])].sort(compareInDay);
      const lines = list.map((receipt) => ({
        receipt,
        body: formatReceiptBody(receipt),
        total: receiptTotal(receipt),
      }));
      return {
        date,
        total: lines.reduce((sum, l) => sum + l.total, 0),
        receipts: lines,
        stores: [...new Set(list.map((r) => r.store))],
        logText: formatDailyLog(list, { grandTotal: false }),
      };
    });
}

/** `YYYY-MM` moved by `delta` months. */
export function shiftMonth(month: string, delta: number): string {
  const [y = 0, m = 1] = month.split('-').map(Number);
  const index = y * 12 + (m - 1) + delta;
  const year = Math.floor(index / 12);
  const mon = (index % 12) + 1;
  return `${year}-${String(mon).padStart(2, '0')}`;
}

/** Short weekday for an ISO date ("Sun"), independent of the phone's time zone. */
export function weekdayShort(iso: string): string {
  const [y = 0, m = 1, d = 1] = iso.split('-').map(Number);
  const names = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'] as const;
  return names[new Date(Date.UTC(y, m - 1, d)).getUTCDay()] ?? '';
}

/** Whole-percent share of the month ("44% of month"); '' when the month total is 0. */
export function shareOfMonth(dayTotal: number, monthTotal: number): string {
  if (monthTotal <= 0) return '';
  const pct = Math.round((dayTotal / monthTotal) * 100);
  return pct < 1 && dayTotal > 0 ? '<1% of month' : `${pct}% of month`;
}
