/**
 * Theme-aware SVG artwork and merchant/category badges:
 * - HeroBackdrop: soft layered waves behind gradient headers.
 * - CategoryBadge: circular colored icon badge per category.
 * - StoreAvatar: circular brand-colored monogram per store.
 * - EmptyStateGraphic: clean vector illustration for empty screens.
 */
import { SymbolView } from 'expo-symbols';
import { StyleSheet, View } from 'react-native';
import Svg, { Circle, Path, Rect } from 'react-native-svg';

import { categoryVisual, storeVisual } from '@/lib/themes';

import { Text } from './Themed';
import { usePalette } from './ui';

/** Subtle SVG artwork layered behind the blue gradient headers (Insights, Main balance). */
export function HeroBackdrop() {
  return (
    <View pointerEvents="none" style={StyleSheet.absoluteFill}>
      <Svg width="100%" height="100%" viewBox="0 0 400 260" preserveAspectRatio="none">
        <Circle cx="330" cy="40" r="95" fill="rgba(255,255,255,0.09)" />
        <Path
          d="M-10 140 Q105 90 215 140 T415 125 L415 270 L-10 270 Z"
          fill="rgba(255,255,255,0.09)"
        />
        <Path
          d="M-10 185 Q125 130 250 182 T415 165 L415 270 L-10 270 Z"
          fill="rgba(165,180,252,0.14)"
        />
        <Path
          d="M-10 225 Q150 185 280 220 T415 208 L415 270 L-10 270 Z"
          fill="rgba(255,255,255,0.08)"
        />
      </Svg>
    </View>
  );
}

/** Circular color-coded category icon badge. */
export function CategoryBadge({
  category,
  size = 32,
}: {
  category: string | null | undefined;
  size?: number;
}) {
  const c = usePalette();
  const v = categoryVisual(category);
  return (
    <View
      style={[
        styles.circle,
        {
          width: size,
          height: size,
          borderRadius: size / 2,
          backgroundColor: c.dark ? v.bgDark : v.bgLight,
        },
      ]}
    >
      <SymbolView
        name={{ android: v.icon, ios: v.icon, web: v.icon } as never}
        tintColor={v.color}
        size={Math.round(size * 0.56)}
      />
    </View>
  );
}

/** Circular merchant monogram badge (SPAR, ALDI, TESCO, LIDL, etc.). */
export function StoreAvatar({ store, size = 30 }: { store: string; size?: number }) {
  const c = usePalette();
  const v = storeVisual(store);
  return (
    <View
      style={[
        styles.circle,
        {
          width: size,
          height: size,
          borderRadius: size / 2,
          backgroundColor: c.dark ? v.bgDark : v.bgLight,
        },
      ]}
    >
      <Text
        style={{
          color: v.color,
          fontSize: Math.max(10, Math.round(size * 0.38)),
          fontWeight: '700',
        }}
      >
        {v.initials}
      </Text>
    </View>
  );
}

/** Clean vector illustration for empty states, tinted to the active theme. */
export function EmptyStateGraphic({
  kind = 'receipts',
  title,
  subtitle,
}: {
  kind?: 'receipts' | 'items' | 'insights';
  title: string;
  subtitle?: string;
}) {
  const c = usePalette();
  return (
    <View style={styles.emptyWrap}>
      <Svg width={96} height={84} viewBox="0 0 96 84">
        <Circle cx="48" cy="44" r="34" fill={c.primarySoft} />
        {kind === 'insights' ? (
          <>
            <Rect x="28" y="46" width="10" height="18" rx="4" fill={c.primary} opacity={0.45} />
            <Rect x="43" y="34" width="10" height="30" rx="4" fill={c.primary} opacity={0.75} />
            <Rect x="58" y="24" width="10" height="40" rx="4" fill={c.primary} />
          </>
        ) : (
          <>
            <Rect
              x="30"
              y="18"
              width="36"
              height="48"
              rx="8"
              fill={c.card}
              stroke={c.primary}
              strokeWidth="2"
            />
            <Rect x="38" y="29" width="20" height="4" rx="2" fill={c.primary} />
            <Rect x="38" y="38" width="14" height="3.5" rx="1.75" fill={c.muted} opacity={0.5} />
            <Rect x="38" y="46" width="18" height="3.5" rx="1.75" fill={c.muted} opacity={0.5} />
            <Circle cx="66" cy="56" r="10" fill={c.primary} />
            <Path
              d="M62 56 L65 59 L70 53"
              stroke={c.onPrimary}
              strokeWidth="2.2"
              strokeLinecap="round"
              strokeLinejoin="round"
              fill="none"
            />
          </>
        )}
      </Svg>
      <Text style={[styles.emptyTitle, { color: c.text }]}>{title}</Text>
      {subtitle ? <Text style={[styles.emptySub, { color: c.muted }]}>{subtitle}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  circle: { alignItems: 'center', justifyContent: 'center' },
  emptyWrap: { alignItems: 'center', paddingVertical: 22, paddingHorizontal: 16, gap: 6 },
  emptyTitle: { fontSize: 15, fontWeight: '600', textAlign: 'center', marginTop: 4 },
  emptySub: { fontSize: 13, textAlign: 'center', lineHeight: 18 },
});
