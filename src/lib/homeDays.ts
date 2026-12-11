/**
 * Home screen day list (owner's request 2026-11-29, D86): one row per day with its total; expanded,
 * each receipt reads like a Daily Log line (SPEC §6), so Home looks like the owner's notes.
 */
import { compareInDay, formatDailyLog, formatReceiptBody } from './format';
import {
  CURRENCIES,
  currencyOf,
  formatLogMoney,
  formatMoney,
  HOME_CURRENCY,
  type Currency,
} from './money';
import { receiptTotal } from './totals';
import type { ReceiptData } from './types';

export interface HomeReceiptLine<R> {
  receipt: R;
  /** Items and adjustments as in the Daily Log; '' for manual / total-only entries. */
  body: string;
  /** In `currency`: whole forints, or cents for EUR / USD (D117). */
  total: number;
  currency: Currency;
}

/** A sum in one currency other than HUF. */
export interface OtherTotal {
  currency: Currency;
  total: number;
}

export interface HomeDay<R> {
  /** ISO `YYYY-MM-DD`. */
  date: string;
  /** HUF only (D117); EUR / USD expenses are summed in `others`, never mixed in. */
  total: number;
  /** True when the day has at least one HUF expense. */
  hasHuf: boolean;
  others: OtherTotal[];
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
        currency: currencyOf(receipt),
      }));
      const huf = lines.filter((l) => l.currency === HOME_CURRENCY);
      return {
        date,
        total: huf.reduce((sum, l) => sum + l.total, 0),
        hasHuf: huf.length > 0,
        others: otherTotals(lines),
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

/** Sums per currency other than HUF, in EUR, USD order (D117). */
export function otherTotals(lines: readonly { total: number; currency: Currency }[]): OtherTotal[] {
  return CURRENCIES.filter((cur) => cur !== HOME_CURRENCY)
    .map((currency) => ({
      currency,
      total: lines.filter((l) => l.currency === currency).reduce((s, l) => s + l.total, 0),
      count: lines.filter((l) => l.currency === currency).length,
    }))
    .filter((t) => t.count > 0)
    .map(({ currency, total }) => ({ currency, total }));
}

/** `12.50 EUR, 3.00 USD` ('' when there are none). */
export function otherTotalsText(others: readonly OtherTotal[]): string {
  return others.map((o) => formatMoney(o.total, o.currency)).join(', ');
}

/** A day row's big amount and the small line under it (D117). */
export function dayHeadline(
  day: Pick<HomeDay<ReceiptData>, 'total' | 'hasHuf' | 'others'>,
  monthTotal: number,
): { main: string; sub: string } {
  if (!day.hasHuf && day.others[0]) {
    const [first, ...rest] = day.others;
    return { main: formatMoney(first.total, first.currency), sub: otherTotalsText(rest) };
  }
  const extra = otherTotalsText(day.others);
  return {
    main: formatMoney(day.total, 'HUF'),
    sub: extra ? `+ ${extra}` : shareOfMonth(day.total, monthTotal),
  };
}

/** A line's total as in the Daily Log: `3,894 Ft`, `12.50 EUR`. */
export function lineTotalText(total: number, currency: Currency): string {
  return `${formatLogMoney(total, currency)} ${currency === 'HUF' ? 'Ft' : currency}`;
}

/** The day footer, one `TOTAL - …` per currency, HUF first (like the Daily Log). */
export function dayTotalLines(
  day: Pick<HomeDay<ReceiptData>, 'total' | 'hasHuf' | 'others'>,
): string[] {
  return [
    ...(day.hasHuf ? [`TOTAL - ${lineTotalText(day.total, 'HUF')}`] : []),
    ...day.others.map((o) => `TOTAL - ${lineTotalText(o.total, o.currency)}`),
  ];
}
