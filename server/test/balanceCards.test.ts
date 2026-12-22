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
  const card = { card: 'wise', currency: 'EUR', cardNumbers: '1234,5678' };
  expect(syncDocSchema.parse(doc(card)).body).toEqual({ ...body, ...card });
});

it('accepts an entry without a card and rejects an unknown one', () => {
  expect(syncDocSchema.parse(doc({})).body).toEqual(body);
  expect(syncDocSchema.safeParse(doc({ card: 'other' })).success).toBe(false);
});

it('accepts a change of the default card (D132)', () => {
  const change = { kind: 'default', card: 'wise', amount: 0 };
  expect(syncDocSchema.parse(doc(change)).body).toEqual({ ...body, ...change });
});
