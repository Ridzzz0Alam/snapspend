/**
 * @jest-environment node
 *
 * Receipt photo sync (D93): pure planning, the Worker's photo handler, the database side, the
 * 0005 migration's backfill, and two phones moving photos through the in-memory bucket.
 */
import * as fs from 'fs';
import * as path from 'path';
import initSqlJs from 'sql.js';

import { handlePhoto, MemoryBucket, objectKey, photoPath } from '../server/src/photos';
import { handleSync, MemoryStore } from '../server/src/sync';
import { mergeBackup } from '@/db/backup';
import { runPhotoSync, type PhotoFiles, type PhotoTransport } from '@/db/photoSyncRun';
import {
  createReceiptWithItems,
  getReceipt,
  updateReceipt,
  type ReceiptInput,
} from '@/db/repository';
import { runSync, type SendSync } from '@/db/sync';
import type { AppDatabase } from '@/db/types';
import {
  addImagePath,
  looksLikeJpeg,
  MAX_PHOTO_BYTES,
  mergePhotosColumns,
  parsePhotoKey,
  photoNamesFromPaths,
  planDownloads,
  planUploads,
  sortPhotoNames,
  type PhotoRow,
} from '@/lib/photoSync';
import type { SyncResponse } from '@/lib/syncProtocol';

import { createTestDb, testDeps } from './helpers/testDb';

const JPEG = (n: number) => new Uint8Array([0xff, 0xd8, 0xff, 0xe0, n, n, n]);

describe('photo keys and names', () => {
  it('accepts <receiptId>/page-N.jpg only', () => {
    expect(parsePhotoKey('abc-123/page-1.jpg')).toEqual({
      receiptId: 'abc-123',
      name: 'page-1.jpg',
    });
    for (const bad of [
      '../page-1.jpg',
      '../../etc/passwd',
      'a/b/page-1.jpg',
      'abc/page-1.png',
      'abc/page-.jpg',
      'abc/',
      '/page-1.jpg',
      'a b/page-1.jpg',
      'abc/page-1.jpg/x',
    ]) {
      expect(parsePhotoKey(bad)).toBeNull();
    }
  });

  it('orders pages by number and drops anything else', () => {
    expect(sortPhotoNames(['page-10.jpg', 'page-2.jpg', 'x.png', 'page-2.jpg'])).toEqual([
      'page-2.jpg',
      'page-10.jpg',
    ]);
    expect(
      photoNamesFromPaths(['file:///d/receipts/r1/page-2.jpg', 'file:///d/receipts/r1/page-1.jpg']),
    ).toEqual(['page-1.jpg', 'page-2.jpg']);
  });

  it('merges photo name lists without losing any', () => {
    expect(mergePhotosColumns('["page-1.jpg"]', '["page-2.jpg","page-1.jpg"]')).toBe(
      '["page-1.jpg","page-2.jpg"]',
    );
    expect(mergePhotosColumns(null, undefined)).toBeNull();
    expect(mergePhotosColumns('not json', '["page-1.jpg"]')).toBe('["page-1.jpg"]');
  });

  it('adds a downloaded file in page order', () => {
    const json = addImagePath('["file:///b/r/page-2.jpg"]', 'file:///b/r/page-1.jpg');
    expect(JSON.parse(json)).toEqual(['file:///b/r/page-1.jpg', 'file:///b/r/page-2.jpg']);
    expect(JSON.parse(addImagePath(null, 'file:///b/r/page-1.jpg'))).toEqual([
      'file:///b/r/page-1.jpg',
    ]);
  });

  it('recognises JPEG bytes', () => {
    expect(looksLikeJpeg(JPEG(1))).toBe(true);
    expect(looksLikeJpeg(new Uint8Array([0x89, 0x50, 0x4e, 0x47]))).toBe(false);
    expect(looksLikeJpeg(new Uint8Array([]))).toBe(false);
  });
});

describe('planning', () => {
  const row = (p: Partial<PhotoRow>): PhotoRow => ({
    id: 'r1',
    date: '2026-11-29',
    imagePaths: null,
    photos: null,
    deletedAt: null,
    ...p,
  });

  it('uploads local files the server may not have', () => {
    const rows = [
      row({
        imagePaths: '["file:///a/receipts/r1/page-1.jpg","file:///a/receipts/r1/page-2.jpg"]',
      }),
      row({ id: 'gone', imagePaths: '["file:///a/receipts/gone/page-1.jpg"]', deletedAt: 5 }),
      row({ id: 'r3', imagePaths: '["file:///tmp/whatever.png"]' }),
    ];
    expect(planUploads(rows, new Set(['r1/page-1.jpg']))).toEqual([
      { key: 'r1/page-2.jpg', uri: 'file:///a/receipts/r1/page-2.jpg' },
    ]);
  });

  it('downloads listed photos that are missing here, newer than the retention cutoff', () => {
    const rows = [
      row({
        photos: '["page-1.jpg","page-2.jpg"]',
        imagePaths: '["file:///b/receipts/r1/page-1.jpg"]',
      }),
      row({ id: 'old', date: '2024-01-01', photos: '["page-1.jpg"]' }),
      row({ id: 'del', photos: '["page-1.jpg"]', deletedAt: 9 }),
    ];
    expect(planDownloads(rows, '2025-11-29')).toEqual([
      { key: 'r1/page-2.jpg', receiptId: 'r1', name: 'page-2.jpg' },
    ]);
    expect(planDownloads(rows, null).map((d) => d.key)).toEqual([
      'r1/page-2.jpg',
      'old/page-1.jpg',
    ]);
  });
});

describe('Worker photo handler', () => {
  let bucket: MemoryBucket;
  beforeEach(() => {
    bucket = new MemoryBucket();
  });

  it('stores a JPEG and serves it back', async () => {
    expect(await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', JPEG(7))).toEqual({
      status: 200,
      json: { stored: true },
    });
    expect([...bucket.objects.keys()]).toEqual([objectKey('r1/page-1.jpg')]);
    const got = await handlePhoto(bucket, 'GET', 'r1/page-1.jpg', null);
    expect(got).toEqual({ status: 200, jpeg: JPEG(7) });
  });

  it('404s a photo that was never uploaded', async () => {
    expect((await handlePhoto(bucket, 'GET', 'r1/page-1.jpg', null)).status).toBe(404);
  });

  it('refuses bad keys, non-JPEGs, empty and oversized bodies, other methods', async () => {
    expect((await handlePhoto(bucket, 'PUT', '../x/page-1.jpg', JPEG(1))).status).toBe(400);
    expect((await handlePhoto(bucket, 'GET', 'r1/secret.txt', null)).status).toBe(400);
    expect(
      (await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', new Uint8Array([1, 2, 3, 4]))).status,
    ).toBe(400);
    expect((await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', new Uint8Array(0))).status).toBe(400);
    const big = new Uint8Array(MAX_PHOTO_BYTES + 1);
    big.set([0xff, 0xd8, 0xff]);
    expect((await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', big)).status).toBe(413);
    expect((await handlePhoto(bucket, 'DELETE', 'r1/page-1.jpg', null)).status).toBe(405);
    expect(bucket.objects.size).toBe(0);
  });

  it('extracts the key from the path, and treats a malformed escape as a bad key', async () => {
    expect(photoPath('/v1/photos/r1/page-1.jpg')).toBe('r1/page-1.jpg');
    expect(photoPath('/v1/photos/r1%2F..%2Fpage-1.jpg')).toBe('r1/../page-1.jpg');
    expect(photoPath('/v1/sync')).toBeNull();
    expect(photoPath('/v1/photos/%E0%A4%A')).toBe('');
    expect((await handlePhoto(bucket, 'GET', '', null)).status).toBe(400);
  });
});

/** A phone's photo folder, in memory. */
class FakeFiles implements PhotoFiles {
  readonly files = new Map<string, Uint8Array>();
  constructor(private root: string) {}

  uriFor(receiptId: string, name: string) {
    return `file:///${this.root}/receipts/${receiptId}/${name}`;
  }

  async read(uri: string) {
    return this.files.get(uri) ?? null;
  }

  async save(receiptId: string, name: string, bytes: Uint8Array) {
    const uri = this.uriFor(receiptId, name);
    this.files.set(uri, bytes);
    return uri;
  }
}

const receiptInput = (imagePaths: string[] | null): ReceiptInput => ({
  kind: 'scanned',
  store: 'Tesco',
  date: '2026-11-29',
  time: '12:00',
  printedTotal: 500,
  cardLast4: null,
  paymentMethod: 'card',
  imagePaths,
  rawGeminiJson: null,
  note: null,
  items: [
    {
      nameEn: 'Bread',
      nameOriginal: 'KENYER',
      quantity: 1,
      unit: 'pcs',
      unitPrice: 500,
      lineTotal: 500,
      category: 'Bakery',
    },
  ],
  adjustments: [],
});

describe('repository keeps photo names', () => {
  let db: AppDatabase;
  beforeEach(async () => {
    db = await createTestDb();
  });

  it('records names on save and never drops them on edit', () => {
    const deps = testDeps();
    const id = createReceiptWithItems(
      db,
      receiptInput(['file:///a/receipts/x/page-1.jpg', 'file:///a/receipts/x/page-2.jpg']),
      deps,
    );
    expect(getReceipt(db, id)?.photos).toBe('["page-1.jpg","page-2.jpg"]');
    // Photo retention cleared the files on this phone; an edit afterwards keeps the names.
    expect(updateReceipt(db, id, receiptInput(null), deps)).toBe(true);
    expect(getReceipt(db, id)?.photos).toBe('["page-1.jpg","page-2.jpg"]');
  });

  it('keeps local names when a backup without `photos` is imported', () => {
    const deps = testDeps();
    const id = createReceiptWithItems(db, receiptInput(['file:///a/receipts/x/page-1.jpg']), deps);
    const stored = getReceipt(db, id)!;
    mergeBackup(db, {
      format: 'snapspend-backup',
      version: 1,
      exportedAt: 1,
      storeAliases: [],
      receipts: [
        {
          ...stored,
          photos: undefined,
          store: 'Tesco Express',
          updatedAt: stored.updatedAt + 10,
          items: [],
          adjustments: [],
        },
      ],
    });
    const after = getReceipt(db, id)!;
    expect(after.store).toBe('Tesco Express');
    expect(after.photos).toBe('["page-1.jpg"]');
  });
});

describe('migration 0005 backfill', () => {
  it('names existing photos, marks those receipts changed and re-sends everything', async () => {
    const SQL = await initSqlJs();
    const sqlite = new SQL.Database();
    const dir = path.join(__dirname, '..', 'src', 'db', 'migrations');
    const run = (file: string) => {
      for (const stmt of fs
        .readFileSync(path.join(dir, file), 'utf8')
        .split('--> statement-breakpoint')) {
        if (stmt.trim()) sqlite.run(stmt);
      }
    };
    for (const f of [
      '0000_init.sql',
      '0001_soft_delete.sql',
      '0002_receipt_category.sql',
      '0003_categories.sql',
      '0004_sync_state.sql',
    ]) {
      run(f);
    }
    const insert = (id: string, imagePaths: string | null, deletedAt: number | null = null) =>
      sqlite.run(
        `insert into receipts (id, kind, store, date, printed_total, computed_total, image_paths,
           created_at, updated_at, deleted_at)
         values (?, 'scanned', 'S', '2026-11-29', 1, 1, ?, 1, 100, ?)`,
        [id, imagePaths, deletedAt],
      );
    insert(
      'two',
      JSON.stringify([
        'file:///data/user/0/com.snapspend.app/files/receipts/two/page-1.jpg',
        'file:///data/user/0/com.snapspend.app/files/receipts/two/page-2.jpg',
      ]),
    );
    insert('none', null);
    insert('odd', JSON.stringify(['file:///tmp/scan.png']));
    insert('deleted', JSON.stringify(['file:///x/receipts/deleted/page-1.jpg']), 50);
    sqlite.run(`insert into sync_state (key, value) values ('push_mark', '999')`);

    run('0005_photo_sync.sql');

    const rows = sqlite.exec('select id, photos, updated_at from receipts order by id')[0]!.values;
    expect(rows).toEqual([
      ['deleted', null, 100],
      ['none', null, 100],
      ['odd', null, 100],
      ['two', '["page-1.jpg","page-2.jpg"]', 101],
    ]);
    expect(sqlite.exec(`select value from sync_state where key = 'push_mark'`)[0]!.values).toEqual([
      ['0'],
    ]);
  });
});

describe('two phones moving photos', () => {
  let server: MemoryStore;
  let bucket: MemoryBucket;
  let a: AppDatabase;
  let b: AppDatabase;
  let filesA: FakeFiles;
  let filesB: FakeFiles;
  let clockA: ReturnType<typeof testDeps>;
  let clockB: ReturnType<typeof testDeps>;

  const send: SendSync = async (req) => {
    const out = await handleSync(server, JSON.parse(JSON.stringify(req)));
    if (!out.ok) throw new Error(out.error);
    return JSON.parse(JSON.stringify(out.response)) as SyncResponse;
  };
  const transport = (): PhotoTransport => ({
    put: async (key, jpeg) => {
      const out = await handlePhoto(bucket, 'PUT', key, jpeg);
      if (out.status !== 200) throw new Error(`put ${out.status}`);
    },
    get: async (key) => {
      const out = await handlePhoto(bucket, 'GET', key, null);
      return 'jpeg' in out ? out.jpeg : null;
    },
  });

  beforeEach(async () => {
    server = new MemoryStore();
    bucket = new MemoryBucket();
    a = await createTestDb();
    b = await createTestDb();
    filesA = new FakeFiles('a');
    filesB = new FakeFiles('b');
    clockA = testDeps(1_000_000);
    clockB = testDeps(2_000_000);
  });

  /** A saves a two-page receipt (files written like `saveReceiptImages`). */
  function scanOnA(): string {
    const id = 'rec-1';
    const uris = [1, 2].map((n) => {
      const uri = filesA.uriFor(id, `page-${n}.jpg`);
      filesA.files.set(uri, JPEG(n));
      return uri;
    });
    createReceiptWithItems(a, receiptInput(uris), { ...clockA, receiptId: id });
    return id;
  }

  it('A uploads, B downloads, nothing is sent back or uploaded twice', async () => {
    const id = scanOnA();
    expect(await runPhotoSync(a, transport(), filesA)).toMatchObject({
      uploaded: 2,
      downloaded: 0,
    });
    await runSync(a, send, { now: clockA.now });
    await runSync(b, send, { now: clockB.now });

    const before = getReceipt(b, id)!;
    expect(before.photos).toBe('["page-1.jpg","page-2.jpg"]');
    expect(before.imagePaths).toBeNull();

    expect(await runPhotoSync(b, transport(), filesB)).toMatchObject({
      uploaded: 0,
      downloaded: 2,
    });
    const after = getReceipt(b, id)!;
    expect(JSON.parse(after.imagePaths!)).toEqual([
      'file:///b/receipts/rec-1/page-1.jpg',
      'file:///b/receipts/rec-1/page-2.jpg',
    ]);
    expect(filesB.files.get('file:///b/receipts/rec-1/page-2.jpg')).toEqual(JPEG(2));
    // Attaching a download isn't an edit.
    expect(after.updatedAt).toBe(before.updatedAt);

    // Second passes do nothing; B doesn't re-upload what it downloaded.
    expect(await runPhotoSync(a, transport(), filesA)).toMatchObject({
      uploaded: 0,
      downloaded: 0,
    });
    expect(await runPhotoSync(b, transport(), filesB)).toMatchObject({
      uploaded: 0,
      downloaded: 0,
    });
    // And B's next data sync doesn't push the receipt back as changed.
    const res = await runSync(b, send, { now: clockB.now });
    expect(res.applied).toBe(0);
    expect(getReceipt(a, id)!.updatedAt).toBe(before.updatedAt);
  });

  it('reports photos the server does not have yet, and fetches them once uploaded', async () => {
    const id = scanOnA();
    await runSync(a, send, { now: clockA.now }); // data first, photos not uploaded yet
    await runSync(b, send, { now: clockB.now });
    const early = await runPhotoSync(b, transport(), filesB);
    expect(early.notOnServer).toEqual([`${id}/page-1.jpg`, `${id}/page-2.jpg`]);
    expect(getReceipt(b, id)!.imagePaths).toBeNull();

    await runPhotoSync(a, transport(), filesA);
    // Recently missing keys are skipped until the caller lets them through again.
    expect(
      await runPhotoSync(b, transport(), filesB, { skip: new Set(early.notOnServer) }),
    ).toMatchObject({ downloaded: 0 });
    expect(await runPhotoSync(b, transport(), filesB)).toMatchObject({ downloaded: 2 });
  });

  it('skips photos older than the retention cutoff and respects the per-run limit', async () => {
    const id = scanOnA();
    const limited = await runPhotoSync(a, transport(), filesA, { maxTransfers: 1 });
    expect(limited).toMatchObject({ uploaded: 1, more: true });
    expect(await runPhotoSync(a, transport(), filesA)).toMatchObject({ uploaded: 1, more: false });
    await runSync(a, send, { now: clockA.now });
    await runSync(b, send, { now: clockB.now });
    expect(await runPhotoSync(b, transport(), filesB, { cutoff: '2026-12-01' })).toMatchObject({
      downloaded: 0,
    });
    expect(getReceipt(b, id)!.imagePaths).toBeNull();
  });

  it('does not upload a file that is gone', async () => {
    const id = scanOnA();
    filesA.files.delete(filesA.uriFor(id, 'page-2.jpg'));
    expect(await runPhotoSync(a, transport(), filesA)).toMatchObject({ uploaded: 1 });
    expect([...bucket.objects.keys()]).toEqual([`receipts/${id}/page-1.jpg`]);
  });
});
