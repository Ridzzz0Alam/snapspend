import { formatReceiptLine } from '@/lib/format';
import { groupDays, shareOfMonth, shiftMonth, weekdayShort } from '@/lib/homeDays';
import type { ReceiptData } from '@/lib/types';

const tesco: ReceiptData = {
  kind: 'scanned',
  store: 'TESCO',
  date: '2026-10-01',
  time: '18:10',
  printedTotal: 968,
  items: [
    { nameEn: 'Chips', quantity: 1, unit: 'pcs', unitPrice: 368, lineTotal: 368 },
    { nameEn: 'Salted Peanuts', quantity: 1, unit: 'pcs', unitPrice: 600, lineTotal: 600 },
  ],
  adjustments: [],
  createdAt: 1,
};
const bazaar: ReceiptData = {
  kind: 'manual',
  store: 'Kashmir Bazaar',
  date: '2026-10-01',
  time: '12:00',
  printedTotal: 6270,
  items: [],
  adjustments: [],
  createdAt: 2,
};
const yettel: ReceiptData = {
  kind: 'manual',
  store: 'Yettel Recharge',
  date: '2026-10-13',
  printedTotal: 3000,
  items: [],
  adjustments: [],
  createdAt: 3,
};

describe('groupDays', () => {
  it('groups by day, newest day first, with day totals', () => {
    const days = groupDays([tesco, yettel, bazaar]);
    expect(days.map((d) => [d.date, d.total])).toEqual([
      ['2026-10-13', 3000],
      ['2026-10-01', 7238],
    ]);
  });

  it('orders receipts inside a day like the Daily Log and keeps the log line format', () => {
    const oct1 = groupDays([tesco, bazaar])[0]!;
    expect(oct1.receipts.map((l) => l.receipt.store)).toEqual(['Kashmir Bazaar', 'TESCO']);
    const line = oct1.receipts[1]!;
    expect(line.body).toBe('Chips 368Ft + Salted Peanuts 600Ft');
    expect(`${line.receipt.store} => ${line.body} = 968 Ft`).toBe(formatReceiptLine(tesco));
    expect(oct1.receipts[0]!.body).toBe('');
    expect(oct1.stores).toEqual(['Kashmir Bazaar', 'TESCO']);
    expect(oct1.logText).toBe(
      '01/10/2026\nKashmir Bazaar => 6,270 Ft\nTESCO => Chips 368Ft + Salted Peanuts 600Ft = 968 Ft\nTOTAL - 7,238 Ft',
    );
  });

  it('returns nothing for no receipts', () => {
    expect(groupDays([])).toEqual([]);
  });
});

describe('shiftMonth / weekdayShort', () => {
  it('moves across year boundaries', () => {
    expect(shiftMonth('2026-01', -1)).toBe('2025-12');
    expect(shiftMonth('2026-12', 1)).toBe('2027-01');
    expect(shiftMonth('2026-11', 0)).toBe('2026-11');
  });

  it('names the weekday', () => {
    expect(weekdayShort('2026-11-29')).toBe('Sun');
    expect(weekdayShort('2026-10-01')).toBe('Thu');
  });
});

describe('shareOfMonth', () => {
  it('rounds to whole percent', () => {
    expect(shareOfMonth(3046, 6885)).toBe('44% of month');
    expect(shareOfMonth(6885, 6885)).toBe('100% of month');
    expect(shareOfMonth(10, 100000)).toBe('<1% of month');
    expect(shareOfMonth(0, 0)).toBe('');
  });
});
