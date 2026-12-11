/**
 * Daily Log text format. SPEC §6 is the contract; golden tests in __tests__/format.test.ts.
 */
import { CURRENCIES, currencyOf, formatAmount, formatLogMoney, type Currency } from './money';
import { receiptTotal } from './totals';
import type { Adjustment, LineItem, ReceiptData } from './types';

const TIMES = '×'; // ×
const MINUS = '−'; // −

export interface DailyLogOptions {
  /** Append a blank line and `GRAND TOTAL - {sum} Ft`. */
  grandTotal: boolean;
}

/** ISO `YYYY-MM-DD` → `DD/MM/YYYY`. */
export function formatLogDate(iso: string): string {
  const [y, m, d] = iso.split('-');
  return `${d}/${m}/${y}`;
}

/** Unit price to print; falls back to lineTotal / quantity when missing (DECISIONS D16). */
function unitPriceOf(item: LineItem): number {
  if (item.unitPrice != null) return item.unitPrice;
  return item.quantity === 0 ? 0 : Math.round(item.lineTotal / item.quantity);
}

/** `847Ft` for HUF (no space, SPEC §6); `1.29 EUR` for other currencies (D117). */
function itemMoney(n: number, currency: Currency): string {
  return currency === 'HUF' ? `${formatAmount(n)}Ft` : `${formatLogMoney(n, currency)} ${currency}`;
}

export function formatItemToken(item: LineItem, currency: Currency = 'HUF'): string {
  const name = item.sizeLabel ? `${item.nameEn} ${item.sizeLabel}` : item.nameEn;
  const total = itemMoney(item.lineTotal, currency);
  const unitPrice = itemMoney(unitPriceOf(item), currency);

  if (item.unit === 'kg') {
    const qty = item.quantity.toFixed(3);
    return `${name} ${qty}Kg${TIMES}${unitPrice}/Kg ${total}`;
  }
  if (item.quantity === 1) return `${name} ${total}`;
  return `${name} ${item.quantity}Db${TIMES}${unitPrice}/Db ${total}`;
}

/** Adjustment suffix including its leading separator, or '' for `points` (DECISIONS D14). */
function formatAdjustment(adj: Adjustment, currency: Currency): string {
  if (adj.type === 'discount') return ` ${MINUS} ${adj.label} ${itemMoney(adj.amount, currency)}`;
  if (adj.type === 'charge') return ` + ${adj.label} ${itemMoney(adj.amount, currency)}`;
  return '';
}

/** `3,894 Ft` for HUF (space before Ft, SPEC §6), `12.50 EUR` otherwise. */
function totalMoney(n: number, currency: Currency): string {
  return `${formatLogMoney(n, currency)} ${currency === 'HUF' ? 'Ft' : currency}`;
}

/**
 * The part between `=>` and `=`: items plus adjustments, or '' for entries without items. A manual
 * expense with a store has one item, what it is (D116): `Tesco => Coffee 500Ft = 500 Ft`.
 */
export function formatReceiptBody(receipt: ReceiptData): string {
  if (receipt.kind !== 'scanned' && receipt.items.length === 0) return '';
  const currency = currencyOf(receipt);
  const items = receipt.items.map((it) => formatItemToken(it, currency)).join(' + ');
  const adjustments = receipt.adjustments.map((a) => formatAdjustment(a, currency)).join('');
  return `${items}${adjustments}`;
}

export function formatReceiptLine(receipt: ReceiptData): string {
  const total = totalMoney(receiptTotal(receipt), currencyOf(receipt));
  if (!formatReceiptBody(receipt)) return `${receipt.store} => ${total}`;
  return `${receipt.store} => ${formatReceiptBody(receipt)} = ${total}`;
}

/** Within a day: time ascending, untimed last, then createdAt (DECISIONS D15). */
export function compareInDay(a: ReceiptData, b: ReceiptData): number {
  const ta = a.time ?? null;
  const tb = b.time ?? null;
  if (ta !== tb) {
    if (ta === null) return 1;
    if (tb === null) return -1;
    return ta < tb ? -1 : 1;
  }
  return (a.createdAt ?? 0) - (b.createdAt ?? 0);
}

/**
 * Renders the Daily Log for the given receipts (any order). Lines are joined with `\n`;
 * there is no trailing newline. Returns '' when there are no receipts.
 */
export function formatDailyLog(receipts: readonly ReceiptData[], options: DailyLogOptions): string {
  const byDay = new Map<string, ReceiptData[]>();
  for (const r of receipts) {
    const list = byDay.get(r.date);
    if (list) list.push(r);
    else byDay.set(r.date, [r]);
  }
  const days = [...byDay.keys()].sort();

  // One total per currency, HUF first; a HUF-only log reads exactly as SPEC §6 (D117).
  const grand = new Map<Currency, number>();
  const blocks = days.map((day) => {
    const dayReceipts = [...(byDay.get(day) ?? [])].sort(compareInDay);
    const dayTotals = new Map<Currency, number>();
    const lines = [formatLogDate(day)];
    for (const r of dayReceipts) {
      lines.push(formatReceiptLine(r));
      const cur = currencyOf(r);
      dayTotals.set(cur, (dayTotals.get(cur) ?? 0) + receiptTotal(r));
      grand.set(cur, (grand.get(cur) ?? 0) + receiptTotal(r));
    }
    for (const cur of CURRENCIES) {
      const t = dayTotals.get(cur);
      if (t != null) lines.push(`TOTAL - ${totalMoney(t, cur)}`);
    }
    return lines.join('\n');
  });

  if (blocks.length === 0) return '';
  if (options.grandTotal) {
    blocks.push(
      CURRENCIES.filter((cur) => grand.has(cur))
        .map((cur) => `GRAND TOTAL - ${totalMoney(grand.get(cur)!, cur)}`)
        .join('\n'),
    );
  }
  return blocks.join('\n\n');
}
