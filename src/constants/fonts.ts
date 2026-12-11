/**
 * App fonts: Inter for the UI (Monex kit, D115; was Google Sans, D58) and Google Sans Code for the
 * monospace Daily Log. Both are SIL OFL 1.1. Android doesn't synthesise weights for custom
 * fonts, so each weight is its own family; `fontForWeight` picks it.
 */
export const FONT = {
  regular: 'Inter_400Regular',
  medium: 'Inter_500Medium',
  semibold: 'Inter_600SemiBold',
  bold: 'Inter_700Bold',
} as const;

export const MONO_FONT = 'GoogleSansCode_400Regular';

type Weight = string | number | undefined;

/** Maps a React Native `fontWeight` to the Inter family that has that weight. */
export function fontForWeight(weight: Weight): string {
  const w = weight === 'bold' ? 700 : weight === 'normal' || weight == null ? 400 : Number(weight);
  if (!Number.isFinite(w) || w < 500) return FONT.regular;
  if (w < 600) return FONT.medium;
  if (w < 700) return FONT.semibold;
  return FONT.bold;
}
