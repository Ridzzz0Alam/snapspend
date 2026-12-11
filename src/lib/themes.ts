/**
 * The app's look (D115): the Monex expense-app UI kit (`monex-expense-ui/monex-ui/`, tokens in
 * `tokens/tokens.css`), in light and dark, plus colour-coded category and store badges.
 * One theme only; the owner picks System, Light or Dark. Pure TypeScript so it is unit-tested.
 */

export type ColorMode = 'system' | 'light' | 'dark';

export const DEFAULT_COLOR_MODE: ColorMode = 'system';

export function parseColorMode(raw: string | null | undefined): ColorMode {
  if (raw === 'light' || raw === 'dark' || raw === 'system') return raw;
  return DEFAULT_COLOR_MODE;
}

export interface ThemePalette {
  dark: boolean;
  /** Screen background (kit `--color-bg`). */
  canvas: string;
  /** Cards, sheets, inputs, top and bottom bars (kit `--color-surface`). */
  card: string;
  /** Icon boxes, date badges, quiet fills (kit neutrals 200). */
  field: string;
  text: string;
  /** Secondary text (kit neutrals 600). */
  muted: string;
  /** Placeholders and inactive tab icons (kit neutrals 500). */
  faint: string;
  /** Dividers inside cards (kit neutrals 200). */
  border: string;
  /** Input border (kit neutrals 300). */
  inputBorder: string;
  /** Ghost button outline (kit neutrals 400). */
  ghostBorder: string;
  /** Input focus border (kit system blue). */
  focus: string;
  /** Bottom bar background, 75% opaque surface. */
  navBg: string;
  primary: string;
  onPrimary: string;
  primarySoft: string;
  onPrimarySoft: string;
  link: string;
  /** Primary buttons, the FAB and the highlighted stat card: diagonal blue gradient. */
  gradient: [string, string];
  /** Blue glow under primary buttons and the FAB. */
  glow: string;
  /** Shadow colour of cards (kit shadows/grey-64). */
  shadow: string;
  /** Header bands that still use a gradient (Insights, Main balance). */
  heroGradient: [string, string];
  ok: string;
  okBg: string;
  warn: string;
  warnBg: string;
  error: string;
  errorBg: string;
  chartColors: readonly string[];
}

/** Brand blue and gradient from the kit (`--color-primary`, `--gradient-primary`). */
export const BRAND = '#0E33F3';
const GRADIENT: [string, string] = ['#2F51FF', '#0E33F3'];

export function paletteFor(dark: boolean): ThemePalette {
  return {
    dark,
    canvas: dark ? '#0B1219' : '#F5F6F7',
    card: dark ? '#16212C' : '#FFFFFF',
    field: dark ? '#22303D' : '#EBEEF0',
    text: dark ? '#F5F6F7' : '#242D35',
    muted: dark ? '#9EB0BF' : '#6B7580',
    faint: dark ? '#7E90A0' : '#9BA1A8',
    border: dark ? 'rgba(255,255,255,0.08)' : '#EBEEF0',
    inputBorder: dark ? 'rgba(255,255,255,0.16)' : '#DCDFE3',
    ghostBorder: dark ? 'rgba(255,255,255,0.14)' : '#DCDFE3',
    focus: '#37ABFF',
    navBg: dark ? 'rgba(22,33,44,0.95)' : 'rgba(255,255,255,0.94)',
    primary: BRAND,
    onPrimary: '#FFFFFF',
    primarySoft: dark ? 'rgba(57,94,236,0.24)' : '#E7EBFE',
    onPrimarySoft: dark ? '#9DB0FF' : BRAND,
    link: dark ? '#7D96FF' : BRAND,
    gradient: GRADIENT,
    glow: '#1D41F9',
    shadow: dark ? '#000000' : '#1D3A58',
    heroGradient: GRADIENT,
    ok: dark ? '#5FD3AC' : '#2A9D78',
    okBg: dark ? 'rgba(62,189,147,0.18)' : '#DDF5EC',
    warn: dark ? '#FBBE4A' : '#B7791F',
    warnBg: dark ? 'rgba(251,190,74,0.18)' : '#FEF3D9',
    error: dark ? '#FF7A7A' : '#EF4E4E',
    errorBg: dark ? 'rgba(239,78,78,0.2)' : '#FFD7D7',
    chartColors: [BRAND, '#57A4F2', '#2DD4BF', '#FF8092', '#FBBE4A', '#38BDF8', '#A0CCF8'],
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
  '#0E33F3',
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

/** Recognizable brand-colored monogram for a store name. */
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
