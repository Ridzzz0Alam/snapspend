/**
 * @jest-environment node
 *
 * Google Wallet payments (D78, D94): parsing real and likely notification texts, store names from
 * card descriptors, matching, and the database side (save once, link, attach, needs receipt).
 */
import { listStoreAliases, saveStoreAlias } from '@/db/lists';
import {
  createReceiptWithItems,
  deleteReceipt,
  getReceipt,
  type ReceiptInput,
} from '@/db/repository';
import {
  attachReceiptToWallet,
  findWalletDuplicates,
  importWalletPayment,
  importWalletQueue,
  lastCategoryForStore,
  listNeedsReceipt,
  matchCandidates,
  mergeWalletIntoReceipt,
  setWalletNoReceipt,
  walletCandidatesFor,
} from '@/db/wallet';
import { receiptDocs } from '@/db/backup';
import { receipts } from '@/db/schema';
import { eq } from 'drizzle-orm';
import type { AppDatabase } from '@/db/types';
import { formatDailyLog } from '@/lib/format';
import {
  daysApart,
  exactMatches,
  nearMatches,
  parseAmount,
  parseWalletNotification,
  readyWalletLines,
  WALLET_IMPORT_DELAY_MS,
  storeFromDescriptor,
  type RawWalletNotification,
} from '@/lib/wallet';

import { createTestDb, testDeps } from './helpers/testDb';

/** Local time → epoch ms (the parser reads local date and time, like the phone). */
const at = (y: number, mo: number, d: number, h = 12, mi = 0) =>
  new Date(y, mo - 1, d, h, mi).getTime();

/** The real notification from the OnePlus (2026-11-28). */
const TESCO: RawWalletNotification = {
  key: '0|com.google.android.apps.walletnfcrel|1001|1650307023|11840',
  when: at(2026, 11, 28, 17, 43),
  title: 'TESCO 44081 O:NKISZOLG',
  text: 'HUF 958.00 with VISA Classic ••8061',
};

describe('parseAmount', () => {
  it.each([
    ['958.00', 958],
    ['1,799.00', 1799],
    ['1 799,00', 1799],
    ['1 799', 1799],
    ['12.50', 12.5],
    ['1.234,56', 1234.56],
    ['25 000', 25000],
    ['1,234', 1234],
    ['7', 7],
  ])('%s → %s', (raw, expected) => {
    expect(parseAmount(raw)).toBe(expected);
  });

  it('rejects text that is not a number', () => {
    expect(parseAmount('abc')).toBeNull();
    expect(parseAmount('')).toBeNull();
  });
});

describe('parseWalletNotification', () => {
  it('reads the real Tesco notification', () => {
    expect(parseWalletNotification(TESCO)).toEqual({
      walletKey: TESCO.key,
      descriptor: 'TESCO 44081 O:NKISZOLG',
      currency: 'HUF',
      amount: 958,
      cardLast4: '8061',
      refund: false,
      date: '2026-11-28',
      time: '17:43',
      at: TESCO.when,
    });
  });

  it('reads thousands and the Hungarian layout', () => {
    expect(
      parseWalletNotification({ ...TESCO, text: 'HUF 1,799.00 with Mastercard ••1234' })?.amount,
    ).toBe(1799);
    const hu = parseWalletNotification({ ...TESCO, text: '1 799,00 Ft · VISA ••8061' });
    expect(hu).toMatchObject({ currency: 'HUF', amount: 1799, cardLast4: '8061' });
  });

  it('keeps other currencies as they are', () => {
    expect(parseWalletNotification({ ...TESCO, text: 'EUR 12.50 with VISA ••8061' })).toMatchObject(
      {
        currency: 'EUR',
        amount: 12.5,
      },
    );
    expect(parseWalletNotification({ ...TESCO, text: '€4.20 with VISA ••8061' })).toMatchObject({
      currency: 'EUR',
      amount: 4.2,
    });
  });

  it('flags refunds', () => {
    expect(
      parseWalletNotification({ ...TESCO, text: 'Refund: HUF 958.00 to VISA ••8061' })?.refund,
    ).toBe(true);
  });

  it('falls back to time + text as the key', () => {
    expect(parseWalletNotification({ ...TESCO, key: undefined })?.walletKey).toBe(
      `${TESCO.when}|${TESCO.title}|${TESCO.text}`,
    );
  });

  it('ignores notifications that are not payments', () => {
    expect(parseWalletNotification({ ...TESCO, text: 'Your card is ready to use' })).toBeNull();
    expect(parseWalletNotification({ ...TESCO, title: '' })).toBeNull();
    expect(parseWalletNotification({ ...TESCO, when: 0 })).toBeNull();
    expect(parseWalletNotification({ ...TESCO, text: 'HUF 0.00 with VISA ••8061' })).toBeNull();
  });
});

describe('storeFromDescriptor', () => {
  it('uses a saved alias first', () => {
    expect(
      storeFromDescriptor('SPAR MO 1234 DEBRECEN', {
        aliases: [{ raw: 'spar mo 1234 debrecen', canonical: 'SPAR' }],
        knownStores: ['Spar Market'],
      }),
    ).toBe('SPAR');
  });

  it('uses a known store that starts the descriptor (longest wins)', () => {
    expect(storeFromDescriptor('TESCO 44081 O:NKISZOLG', { knownStores: ['Tesco', 'ALDI'] })).toBe(
      'Tesco',
    );
    expect(
      storeFromDescriptor('TESCO EXPRESS 41234', { knownStores: ['Tesco', 'Tesco Express'] }),
    ).toBe('Tesco Express');
  });

  it('otherwise title-cases the words before the first number or code', () => {
    expect(storeFromDescriptor('BURGER KING 123 DEBRECEN')).toBe('Burger King');
    expect(storeFromDescriptor('TESCO 44081 O:NKISZOLG')).toBe('Tesco');
    expect(storeFromDescriptor('12345')).toBe('12345');
  });
});

describe('matching', () => {
  const c = (id: string, store: string, date: string, total: number) => ({
    id,
    store,
    date,
    time: null,
    total,
  });

  it('counts whole days between dates, across month ends', () => {
    expect(daysApart('2026-11-30', '2026-12-01')).toBe(1);
    expect(daysApart('2026-12-31', '2027-01-02')).toBe(2);
  });

  it('exact = same amount within ±1 day', () => {
    const list = [
      c('a', 'Tesco', '2026-11-28', 958),
      c('b', 'Tesco', '2026-11-29', 958),
      c('c', 'Tesco', '2026-11-30', 958),
      c('d', 'Tesco', '2026-11-28', 959),
    ];
    expect(exactMatches(958, '2026-11-28', list).map((x) => x.id)).toEqual(['a', 'b']);
  });

  it('near = same store and day, different amount', () => {
    const list = [
      c('a', 'SPAR', '2026-11-24', 2007),
      c('b', 'Tesco', '2026-11-24', 2007),
      c('c', 'SPAR', '2026-11-25', 2007),
    ];
    expect(nearMatches('spar', 1957, '2026-11-24', list).map((x) => x.id)).toEqual(['a']);
  });
});

const scanned = (over: Partial<ReceiptInput> = {}): ReceiptInput => ({
  kind: 'scanned',
  store: 'Tesco',
  date: '2026-11-28',
  time: '17:40',
  printedTotal: 958,
  cardLast4: '3588',
  paymentMethod: 'card',
  items: [
    {
      nameEn: 'Peanuts',
      nameOriginal: 'TS PIR.SOS FOLDIMOGY',
      quantity: 1,
      unit: 'pcs',
      unitPrice: 659,
      lineTotal: 659,
      category: 'Snacks & Sweets',
    },
    {
      nameEn: 'Croissant',
      nameOriginal: '7DAYS',
      quantity: 1,
      unit: 'pcs',
      unitPrice: 299,
      lineTotal: 299,
      category: 'Bakery',
    },
  ],
  adjustments: [],
  ...over,
});

describe('Wallet payments in the database', () => {
  let db: AppDatabase;
  let deps: ReturnType<typeof testDeps>;
  beforeEach(async () => {
    db = await createTestDb();
    deps = testDeps();
  });

  it('saves a payment as an expense with the store, time, Wallet link and last category', () => {
    createReceiptWithItems(db, scanned({ date: '2026-11-01', printedTotal: 500 }), deps);
    const out = importWalletPayment(db, TESCO, deps);
    expect(out.kind).toBe('added');
    const r = getReceipt(db, (out as { id: string }).id)!;
    expect(r).toMatchObject({
      kind: 'manual',
      store: 'Tesco',
      date: '2026-11-28',
      time: '17:43',
      printedTotal: 958,
      cardLast4: '8061',
      walletKey: TESCO.key,
      walletDescriptor: 'TESCO 44081 O:NKISZOLG',
      category: 'Snacks & Sweets', // first item of the newest Tesco receipt
    });
    expect(r.items).toEqual([]);
    // Daily Log shows it like a manual expense: one line, store + total.
    expect(formatDailyLog([r], { grandTotal: false })).toBe(
      '28/11/2026\nTesco => 958 Ft\nTOTAL - 958 Ft',
    );
  });

  it('saves each notification once, even after the expense was deleted', () => {
    const first = importWalletPayment(db, TESCO, deps);
    expect(importWalletPayment(db, TESCO, deps).kind).toBe('duplicate');
    deleteReceipt(db, (first as { id: string }).id, deps);
    expect(importWalletPayment(db, TESCO, deps).kind).toBe('duplicate');
  });

  it('links to an already-scanned receipt with the same amount within a day', () => {
    const id = createReceiptWithItems(db, scanned({ date: '2026-11-27' }), deps);
    const out = importWalletPayment(db, TESCO, deps);
    expect(out).toMatchObject({ kind: 'linked', id });
    const r = getReceipt(db, id)!;
    expect(r.walletKey).toBe(TESCO.key);
    expect(r.items).toHaveLength(2);
    expect(listNeedsReceipt(db)).toEqual([]);
  });

  it('does not guess when two receipts could match: saves the payment separately', () => {
    createReceiptWithItems(db, scanned(), deps);
    createReceiptWithItems(db, scanned({ store: 'SPAR' }), deps);
    expect(importWalletPayment(db, TESCO, deps).kind).toBe('added');
  });

  it('ignores refunds and unreadable lines', () => {
    const out = importWalletQueue(
      db,
      [
        JSON.stringify({ ...TESCO, key: 'r', text: 'Refund: HUF 958.00 to VISA ••8061' }),
        'not json',
        JSON.stringify({ when: 1 }),
        JSON.stringify(TESCO),
      ],
      deps,
    );
    expect(out.map((o) => o.kind)).toEqual(['refund', 'unreadable', 'unreadable', 'added']);
  });

  it('saves other currencies with 0 Ft and a note to fill in', () => {
    const out = importWalletPayment(
      db,
      { ...TESCO, key: 'eur', title: 'CAFE WIEN 12', text: 'EUR 4.20 with VISA ••8061' },
      deps,
    );
    const r = getReceipt(db, (out as { id: string }).id)!;
    expect(r.printedTotal).toBe(0);
    expect(r.note).toMatch(/EUR 4\.2/);
  });

  it('uses the alias the owner saved for a descriptor', () => {
    saveStoreAlias(db, { raw: 'TESCO 44081 O:NKISZOLG', canonical: 'Tesco Extra' });
    const out = importWalletPayment(db, TESCO, deps);
    expect(getReceipt(db, (out as { id: string }).id)!.store).toBe('Tesco Extra');
  });

  it('finds the Wallet expense a new receipt belongs to, and near matches', () => {
    const w = importWalletPayment(db, TESCO, deps) as { id: string };
    expect(
      walletCandidatesFor(db, { store: 'Tesco', date: '2026-11-29', printedTotal: 958 }),
    ).toEqual({
      exact: [expect.objectContaining({ id: w.id, total: 958 })],
      near: [],
    });
    expect(
      walletCandidatesFor(db, { store: 'Tesco', date: '2026-11-28', printedTotal: 1000 }).near,
    ).toEqual([expect.objectContaining({ id: w.id })]);
    expect(
      walletCandidatesFor(db, { store: 'SPAR', date: '2026-11-28', printedTotal: 1000 }),
    ).toEqual({
      exact: [],
      near: [],
    });
  });

  it('attaching a receipt fills the Wallet expense and keeps the payment time and link', () => {
    const w = importWalletPayment(db, TESCO, deps) as { id: string };
    expect(attachReceiptToWallet(db, w.id, scanned({ store: 'Tesco Extra' }), deps)).toBe(true);
    const r = getReceipt(db, w.id)!;
    expect(r).toMatchObject({
      kind: 'scanned',
      store: 'Tesco Extra',
      time: '17:43',
      walletKey: TESCO.key,
      printedTotal: 958,
    });
    expect(r.items).toHaveLength(2);
    expect(listNeedsReceipt(db)).toEqual([]);
    expect(lastCategoryForStore(db, 'nowhere')).toBe('Other');
  });

  it('will not attach to something that is not a Wallet expense', () => {
    const id = createReceiptWithItems(db, scanned(), deps);
    expect(attachReceiptToWallet(db, id, scanned(), deps)).toBe(false);
  });
});

describe('No receipt and duplicates (D100)', () => {
  let db: AppDatabase;
  let deps: ReturnType<typeof testDeps>;
  beforeEach(async () => {
    db = await createTestDb();
    deps = testDeps();
  });

  /** The Kohinoor case: the payment was saved first, the receipt arrived later by sync. */
  function paymentThenReceipt() {
    const w = importWalletPayment(
      db,
      { ...TESCO, key: 'k550', title: 'Kohinoor Debrecen', text: 'HUF 550.00 with VISA ••8061' },
      deps,
    ) as { kind: string; id: string };
    expect(w.kind).toBe('added');
    const receiptId = createReceiptWithItems(
      db,
      scanned({
        store: 'Kohinoor Bazár Kft.',
        time: '11:19',
        printedTotal: 550,
        items: [
          {
            nameEn: 'Apna baba orange',
            nameOriginal: null,
            quantity: 1,
            unit: 'pcs',
            unitPrice: 550,
            lineTotal: 550,
            category: 'Drinks',
          },
        ],
      }),
      deps,
    );
    return { walletId: w.id, receiptId };
  }

  it('No receipt takes a payment off Needs receipt, syncs, and can be undone', () => {
    const w = importWalletPayment(db, TESCO, deps) as { id: string };
    const before = getReceipt(db, w.id)!.updatedAt;
    expect(setWalletNoReceipt(db, w.id, true, deps)).toBe(true);
    expect(listNeedsReceipt(db)).toEqual([]);
    const r = getReceipt(db, w.id)!;
    expect(r.walletNoReceipt).toBe(true);
    expect(r.updatedAt).toBeGreaterThan(before);
    expect(receiptDocs(db, eq(receipts.id, w.id))[0]).toMatchObject({ walletNoReceipt: true });
    expect(setWalletNoReceipt(db, w.id, false, deps)).toBe(true);
    expect(listNeedsReceipt(db)).toHaveLength(1);
  });

  it('No receipt only applies to Wallet expenses without a receipt', () => {
    const id = createReceiptWithItems(db, scanned(), deps);
    expect(setWalletNoReceipt(db, id, true, deps)).toBe(false);
  });

  it('finds a payment whose receipt was saved without being linked', () => {
    const { walletId, receiptId } = paymentThenReceipt();
    const dups = findWalletDuplicates(db);
    expect(dups).toHaveLength(1);
    expect(dups[0]!.wallet.id).toBe(walletId);
    expect(dups[0]!.receipts.map((r) => r.id)).toEqual([receiptId]);
    // "Keep both" pairs are skipped; marked No receipt ones aren't offered.
    expect(findWalletDuplicates(db, new Set([`${walletId}|${receiptId}`]))).toEqual([]);
    setWalletNoReceipt(db, walletId, true, deps);
    expect(findWalletDuplicates(db)).toEqual([]);
  });

  it('ignores receipts with another amount or more than a day away', () => {
    importWalletPayment(db, TESCO, deps); // 958 Ft on 28/11
    createReceiptWithItems(db, scanned({ printedTotal: 959 }), deps);
    createReceiptWithItems(db, scanned({ date: '2026-11-26' }), deps);
    expect(findWalletDuplicates(db)).toEqual([]);
  });

  it('merging keeps the receipt, adds the Wallet link and time, deletes the copy once', () => {
    const { walletId, receiptId } = paymentThenReceipt();
    expect(mergeWalletIntoReceipt(db, walletId, receiptId, deps)).toBe(true);
    const r = getReceipt(db, receiptId)!;
    expect(r).toMatchObject({
      kind: 'scanned',
      store: 'Kohinoor Bazár Kft.',
      time: '17:43',
      walletKey: 'k550',
      walletDescriptor: 'Kohinoor Debrecen',
      printedTotal: 550,
    });
    expect(r.items).toHaveLength(1);
    expect(getReceipt(db, walletId)).toBeNull();
    expect(listNeedsReceipt(db)).toEqual([]);
    expect(findWalletDuplicates(db)).toEqual([]);
    // The card name now maps to the receipt's store, so the next payment there gets that name.
    expect(listStoreAliases(db)).toContainEqual({
      raw: 'Kohinoor Debrecen',
      canonical: 'Kohinoor Bazár Kft.',
    });
    // The payment is not saved again from the queue.
    expect(
      importWalletPayment(
        db,
        { ...TESCO, key: 'k550', title: 'Kohinoor Debrecen', text: 'HUF 550.00 with VISA ••8061' },
        deps,
      ).kind,
    ).toBe('duplicate');
    // A second merge does nothing.
    expect(mergeWalletIntoReceipt(db, walletId, receiptId, deps)).toBe(false);
  });

  it('will not merge into a receipt that already has a Wallet payment', () => {
    const linkedId = createReceiptWithItems(db, scanned(), deps);
    importWalletPayment(db, TESCO, deps); // links to it
    const w = importWalletPayment(
      db,
      { ...TESCO, key: 'other', text: 'HUF 958.00 with VISA ••8061' },
      deps,
    ) as { kind: string; id: string };
    expect(w.kind).toBe('added');
    expect(mergeWalletIntoReceipt(db, w.id, linkedId, deps)).toBe(false);
  });

  it('match candidates: within the chosen days, same amount first, with items and photos', () => {
    const { walletId, receiptId } = paymentThenReceipt();
    const other = createReceiptWithItems(db, scanned({ store: 'SPAR', printedTotal: 1985 }), deps);
    const weekAgo = createReceiptWithItems(db, scanned({ date: '2026-11-22' }), deps);
    expect(matchCandidates(db, walletId).map((c) => c.id)).toEqual([receiptId, other]);
    const week = matchCandidates(db, walletId, 7);
    expect(week.map((c) => c.id)).toEqual([receiptId, other, weekAgo]);
    expect(week[0]!.items).toHaveLength(1);
    // Wallet expenses (other payments) are never offered.
    expect(week.some((c) => c.walletKey != null)).toBe(false);
  });
});

describe('readyWalletLines (D108, wait before importing)', () => {
  const NOW = Date.UTC(2026, 11, 9, 12, 0, 0);
  const line = (minutesAgo: number, field: 'postTime' | 'when' = 'postTime') =>
    JSON.stringify({ title: 'TESCO', text: 'HUF 958.00', [field]: NOW - minutesAgo * 60_000 });

  it('waits 3 minutes by default', () => {
    expect(WALLET_IMPORT_DELAY_MS).toBe(180_000);
    expect(readyWalletLines([line(3)], NOW)).toBe(1);
    expect(readyWalletLines([line(2.9)], NOW)).toBe(0);
  });

  it('takes only the leading run of old enough lines', () => {
    expect(readyWalletLines([line(10), line(5), line(1), line(20)], NOW)).toBe(2);
    expect(readyWalletLines([line(1), line(10)], NOW)).toBe(0);
    expect(readyWalletLines([], NOW)).toBe(0);
  });

  it('uses when if postTime is missing', () => {
    expect(readyWalletLines([line(4, 'when')], NOW)).toBe(1);
    expect(readyWalletLines([line(1, 'when')], NOW)).toBe(0);
  });

  it('never lets an unreadable line hold the queue up', () => {
    expect(readyWalletLines(['not json', '{"title":"x"}', line(4)], NOW)).toBe(3);
  });

  it('accepts another delay', () => {
    expect(readyWalletLines([line(1)], NOW, 0)).toBe(1);
    expect(readyWalletLines([line(1)], NOW, 2 * 60_000)).toBe(0);
  });
});
