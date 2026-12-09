/**
 * Google Wallet payments (D78, D94), pure parts: read a payment notification, turn the card
 * descriptor into a store name, and find which receipt or Wallet expense a payment belongs to.
 *
 * Real sample (OnePlus 7, English UI, 2026-11-28):
 *   title: "TESCO 44081 O:NKISZOLG"
 *   text:  "HUF 958.00 with VISA Classic ••8061"
 * The card number in the text is Wallet's virtual card, not the one printed on receipts, so
 * matching uses amount and date only.
 */

/** One queued notification as the native listener writes it. */
export interface RawWalletNotification {
  key?: string;
  when: number;
  postTime?: number;
  channel?: string;
  title: string;
  text: string;
}

export interface WalletPayment {
  /** Stable id for "save each payment once" (the notification key survives updates). */
  walletKey: string;
  /** Card descriptor as Wallet shows it ("TESCO 44081 O:NKISZOLG"). */
  descriptor: string;
  currency: string;
  /** Whole forints for HUF; for other currencies the amount in that currency (may have decimals). */
  amount: number;
  cardLast4: string | null;
  refund: boolean;
  /** Local date `YYYY-MM-DD` and time `HH:MM` of the payment. */
  date: string;
  time: string;
  at: number;
}

const CURRENCY_SYMBOLS: Record<string, string> = { Ft: 'HUF', '€': 'EUR', $: 'USD', '£': 'GBP' };

/**
 * "958.00" → 958, "1,799.00" → 1799, "1 799,00" → 1799, "12.50" → 12.5, "1.234,56" → 1234.56.
 * The last `.` or `,` is the decimal separator only if exactly 1–2 digits follow it.
 */
export function parseAmount(raw: string): number | null {
  const s = raw.replace(/[\s  ]/g, '');
  if (!/^\d[\d.,]*$/.test(s)) return null;
  const last = Math.max(s.lastIndexOf('.'), s.lastIndexOf(','));
  let whole = s;
  let frac = '';
  if (last >= 0 && /^\d{1,2}$/.test(s.slice(last + 1))) {
    whole = s.slice(0, last);
    frac = s.slice(last + 1);
  }
  const digits = whole.replace(/[.,]/g, '');
  if (!/^\d+$/.test(digits)) return null;
  const n = Number(`${digits}.${frac || '0'}`);
  return Number.isFinite(n) ? n : null;
}

function pad(n: number): string {
  return String(n).padStart(2, '0');
}

/** Reads a Wallet notification; null if it isn't a payment we understand. */
export function parseWalletNotification(raw: RawWalletNotification): WalletPayment | null {
  const title = raw.title?.trim();
  const text = raw.text?.replace(/[  ]/g, ' ').trim();
  if (!title || !text || !Number.isFinite(raw.when) || raw.when <= 0) return null;

  let currency: string | null = null;
  let amountText: string | null = null;
  // "HUF 958.00 with …" (currency code first, English UI)
  const codeFirst = /(?:^|\s)([A-Z]{3})\s?(\d[\d.,\s]*\d|\d)/.exec(text);
  // "958,00 Ft …" / "1 799 Ft" / "12,50 €" (amount first, Hungarian UI)
  const amountFirst = /(\d[\d.,\s]*\d|\d)\s?(Ft|HUF|EUR|€|\$|£)(?=\s|$|[^\w])/.exec(text);
  // "€12.50"
  const symbolFirst = /(€|\$|£)\s?(\d[\d.,\s]*\d|\d)/.exec(text);
  if (codeFirst) {
    currency = codeFirst[1]!;
    amountText = codeFirst[2]!;
  } else if (amountFirst) {
    currency = CURRENCY_SYMBOLS[amountFirst[2]!] ?? amountFirst[2]!;
    amountText = amountFirst[1]!;
  } else if (symbolFirst) {
    currency = CURRENCY_SYMBOLS[symbolFirst[1]!] ?? symbolFirst[1]!;
    amountText = symbolFirst[2]!;
  }
  if (!currency || !amountText) return null;
  const parsed = parseAmount(amountText.trim());
  if (parsed == null || parsed <= 0) return null;
  const amount = currency === 'HUF' ? Math.round(parsed) : parsed;

  const card = /(?:••|••|\*{2,}|x{2,})\s?(\d{4})\b/i.exec(text);
  const refund = /\b(refund|refunded|returned)\b|visszatérít|jóváír/i.test(`${title} ${text}`);

  const d = new Date(raw.when);
  return {
    walletKey: raw.key?.trim() || `${raw.when}|${title}|${text}`,
    descriptor: title,
    currency,
    amount,
    cardLast4: card ? card[1]! : null,
    refund,
    date: `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`,
    time: `${pad(d.getHours())}:${pad(d.getMinutes())}`,
    at: raw.when,
  };
}

function titleCase(word: string): string {
  return word.length <= 1
    ? word.toUpperCase()
    : word[0]!.toUpperCase() + word.slice(1).toLowerCase();
}

/**
 * A store name for a card descriptor. In order: a saved alias for this descriptor, a known store
 * whose name starts the descriptor ("TESCO 44081 …" → "Tesco"), else the leading words before
 * the first number or code, title-cased ("BURGER KING 123" → "Burger King").
 */
export function storeFromDescriptor(
  descriptor: string,
  {
    aliases = [],
    knownStores = [],
  }: {
    aliases?: readonly { raw: string; canonical: string }[];
    knownStores?: readonly string[];
  } = {},
): string {
  const clean = descriptor.trim().replace(/\s+/g, ' ');
  const alias = aliases.find((a) => a.raw.trim().toLowerCase() === clean.toLowerCase());
  if (alias) return alias.canonical;

  const words = clean.split(' ');
  const lowerWords = words.map((w) => w.toLowerCase());
  // Longest known store name that matches the first word(s).
  let best: string | null = null;
  for (const store of knownStores) {
    const sw = store.trim().toLowerCase().split(/\s+/);
    if (
      sw.length &&
      sw.every((w, i) => lowerWords[i] === w) &&
      (!best || store.length > best.length)
    ) {
      best = store;
    }
  }
  if (best) return best;

  const lead: string[] = [];
  for (const w of words) {
    if (/\d|[:*#/]/.test(w)) break;
    lead.push(w);
  }
  const name = (lead.length ? lead : words.slice(0, 1)).map(titleCase).join(' ');
  return name || clean;
}

function dayNumber(iso: string): number {
  const [y = 0, m = 1, d = 1] = iso.split('-').map(Number);
  return Math.round(Date.UTC(y, m - 1, d) / 86_400_000);
}

/** Whole days between two ISO dates (absolute). */
export function daysApart(a: string, b: string): number {
  return Math.abs(dayNumber(a) - dayNumber(b));
}

export interface MatchableExpense {
  id: string;
  store: string;
  date: string;
  time: string | null;
  /** The amount paid (`printedTotal`). */
  total: number;
}

/** Same amount within ±1 day: the matches D78 treats as "this is the same purchase". */
export function exactMatches<T extends MatchableExpense>(
  amount: number,
  date: string,
  candidates: readonly T[],
): T[] {
  return candidates.filter((c) => c.total === amount && daysApart(c.date, date) <= 1);
}

function sameStore(a: string, b: string): boolean {
  const norm = (s: string) => s.trim().toLowerCase().replace(/\s+/g, ' ');
  const x = norm(a);
  const y = norm(b);
  return x === y || x.startsWith(`${y} `) || y.startsWith(`${x} `);
}

/** Same store and same day but a different amount (voucher, part cash): offered, never assumed. */
export function nearMatches<T extends MatchableExpense>(
  store: string,
  amount: number,
  date: string,
  candidates: readonly T[],
): T[] {
  return candidates.filter(
    (c) => c.total !== amount && c.date === date && sameStore(c.store, store),
  );
}

/** "TESCO 44081 O:NKISZOLG · 958 Ft" style line for prompts. */
export function describeWalletMatch(c: MatchableExpense, formatFt: (n: number) => string): string {
  const [y, m, d] = c.date.split('-');
  return `${c.store}, ${d}/${m}/${y}${c.time ? ` ${c.time}` : ''}, ${formatFt(c.total)}`;
}

/**
 * Wait before a Wallet payment becomes an expense (D108): the notification usually arrives while
 * the receipt is being scanned, so a scan saved within this time takes the payment as its link
 * (D94 "reverse order") instead of both being saved and asking to merge.
 */
export const WALLET_IMPORT_DELAY_MS = 3 * 60_000;

/**
 * How many of the queued lines (oldest first) are old enough to import now. Only a leading run
 * counts, because the native queue drops lines from the front. A line without a readable time
 * counts as ready so it can never hold the queue up.
 */
export function readyWalletLines(
  lines: readonly string[],
  now: number,
  delayMs: number = WALLET_IMPORT_DELAY_MS,
): number {
  let n = 0;
  for (const line of lines) {
    let posted = NaN;
    try {
      const raw = JSON.parse(line) as Partial<RawWalletNotification>;
      posted = Number(raw?.postTime ?? raw?.when);
    } catch {
      // unreadable: ready
    }
    if (Number.isFinite(posted) && posted > 0 && now - posted < delayMs) break;
    n++;
  }
  return n;
}
