/**
 * @jest-environment node
 *
 * Main balance in the database (D105): entries plus saved expenses give the balance.
 */
import { addBalanceEntry, deleteBalanceEntry, getBalance } from '@/db/balance';
import { createReceiptWithItems, deleteReceipt } from '@/db/repository';
import type { AppDatabase } from '@/db/types';

import { createTestDb, testDeps } from './helpers/testDb';

const at = (d: number, h: number) => new Date(2026, 11, d, h).getTime();

const expense = (date: string, total: number, time: string | null = '10:00') => ({
  kind: 'manual' as const,
  store: 'Shop',
  date,
  time,
  printedTotal: total,
  cardLast4: null,
  paymentMethod: null,
  note: null,
  category: 'Other',
  items: [],
  adjustments: [],
});

describe('getBalance', () => {
  let db: AppDatabase;
  beforeEach(async () => {
    db = await createTestDb();
  });

  it('is null until set, then follows expenses and money added', () => {
    const deps = testDeps(at(1, 12));
    expect(getBalance(db)).toBeNull();
    addBalanceEntry(db, { kind: 'set', amount: 78_000, at: at(1, 12) }, deps);
    createReceiptWithItems(db, expense('2026-12-01', 958, '09:00'), deps); // before: not counted
    const later = createReceiptWithItems(db, expense('2026-12-02', 1_158), deps);
    addBalanceEntry(db, { kind: 'add', amount: 20_000, note: 'Transfer', at: at(3, 9) }, deps);
    expect(getBalance(db)).toMatchObject({ balance: 78_000 - 1_158 + 20_000, spent: 1_158 });
    deleteReceipt(db, later, deps);
    expect(getBalance(db)?.balance).toBe(98_000);
  });

  it('a newer set replaces the older one; deleting it brings the older back', () => {
    const deps = testDeps(at(1, 12));
    addBalanceEntry(db, { kind: 'set', amount: 50_000, at: at(1, 12) }, deps);
    const newer = addBalanceEntry(db, { kind: 'set', amount: 60_000, at: at(5, 12) }, deps);
    expect(getBalance(db)?.balance).toBe(60_000);
    deleteBalanceEntry(db, newer, deps);
    expect(getBalance(db)?.balance).toBe(50_000);
  });
});
