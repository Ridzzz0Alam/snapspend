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

const INTER_STEPS: string[] = [FONT.regular, FONT.medium, FONT.semibold, FONT.bold];

/**
 * The Settings look everywhere (D118). Inter text only; other fonts (the monospace Daily Log)
 * and text under 15 or at 24 and up (page titles, hero totals) are left alone.
 * - 16 or 17 (rows, amounts, buttons): 15, the size of a Settings row, medium at most.
 * - 15 and bold (card headings): semibold.
 * - 18 to 22 (headings, card numbers, dialog titles): 17, semibold at most.
 * Returns the Inter family and size to draw with.
 */
export function settingsType(
  fontSize: number | undefined,
  fontWeight: Weight,
  fontFamily?: string,
): { fontSize: number | undefined; fontFamily: string } {
  const family = fontFamily ?? fontForWeight(fontWeight);
  const step = INTER_STEPS.indexOf(family);
  const capped = (max: number) => INTER_STEPS[Math.min(step, max)] ?? family;
  if (step < 0 || fontSize == null) return { fontSize, fontFamily: family };
  if (fontSize === 16 || fontSize === 17) return { fontSize: 15, fontFamily: capped(1) };
  if (fontSize === 15) return { fontSize, fontFamily: capped(2) };
  if (fontSize >= 18 && fontSize <= 22) return { fontSize: 17, fontFamily: capped(2) };
  return { fontSize, fontFamily: family };
}
