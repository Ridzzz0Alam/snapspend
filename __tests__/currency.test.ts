/**
 * Expenses in HUF, EUR or USD (D117): kept in the currency they were paid in, never converted,
 * never added together.
 */
import { dayHeadline, dayTotalLines, groupDays, otherTotalsText } from '@/lib/homeDays';
import { formatDailyLog } from '@/lib/format';
import { currencyOf, formatMoney, moneyInputText, parseMoney } from '@/lib/money';
import { validateReceipt } from '@/lib/receiptSchema';
import { emptyDraft, validateDraft, type ReceiptDraft } from '@/lib/reviewDraft';
import type { ReceiptData } from '@/lib/types';

const receipt = (patch: Partial<ReceiptData>): ReceiptData => ({
  kind: 'manual',
  store: 'Shop',
  date: '2026-12-11',
  time: null,
  printedTotal: 0,
  items: [],
  adjustments: [],
  ...patch,
});

describe('money in three currencies', () => {
  test('HUF stays whole forints, EUR and USD are cents', () => {
    expect(parseMoney('3 894', 'HUF')).toBe(3894);
    expect(parseMoney('12.50', 'EUR')).toBe(1250);
    expect(parseMoney('12,5', 'EUR')).toBe(1250);
    expect(parseMoney('€3.99', 'EUR')).toBe(399);
    expect(parseMoney('$1,234.56', 'USD')).toBe(123456);
    expect(parseMoney('abc', 'USD')).toBeNull();
    expect(formatMoney(3894, 'HUF')).toBe('3,894.00 Ft');
    expect(formatMoney(1250, 'EUR')).toBe('12.50 EUR');
    expect(formatMoney(123456, 'USD')).toBe('1,234.56 USD');
    expect(moneyInputText(123456, 'USD')).toBe('1234.56');
    expect(moneyInputText(3894, 'HUF')).toBe('3894');
    expect(currencyOf({})).toBe('HUF');
    expect(currencyOf({ currency: 'EUR' })).toBe('EUR');
  });
});

describe('Daily Log with other currencies', () => {
  test('a HUF-only log is unchanged; others print with their code and their own TOTAL', () => {
    const log = formatDailyLog(
      [
        receipt({ store: 'Tesco', printedTotal: 4741 }),
        receipt({
          kind: 'scanned',
          store: 'EDEKA',
          time: '10:00',
          currency: 'EUR',
          printedTotal: 339,
          items: [
            { nameEn: 'Milk', quantity: 1, unit: 'pcs', lineTotal: 129 },
            { nameEn: 'Bread', quantity: 2, unit: 'pcs', unitPrice: 105, lineTotal: 210 },
          ],
        }),
      ],
      { grandTotal: true },
    );
    expect(log).toBe(
      [
        '11/12/2026',
        'EDEKA => Milk 1.29 EUR + Bread 2Db×1.05 EUR/Db 2.10 EUR = 3.39 EUR',
        'Tesco => 4,741 Ft',
        'TOTAL - 4,741 Ft',
        'TOTAL - 3.39 EUR',
        '',
        'GRAND TOTAL - 4,741 Ft',
        'GRAND TOTAL - 3.39 EUR',
      ].join('\n'),
    );
  });
});

describe('Home keeps currencies apart', () => {
  test('day total is HUF; EUR and USD are shown beside it', () => {
    const [day] = groupDays([
      receipt({ printedTotal: 1000 }),
      receipt({ currency: 'EUR', printedTotal: 1250 }),
      receipt({ currency: 'USD', printedTotal: 300 }),
    ]);
    expect(day!.total).toBe(1000);
    expect(otherTotalsText(day!.others)).toBe('12.50 EUR, 3.00 USD');
    expect(dayHeadline(day!, 2000)).toEqual({
      main: '1,000.00 Ft',
      sub: '+ 12.50 EUR, 3.00 USD',
    });
    expect(dayTotalLines(day!)).toEqual([
      'TOTAL - 1,000 Ft',
      'TOTAL - 12.50 EUR',
      'TOTAL - 3.00 USD',
    ]);
  });

  test('a day abroad shows its own currency first', () => {
    const [day] = groupDays([receipt({ currency: 'EUR', printedTotal: 1250 })]);
    expect(dayHeadline(day!, 5000)).toEqual({ main: '12.50 EUR', sub: '' });
    expect(dayTotalLines(day!)).toEqual(['TOTAL - 12.50 EUR']);
  });
});

describe('scanned receipts read their currency', () => {
  const base = {
    kind: 'scanned',
    store: 'EDEKA',
    date: '2026-12-11',
    items: [
      {
        nameEn: 'Milk',
        quantity: 1,
        unit: 'pcs',
        unitPrice: 1.29,
        lineTotal: 1.29,
        category: 'Dairy & Eggs',
      },
    ],
    adjustments: [{ type: 'discount', label: 'Coupon', amount: 0.1 }],
    printedTotal: 1.19,
  };

  test('EUR amounts become cents', () => {
    const r = validateReceipt({ ...base, currency: 'EUR' });
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(r.data.currency).toBe('EUR');
    expect(r.data.printedTotal).toBe(119);
    expect(r.data.items[0]).toMatchObject({ lineTotal: 129, unitPrice: 129 });
    expect(r.data.adjustments[0]!.amount).toBe(10);
  });

  test('no currency means HUF, and HUF must be whole forints', () => {
    const r = validateReceipt({ ...base, items: [], adjustments: [], printedTotal: 890 });
    expect(r.ok && r.data.currency).toBe('HUF');
    expect(validateReceipt({ ...base, currency: 'HUF' }).ok).toBe(false);
  });
});

describe('the expense form saves the currency', () => {
  const draft = (patch: Partial<ReceiptDraft>): ReceiptDraft => ({
    ...emptyDraft('manual', '2026-12-11'),
    simple: true,
    what: 'Coffee',
    category: 'Eating out',
    ...patch,
  });

  test('EUR with cents', () => {
    const r = validateDraft(draft({ currency: 'EUR', printedTotal: '3.40', store: 'Café' }));
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(r.input.currency).toBe('EUR');
    expect(r.input.printedTotal).toBe(340);
    expect(r.input.items[0]!.lineTotal).toBe(340);
  });

  test('a transfer is always HUF', () => {
    const r = validateDraft(
      draft({
        kind: 'transfer',
        currency: 'EUR',
        what: 'Mum',
        category: '',
        printedTotal: '20000',
      }),
    );
    expect(r.ok && r.input.currency).toBe('HUF');
    expect(r.ok && r.input.printedTotal).toBe(20000);
  });
});
