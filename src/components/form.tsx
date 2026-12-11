/**
 * Form building blocks shared by the Review screen and the manual expense form, in the Monex kit
 * style (D115): white 48dp inputs with a thin border, radius 14, a blue border and ring on focus,
 * red on error.
 */
import { SymbolView } from 'expo-symbols';
import { useState, type ReactNode } from 'react';
import {
  FlatList,
  Modal,
  Pressable,
  StyleSheet,
  TextInput,
  type KeyboardTypeOptions,
  type StyleProp,
  type ViewStyle,
} from 'react-native';

import { FONT } from '@/constants/fonts';

import { Text, View } from './Themed';
import { usePalette } from './ui';

export function Field({
  label,
  value,
  onChangeText,
  error,
  placeholder,
  keyboardType,
  style,
  small,
  autoCapitalize = 'sentences',
}: {
  label?: string;
  value: string;
  onChangeText: (v: string) => void;
  error?: string;
  placeholder?: string;
  keyboardType?: KeyboardTypeOptions;
  style?: StyleProp<ViewStyle>;
  small?: boolean;
  autoCapitalize?: 'none' | 'sentences' | 'words' | 'characters';
}) {
  const c = usePalette();
  const [focused, setFocused] = useState(false);
  const ring = error ? c.error : focused ? c.focus : null;
  return (
    <View style={[styles.field, { backgroundColor: 'transparent' }, style]}>
      {label ? <Text style={[styles.label, { color: c.muted }]}>{label}</Text> : null}
      <View
        style={[
          styles.ring,
          { borderColor: ring ? `${ring}33` : 'transparent', backgroundColor: 'transparent' },
        ]}
      >
        <TextInput
          value={value}
          onChangeText={onChangeText}
          placeholder={placeholder}
          placeholderTextColor={c.faint}
          keyboardType={keyboardType}
          autoCapitalize={autoCapitalize}
          accessibilityLabel={label ?? placeholder}
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          style={[
            styles.input,
            small && styles.inputSmall,
            {
              color: c.text,
              backgroundColor: c.card,
              borderColor: ring ?? c.inputBorder,
            },
          ]}
        />
      </View>
      {error ? <Text style={[styles.error, { color: c.error }]}>{error}</Text> : null}
    </View>
  );
}

export type Tone = 'ok' | 'warn' | 'error';

export function Banner({ tone, children }: { tone: Tone; children: ReactNode }) {
  const c = usePalette();
  const fg = { ok: c.ok, warn: c.warn, error: c.error }[tone];
  const bg = { ok: c.okBg, warn: c.warnBg, error: c.errorBg }[tone];
  return (
    <View accessibilityLiveRegion="polite" style={[styles.banner, { backgroundColor: bg }]}>
      {typeof children === 'string' ? (
        <Text style={{ color: fg, fontWeight: '500' }}>{children}</Text>
      ) : (
        children
      )}
    </View>
  );
}

/** Row of mutually exclusive options (≥ 44dp tall). */
export function Segmented<T extends string>({
  options,
  value,
  onChange,
  labels,
}: {
  options: readonly T[];
  value: T;
  onChange: (v: T) => void;
  labels?: Partial<Record<T, string>>;
}) {
  const c = usePalette();
  return (
    <View style={[styles.segmented, { backgroundColor: c.field }]}>
      {options.map((o) => {
        const selected = o === value;
        return (
          <Pressable
            key={o}
            accessibilityRole="button"
            accessibilityState={{ selected }}
            onPress={() => onChange(o)}
            style={[styles.segment, selected && { backgroundColor: c.card }]}
          >
            <Text style={{ color: selected ? c.link : c.muted, fontWeight: '600' }}>
              {labels?.[o] ?? o}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

/** A button showing the current choice; opens a full list to pick from. */
export function Picker({
  label,
  value,
  options,
  onChange,
  visible,
  setVisible,
}: {
  label: string;
  value: string;
  options: readonly string[];
  onChange: (v: string) => void;
  visible: boolean;
  setVisible: (v: boolean) => void;
}) {
  const c = usePalette();
  return (
    <>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${label}: ${value}. Change`}
        onPress={() => setVisible(true)}
        style={[styles.pickerButton, { backgroundColor: c.card, borderColor: c.inputBorder }]}
      >
        <Text numberOfLines={1} style={styles.flex}>
          {value}
        </Text>
        <SymbolView
          name={{ android: 'expand_more', ios: 'chevron.down', web: 'expand_more' } as never}
          tintColor={c.text}
          size={22}
        />
      </Pressable>
      <Modal
        visible={visible}
        transparent
        animationType="fade"
        onRequestClose={() => setVisible(false)}
      >
        <Pressable style={styles.backdrop} onPress={() => setVisible(false)}>
          <View style={[styles.sheet, { backgroundColor: c.card }]}>
            <Text style={styles.sheetTitle}>{label}</Text>
            <FlatList
              data={options}
              keyExtractor={(o) => o}
              renderItem={({ item }) => (
                <Pressable
                  accessibilityRole="button"
                  accessibilityState={{ selected: item === value }}
                  onPress={() => {
                    onChange(item);
                    setVisible(false);
                  }}
                  style={styles.option}
                >
                  <Text style={item === value ? { color: c.link, fontWeight: '700' } : undefined}>
                    {item}
                  </Text>
                </Pressable>
              )}
            />
          </View>
        </Pressable>
      </Modal>
    </>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  field: { gap: 6 },
  label: { fontSize: 14, lineHeight: 20, marginLeft: 2 },
  ring: { borderWidth: 2, borderRadius: 16, margin: -2 },
  input: {
    fontFamily: FONT.regular,
    minHeight: 48,
    borderWidth: 1,
    borderRadius: 14,
    paddingHorizontal: 16,
    fontSize: 16,
  },
  inputSmall: { minHeight: 44, fontSize: 14, paddingHorizontal: 12 },
  error: { fontSize: 12, marginLeft: 2 },
  banner: { borderRadius: 12, padding: 12, gap: 4 },
  segmented: { flexDirection: 'row', borderRadius: 14, padding: 4, gap: 4 },
  segment: {
    flex: 1,
    minHeight: 40,
    borderRadius: 10,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 8,
  },
  pickerButton: {
    minHeight: 48,
    borderWidth: 1,
    borderRadius: 14,
    paddingHorizontal: 16,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(36,45,53,0.45)',
    justifyContent: 'center',
    padding: 24,
  },
  sheet: {
    borderRadius: 24,
    maxHeight: '80%',
    paddingVertical: 8,
  },
  sheetTitle: { fontSize: 16, fontWeight: '600', paddingHorizontal: 16, paddingVertical: 8 },
  option: { minHeight: 44, justifyContent: 'center', paddingHorizontal: 16 },
});
