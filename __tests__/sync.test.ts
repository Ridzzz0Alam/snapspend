/**
 * @jest-environment node
 *
 * Two phones (in-memory SQLite) syncing through the in-memory server (D80–D83).
 */
import { eq } from 'drizzle-orm';

import { handleSync, MemoryStore } from '../server/src/sync';
import {
  createReceiptWithItems,
  deleteReceipt,
  getReceipt,
  listByDateRange,
  updateReceipt,
} from '@/db/repository';
import { addCategory, listCategories, listStoreAliases, saveStoreAlias } from '@/db/lists';
import { receipts } from '@/db/schema';
import { seedReceipts } from '@/db/seedData';
import { buildBackup, mergeBackup } from '@/db/backup';
import { addBalanceEntry, deleteBalanceEntry, listBalanceEntries } from '@/db/balance';
import { runSync, type SendSync } from '@/db/sync';
import { getSyncNumber } from '@/db/syncState';
import type { AppDatabase } from '@/db/types';
import { formatDailyLog } from '@/lib/format';
import type { SyncResponse } from '@/lib/syncProtocol';

import { createTestDb, testDeps } from './helpers/testDb';

let server: MemoryStore;
let a: AppDatabase;
let b: AppDatabase;
// Separate clocks; B's runs ahead so its edits are "later".
let clockA: ReturnType<typeof testDeps>;
let clockB: ReturnType<typeof testDeps>;

/** The real server logic behind a JSON round trip, like the network. */
const send: SendSync = async (req) => {
  const out = await handleSync(server, JSON.parse(JSON.stringify(req)));
  if (!out.ok) throw new Error(out.error);
  return JSON.parse(JSON.stringify(out.response)) as SyncResponse;
};

const syncA = () => runSync(a, send, { now: clockA.now });
const syncB = () => runSync(b, send, { now: clockB.now });
const everything = (db: AppDatabase) => listByDateRange(db, '0000-01-01', '9999-12-31');
/** A stored receipt as edit input (stored `imagePaths` is the JSON text). */
const input = (r: NonNullable<ReturnType<typeof getReceipt>>) => ({
  ...r,
  imagePaths: r.imagePaths ? (JSON.parse(r.imagePaths) as string[]) : null,
});
const log = (db: AppDatabase) => formatDailyLog(everything(db), { grandTotal: true });

beforeEach(async () => {
  server = new MemoryStore();
  a = await createTestDb();
  b = await createTestDb();
  clockA = testDeps(1_000_000);
  clockB = testDeps(2_000_000);
});

function seedA() {
  return seedReceipts.map((r) => createReceiptWithItems(a, r, clockA));
}

describe('sync between two phones', () => {
  it('copies receipts from A to B (Daily Log identical)', async () => {
    seedA();
    const first = await syncA();
    expect(first.pushed).toBeGreaterThanOrEqual(seedReceipts.length);
    const pulled = await syncB();
    expect(pulled.applied).toBe(seedReceipts.length);
    expect(log(b)).toBe(log(a));
    expect(everything(b)).toEqual(everything(a));
  });

  it('settles: further syncs push and apply nothing (no ping-pong)', async () => {
    seedA();
    await syncA();
    await syncB();
    await syncA();
    const again = [await syncA(), await syncB(), await syncA()];
    for (const r of again) expect(r).toMatchObject({ pushed: 0, applied: 0 });
  });

  it('an edit on either phone reaches the other; the newer edit wins', async () => {
    const [id] = seedA();
    await syncA();
    await syncB();
    const r = getReceipt(b, id!)!;
    updateReceipt(b, id!, { ...input(r), store: 'EDITED ON B' }, clockB);
    await syncB();
    await syncA();
    expect(getReceipt(a, id!)!.store).toBe('EDITED ON B');

    // A's clock is far behind B's, but A edits *after* seeing B's version: A's edit must win.
    const ra = getReceipt(a, id!)!;
    updateReceipt(a, id!, { ...input(ra), store: 'LATER ON A' }, clockA);
    await syncA();
    await syncB();
    expect(getReceipt(a, id!)!.store).toBe('LATER ON A');
    expect(getReceipt(b, id!)!.store).toBe('LATER ON A');
  });

  it('simultaneous edits (no sync in between): the later clock wins and both phones agree', async () => {
    const [id] = seedA();
    await syncA();
    await syncB();
    const ra = getReceipt(a, id!)!;
    const rb = getReceipt(b, id!)!;
    updateReceipt(a, id!, { ...input(ra), store: 'A' }, clockA);
    updateReceipt(b, id!, { ...input(rb), store: 'B' }, clockB);
    await syncA();
    await syncB();
    await syncA();
    expect(getReceipt(a, id!)!.store).toBe('B');
    expect(getReceipt(b, id!)!.store).toBe('B');
  });

  it('deletes travel', async () => {
    const [id] = seedA();
    await syncA();
    await syncB();
    deleteReceipt(b, id!, clockB);
    await syncB();
    await syncA();
    expect(getReceipt(a, id!)).toBeNull();
    expect(log(a)).toBe(log(b));
  });

  it('syncs the category list and keeps the remote time (no echo back)', async () => {
    addCategory(a, 'Pets');
    await syncA();
    await syncB();
    expect(listCategories(b)).toEqual(listCategories(a));
    expect(getSyncNumber(b, 'categories_updated_at')).toBe(
      getSyncNumber(a, 'categories_updated_at'),
    );
    const again = await syncB();
    expect(again.pushed).toBe(0);
  });

  it('syncs store aliases', async () => {
    saveStoreAlias(a, { raw: 'TESCO EXTRA', canonical: 'TESCO' });
    await syncA();
    await syncB();
    expect(listStoreAliases(b)).toEqual(listStoreAliases(a));
  });

  it('keeps photos on the phone that took them', async () => {
    const [id] = seedA();
    a.update(receipts)
      .set({ imagePaths: '["file:///a/page-1.jpg"]' })
      .where(eq(receipts.id, id!))
      .run();
    await syncA();
    await syncB();
    expect(getReceipt(b, id!)!.imagePaths).toBeNull();
    // B edits; A pulls the edit but keeps its own photo.
    const r = getReceipt(b, id!)!;
    updateReceipt(b, id!, { ...input(r), note: 'from B' }, clockB);
    await syncB();
    await syncA();
    expect(getReceipt(a, id!)!.note).toBe('from B');
    expect(getReceipt(a, id!)!.imagePaths).toBe('["file:///a/page-1.jpg"]');
  });

  it('a failed sync loses nothing: the change is pushed next time', async () => {
    const [id] = seedA();
    await syncA();
    const r = getReceipt(a, id!)!;
    updateReceipt(a, id!, { ...input(r), store: 'OFFLINE EDIT' }, clockA);
    const offline: SendSync = async () => {
      throw new Error('network down');
    };
    await expect(runSync(a, offline, { now: clockA.now })).rejects.toThrow('network down');
    await syncA();
    await syncB();
    expect(getReceipt(b, id!)!.store).toBe('OFFLINE EDIT');
  });

  it('pushes and pulls big change sets in several requests', async () => {
    const base = seedReceipts[0]!;
    for (let i = 0; i < 230; i++) createReceiptWithItems(a, base, clockA);
    const pushed = await syncA();
    expect(pushed.requests).toBeGreaterThan(1);
    const pulled = await syncB();
    expect(pulled.applied).toBe(230);
    expect(pulled.requests).toBeGreaterThan(1);
    expect(everything(b)).toHaveLength(230);
  });

  it('receipts imported from a backup are pushed even though their timestamps are old', async () => {
    // B has old receipts in a backup file; A is a fresh phone that already synced once.
    const backupPhone = await createTestDb();
    const old = testDeps(10);
    for (const r of seedReceipts) createReceiptWithItems(backupPhone, r, old);
    const backup = buildBackup(backupPhone);
    await syncA();
    clockA.now(); // A's push mark is now far newer than the backup's timestamps

    expect(mergeBackup(a, backup).added).toBe(seedReceipts.length);
    await syncA();
    await syncB();
    expect(everything(b)).toHaveLength(seedReceipts.length);

    // Importing the same file again changes nothing locally but still re-sends everything once.
    expect(mergeBackup(a, backup).added).toBe(0);
    const again = await syncA();
    expect(again.requests).toBeGreaterThanOrEqual(1);
  });

  it('a backup imported while a sync is in flight is still pushed (found on the phones)', async () => {
    // Returning from the file picker starts a sync; the import lands while its request is out.
    const backupPhone = await createTestDb();
    const old = testDeps(10);
    for (const r of seedReceipts) createReceiptWithItems(backupPhone, r, old);
    const backup = buildBackup(backupPhone);
    await syncA();

    const importDuringRequest: SendSync = async (req) => {
      mergeBackup(a, backup);
      return send(req);
    };
    await runSync(a, importDuringRequest, { now: clockA.now });
    expect(getSyncNumber(a, 'push_mark')).toBe(0);

    await syncA();
    await syncB();
    expect(everything(b)).toHaveLength(seedReceipts.length);
  });

  it('adds categories that pulled receipts use but the local list lacks', async () => {
    const [id] = seedA();
    const r = getReceipt(a, id!)!;
    // Simulate an item category A has but B's list doesn't (e.g. list doc older than the receipt).
    updateReceipt(
      a,
      id!,
      { ...input(r), items: r.items.map((it) => ({ ...it, category: 'Brand New' })) },
      clockA,
    );
    await syncA();
    await syncB();
    expect(listCategories(b)).toContain('Brand New');
  });
});

describe('main balance entries sync and back up (D105)', () => {
  it('an entry made on one phone reaches the other, and so does its delete', async () => {
    const id = addBalanceEntry(a, { kind: 'set', amount: 78_000, at: 5_000_000 }, clockA);
    addBalanceEntry(a, { kind: 'add', amount: 150_000, note: 'Salary', at: 6_000_000 }, clockA);
    await syncA();
    await syncB();
    expect(listBalanceEntries(b).map((e) => [e.kind, e.amount, e.note])).toEqual([
      ['add', 150_000, 'Salary'],
      ['set', 78_000, null],
    ]);
    deleteBalanceEntry(b, id, clockB);
    await syncB();
    await syncA();
    expect(listBalanceEntries(a).map((e) => e.kind)).toEqual(['add']);
    // Settled: nothing new to apply.
    expect((await syncA()).applied).toBe(0);
  });

  it('a backup carries the entries, deleted ones included', () => {
    addBalanceEntry(a, { kind: 'set', amount: 1_000 }, clockA);
    const gone = addBalanceEntry(a, { kind: 'add', amount: 500 }, clockA);
    deleteBalanceEntry(a, gone, clockA);
    const backup = buildBackup(a);
    expect(backup.balance).toHaveLength(2);
    mergeBackup(b, JSON.parse(JSON.stringify(backup)));
    expect(listBalanceEntries(b).map((e) => e.amount)).toEqual([1_000]);
  });
});
