import { dailyTotals, daysInMonth, monthStats, paceLabel } from '@/lib/monthView';
import type { ReceiptData } from '@/lib/types';

const r = (date: string, printedTotal: number): ReceiptData => ({
  kind: 'manual',
  store: 'X',
  date,
  printedTotal,
  items: [],
  adjustments: [],
});

const receipts = [
  r('2026-10-01', 7238),
  r('2026-10-02', 1227),
  r('2026-10-20', 5000),
  r('2026-11-01', 1000),
  r('2026-11-01', 500),
  r('2026-11-28', 3046),
];

describe('daysInMonth', () => {
  it('handles month lengths and leap years', () => {
    expect(daysInMonth('2026-11')).toBe(30);
    expect(daysInMonth('2026-12')).toBe(31);
    expect(daysInMonth('2026-02')).toBe(28);
    expect(daysInMonth('2028-02')).toBe(29);
  });
});

describe('dailyTotals', () => {
  it('sums per day of the month only', () => {
    const days = dailyTotals(receipts, '2026-11');
    expect(days).toHaveLength(30);
    expect(days[0]).toBe(1500);
    expect(days[27]).toBe(3046);
    expect(days.reduce((s, d) => s + d, 0)).toBe(4546);
  });
});

describe('monthStats', () => {
  it('current month: averages over the days so far and compares with last month at the same point', () => {
    const s = monthStats(receipts, '2026-11', '2026-11-29');
    expect(s.total).toBe(4546);
    expect(s.elapsedDays).toBe(29);
    expect(s.dailyAverage).toBe(Math.round(4546 / 29));
    expect(s.biggest).toEqual({ date: '2026-11-28', total: 3046 });
    expect(s.activeDays).toBe(2);
    // October up to the 29th: 7238 + 1227 + 5000
    expect(s.previousSamePoint).toBe(13465);
  });

  it('past month uses all its days; empty month has no biggest day', () => {
    expect(monthStats(receipts, '2026-10', '2026-11-29').elapsedDays).toBe(31);
    const empty = monthStats(receipts, '2026-09', '2026-11-29');
    expect(empty.biggest).toBeNull();
    expect(empty.total).toBe(0);
  });

  it('future month counts no days', () => {
    expect(monthStats(receipts, '2026-12', '2026-11-29').dailyAverage).toBe(0);
  });
});

describe('paceLabel', () => {
  it('formats the change', () => {
    expect(paceLabel(110, 100)).toBe('+10%');
    expect(paceLabel(90, 100)).toBe('−10%');
    expect(paceLabel(100, 100)).toBe('same');
    expect(paceLabel(100, 0)).toBeNull();
  });
});
