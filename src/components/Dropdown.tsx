/**
 * A drop-down field (D96): shows the current choice with a ▾, and opens a list to pick from.
 * Long lists get a search box. Built on React Native's Modal, so no native module is needed.
 */
import { SymbolView } from 'expo-symbols';
import { useMemo, useState } from 'react';
import { FlatList, Modal, Pressable, StyleSheet, TextInput } from 'react-native';

import { FONT } from '@/constants/fonts';

import { Text, View } from './Themed';
import { usePalette } from './ui';

export interface DropdownOption {
  value: string;
  title: string;
  subtitle?: string;
}

const SEARCH_FROM = 10;

export function Dropdown({
  label,
  value,
  options,
  onChange,
  placeholder = 'Choose…',
}: {
  /** Shown above the list and read by TalkBack. */
  label: string;
  value: string;
  options: readonly DropdownOption[];
  onChange: (value: string) => void;
  placeholder?: string;
}) {
  const c = usePalette();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const current = options.find((o) => o.value === value);

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return options;
    return options.filter((o) => `${o.title} ${o.subtitle ?? ''}`.toLowerCase().includes(q));
  }, [options, query]);

  const close = () => {
    setOpen(false);
    setQuery('');
  };

  return (
    <>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${label}: ${current?.title ?? (value || placeholder)}. Change`}
        onPress={() => setOpen(true)}
        android_ripple={{ color: c.border }}
        style={[styles.field, { backgroundColor: c.field, borderColor: c.border }]}
      >
        <View style={styles.fieldText}>
          <Text numberOfLines={1} style={styles.title}>
            {current?.title ?? (value || placeholder)}
          </Text>
          {current?.subtitle ? (
            <Text numberOfLines={1} style={[styles.subtitle, { color: c.muted }]}>
              {current.subtitle}
            </Text>
          ) : null}
        </View>
        <SymbolView
          name={{ android: 'expand_more', ios: 'chevron.down', web: 'expand_more' } as never}
          tintColor={c.muted}
          size={24}
        />
      </Pressable>
      <Modal visible={open} transparent animationType="fade" onRequestClose={close}>
        <Pressable style={styles.backdrop} onPress={close}>
          {/* Taps inside the sheet must not close it. */}
          <Pressable
            style={[styles.sheet, { backgroundColor: c.card, borderColor: c.border }]}
            onPress={() => undefined}
          >
            <Text style={styles.sheetTitle} accessibilityRole="header">
              {label}
            </Text>
            {options.length >= SEARCH_FROM && (
              <TextInput
                value={query}
                onChangeText={setQuery}
                placeholder="Search"
                placeholderTextColor={c.muted}
                autoCapitalize="none"
                autoCorrect={false}
                accessibilityLabel={`Search ${label}`}
                style={[
                  styles.search,
                  { color: c.text, borderColor: c.border, backgroundColor: c.field },
                ]}
              />
            )}
            <FlatList
              data={shown}
              keyExtractor={(o) => o.value}
              keyboardShouldPersistTaps="handled"
              ListEmptyComponent={
                <Text style={[styles.empty, { color: c.muted }]}>Nothing matches.</Text>
              }
              renderItem={({ item }) => {
                const selected = item.value === value;
                return (
                  <Pressable
                    accessibilityRole="radio"
                    accessibilityState={{ selected }}
                    onPress={() => {
                      onChange(item.value);
                      close();
                    }}
                    android_ripple={{ color: c.border }}
                    style={styles.option}
                  >
                    <View style={styles.fieldText}>
                      <Text
                        style={[
                          styles.title,
                          selected && { color: c.link, fontFamily: FONT.semibold },
                        ]}
                      >
                        {item.title}
                      </Text>
                      {item.subtitle ? (
                        <Text style={[styles.subtitle, { color: c.muted }]}>{item.subtitle}</Text>
                      ) : null}
                    </View>
                    <View style={{ opacity: selected ? 1 : 0, backgroundColor: 'transparent' }}>
                      <SymbolView
                        name={{ android: 'check', ios: 'checkmark', web: 'check' } as never}
                        tintColor={c.primary}
                        size={22}
                      />
                    </View>
                  </Pressable>
                );
              }}
            />
          </Pressable>
        </Pressable>
      </Modal>
    </>
  );
}

const styles = StyleSheet.create({
  field: {
    minHeight: 56,
    borderWidth: 1,
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 8,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  fieldText: { flex: 1, gap: 2, backgroundColor: 'transparent' },
  title: { fontSize: 16 },
  subtitle: { fontSize: 13, lineHeight: 18 },
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.5)',
    justifyContent: 'center',
    padding: 24,
  },
  sheet: { borderRadius: 16, borderWidth: 1, maxHeight: '80%', paddingVertical: 8 },
  sheetTitle: { fontSize: 17, fontWeight: '600', paddingHorizontal: 16, paddingVertical: 8 },
  search: {
    fontFamily: FONT.regular,
    minHeight: 44,
    borderWidth: 1,
    borderRadius: 10,
    paddingHorizontal: 12,
    fontSize: 16,
    marginHorizontal: 16,
    marginBottom: 8,
  },
  option: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 16,
    paddingVertical: 8,
    gap: 12,
  },
  check: { fontSize: 18, fontWeight: '700' },
  empty: { padding: 16 },
});
