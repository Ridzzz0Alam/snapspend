import { describe, expect, it } from 'vitest';

import { handleSync, MemoryStore } from '../src/sync';
import {
  MAX_PULL,
  shouldReplace,
  type ReceiptDoc,
  type SyncDoc,
} from '../src/shared/syncProtocol';

function receipt(id: string, updatedAt: number, extra: Partial<ReceiptDoc> = {}): SyncDoc {
  const body: ReceiptDoc = {
    id,
    kind: 'manual',
    store: 'SPAR',
    date: '2026-11-28',
    time: null,
    printedTotal: 1000,
    computedTotal: 1000,
    cardLast4: null,
    paymentMethod: null,
    imagePaths: null,
    rawGeminiJson: null,
    note: null,
    category: 'Other',
    createdAt: 1,
    updatedAt,
    deletedAt: null,
    items: [],
    adjustments: [],
    ...extra,
  };
  return { kind: 'receipt', id, updatedAt, body };
}

async function sync(store: MemoryStore, cursor: number, docs: SyncDoc[]) {
  const out = await handleSync(store, { cursor, docs });
  if (!out.ok) throw new Error(out.error);
  return out.response;
}

describe('shouldReplace', () => {
  it('replaces only when missing or strictly newer', () => {
    expect(shouldReplace(undefined, 5)).toBe(true);
    expect(shouldReplace(4, 5)).toBe(true);
    expect(shouldReplace(5, 5)).toBe(false);
    expect(shouldReplace(6, 5)).toBe(false);
  });
});

describe('handleSync', () => {
  it('phone A pushes, phone B pulls it', async () => {
    const store = new MemoryStore();
    const a = await sync(store, 0, [receipt('r1', 10)]);
    expect(a).toMatchObject({ accepted: 1, stale: 0, more: false });
    const b = await sync(store, 0, []);
    expect(b.docs.map((d) => d.id)).toEqual(['r1']);
    expect(b.cursor).toBe(a.cursor);
    // Nothing new after the cursor.
    expect((await sync(store, b.cursor, [])).docs).toEqual([]);
  });

  it('last write wins by updatedAt; older and equal pushes are stale', async () => {
    const store = new MemoryStore();
    await sync(store, 0, [receipt('r1', 10, { store: 'old' })]);
    const newer = await sync(store, 0, [receipt('r1', 20, { store: 'new' })]);
    expect(newer).toMatchObject({ accepted: 1, stale: 0 });
    const older = await sync(store, 0, [receipt('r1', 15, { store: 'older' })]);
    expect(older).toMatchObject({ accepted: 0, stale: 1 });
    const same = await sync(store, 0, [receipt('r1', 20, { store: 'tie' })]);
    expect(same).toMatchObject({ accepted: 0, stale: 1 });
    const all = await sync(store, 0, []);
    expect(all.docs).toHaveLength(1);
    expect(all.docs[0]!.kind === 'receipt' && all.docs[0]!.body.store).toBe('new');
  });

  it('deletes travel as a newer document with deletedAt', async () => {
    const store = new MemoryStore();
    const first = await sync(store, 0, [receipt('r1', 10)]);
    await sync(store, first.cursor, [receipt('r1', 30, { deletedAt: 30 })]);
    const other = await sync(store, first.cursor, []);
    expect(other.docs).toHaveLength(1);
    expect(other.docs[0]!.kind === 'receipt' && other.docs[0]!.body.deletedAt).toBe(30);
  });

  it('an updated document moves past the cursor again', async () => {
    const store = new MemoryStore();
    await sync(store, 0, [receipt('r1', 10), receipt('r2', 10)]);
    const seen = await sync(store, 0, []);
    await sync(store, 0, [receipt('r1', 11)]);
    const next = await sync(store, seen.cursor, []);
    expect(next.docs.map((d) => d.id)).toEqual(['r1']);
  });

  it('syncs the category and alias lists as whole documents', async () => {
    const store = new MemoryStore();
    await sync(store, 0, [
      { kind: 'categories', id: 'all', updatedAt: 5, body: ['Groceries', 'Other'] },
      { kind: 'aliases', id: 'all', updatedAt: 5, body: [{ raw: 'SPAR MO', canonical: 'SPAR' }] },
    ]);
    await sync(store, 0, [
      { kind: 'categories', id: 'all', updatedAt: 9, body: ['Food', 'Other'] },
    ]);
    const all = await sync(store, 0, []);
    const cats = all.docs.find((d) => d.kind === 'categories');
    expect(cats?.body).toEqual(['Food', 'Other']);
    expect(all.docs).toHaveLength(2);
  });

  it('keeps the newest when one request has the same document twice', async () => {
    const store = new MemoryStore();
    const out = await sync(store, 0, [
      receipt('r1', 20, { store: 'B' }),
      receipt('r1', 10, { store: 'A' }),
    ]);
    expect(out).toMatchObject({ accepted: 1, stale: 1 });
    expect(out.docs[0]!.kind === 'receipt' && out.docs[0]!.body.store).toBe('B');
  });

  it('pages large pulls with more=true', async () => {
    const store = new MemoryStore();
    const docs = Array.from({ length: MAX_PULL + 5 }, (_, i) => receipt(`r${i}`, 1));
    await sync(store, 0, docs.slice(0, 200));
    await sync(store, 0, docs.slice(200));
    const page1 = await sync(store, 0, []);
    expect(page1.docs).toHaveLength(MAX_PULL);
    expect(page1.more).toBe(true);
    const page2 = await sync(store, page1.cursor, []);
    expect(page2.docs).toHaveLength(5);
    expect(page2.more).toBe(false);
  });

  it('rejects bad requests without touching the store', async () => {
    const store = new MemoryStore();
    const bad = [
      null,
      { cursor: -1, docs: [] },
      { cursor: 0, docs: [{ kind: 'nope', id: 'x', updatedAt: 1, body: {} }] },
      { cursor: 0, docs: [{ ...receipt('r1', 10), id: 'other' }] },
      { cursor: 0, docs: [{ kind: 'categories', id: 'x', updatedAt: 1, body: [] }] },
      {
        cursor: 0,
        docs: [
          {
            ...receipt('r1', 10),
            body: { ...(receipt('r1', 10).body as object), printedTotal: 1.5 },
          },
        ],
      },
    ];
    for (const body of bad) {
      const out = await handleSync(store, body);
      expect(out.ok).toBe(false);
    }
    expect((await sync(store, 0, [])).docs).toEqual([]);
  });
});
