import {
  computeBalance,
  expenseAfter,
  latestSet,
  localMoment,
  parseForints,
  type BalanceEntry,
  type BalanceExpense,
} from '@/lib/balance';

const at = (d: number, h: number, m = 0) => new Date(2026, 11, d, h, m).getTime(); // December 2026

const set = (
  id: string,
  amount: number,
  when: number,
  deletedAt: number | null = null,
): BalanceEntry => ({
  id,
  kind: 'set',
  amount,
  note: null,
  at: when,
  deletedAt,
});
const add = (
  id: string,
  amount: number,
  when: number,
  note: string | null = null,
): BalanceEntry => ({
  id,
  kind: 'add',
  amount,
  note,
  at: when,
  deletedAt: null,
});
const exp = (
  date: string,
  total: number,
  time: string | null = null,
  createdAt = 0,
): BalanceExpense => ({
  date,
  time,
  createdAt,
  total,
});

describe('main balance (D105)', () => {
  it('is null until the balance is set', () => {
    expect(computeBalance([], [exp('2026-12-01', 500)])).toBeNull();
    expect(computeBalance([add('a', 1000, at(1, 9))], [])).toBeNull();
  });

  it('set amount plus money added since, minus expenses since', () => {
    const r = computeBalance(
      [set('s', 78_000, at(1, 12)), add('a', 150_000, at(2, 9), 'Salary')],
      [exp('2026-12-02', 1_158, '10:01'), exp('2026-12-03', 3_000)],
    )!;
    expect(r).toMatchObject({
      balance: 78_000 + 150_000 - 1_158 - 3_000,
      added: 150_000,
      spent: 4_158,
    });
    expect(r.since.id).toBe('s');
  });

  it('ignores expenses and money from before the balance was set', () => {
    const r = computeBalance(
      [add('old', 5_000, at(1, 8)), set('s', 78_000, at(1, 12))],
      [exp('2026-11-30', 6_935), exp('2026-12-01', 958, '09:30')],
    )!;
    expect(r.balance).toBe(78_000);
  });

  it('same day: by time when there is one, else by when it was saved', () => {
    const noon = at(1, 12);
    expect(expenseAfter(exp('2026-12-01', 1, '11:59'), noon)).toBe(false);
    expect(expenseAfter(exp('2026-12-01', 1, '12:01'), noon)).toBe(true);
    expect(expenseAfter(exp('2026-12-01', 1, null, noon - 1), noon)).toBe(false);
    expect(expenseAfter(exp('2026-12-01', 1, null, noon + 1), noon)).toBe(true);
    expect(expenseAfter(exp('2026-12-02', 1, '00:01'), noon)).toBe(true);
    expect(expenseAfter(exp('2026-11-30', 1, '23:59', noon + 1), noon)).toBe(false);
  });

  it('the latest live set wins; a deleted one is skipped', () => {
    const entries = [set('a', 1, at(1, 9)), set('b', 2, at(3, 9)), set('c', 3, at(5, 9), at(6, 9))];
    expect(latestSet(entries)?.id).toBe('b');
  });

  it('local moments and typed amounts', () => {
    expect(localMoment('2026-12-01', '23:30')).toBe(at(1, 23, 30));
    expect(parseForints('78000')).toBe(78_000);
    expect(parseForints('78 000')).toBe(78_000);
    expect(parseForints('78,000')).toBe(78_000);
    expect(parseForints('1.250.000 Ft')).toBe(1_250_000);
    expect(parseForints('-2,500')).toBe(-2_500);
    expect(parseForints('12.5')).toBeNull();
    expect(parseForints('abc')).toBeNull();
    expect(parseForints('')).toBeNull();
  });
});
