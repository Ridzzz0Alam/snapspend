/**
 * App visual themes (Revolut, Wise, Aurora) and color-coded category/store metadata.
 * Pure TypeScript so every palette, contrast pair, and badge helper is unit-tested.
 */

export type AppThemeId = 'revolut' | 'wise' | 'aurora';
export type ColorMode = 'system' | 'light' | 'dark';

export const DEFAULT_THEME: AppThemeId = 'revolut';
export const DEFAULT_COLOR_MODE: ColorMode = 'system';

export function parseColorMode(raw: string | null | undefined): ColorMode {
  if (raw === 'light' || raw === 'dark' || raw === 'system') return raw;
  return DEFAULT_COLOR_MODE;
}

export interface ThemeMeta {
  id: AppThemeId;
  name: string;
  tagline: string;
  previewHero: [string, string];
  previewAccent: string;
  previewOnAccent: string;
}

export const APP_THEMES: readonly ThemeMeta[] = [
  {
    id: 'revolut',
    name: 'Revolut',
    tagline: 'Electric blue gradient, dune waves and frosted pills',
    previewHero: ['#2F6FED', '#5A45D6'],
    previewAccent: '#2F6FED',
    previewOnAccent: '#FFFFFF',
  },
  {
    id: 'wise',
    name: 'Wise',
    tagline: 'Deep forest green with vibrant lime accents',
    previewHero: ['#163300', '#27520A'],
    previewAccent: '#9FE870',
    previewOnAccent: '#163300',
  },
  {
    id: 'aurora',
    name: 'Aurora',
    tagline: 'Midnight ocean and teal northern-lights glow',
    previewHero: ['#0F2942', '#0D9488'],
    previewAccent: '#0D9488',
    previewOnAccent: '#FFFFFF',
  },
];

export function parseThemeId(raw: string | null | undefined): AppThemeId {
  if (raw === 'wise' || raw === 'aurora' || raw === 'revolut') return raw;
  return DEFAULT_THEME;
}

export interface ThemePalette {
  themeId: AppThemeId;
  dark: boolean;
  canvas: string;
  card: string;
  field: string;
  text: string;
  muted: string;
  border: string;
  primary: string;
  onPrimary: string;
  primarySoft: string;
  onPrimarySoft: string;
  link: string;
  heroGradient: [string, string];
  heroWave1: string;
  heroWave2: string;
  heroAccent: string;
  ok: string;
  okBg: string;
  warn: string;
  warnBg: string;
  error: string;
  errorBg: string;
  chartColors: readonly string[];
}

export function paletteFor(themeId: AppThemeId, dark: boolean): ThemePalette {
  if (themeId === 'wise') {
    return {
      themeId,
      dark,
      canvas: dark ? '#0B0F0A' : '#F4F6F1',
      card: dark ? '#151B13' : '#FFFFFF',
      field: dark ? '#20291D' : '#EBF0E5',
      text: dark ? '#F5F8F2' : '#0E0F0C',
      muted: dark ? '#96A38F' : '#5D6658',
      border: dark ? 'rgba(255,255,255,0.09)' : 'rgba(22,51,0,0.09)',
      primary: '#9FE870',
      onPrimary: '#163300',
      primarySoft: dark ? 'rgba(159,232,112,0.16)' : '#E5F7D8',
      onPrimarySoft: dark ? '#9FE870' : '#163300',
      link: dark ? '#9FE870' : '#1E5100',
      heroGradient: dark ? ['#0D2100', '#1C3B07'] : ['#163300', '#27520A'],
      heroWave1: 'rgba(159,232,112,0.14)',
      heroWave2: 'rgba(159,232,112,0.07)',
      heroAccent: '#9FE870',
      ok: dark ? '#9FE870' : '#1F6E00',
      okBg: dark ? 'rgba(159,232,112,0.15)' : '#E3F7D4',
      warn: dark ? '#FBBF24' : '#B45309',
      warnBg: dark ? 'rgba(251,191,36,0.16)' : '#FEF3C7',
      error: dark ? '#F87171' : '#DC2626',
      errorBg: dark ? 'rgba(248,113,113,0.16)' : '#FEE2E2',
      chartColors: ['#3B8220', '#9FE870', '#0D9488', '#F59E0B', '#2563EB', '#EC4899', '#8B5CF6'],
    };
  }

  if (themeId === 'aurora') {
    return {
      themeId,
      dark,
      canvas: dark ? '#080E14' : '#F2F7F8',
      card: dark ? '#111B24' : '#FFFFFF',
      field: dark ? '#1A2835' : '#E6F0F2',
      text: dark ? '#F0F9FF' : '#0F172A',
      muted: dark ? '#8CA4B8' : '#586E80',
      border: dark ? 'rgba(255,255,255,0.09)' : 'rgba(15,41,66,0.08)',
      primary: dark ? '#2DD4BF' : '#0D9488',
      onPrimary: dark ? '#042F2E' : '#FFFFFF',
      primarySoft: dark ? 'rgba(45,212,191,0.16)' : '#CCFBF1',
      onPrimarySoft: dark ? '#2DD4BF' : '#0F766E',
      link: dark ? '#2DD4BF' : '#0D9488',
      heroGradient: dark ? ['#081A2C', '#114B47'] : ['#0F2942', '#0D9488'],
      heroWave1: 'rgba(45,212,191,0.18)',
      heroWave2: 'rgba(129,140,248,0.14)',
      heroAccent: '#2DD4BF',
      ok: dark ? '#4ADE80' : '#16A34A',
      okBg: dark ? 'rgba(74,222,128,0.15)' : '#DCFCE7',
      warn: dark ? '#FBBF24' : '#B45309',
      warnBg: dark ? 'rgba(251,191,36,0.16)' : '#FEF3C7',
      error: dark ? '#F87171' : '#DC2626',
      errorBg: dark ? 'rgba(248,113,113,0.16)' : '#FEE2E2',
      chartColors: ['#0D9488', '#38BDF8', '#818CF8', '#34D399', '#F59E0B', '#F472B6', '#6366F1'],
    };
  }

  // Default: Revolut
  return {
    themeId: 'revolut',
    dark,
    canvas: dark ? '#0B0C10' : '#F4F6FA',
    card: dark ? '#16181F' : '#FFFFFF',
    field: dark ? '#222530' : '#EEF1F7',
    text: dark ? '#F8FAFC' : '#0F172A',
    muted: dark ? '#94A3B8' : '#64748B',
    border: dark ? 'rgba(255,255,255,0.09)' : 'rgba(15,23,42,0.08)',
    primary: dark ? '#4C82F7' : '#2F6FED',
    onPrimary: '#FFFFFF',
    primarySoft: dark ? 'rgba(76,130,247,0.18)' : '#E8F0FE',
    onPrimarySoft: dark ? '#7AA7FF' : '#2F6FED',
    link: dark ? '#6EA0FF' : '#2F6FED',
    heroGradient: dark ? ['#1D3F9A', '#3B2A86'] : ['#2F6FED', '#5A45D6'],
    heroWave1: 'rgba(255,255,255,0.14)',
    heroWave2: 'rgba(165,180,252,0.16)',
    heroAccent: '#FFFFFF',
    ok: dark ? '#4ADE80' : '#16A34A',
    okBg: dark ? 'rgba(74,222,128,0.15)' : '#DCFCE7',
    warn: dark ? '#FBBF24' : '#B45309',
    warnBg: dark ? 'rgba(251,191,36,0.16)' : '#FEF3C7',
    error: dark ? '#F87171' : '#DC2626',
    errorBg: dark ? 'rgba(248,113,113,0.16)' : '#FEE2E2',
    chartColors: ['#2F6FED', '#7C3AED', '#0EA5E9', '#10B981', '#F59E0B', '#EC4899', '#6366F1'],
  };
}

export interface BadgeVisual {
  icon: string;
  color: string;
  bgLight: string;
  bgDark: string;
}

const CATEGORY_MAP: Record<string, BadgeVisual> = {
  'dairy & eggs': {
    icon: 'egg_alt',
    color: '#0284C7',
    bgLight: '#E0F2FE',
    bgDark: 'rgba(2,132,199,0.22)',
  },
  bakery: {
    icon: 'bakery_dining',
    color: '#D97706',
    bgLight: '#FEF3C7',
    bgDark: 'rgba(217,119,6,0.22)',
  },
  'fruit & veg': {
    icon: 'eco',
    color: '#16A34A',
    bgLight: '#DCFCE7',
    bgDark: 'rgba(22,163,74,0.22)',
  },
  'meat & fish': {
    icon: 'set_meal',
    color: '#DC2626',
    bgLight: '#FEE2E2',
    bgDark: 'rgba(220,38,38,0.22)',
  },
  pantry: { icon: 'kitchen', color: '#B45309', bgLight: '#FFEDD5', bgDark: 'rgba(180,83,9,0.22)' },
  'snacks & sweets': {
    icon: 'cookie',
    color: '#DB2777',
    bgLight: '#FCE7F3',
    bgDark: 'rgba(219,39,119,0.22)',
  },
  'drinks & coffee': {
    icon: 'local_cafe',
    color: '#7C3AED',
    bgLight: '#EDE9FE',
    bgDark: 'rgba(124,58,237,0.22)',
  },
  frozen: { icon: 'ac_unit', color: '#0891B2', bgLight: '#CFFAFE', bgDark: 'rgba(8,145,178,0.22)' },
  'household & cleaning': {
    icon: 'cleaning_services',
    color: '#2563EB',
    bgLight: '#DBEAFE',
    bgDark: 'rgba(37,99,235,0.22)',
  },
  'personal care': {
    icon: 'spa',
    color: '#0D9488',
    bgLight: '#CCFBF1',
    bgDark: 'rgba(13,148,136,0.22)',
  },
  'eating out': {
    icon: 'restaurant',
    color: '#EA580C',
    bgLight: '#FFEDD5',
    bgDark: 'rgba(234,88,12,0.22)',
  },
  'phone & top-ups': {
    icon: 'smartphone',
    color: '#4F46E5',
    bgLight: '#E0E7FF',
    bgDark: 'rgba(79,70,229,0.22)',
  },
  other: {
    icon: 'shopping_bag',
    color: '#64748B',
    bgLight: '#F1F5F9',
    bgDark: 'rgba(100,116,139,0.22)',
  },
};

const FALLBACK_COLORS = [
  '#2F6FED',
  '#16A34A',
  '#D97706',
  '#7C3AED',
  '#DB2777',
  '#0891B2',
  '#EA580C',
];

function hashIndex(text: string, mod: number): number {
  let h = 0;
  for (let i = 0; i < text.length; i++) h = (h * 31 + text.charCodeAt(i)) >>> 0;
  return h % mod;
}

/** Material icon + accent colors for any category (known SPEC §3 categories or custom ones). */
export function categoryVisual(category: string | null | undefined): BadgeVisual {
  const key = (category ?? '').trim().toLowerCase();
  if (CATEGORY_MAP[key]) return CATEGORY_MAP[key]!;
  const color = FALLBACK_COLORS[hashIndex(key || 'other', FALLBACK_COLORS.length)]!;
  return { icon: 'label', color, bgLight: `${color}1C`, bgDark: `${color}30` };
}

export interface StoreVisual {
  initials: string;
  color: string;
  bgLight: string;
  bgDark: string;
}

const KNOWN_STORES: { match: RegExp; color: string; initials?: string }[] = [
  { match: /\b(spar|interspar)\b/i, color: '#00843D', initials: 'SP' },
  { match: /\baldi\b/i, color: '#0055A4', initials: 'AL' },
  { match: /\btesco\b/i, color: '#EE1C2E', initials: 'TE' },
  { match: /\blidl\b/i, color: '#0050AA', initials: 'LI' },
  { match: /\brossmann\b/i, color: '#C8102E', initials: 'RO' },
  { match: /\bpenny\b/i, color: '#CD1719', initials: 'PE' },
  { match: /\bauchan\b/i, color: '#E2001A', initials: 'AU' },
  { match: /\bdm\b/i, color: '#003C82', initials: 'DM' },
  { match: /\btedi\b/i, color: '#0F2C59', initials: 'TE' },
  { match: /\bpraktiker\b/i, color: '#1D4ED8', initials: 'PR' },
  { match: /\byettel\b/i, color: '#16A34A', initials: 'YE' },
  { match: /\b(kashmiri|kohinoor)\b/i, color: '#D97706' },
];

/** Recognizable brand-colored monogram for a store name (Revolut/Wise merchant avatar). */
export function storeVisual(store: string): StoreVisual {
  const clean = store.trim();
  const hit = KNOWN_STORES.find((s) => s.match.test(clean));
  const words = clean
    .replace(/[^a-zA-Z0-9\s]/g, ' ')
    .split(/\s+/)
    .filter(Boolean);
  const initials =
    hit?.initials ??
    (words.length >= 2
      ? `${words[0]![0]}${words[1]![0]}`.toUpperCase()
      : (words[0] ?? '?').slice(0, 2).toUpperCase());
  const color =
    hit?.color ?? FALLBACK_COLORS[hashIndex(clean.toLowerCase(), FALLBACK_COLORS.length)]!;
  return { initials, color, bgLight: `${color}1C`, bgDark: `${color}33` };
}
