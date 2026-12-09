/** Small shared UI pieces: theme palette and a 44dp+ button (SPEC §7 accessibility). */
import { SymbolView } from 'expo-symbols';
import { Pressable, StyleSheet, type StyleProp, type ViewStyle } from 'react-native';

import { Text } from './Themed';
import { useColorScheme } from './useColorScheme';

export type Palette = ReturnType<typeof usePalette>;

/** Shared blue-to-indigo gradient for Home, Insights, and Main Balance headers (D107). */
export function heroColors(dark: boolean): [string, string] {
  return dark ? ['#1D3F9A', '#3B2A86'] : ['#2F6FED', '#5A45D6'];
}

export function usePalette() {
  const dark = useColorScheme() === 'dark';
  return {
    dark,
    canvas: dark ? '#0B0C10' : '#F4F6FA',
    text: dark ? '#F8FAFC' : '#0F172A',
    muted: dark ? '#94A3B8' : '#64748B',
    border: dark ? 'rgba(255,255,255,0.09)' : 'rgba(15,23,42,0.08)',
    field: dark ? '#222530' : '#EEF1F7',
    card: dark ? '#16181F' : '#FFFFFF',
    link: dark ? '#6EA0FF' : '#2F6FED',
    primary: dark ? '#4C82F7' : '#2F6FED',
    primarySoft: dark ? 'rgba(76,130,247,0.18)' : '#E8F0FE',
    ok: dark ? '#4ADE80' : '#16A34A',
    okBg: dark ? 'rgba(74,222,128,0.15)' : '#DCFCE7',
    warn: dark ? '#FBBF24' : '#B45309',
    warnBg: dark ? 'rgba(251,191,36,0.16)' : '#FEF3C7',
    error: dark ? '#F87171' : '#DC2626',
    errorBg: dark ? 'rgba(248,113,113,0.16)' : '#FEE2E2',
  };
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
  const fg = kind === 'secondary' ? c.primary : '#fff';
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
