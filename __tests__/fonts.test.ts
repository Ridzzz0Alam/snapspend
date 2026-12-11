import { FONT, MONO_FONT, fontForWeight, settingsType } from '@/constants/fonts';

describe('fontForWeight', () => {
  it.each([
    [undefined, FONT.regular],
    ['normal', FONT.regular],
    ['300', FONT.regular],
    ['400', FONT.regular],
    ['500', FONT.medium],
    ['600', FONT.semibold],
    [600, FONT.semibold],
    ['700', FONT.bold],
    ['bold', FONT.bold],
    ['900', FONT.bold],
    ['ultralight', FONT.regular],
  ] as const)('%p → %s', (weight, family) => {
    expect(fontForWeight(weight)).toBe(family);
  });
});

describe('settingsType (D118)', () => {
  it.each([
    [16, '700', undefined, 15, FONT.medium],
    [17, '600', undefined, 15, FONT.medium],
    [16, undefined, undefined, 15, FONT.regular],
    [16, '500', undefined, 15, FONT.medium],
    [16, undefined, FONT.bold, 15, FONT.medium],
    [15, '700', undefined, 15, FONT.semibold],
    [15, '500', undefined, 15, FONT.medium],
    [14, '700', undefined, 14, FONT.bold],
    [18, '700', undefined, 17, FONT.semibold],
    [20, undefined, FONT.semibold, 17, FONT.semibold],
    [22, '400', undefined, 17, FONT.regular],
    [24, '700', undefined, 24, FONT.bold],
    [undefined, '700', undefined, undefined, FONT.bold],
    [16, undefined, MONO_FONT, 16, MONO_FONT],
  ] as const)('%p %p %p → %p %s', (size, weight, family, outSize, outFamily) => {
    expect(settingsType(size, weight, family)).toEqual({
      fontSize: outSize,
      fontFamily: outFamily,
    });
  });
});
