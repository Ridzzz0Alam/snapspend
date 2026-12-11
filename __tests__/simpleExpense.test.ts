/**
 * The simple Add expense form (D116): what it is first, then a required category (Transfer and Pass
 * are in that list), then an optional store.
 */
import { formatDailyLog } from '@/lib/format';
import { totalsByCategory } from '@/lib/insights';
import {
  categoryChoice,
  draftFromStored,
  emptyDraft,
  PASS_CHOICE,
  TRANSFER_CHOICE,
  validateDraft,
  withCategoryChoice,
  type DraftInput,
  type ReceiptDraft,
} from '@/lib/reviewDraft';

const simple = (patch: Partial<ReceiptDraft> = {}): ReceiptDraft => ({
  ...emptyDraft('manual', '2026-12-11'),
  simple: true,
  time: '15:05',
  ...patch,
});

let n = 0;
const key = () => `k${++n}`;

function saved(d: ReceiptDraft): DraftInput {
  const r = validateDraft(d);
  if (!r.ok) throw new Error(JSON.stringify(r.errors));
  return r.input;
}

const asLogged = (input: DraftInput) => ({ ...input, id: 'r1', createdAt: 1 });

/** As the repository stores it: items always carry a category. */
const asStored = (input: DraftInput) => ({
  ...input,
  items: input.items.map((it) => ({ ...it, category: it.category ?? 'Other' })),
  adjustments: input.adjustments.map((a) => ({ ...a, appliesTo: a.appliesTo ?? null })),
});

describe('simple expense form (D116)', () => {
  test('what it is and a category are required, the store is not', () => {
    const r = validateDraft(simple({ printedTotal: '500' }));
    expect(r.ok).toBe(false);
    if (r.ok) return;
    expect(r.errors.what).toBe('Enter the item');
    expect(r.errors.category).toBe('Pick a category');
    expect(r.errors.store).toBeUndefined();
  });

  test('without a store, what it is is the name: `Coffee => 500 Ft`', () => {
    const input = saved(simple({ what: 'Coffee', category: 'Eating out', printedTotal: '500' }));
    expect(input.store).toBe('Coffee');
    expect(input.items).toHaveLength(0);
    expect(input.category).toBe('Eating out');
    expect(input.time).toBe('15:05');
    expect(formatDailyLog([asLogged(input)], { grandTotal: false })).toBe(
      '11/12/2026\nCoffee => 500 Ft\nTOTAL - 500 Ft',
    );
  });

  test('with a store, it is one item at that store: `Tesco => Coffee 500Ft = 500 Ft`', () => {
    const input = saved(
      simple({ what: 'Coffee', category: 'Eating out', store: 'Tesco', printedTotal: '500' }),
    );
    expect(input.kind).toBe('manual');
    expect(input.store).toBe('Tesco');
    expect(input.printedTotal).toBe(500);
    expect(input.items).toEqual([
      expect.objectContaining({
        nameEn: 'Coffee',
        quantity: 1,
        lineTotal: 500,
        category: 'Eating out',
      }),
    ]);
    expect(formatDailyLog([asLogged(input)], { grandTotal: false })).toBe(
      '11/12/2026\nTesco => Coffee 500Ft = 500 Ft\nTOTAL - 500 Ft',
    );
    // Insights count it once, under its category.
    expect(totalsByCategory([asLogged(input)])).toEqual([{ label: 'Eating out', total: 500 }]);
  });

  test('Transfer and Pass are picked in the category list', () => {
    const transfer = withCategoryChoice(
      simple({ what: 'Mum' }),
      TRANSFER_CHOICE,
      'Transport & Passes',
    );
    expect(transfer.kind).toBe('transfer');
    expect(categoryChoice(transfer)).toBe(TRANSFER_CHOICE);
    const sent = saved({ ...transfer, printedTotal: '20000', store: 'ignored' });
    expect(sent.kind).toBe('transfer');
    expect(sent.store).toBe('Mum');
    expect(sent.category).toBeNull();

    const pass = withCategoryChoice(transfer, PASS_CHOICE, 'Transport & Passes');
    expect(pass.kind).toBe('manual');
    expect(pass.pass).toBe(true);
    expect(pass.category).toBe('Transport & Passes');
    expect(categoryChoice(pass)).toBe(PASS_CHOICE);
    expect(pass.validFrom).toBe('11/12/2026');
    const bought = saved({ ...pass, what: 'DKV monthly pass', printedTotal: '3450' });
    expect(bought.store).toBe('DKV monthly pass');
    expect(bought.validUntil).toBe('2027-01-10');

    const back = withCategoryChoice(pass, 'Eating out', 'Transport & Passes');
    expect(back.pass).toBe(false);
    expect(back.kind).toBe('manual');
    expect(categoryChoice(back)).toBe('Eating out');
  });

  test('a transfer needs who received it, but no category', () => {
    const r = validateDraft(
      withCategoryChoice(simple({ printedTotal: '100' }), TRANSFER_CHOICE, ''),
    );
    expect(r.ok).toBe(false);
    if (r.ok) return;
    expect(r.errors.what).toBe('Enter who received it');
    expect(r.errors.category).toBeUndefined();
  });

  test('editing opens saved entries in the same form', () => {
    const withStore = saved(
      simple({ what: 'Coffee', category: 'Eating out', store: 'Tesco', printedTotal: '500' }),
    );
    const d1 = draftFromStored(asStored(withStore), key);
    expect(d1).toMatchObject({
      simple: true,
      what: 'Coffee',
      store: 'Tesco',
      category: 'Eating out',
    });
    expect(d1.items).toHaveLength(0);
    expect(saved(d1).items).toHaveLength(1);

    const old = draftFromStored(
      asStored(
        saved(
          simple({ what: 'Yettel Recharge', category: 'Phone & Top-ups', printedTotal: '3000' }),
        ),
      ),
      key,
    );
    expect(old).toMatchObject({ simple: true, what: 'Yettel Recharge', store: '' });

    const scanned = draftFromStored(
      {
        ...asStored(withStore),
        kind: 'scanned',
        items: [...asStored(withStore).items, ...asStored(withStore).items],
      },
      key,
    );
    expect(scanned.simple).toBe(false);
    expect(scanned.items).toHaveLength(2);
  });
});
