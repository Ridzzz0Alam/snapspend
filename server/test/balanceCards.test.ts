import { expect, it } from 'vitest';

import { syncDocSchema } from '../src/shared/syncProtocol';

const body = {
  id: 'a',
  kind: 'set',
  amount: 20000,
  note: null,
  at: 1,
  createdAt: 1,
  updatedAt: 1,
  deletedAt: null,
};
const doc = (extra: object) => ({ kind: 'balance', id: 'a', updatedAt: 1, body: { ...body, ...extra } });

it('keeps the card fields of a balance entry (D130)', () => {
  const card = { card: 'wise', currency: 'EUR' };
  expect(syncDocSchema.parse(doc(card)).body).toEqual({ ...body, ...card });
});

it('accepts an entry without a card and one for a card the owner added (D134)', () => {
  expect(syncDocSchema.parse(doc({})).body).toEqual(body);
  expect(syncDocSchema.safeParse(doc({ card: '7f3c' })).success).toBe(true);
  expect(syncDocSchema.safeParse(doc({ card: '' })).success).toBe(false);
});

it('accepts a change of the default card (D132)', () => {
  const change = { kind: 'default', card: 'wise', amount: 0 };
  expect(syncDocSchema.parse(doc(change)).body).toEqual({ ...body, ...change });
});

it('keeps a card and rejects a broken one (D134)', () => {
  const card = {
    id: '7f3c',
    name: 'OTP',
    color: '#15803D',
    numbers: '1234,5678',
    createdAt: 1,
    updatedAt: 1,
    removedAt: null,
  };
  const parse = (extra: object) =>
    syncDocSchema.safeParse({ kind: 'card', id: '7f3c', updatedAt: 1, body: { ...card, ...extra } });
  expect(parse({}).data?.body).toEqual(card);
  expect(parse({ name: null, color: null, numbers: null, removedAt: 5 }).success).toBe(true);
  expect(parse({ numbers: '' }).success).toBe(true);
  expect(parse({ color: 'green' }).success).toBe(false);
  expect(parse({ numbers: '12' }).success).toBe(false);
  expect(parse({ name: '' }).success).toBe(false);
  const look = { color2: '#6D28D9', ink: 'dark' };
  expect(parse(look).data?.body).toEqual({ ...card, ...look });
  expect(parse({ color2: 'red' }).success).toBe(false);
  expect(parse({ ink: 'red' }).success).toBe(false);
});
