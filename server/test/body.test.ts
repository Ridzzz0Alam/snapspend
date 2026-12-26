import { describe, expect, it } from 'vitest';

import { readCapped } from '../src/body';
import worker, { type Env } from '../src/index';
import { MAX_ITEMS, MAX_RAW_JSON, receiptDocSchema } from '../src/shared/syncProtocol';

/** A chunked body: no Content-Length, and it counts how much was really read. */
function chunked(chunks: number, chunkSize: number, headers: Record<string, string> = {}) {
  const read = { chunks: 0 };
  const body = new ReadableStream<Uint8Array>(
    {
      pull(controller) {
        if (read.chunks === chunks) return controller.close();
        read.chunks += 1;
        controller.enqueue(new Uint8Array(chunkSize).fill(0x20));
      },
    },
    { highWaterMark: 0 },
  );
  const init = { method: 'POST', body, headers, duplex: 'half' };
  return { request: new Request('https://x.test/v1/login', init as RequestInit), read };
}

describe('readCapped', () => {
  it('reads a body up to the limit', async () => {
    const bytes = await readCapped(chunked(4, 25).request, 100);
    expect(bytes).toHaveLength(100);
  });

  it('stops a body without Content-Length at the limit', async () => {
    const { request, read } = chunked(1000, 25);
    expect(await readCapped(request, 100)).toBe('too_large');
    expect(read.chunks).toBeLessThan(10);
  });

  it('does not trust a Content-Length that is not a number', async () => {
    const { request } = chunked(1000, 25, { 'content-length': 'abc' });
    expect(await readCapped(request, 100)).toBe('too_large');
  });

  it('returns nothing for a request without a body', async () => {
    expect(await readCapped(new Request('https://x.test', { method: 'POST' }), 100)).toHaveLength(0);
  });
});

it('answers 413 to a huge sign-in request, which needs no token', async () => {
  const env = { DATABASE_URL: 'postgresql://u:p@db.test/x', GOOGLE_CLIENT_ID: 'c' } as Env;
  const { request, read } = chunked(1000, 100_000);
  const res = await worker.fetch(request, env);
  expect(res.status).toBe(413);
  expect(read.chunks).toBeLessThan(30);
});

it('limits the lists and the raw answer of a receipt', () => {
  const item = {
    id: 'i',
    position: 0,
    nameEn: 'Milk',
    nameOriginal: null,
    sizeLabel: null,
    quantity: 1,
    unit: 'pcs',
    unitPrice: null,
    lineTotal: 1,
    category: 'Other',
    normalizedKey: 'milk',
  };
  const body = {
    id: 'r',
    kind: 'scanned',
    store: 'SPAR',
    date: '2026-12-26',
    time: null,
    printedTotal: 1,
    computedTotal: 1,
    cardLast4: null,
    paymentMethod: null,
    imagePaths: null,
    rawGeminiJson: 'x'.repeat(MAX_RAW_JSON),
    note: null,
    category: null,
    createdAt: 1,
    updatedAt: 1,
    deletedAt: null,
    items: Array.from({ length: MAX_ITEMS }, () => item),
    adjustments: [],
  };
  const ok = (extra: object) => receiptDocSchema.safeParse({ ...body, ...extra }).success;
  expect(ok({})).toBe(true);
  expect(ok({ rawGeminiJson: 'x'.repeat(MAX_RAW_JSON + 1) })).toBe(false);
  expect(ok({ items: [...body.items, item] })).toBe(false);
});
