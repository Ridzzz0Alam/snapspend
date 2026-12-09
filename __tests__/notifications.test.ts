/**
 * In-app notifications (D109): which blocks the notification box shows, in what order, and the
 * "Today at 13:02" labels.
 */
import {
  buildNotifications,
  notShownYet,
  popupAllowedOn,
  rememberShown,
  whenLabel,
} from '@/lib/notifications';
import type { MatchableExpense } from '@/lib/wallet';

const pay = (id: string, date = '2026-12-09', time: string | null = '13:02'): MatchableExpense => ({
  id,
  store: `Store ${id}`,
  date,
  time,
  total: 958,
});

describe('buildNotifications', () => {
  it('is empty when nothing is waiting', () => {
    expect(buildNotifications([], [])).toEqual([]);
  });

  it('lists one block per payment that needs a receipt, in the given order', () => {
    const out = buildNotifications([pay('a'), pay('b'), pay('c')], []);
    expect(out.map((n) => [n.kind, n.key])).toEqual([
      ['needsReceipt', 'needs:a'],
      ['needsReceipt', 'needs:b'],
      ['needsReceipt', 'needs:c'],
    ]);
  });

  it('lists possible duplicates first and does not list their payment twice', () => {
    const a = pay('a');
    const b = pay('b');
    const saved = pay('r1');
    const out = buildNotifications([a, b], [{ wallet: b, receipts: [saved] }]);
    expect(out).toEqual([
      { kind: 'duplicate', key: 'duplicate:b', wallet: b, receipts: [saved] },
      { kind: 'needsReceipt', key: 'needs:a', wallet: a },
    ]);
  });
});

describe('whenLabel', () => {
  const today = '2026-12-09';
  it('says Today and Yesterday', () => {
    expect(whenLabel('2026-12-09', '13:02', today)).toBe('Today at 13:02');
    expect(whenLabel('2026-12-08', '09:15', today)).toBe('Yesterday at 09:15');
  });
  it('gives the date otherwise, and leaves out a missing time', () => {
    expect(whenLabel('2026-12-07', '09:15', today)).toBe('07/12/2026 at 09:15');
    expect(whenLabel('2026-12-09', null, today)).toBe('Today');
  });
  it('handles yesterday across a month and a year', () => {
    expect(whenLabel('2026-11-30', null, '2026-12-01')).toBe('Yesterday');
    expect(whenLabel('2025-12-31', null, '2026-01-01')).toBe('Yesterday');
  });
});

describe('notShownYet (D111)', () => {
  it('keeps only the ones not popped up yet, in order', () => {
    const list = [{ key: 'a' }, { key: 'b' }, { key: 'c' }];
    expect(notShownYet(list, new Set(['b']))).toEqual([{ key: 'a' }, { key: 'c' }]);
    expect(notShownYet(list, new Set(['a', 'b', 'c']))).toEqual([]);
  });
});

describe('popupAllowedOn (D111)', () => {
  it('allows the main tabs', () => {
    for (const p of ['/', '/log', '/items', '/insights', '/settings']) {
      expect(popupAllowedOn(p)).toBe(true);
    }
  });
  it('never covers a review, a form, a detail or the box itself', () => {
    for (const p of ['/review/abc', '/expense/new', '/receipt/x1', '/notifications', '/balance']) {
      expect(popupAllowedOn(p)).toBe(false);
    }
  });
});

describe('rememberShown (D111)', () => {
  it('adds new keys at the end without duplicates', () => {
    expect(rememberShown(['a', 'b'], ['b', 'c'])).toEqual(['a', 'b', 'c']);
  });
  it('drops the oldest beyond the limit', () => {
    expect(rememberShown(['a', 'b', 'c'], ['d'], 3)).toEqual(['b', 'c', 'd']);
  });
});
