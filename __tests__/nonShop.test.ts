/**
 * @jest-environment node
 *
 * Non-shop expenses (D113): transfers (not spending, but they lower the balance) and passes
 * (an expense with valid-from and valid-until days).
 */
import { applyReceiptDoc, receiptDocs } from '@/db/backup';
import { addBalanceEntry, getBalance } from '@/db/balance';
import {
  createReceiptWithItems,
  getReceipt,
  listByDateRange,
  listStores,
  type ReceiptInput,
} from '@/db/repository';
import type { AppDatabase } from '@/db/types';
import { PASS_CATEGORY } from '@/lib/categories';
import { passEndFor } from '@/lib/dates';
import { formatDailyLog } from '@/lib/format';
import { sumTotals } from '@/lib/insights';
import { formatMinorUnits, parseMinorUnits } from '@/lib/money';
import {
  draftFromStored,
  draftMode,
  emptyDraft,
  validateDraft,
  withMode,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import { receiptDocSchema } from '@/lib/syncProtocol';
import { amountSent, receivedText, summarizeTransfers, transferDetail } from '@/lib/transfers';

import { createTestDb, testDeps } from './helpers/testDb';

let n = 0;
const key = () => `k${++n}`;

const transferInput = (over: Partial<ReceiptInput> = {}): ReceiptInput => ({
  kind: 'transfer',
  store: 'Mum',
  date: '2026-12-05',
  time: '10:00',
  printedTotal: 51_500,
  transferFee: 1_500,
  receivedAmount: 2_500_050,
  receivedCurrency: 'BDT',
  items: [],
  adjustments: [],
  ...over,
});

const shop = (over: Partial<ReceiptInput> = {}): ReceiptInput => ({
  kind: 'manual',
  store: 'Pepco',
  date: '2026-12-05',
  time: '12:00',
  printedTotal: 4_990,
  category: 'Clothes & Shoes',
  items: [],
  adjustments: [],
  ...over,
});

describe('parseMinorUnits / formatMinorUnits', () => {
  it.each([
    ['25,000.50', 2_500_050],
    ['25000', 2_500_000],
    ['25 000,5', 2_500_050],
    ['150', 15_000],
    ['1.5', 150],
    ['0.25', 25],
  ])('%s → %d', (input, expected) => expect(parseMinorUnits(input)).toBe(expected));

  it('rejects unreadable and negative amounts', () => {
    expect(parseMinorUnits('abc')).toBeNull();
    expect(parseMinorUnits('')).toBeNull();
    expect(parseMinorUnits('-5')).toBeNull();
  });

  it('prints whole amounts without decimals', () => {
    expect(formatMinorUnits(2_500_050)).toBe('25,000.50');
    expect(formatMinorUnits(2_500_000)).toBe('25,000');
    expect(formatMinorUnits(5)).toBe('0.05');
  });
});

describe('passEndFor', () => {
  it.each([
    ['2026-12-09', '2027-01-08'],
    ['2026-12-01', '2026-12-31'],
    ['2026-01-31', '2026-02-27'],
    ['2028-01-30', '2028-02-28'],
  ])('%s → %s', (from, until) => expect(passEndFor(from)).toBe(until));
});

describe('transfer helpers', () => {
  const t = {
    printedTotal: 51_500,
    transferFee: 1_500,
    receivedAmount: 2_500_050,
    receivedCurrency: 'BDT',
  };

  it('splits what left the account into sent and fee', () => {
    expect(amountSent(t)).toBe(50_000);
    expect(receivedText(t)).toBe('25,000.50 BDT');
    expect(transferDetail(t)).toBe('Sent 50,000.00 Ft, fee 1,500.00 Ft, 25,000.50 BDT received');
    expect(
      transferDetail({
        printedTotal: 10_000,
        transferFee: null,
        receivedAmount: null,
        receivedCurrency: null,
      }),
    ).toBe('Sent 10,000.00 Ft');
  });

  it('sums a month', () => {
    const other = {
      printedTotal: 10_000,
      transferFee: null,
      receivedAmount: null,
      receivedCurrency: null,
    };
    expect(summarizeTransfers([t, other])).toEqual({
      count: 2,
      sent: 60_000,
      fees: 1_500,
      total: 61_500,
    });
  });
});

describe('Add expense modes (draft)', () => {
  const blank = () => emptyDraft('manual', '2026-12-09');
  const fill = (d: ReceiptDraft, over: Partial<ReceiptDraft>): ReceiptDraft => ({ ...d, ...over });

  it('a transfer saves sent + fee as the total, with the received amount in hundredths', () => {
    const d = fill(withMode(blank(), 'transfer', PASS_CATEGORY), {
      store: 'Mum',
      printedTotal: '50,000',
      fee: '1500',
      receivedAmount: '25,000.50',
      receivedCurrency: 'bdt',
      category: 'Other', // ignored for transfers
    });
    expect(draftMode(d)).toBe('transfer');
    const r = validateDraft(d);
    if (!r.ok) throw new Error(JSON.stringify(r.errors));
    expect(r.input).toMatchObject({
      kind: 'transfer',
      store: 'Mum',
      printedTotal: 51_500,
      transferFee: 1_500,
      receivedAmount: 2_500_050,
      receivedCurrency: 'BDT',
      category: null,
      validFrom: null,
      validUntil: null,
    });
  });

  it('asks for the recipient, and for amount and currency together', () => {
    const d = fill(withMode(blank(), 'transfer', PASS_CATEGORY), {
      printedTotal: '1000',
      receivedAmount: '25',
      fee: 'x',
    });
    const r = validateDraft(d);
    expect(r.ok).toBe(false);
    if (r.ok) return;
    expect(r.errors).toMatchObject({
      store: 'Enter who received it',
      fee: 'Fee in Ft or empty',
      receivedCurrency: 'Currency, e.g. BDT',
    });
    const r2 = validateDraft(
      fill(d, { store: 'Mum', fee: '', receivedAmount: '', receivedCurrency: 'EURO' }),
    );
    expect(r2.ok).toBe(false);
    if (!r2.ok) expect(r2.errors.receivedCurrency).toBe('3 letters, e.g. BDT');
  });

  it('a pass starts on the date, runs a month and gets the pass category', () => {
    const d = withMode(fill(blank(), { store: 'DKV monthly pass' }), 'pass', PASS_CATEGORY);
    expect(d).toMatchObject({
      kind: 'manual',
      pass: true,
      category: PASS_CATEGORY,
      validFrom: '09/12/2026',
      validUntil: '08/01/2027',
    });
    const r = validateDraft(fill(d, { printedTotal: '4,950' }));
    if (!r.ok) throw new Error(JSON.stringify(r.errors));
    expect(r.input).toMatchObject({
      kind: 'manual',
      printedTotal: 4_950,
      category: PASS_CATEGORY,
      validFrom: '2026-12-09',
      validUntil: '2027-01-08',
      transferFee: null,
    });
  });

  it('checks the pass days', () => {
    const d = fill(withMode(blank(), 'pass', PASS_CATEGORY), {
      store: 'Pass',
      printedTotal: '100',
      validFrom: '10/12/2026',
      validUntil: '09/12/2026',
    });
    const r = validateDraft(d);
    expect(r.ok).toBe(false);
    if (!r.ok) expect(r.errors.validUntil).toBe('On or after the first day');
  });

  it('switching back to an expense drops the transfer and pass fields', () => {
    const t = fill(withMode(blank(), 'transfer', PASS_CATEGORY), {
      fee: '100',
      receivedCurrency: 'EUR',
    });
    const e = withMode(withMode(t, 'pass', PASS_CATEGORY), 'expense', PASS_CATEGORY);
    expect(e).toMatchObject({
      kind: 'manual',
      pass: false,
      fee: '',
      receivedCurrency: '',
      validFrom: '',
      validUntil: '',
    });
    const r = validateDraft(fill(e, { store: 'Shop', printedTotal: '100' }));
    if (!r.ok) throw new Error(JSON.stringify(r.errors));
    expect(r.input).toMatchObject({ transferFee: null, validUntil: null });
  });
});

describe('transfers and passes in the database', () => {
  let db: AppDatabase;
  beforeEach(async () => {
    db = await createTestDb();
  });

  it('keeps transfers out of the spending lists and the Daily Log', () => {
    const deps = testDeps(1_000);
    createReceiptWithItems(db, transferInput(), deps);
    createReceiptWithItems(db, shop(), deps);
    const spending = listByDateRange(db, '2026-12-01', '2026-12-31');
    expect(spending.map((r) => r.store)).toEqual(['Pepco']);
    expect(sumTotals(spending)).toBe(4_990);
    expect(formatDailyLog(spending, { grandTotal: false })).toBe(
      '05/12/2026\nPepco => 4,990 Ft\nTOTAL - 4,990 Ft',
    );
    expect(
      listByDateRange(db, '2026-12-01', '2026-12-31', { transfers: 'only' }).map((r) => r.store),
    ).toEqual(['Mum']);
    expect(listByDateRange(db, '2026-12-01', '2026-12-31', { transfers: 'include' })).toHaveLength(
      2,
    );
    expect(listStores(db)).toEqual(['Pepco']);
  });

  it('a transfer lowers the main balance by sent + fee', () => {
    const deps = testDeps(new Date(2026, 11, 1, 8).getTime());
    addBalanceEntry(
      db,
      { kind: 'set', amount: 200_000, at: new Date(2026, 11, 1, 8).getTime() },
      deps,
    );
    createReceiptWithItems(db, transferInput(), deps);
    createReceiptWithItems(db, shop(), deps);
    expect(getBalance(db)).toMatchObject({ balance: 200_000 - 51_500 - 4_990, spent: 56_490 });
  });

  it('round-trips a transfer and a pass through the form and through sync documents', async () => {
    const deps = testDeps(1_000);
    const tId = createReceiptWithItems(db, transferInput(), deps);
    const pId = createReceiptWithItems(
      db,
      shop({
        store: 'DKV pass',
        validFrom: '2026-12-01',
        validUntil: '2026-12-31',
        category: PASS_CATEGORY,
      }),
      deps,
    );
    const t = getReceipt(db, tId)!;
    const d = draftFromStored(t, key);
    expect(d).toMatchObject({
      printedTotal: '50000',
      fee: '1500',
      receivedAmount: '25,000.50',
      receivedCurrency: 'BDT',
    });
    const again = validateDraft(d);
    if (!again.ok) throw new Error(JSON.stringify(again.errors));
    expect(again.input).toMatchObject({
      printedTotal: 51_500,
      transferFee: 1_500,
      receivedAmount: 2_500_050,
    });

    const p = draftFromStored(getReceipt(db, pId)!, key);
    expect(p).toMatchObject({ pass: true, validFrom: '01/12/2026', validUntil: '31/12/2026' });
    expect(draftMode(p)).toBe('pass');

    const docs = receiptDocs(db);
    for (const doc of docs) expect(receiptDocSchema.safeParse(doc).success).toBe(true);

    const db2 = await createTestDb();
    db2.transaction((tx) => {
      for (const doc of docs) applyReceiptDoc(tx, receiptDocSchema.parse(doc));
    });
    expect(getReceipt(db2, tId)).toMatchObject({
      kind: 'transfer',
      transferFee: 1_500,
      receivedAmount: 2_500_050,
      receivedCurrency: 'BDT',
    });
    expect(getReceipt(db2, pId)).toMatchObject({
      validFrom: '2026-12-01',
      validUntil: '2026-12-31',
    });
  });

  it('still accepts documents from before D113', () => {
    createReceiptWithItems(db, shop(), testDeps(1_000));
    const doc: Record<string, unknown> = { ...receiptDocs(db)[0]! };
    for (const k of [
      'transferFee',
      'receivedAmount',
      'receivedCurrency',
      'validFrom',
      'validUntil',
    ])
      delete doc[k];
    expect(receiptDocSchema.safeParse(doc).success).toBe(true);
  });
});
