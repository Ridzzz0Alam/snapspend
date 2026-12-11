import {
  BRAND,
  categoryVisual,
  DEFAULT_COLOR_MODE,
  paletteFor,
  parseColorMode,
  storeVisual,
} from '@/lib/themes';

describe('themes', () => {
  test('parseColorMode accepts valid values and falls back to the default', () => {
    expect(parseColorMode('system')).toBe('system');
    expect(parseColorMode('light')).toBe('light');
    expect(parseColorMode('dark')).toBe('dark');
    expect(parseColorMode(undefined)).toBe(DEFAULT_COLOR_MODE);
    expect(parseColorMode('other')).toBe(DEFAULT_COLOR_MODE);
  });

  test('the Monex palette has distinct light and dark surfaces and the kit brand blue', () => {
    const light = paletteFor(false);
    const dark = paletteFor(true);
    expect(light.canvas).toBe('#F5F6F7');
    expect(light.card).toBe('#FFFFFF');
    expect(light.text).toBe('#242D35');
    expect(dark.canvas).toBe('#242D35');
    expect(dark.card).toBe('#0F1B26');
    expect(dark.text).toBe('#F5F6F7');
    expect(light.primary).toBe(BRAND);
    expect(dark.primary).toBe(BRAND);
    expect(light.gradient).toHaveLength(2);
    expect(light.chartColors.length).toBeGreaterThanOrEqual(5);
  });

  test('categoryVisual maps known categories and provides deterministic fallback', () => {
    expect(categoryVisual('Fruit & Veg').icon).toBe('eco');
    expect(categoryVisual('Dairy & Eggs').icon).toBe('egg_alt');
    const customA = categoryVisual('Transport & Passes');
    const customB = categoryVisual('Transport & Passes');
    expect(customA.icon).toBe('label');
    expect(customA.color).toBe(customB.color);
  });

  test('storeVisual recognizes Hungarian chains and builds initials for custom stores', () => {
    expect(storeVisual('SPAR (Interspar)')).toMatchObject({ initials: 'SP', color: '#00843D' });
    expect(storeVisual('ALDI')).toMatchObject({ initials: 'AL', color: '#0055A4' });
    expect(storeVisual('TESCO')).toMatchObject({ initials: 'TE', color: '#EE1C2E' });
    expect(storeVisual('Corner Bakery').initials).toBe('CB');
    expect(storeVisual('Cafe').initials).toBe('CA');
  });
});
