/**
 * Appearance settings: instant theme switcher (Revolut, Wise, Aurora) with live mini-hero
 * preview cards so the owner can see each look immediately.
 */
import { LinearGradient } from 'expo-linear-gradient';
import { SymbolView } from 'expo-symbols';
import { Pressable, ScrollView, StyleSheet, View } from 'react-native';

import { HeroBackdrop } from '@/components/Graphics';
import { Segmented } from '@/components/form';
import { Text } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { cardSurface, usePalette } from '@/components/ui';
import { setAppTheme, setColorMode, useAppTheme, useColorMode } from '@/hooks/useAppTheme';
import { APP_THEMES, type ColorMode, type ThemeMeta } from '@/lib/themes';

const MODES: readonly ColorMode[] = ['system', 'light', 'dark'];
const MODE_LABELS: Record<ColorMode, string> = {
  system: 'System',
  light: 'Light',
  dark: 'Dark',
};

export default function AppearanceScreen() {
  const c = usePalette();
  const current = useAppTheme();
  const mode = useColorMode();

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <View style={[styles.modeCard, cardSurface(c)]}>
        <Text style={styles.modeTitle}>Color mode</Text>
        <Segmented
          options={MODES}
          value={mode}
          labels={MODE_LABELS}
          onChange={(m) => {
            setColorMode(m);
            showToast(`${MODE_LABELS[m]} mode`, 'ok');
          }}
        />
      </View>

      <Text style={[styles.intro, { color: c.muted }]}>
        Choose your visual style. Each theme adapts cleanly to light and dark mode.
      </Text>

      {APP_THEMES.map((theme) => (
        <ThemeCard
          key={theme.id}
          theme={theme}
          selected={current === theme.id}
          onSelect={() => {
            setAppTheme(theme.id);
            showToast(`Switched to ${theme.name}`, 'ok');
          }}
        />
      ))}
    </ScrollView>
  );
}

function ThemeCard({
  theme,
  selected,
  onSelect,
}: {
  theme: ThemeMeta;
  selected: boolean;
  onSelect: () => void;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="radio"
      accessibilityState={{ selected }}
      accessibilityLabel={`${theme.name} theme. ${theme.tagline}`}
      onPress={onSelect}
      style={({ pressed }) => [
        styles.card,
        cardSurface(c),
        selected && { borderWidth: 2, borderColor: c.primary },
        pressed && { opacity: 0.85 },
      ]}
    >
      <LinearGradient
        colors={theme.previewHero}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={styles.preview}
      >
        <HeroBackdrop themeId={theme.id} />
        <View style={styles.previewRow}>
          <View>
            <Text style={styles.previewOverline}>Main balance</Text>
            <Text style={styles.previewAmount}>78,450 Ft</Text>
          </View>
          <View style={[styles.previewPill, { backgroundColor: theme.previewAccent }]}>
            <Text style={[styles.previewPillText, { color: theme.previewOnAccent }]}>Scan</Text>
          </View>
        </View>
      </LinearGradient>

      <View style={styles.meta}>
        <View style={{ flex: 1, gap: 2 }}>
          <Text style={styles.name}>{theme.name}</Text>
          <Text style={[styles.tagline, { color: c.muted }]}>{theme.tagline}</Text>
        </View>
        <View
          style={[
            styles.radio,
            selected ? { backgroundColor: c.primary } : { borderWidth: 1.5, borderColor: c.border },
          ]}
        >
          {selected ? (
            <SymbolView
              name={{ android: 'check', ios: 'checkmark', web: 'check' } as never}
              tintColor={c.onPrimary}
              size={16}
            />
          ) : null}
        </View>
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  container: { padding: 14, gap: 14, paddingBottom: 36 },
  modeCard: { borderRadius: 16, padding: 12, gap: 8 },
  modeTitle: { fontSize: 13, fontWeight: '600', marginLeft: 2 },
  intro: { fontSize: 13, lineHeight: 18, marginHorizontal: 2 },
  card: { borderRadius: 18, overflow: 'hidden' },
  preview: { height: 92, padding: 16, justifyContent: 'center', overflow: 'hidden' },
  previewRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  previewOverline: { color: 'rgba(255,255,255,0.78)', fontSize: 11, fontWeight: '500' },
  previewAmount: { color: '#fff', fontSize: 22, fontWeight: '700', marginTop: 1 },
  previewPill: { paddingHorizontal: 14, paddingVertical: 6, borderRadius: 999 },
  previewPillText: { fontSize: 12, fontWeight: '700' },
  meta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingHorizontal: 14,
    paddingVertical: 12,
  },
  name: { fontSize: 16, fontWeight: '700' },
  tagline: { fontSize: 12, lineHeight: 16 },
  radio: {
    width: 26,
    height: 26,
    borderRadius: 13,
    alignItems: 'center',
    justifyContent: 'center',
  },
});
