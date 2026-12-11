import {
  addMonths,
  daysInMonth,
  formatClock,
  formatClock12,
  from12Hour,
  isSelectable,
  minuteChoices,
  monthAfter,
  monthBefore,
  monthGrid,
  monthTitle,
  parseClock,
  to12Hour,
} from '@/lib/calendar';

describe('calendar', () => {
  test('days in month, leap years included', () => {
    expect(daysInMonth('2026-02')).toBe(28);
    expect(daysInMonth('2028-02')).toBe(29);
    expect(daysInMonth('2026-12')).toBe(31);
    expect(daysInMonth('2026-11')).toBe(30);
  });

  test('addMonths crosses years both ways', () => {
    expect(addMonths('2026-12', 1)).toBe('2027-01');
    expect(addMonths('2026-01', -1)).toBe('2025-12');
    expect(addMonths('2026-05', -17)).toBe('2024-12');
    expect(addMonths('2026-05', 0)).toBe('2026-05');
  });

  test('December 2026 starts on a Tuesday, Monday-first grid of six weeks', () => {
    const grid = monthGrid('2026-12');
    expect(grid).toHaveLength(6);
    expect(grid.every((w) => w.length === 7)).toBe(true);
    expect(grid[0]![0]).toEqual({ iso: '2026-11-30', day: 30, inMonth: false });
    expect(grid[0]![1]).toEqual({ iso: '2026-12-01', day: 1, inMonth: true });
    const inMonth = grid.flat().filter((c) => c.inMonth);
    expect(inMonth).toHaveLength(31);
    expect(inMonth[30]!.iso).toBe('2026-12-31');
    expect(grid[5]![6]).toEqual({ iso: '2027-01-10', day: 10, inMonth: false });
  });

  test('a month starting on Monday has no leading days', () => {
    // 1 June 2026 is a Monday.
    expect(monthGrid('2026-06')[0]![0]).toEqual({ iso: '2026-06-01', day: 1, inMonth: true });
  });

  test('month titles', () => {
    expect(monthTitle('2026-12')).toBe('December 2026');
    expect(monthTitle('2027-01')).toBe('January 2027');
  });

  test('limits', () => {
    expect(isSelectable('2026-12-01', null, '2026-12-01')).toBe(true);
    expect(isSelectable('2026-12-02', null, '2026-12-01')).toBe(false);
    expect(isSelectable('2026-11-30', '2026-12-01', null)).toBe(false);
    expect(isSelectable('2020-01-01')).toBe(true);
    expect(monthAfter('2027-01', '2026-12-01')).toBe(true);
    expect(monthAfter('2026-12', '2026-12-01')).toBe(false);
    expect(monthBefore('2026-11', '2026-12-01')).toBe(true);
    expect(monthBefore('2026-12', '2026-12-31')).toBe(false);
  });

  test('clock and minute choices', () => {
    expect(formatClock(23, 30)).toBe('23:30');
    expect(formatClock(7, 5)).toBe('07:05');
    expect(minuteChoices(30)).toHaveLength(12);
    expect(minuteChoices(17)).toEqual([0, 5, 10, 15, 17, 20, 25, 30, 35, 40, 45, 50, 55]);
  });

  test('12-hour clock with AM / PM (D116)', () => {
    expect(formatClock12(15, 5)).toBe('3:05 PM');
    expect(formatClock12(0, 30)).toBe('12:30 AM');
    expect(formatClock12(12, 0)).toBe('12:00 PM');
    expect(formatClock12(9, 45)).toBe('9:45 AM');
    for (let h = 0; h < 24; h++) {
      const { hour12, pm } = to12Hour(h);
      expect(hour12).toBeGreaterThanOrEqual(1);
      expect(hour12).toBeLessThanOrEqual(12);
      expect(from12Hour(hour12, pm)).toBe(h);
    }
    expect(parseClock('07:05')).toEqual({ hour: 7, minute: 5 });
    expect(parseClock('7.05')).toEqual({ hour: 7, minute: 5 });
    expect(parseClock('')).toBeNull();
    expect(parseClock('24:00')).toBeNull();
  });
});
