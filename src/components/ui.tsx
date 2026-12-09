/** Small shared UI pieces: theme palette and a 44dp+ button (SPEC §7 accessibility). */
import { SymbolView } from 'expo-symbols';
import {
  Platform,
  Pressable,
  StatusBar,
  StyleSheet,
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

import { useAppTheme } from '@/hooks/useAppTheme';
import { paletteFor, type ThemePalette } from '@/lib/themes';

import { Text } from './Themed';
import { useColorScheme } from './useColorScheme';

export type Palette = ThemePalette;

/** Shared gradient colors for headers; kept for callers that pass dark directly. */
export function heroColors(dark: boolean): [string, string] {
  return paletteFor('revolut', dark).heroGradient;
}

export function usePalette(): ThemePalette {
  const dark = useColorScheme() === 'dark';
  const themeId = useAppTheme();
  return paletteFor(themeId, dark);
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
}: {
  scrollY: SharedValue<number>;
  threshold?: number;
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
          backgroundColor: c.heroGradient[0],
          zIndex: 20,
        },
        anim,
      ]}
    />
  );
}

/** Subtle elevation for cards on light canvas; clean surface contrast on dark. */
export function cardSurface(c: Palette): ViewStyle {
  return c.dark
    ? { backgroundColor: c.card }
    : {
        backgroundColor: c.card,
        shadowColor: '#0F172A',
        shadowOffset: { width: 0, height: 2 },
        shadowOpacity: 0.05,
        shadowRadius: 8,
        elevation: 2,
      };
}

export type ButtonKind = 'primary' | 'secondary' | 'danger';

export function Button({
  label,
  onPress,
  disabled,
  kind = 'primary',
  style,
  accessibilityLabel,
}: {
  label: string;
  onPress: () => void;
  disabled?: boolean;
  kind?: ButtonKind;
  style?: StyleProp<ViewStyle>;
  accessibilityLabel?: string;
}) {
  const c = usePalette();
  const bg = { primary: c.primary, secondary: c.primarySoft, danger: c.error }[kind];
  const fg = { primary: c.onPrimary, secondary: c.onPrimarySoft, danger: '#fff' }[kind];
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: bg },
        (pressed || disabled) && styles.dim,
        style,
      ]}
    >
      <Text style={[styles.buttonText, { color: fg }]}>{label}</Text>
    </Pressable>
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
    minHeight: 44,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 999,
  },
  dim: { opacity: 0.5 },
  faint: { opacity: 0.3 },
  icon: { width: 40, height: 44, alignItems: 'center', justifyContent: 'center' },
  buttonText: { fontWeight: '600', fontSize: 14 },
});
