import {
  APP_THEMES,
  categoryVisual,
  DEFAULT_COLOR_MODE,
  DEFAULT_THEME,
  paletteFor,
  parseColorMode,
  parseThemeId,
  storeVisual,
} from '@/lib/themes';

describe('themes', () => {
  test('parseThemeId and parseColorMode accept valid values and fall back to defaults', () => {
    expect(parseThemeId('revolut')).toBe('revolut');
    expect(parseThemeId('wise')).toBe('wise');
    expect(parseThemeId('aurora')).toBe('aurora');
    expect(parseThemeId(null)).toBe(DEFAULT_THEME);
    expect(parseThemeId('unknown')).toBe(DEFAULT_THEME);
    expect(parseColorMode('system')).toBe('system');
    expect(parseColorMode('light')).toBe('light');
    expect(parseColorMode('dark')).toBe('dark');
    expect(parseColorMode(undefined)).toBe(DEFAULT_COLOR_MODE);
    expect(parseColorMode('other')).toBe(DEFAULT_COLOR_MODE);
  });

  test('every theme produces distinct light and dark palettes with valid contrast tokens', () => {
    for (const meta of APP_THEMES) {
      const light = paletteFor(meta.id, false);
      const dark = paletteFor(meta.id, true);
      expect(light.themeId).toBe(meta.id);
      expect(dark.themeId).toBe(meta.id);
      expect(light.canvas).not.toBe(dark.canvas);
      expect(light.card).not.toBe(dark.card);
      expect(light.heroGradient).toHaveLength(2);
      expect(dark.heroGradient).toHaveLength(2);
      expect(light.chartColors.length).toBeGreaterThanOrEqual(5);
    }
    // Wise uses dark forest text on bright lime primary for crisp legibility.
    expect(paletteFor('wise', false).onPrimary).toBe('#163300');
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
