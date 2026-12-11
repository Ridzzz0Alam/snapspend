/**
 * Money helpers. Money is always an integer: whole forints for HUF, cents for EUR and USD (D117).
 * An expense keeps the currency it was paid in; nothing is converted.
 */

export const CURRENCIES = ['HUF', 'EUR', 'USD'] as const;
export type Currency = (typeof CURRENCIES)[number];
export const HOME_CURRENCY: Currency = 'HUF';

export function isCurrency(v: unknown): v is Currency {
  return typeof v === 'string' && (CURRENCIES as readonly string[]).includes(v);
}

/** A receipt's currency; missing or unknown (older data) means HUF. */
export function currencyOf(r: { currency?: string | null }): Currency {
  return isCurrency(r.currency) ? r.currency : HOME_CURRENCY;
}

/** `1234567` cents → `12,345.67`, always two decimals. */
function centsText(cents: number): string {
  const sign = cents < 0 ? '-' : '';
  const abs = Math.abs(Math.round(cents));
  const whole = String(Math.trunc(abs / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${sign}${whole}.${String(abs % 100).padStart(2, '0')}`;
}

/** On screen (D117): HUF as `3,894.00 Ft` (D31), others as `12.50 EUR`. */
export function formatMoney(n: number, currency: Currency): string {
  return currency === 'HUF' ? formatFt(n) : `${centsText(n)} ${currency}`;
}

/** Daily Log number (SPEC §6): HUF `3,894`, others `12.50` (cents). */
export function formatLogMoney(n: number, currency: Currency): string {
  return currency === 'HUF' ? formatAmount(n) : centsText(n);
}

/** Parses an amount typed or read in `currency`: whole forints, or cents for EUR / USD. */
export function parseMoney(input: string, currency: Currency): number | null {
  if (currency === 'HUF') return parseHuf(input);
  const value = parseDecimal(input.replace(/eur$|usd$|€|\$/gi, '').replace(/^(eur|usd)/i, ''));
  if (value == null) return null;
  const cents = Math.round(value * 100);
  return Object.is(cents, -0) ? 0 : cents;
}

/** A stored amount back to editable text: `3894`, or `12.50` for cents. */
export function moneyInputText(n: number, currency: Currency): string {
  return currency === 'HUF' ? String(n) : centsText(n).replace(/,/g, '');
}

/**
 * Daily Log number style (SPEC §6, D57): `,` thousands separators, no decimals,
 * no separator below 1000: `847`, `3,894`, `10,076`, `-1,250`.
 * Non-integer input is rounded to the nearest forint. Use only for the Daily Log text.
 */
export function formatAmount(n: number): string {
  const rounded = Math.round(n);
  const sign = rounded < 0 ? '-' : '';
  const digits = String(Math.abs(rounded));
  return sign + digits.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

/**
 * App screen style (DECISIONS D31): `,` thousands separators, two decimals, ` Ft` suffix:
 * `847.00 Ft`, `3,894.00 Ft`, `-1,250.00 Ft`. Non-integer input is rounded to the nearest forint.
 */
export function formatFt(n: number): string {
  const rounded = Math.round(n);
  const sign = rounded < 0 ? '-' : '';
  const digits = String(Math.abs(rounded)).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${sign}${digits}.00 Ft`;
}

/**
 * Parses a user- or receipt-typed HUF amount into integer forints. Returns `null` if unreadable.
 *
 * Accepts Hungarian and English styles: `1059`, `1 059`, `1.059`, `1,059`, `1059 Ft`, `HUF 1059`,
 * `3,894.00 Ft`, `1.059,50`, `1 059,50`, `-250`. Spaces are always thousands separators.
 * When both `.` and `,` appear, the last one is the decimal separator and the other groups thousands.
 * When only one of them appears, it is a thousands separator if every group after it has exactly
 * three digits (`1.059`, `1,234,567`), otherwise a single one is a decimal point (`12.5`, `1059,4`).
 * Decimals are rounded to whole forints.
 */
export function parseHuf(input: string): number | null {
  const value = parseDecimal(input);
  if (value == null) return null;
  const result = Math.round(value);
  return Object.is(result, -0) ? 0 : result;
}

/** Same rules as `parseHuf`, without rounding: `25,000.50` → 25000.5. */
function parseDecimal(input: string): number | null {
  let s = input
    .replace(/[\s  ]+/g, '')
    .replace(/ft\.?$/i, '')
    .replace(/^huf/i, '')
    .replace(/huf$/i, '')
    .replace(/−/g, '-');

  let sign = 1;
  if (s.startsWith('-')) {
    sign = -1;
    s = s.slice(1);
  }
  if (s === '') return null;

  let intPart = s;
  let decPart = '';

  const lastDot = s.lastIndexOf('.');
  const lastComma = s.lastIndexOf(',');

  if (lastDot !== -1 && lastComma !== -1) {
    const decIdx = Math.max(lastDot, lastComma);
    const groupSep = lastDot > lastComma ? ',' : '.';
    intPart = s.slice(0, decIdx);
    decPart = s.slice(decIdx + 1);
    if (!/^\d+$/.test(decPart) || !isGrouped(intPart, groupSep)) return null;
    intPart = intPart.split(groupSep).join('');
  } else if (lastDot !== -1 || lastComma !== -1) {
    const sep = lastDot !== -1 ? '.' : ',';
    const parts = s.split(sep);
    if (parts.length > 1 && isGrouped(s, sep)) {
      intPart = parts.join('');
    } else if (parts.length === 2 && /^\d+$/.test(parts[0]!) && /^\d+$/.test(parts[1]!)) {
      [intPart, decPart] = parts as [string, string];
    } else {
      return null;
    }
  }

  if (!/^\d+$/.test(intPart)) return null;

  return sign * Number(decPart ? `${intPart}.${decPart}` : intPart);
}

/**
 * An amount in another currency (a transfer's received amount, D113) as integer hundredths:
 * `25,000.50` → 2500050, `150` → 15000. Same separator rules as `parseHuf`; more than two decimals
 * round. Null if unreadable or negative.
 */
export function parseMinorUnits(input: string): number | null {
  const value = parseDecimal(input);
  if (value == null || value < 0) return null;
  return Math.round(value * 100);
}

/** Hundredths back to text: 2500050 → `25,000.50`, 15000 → `150`. */
export function formatMinorUnits(minor: number): string {
  const whole = Math.trunc(minor / 100);
  const cents = Math.abs(minor % 100);
  const digits = String(Math.abs(whole)).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${minor < 0 ? '-' : ''}${digits}${cents ? `.${String(cents).padStart(2, '0')}` : ''}`;
}

/** `1`, `1.059`, `1.234.567` style grouping: 1–3 leading digits, then groups of exactly 3. */
function isGrouped(s: string, sep: '.' | ','): boolean {
  const [head, ...rest] = s.split(sep);
  return /^\d{1,3}$/.test(head ?? '') && rest.every((g) => /^\d{3}$/.test(g));
}
