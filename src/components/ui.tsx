/**
 * Small shared UI pieces in the Monex kit style (D115): palette, buttons (48dp, radius 14, gradient
 * primary with a blue glow), cards, the screen top bar and icon boxes. 44dp+ targets (SPEC §7).
 */
import { LinearGradient } from 'expo-linear-gradient';
import { SymbolView } from 'expo-symbols';
import type { ReactNode } from 'react';
import {
  Platform,
  Pressable,
  StatusBar,
  StyleSheet,
  View,
  type StyleProp,
  type ViewStyle,
} from 'react-native';
import Animated, {
  Extrapolation,
  interpolate,
  useAnimatedStyle,
  type SharedValue,
} from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { paletteFor, type ThemePalette } from '@/lib/themes';

import { Text } from './Themed';
import { useColorScheme } from './useColorScheme';

export type Palette = ThemePalette;

export function usePalette(): ThemePalette {
  return paletteFor(useColorScheme() === 'dark');
}

/** Height of the top status bar / display cutout area. */
export function useStatusBarHeight(): number {
  const { top } = useSafeAreaInsets();
  const statusBar = Platform.OS === 'android' ? (StatusBar.currentHeight ?? 0) : 0;
  return Math.max(top, statusBar);
}

/** Generous top padding for custom gradient headers so controls stay well clear of Android's status/notification bar. */
export function useHeroTopPadding(extra = 20): number {
  return useStatusBarHeight() + extra;
}

/**
 * Slim theme-colored bar pinned behind the Android status/notification icons that fades in as
 * soon as a scrollable hero screen scrolls down, so cards never clash with the clock or icons.
 */
export function ScrollStatusBarShield({
  scrollY,
  threshold = 80,
  color,
}: {
  scrollY: SharedValue<number>;
  threshold?: number;
  /** Defaults to the header gradient's first colour. */
  color?: string;
}) {
  const c = usePalette();
  const height = useStatusBarHeight();
  const anim = useAnimatedStyle(() => ({
    opacity: interpolate(scrollY.value, [0, threshold], [0, 1], Extrapolation.CLAMP),
  }));
  if (height <= 0) return null;
  return (
    <Animated.View
      pointerEvents="none"
      style={[
        {
          position: 'absolute',
          top: 0,
          left: 0,
          right: 0,
          height,
          backgroundColor: color ?? c.heroGradient[0],
          zIndex: 20,
        },
        anim,
      ]}
    />
  );
}

/** Kit card: white surface with the large soft shadow in light mode; plain surface in dark. */
export function cardSurface(c: Palette): ViewStyle {
  return c.dark
    ? { backgroundColor: c.card }
    : {
        backgroundColor: c.card,
        shadowColor: c.shadow,
        shadowOffset: { width: 0, height: 8 },
        shadowOpacity: 0.12,
        shadowRadius: 32,
        elevation: 3,
      };
}

export type ButtonKind = 'primary' | 'secondary' | 'danger';

/**
 * Kit button: 48dp, radius 14, UPPERCASE 16 semibold label. `primary` is the diagonal blue
 * gradient with a blue glow underneath; `secondary` is a white (surface) button with a thin
 * border and a blue label; `danger` is solid red.
 */
export function Button({
  label,
  onPress,
  disabled,
  kind = 'primary',
  style,
  accessibilityLabel,
  size = 'normal',
}: {
  label: string;
  onPress: () => void;
  disabled?: boolean;
  kind?: ButtonKind;
  style?: StyleProp<ViewStyle>;
  accessibilityLabel?: string;
  /** "small": a compact button for rows of actions inside a card (no glow). */
  size?: 'normal' | 'small';
}) {
  const c = usePalette();
  const small = size === 'small';
  const fg = { primary: c.onPrimary, secondary: c.link, danger: '#fff' }[kind];
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      hitSlop={small ? 6 : undefined}
      style={({ pressed }) => [
        styles.button,
        small && styles.buttonSmall,
        kind === 'primary' && !disabled && !small && glowStyle(c),
        kind === 'secondary' && {
          backgroundColor: c.card,
          borderWidth: 1,
          borderColor: c.inputBorder,
        },
        kind === 'danger' && { backgroundColor: c.error },
        (pressed || disabled) && styles.dim,
        style,
      ]}
    >
      {kind === 'primary' ? (
        <LinearGradient
          colors={c.gradient}
          start={{ x: 1, y: 0 }}
          end={{ x: 0, y: 1 }}
          style={[StyleSheet.absoluteFill, styles.buttonFill, small && styles.buttonFillSmall]}
        />
      ) : null}
      <Text
        style={[styles.buttonText, small && styles.buttonTextSmall, { color: fg }]}
        numberOfLines={1}
        adjustsFontSizeToFit
      >
        {label.toUpperCase()}
      </Text>
    </Pressable>
  );
}

/** The kit's blue glow under primary buttons and the "+" (Android: coloured elevation shadow). */
export function glowStyle(c: Palette): ViewStyle {
  return {
    shadowColor: c.glow,
    shadowOffset: { width: 0, height: 10 },
    shadowOpacity: 0.45,
    shadowRadius: 16,
    elevation: 8,
  };
}

/** 44dp kit icon box (radius 12, quiet fill) holding an icon or short text. */
export function IconBox({
  children,
  size = 44,
  tint,
  style,
}: {
  children: ReactNode;
  size?: number;
  tint?: string;
  style?: StyleProp<ViewStyle>;
}) {
  const c = usePalette();
  return (
    <View
      style={[
        styles.iconBox,
        { width: size, height: size, backgroundColor: tint ?? c.field },
        style,
      ]}
    >
      {children}
    </View>
  );
}

/**
 * Kit ghost icon button: a 40dp rounded square with a hairline outline (the "•••" on Overview,
 * the back button on inner screens). Give it a spoken label.
 */
export function GhostButton({
  icon,
  accessibilityLabel,
  onPress,
  badge,
  dot,
  size = 40,
}: {
  icon: string;
  accessibilityLabel: string;
  onPress: () => void;
  /** Red count in the corner (the bell). */
  badge?: number;
  /** Small coloured dot in the corner (sync state). */
  dot?: string | null;
  size?: number;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      onPress={onPress}
      hitSlop={4}
      style={({ pressed }) => [
        styles.ghost,
        { width: size, height: size, borderColor: c.ghostBorder, backgroundColor: c.card },
        pressed && styles.dim,
      ]}
    >
      <SymbolView
        name={{ android: icon, ios: 'circle', web: icon } as never}
        tintColor={c.text}
        size={Math.round(size * 0.55)}
      />
      {badge ? (
        <View style={[styles.badge, { borderColor: c.card, backgroundColor: c.error }]}>
          <Text style={styles.badgeText}>{badge > 9 ? '9+' : badge}</Text>
        </View>
      ) : null}
      {dot ? <View style={[styles.dot, { backgroundColor: dot, borderColor: c.card }]} /> : null}
    </Pressable>
  );
}

/**
 * Kit top bar for tab screens: the title on the left in 18 semibold, actions on the right, on the
 * surface colour, below the status bar.
 */
export function TopBar({ title, right }: { title: string; right?: ReactNode }) {
  const c = usePalette();
  const top = useStatusBarHeight();
  return (
    <View style={[styles.topBar, { paddingTop: top + 12, backgroundColor: c.card }]}>
      <Text style={styles.topTitle} numberOfLines={1} accessibilityRole="header">
        {title}
      </Text>
      {right ? <View style={styles.topRight}>{right}</View> : null}
    </View>
  );
}

/** Material icons for the list-row buttons (D102: icons, not text symbols). */
const ICONS = {
  up: 'arrow_upward',
  down: 'arrow_downward',
  edit: 'edit',
  remove: 'close',
} as const;

/** A compact 44dp-tall icon button (up, down, edit, remove) for list rows; give it a spoken label. */
export function IconButton({
  label,
  accessibilityLabel,
  onPress,
  disabled,
  danger,
}: {
  label: keyof typeof ICONS;
  accessibilityLabel: string;
  onPress: () => void;
  disabled?: boolean;
  danger?: boolean;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [styles.icon, (pressed || disabled) && styles.faint]}
    >
      <SymbolView
        name={{ android: ICONS[label], ios: ICONS[label], web: ICONS[label] } as never}
        tintColor={danger ? c.error : c.text}
        size={22}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    minHeight: 48,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 14,
  },
  buttonFill: { borderRadius: 14 },
  buttonSmall: { minHeight: 36, paddingHorizontal: 12, borderRadius: 10 },
  buttonFillSmall: { borderRadius: 10 },
  iconBox: { borderRadius: 12, alignItems: 'center', justifyContent: 'center' },
  ghost: { borderRadius: 12, borderWidth: 0.5, alignItems: 'center', justifyContent: 'center' },
  badge: {
    position: 'absolute',
    top: -5,
    right: -5,
    minWidth: 18,
    height: 18,
    paddingHorizontal: 4,
    borderRadius: 9,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { color: '#fff', fontSize: 10, fontWeight: '700', lineHeight: 13 },
  dot: {
    position: 'absolute',
    top: 6,
    right: 6,
    width: 9,
    height: 9,
    borderRadius: 5,
    borderWidth: 1.5,
  },
  topBar: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingHorizontal: 20,
    paddingBottom: 14,
    minHeight: 56,
  },
  topTitle: {
    flex: 1,
    fontSize: 24,
    lineHeight: 30,
    fontWeight: '700',
    letterSpacing: -0.3,
  },
  topRight: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  dim: { opacity: 0.5 },
  faint: { opacity: 0.3 },
  icon: { width: 40, height: 44, alignItems: 'center', justifyContent: 'center' },
  buttonText: { fontWeight: '600', fontSize: 16, lineHeight: 24 },
  buttonTextSmall: { fontSize: 13, lineHeight: 18 },
});
