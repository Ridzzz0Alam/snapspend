/**
 * Insights "Month" view (owner's request 2026-11-29, D87): spending per day of one month and a few
 * numbers about it. Pure; receipts come from `listByDateRange`.
 */
import { shiftMonth } from './homeDays';
import { receiptTotal } from './totals';
import type { ReceiptData } from './types';

/** Number of days in `YYYY-MM`. */
export function daysInMonth(month: string): number {
  const y = Number(month.slice(0, 4));
  const m = Number(month.slice(5, 7));
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

/** Total per day of `month`: index 0 is day 1. */
export function dailyTotals(receipts: readonly ReceiptData[], month: string): number[] {
  const out: number[] = Array.from({ length: daysInMonth(month) }, () => 0);
  for (const r of receipts) {
    if (!r.date.startsWith(`${month}-`)) continue;
    const day = Number(r.date.slice(8, 10));
    if (day >= 1 && day <= out.length) out[day - 1]! += receiptTotal(r);
  }
  return out;
}

export interface MonthStats {
  total: number;
  /** Days counted: the whole month, or up to today for the current month (0 for a future month). */
  elapsedDays: number;
  /** total / elapsedDays, rounded; 0 when no days have passed. */
  dailyAverage: number;
  /** Day with the most spending, or null when nothing was spent. */
  biggest: { date: string; total: number } | null;
  /** Days with any spending. */
  activeDays: number;
  /** Spending in the previous month up to the same day of the month (the "pace"). */
  previousSamePoint: number;
}

/** Numbers for the Month view. `today` (ISO) decides how much of the current month has passed. */
export function monthStats(
  receipts: readonly ReceiptData[],
  month: string,
  today: string,
): MonthStats {
  const days = dailyTotals(receipts, month);
  const thisMonth = today.slice(0, 7);
  const elapsedDays =
    month < thisMonth ? days.length : month === thisMonth ? Number(today.slice(8, 10)) : 0;
  const counted = days.slice(0, elapsedDays);
  const total = days.reduce((s, d) => s + d, 0);

  let biggest: MonthStats['biggest'] = null;
  days.forEach((t, i) => {
    if (t > 0 && (!biggest || t > biggest.total)) {
      biggest = { date: `${month}-${String(i + 1).padStart(2, '0')}`, total: t };
    }
  });

  const prev = dailyTotals(receipts, shiftMonth(month, -1));
  const previousSamePoint = prev.slice(0, elapsedDays).reduce((s, d) => s + d, 0);

  return {
    total,
    elapsedDays,
    dailyAverage:
      elapsedDays > 0 ? Math.round(counted.reduce((s, d) => s + d, 0) / elapsedDays) : 0,
    biggest,
    activeDays: days.filter((d) => d > 0).length,
    previousSamePoint,
  };
}

/** "+12%" / "−8%" / "same" against the previous month, or null when it had nothing to compare. */
export function paceLabel(current: number, previous: number): string | null {
  if (previous <= 0) return null;
  const pct = Math.round(((current - previous) / previous) * 100);
  if (pct === 0) return 'same';
  return pct > 0 ? `+${pct}%` : `−${Math.abs(pct)}%`;
}
