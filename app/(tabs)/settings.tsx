/**
 * Settings (SPEC §2.8, D76, D107): redesigned as a modern fintech hub — compact gradient header
 * with live Sync/Wallet status pills, one-tap Theme switcher strip, 2x2 quick-access tiles for
 * core services, and clean grouped cards for Lists & Data.
 */
import Constants from 'expo-constants';
import { LinearGradient } from 'expo-linear-gradient';
import { router, useFocusEffect, type Href } from 'expo-router';
import { setStatusBarStyle } from 'expo-status-bar';
import { SymbolView } from 'expo-symbols';
import { useCallback, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { HeroBackdrop } from '@/components/Graphics';
import { Segmented } from '@/components/form';
import { ScalePressable } from '@/components/ScalePressable';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { cardSurface, usePalette, type Palette } from '@/components/ui';
import { db } from '@/db/client';
import { listNeedsReceipt } from '@/db/wallet';
import { setAppTheme, setColorMode, useAppTheme, useColorMode } from '@/hooks/useAppTheme';
import { useCategories, useStoreAliases } from '@/hooks/useLists';
import { getReaderConfig } from '@/hooks/useLlmSettings';
import { useNow } from '@/hooks/useNow';
import { formatClock } from '@/lib/calendar';
import { providerInfo } from '@/lib/llmProviders';
import { formatBytes, RETENTION_LABELS } from '@/lib/retention';
import { formatLastSynced } from '@/lib/syncApi';
import { APP_THEMES } from '@/lib/themes';
import { getRetention, photoStorageBytes } from '@/media/photoRetention';
import { useSyncState } from '@/sync/syncService';

import { dailyTotalAvailable, getDailyTotalSettings } from '../../modules/daily-total/src';
import { hasNotificationAccess, walletListenerAvailable } from '../../modules/wallet-listener/src';

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';

type Summary = {
  gemini: { text: string; ok: boolean } | null;
  photos: string;
  wallet: { text: string; short: string; tone: 'ok' | 'warn' | 'muted' };
  dailyTotal: { text: string; on: boolean };
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

export default function SettingsScreen() {
  const c = usePalette();
  const insets = useSafeAreaInsets();
  const themeId = useAppTheme();
  const colorMode = useColorMode();
  const categories = useCategories();
  const aliases = useStoreAliases();
  const [summary, setSummary] = useState<Summary>({
    gemini: null,
    photos: '',
    wallet: { text: '', short: 'Off', tone: 'muted' },
    dailyTotal: { text: '', on: false },
  });
  const sync = useSyncState();
  const now = useNow();

  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );

  const syncSummary = !sync.signedIn
    ? 'Off. Tap to sign in'
    : sync.running
      ? 'Syncing…'
      : sync.lastError
        ? `Problem. ${sync.lastError}`
        : formatLastSynced(sync.lastSyncedAt, now);
  const syncTone: 'ok' | 'warn' | 'muted' = !sync.signedIn
    ? 'muted'
    : sync.lastError
      ? 'warn'
      : sync.running
        ? 'muted'
        : 'ok';

  // Refresh the one-line summaries whenever Settings comes back into view.
  useFocusEffect(
    useCallback(() => {
      let cancelled = false;
      const retention = getRetention();
      const photos = `${
        retention === 'never' ? 'Keep forever' : `Delete after ${RETENTION_LABELS[retention]}`
      }, ${formatBytes(photoStorageBytes())} used`;
      const needs = listNeedsReceipt(db).length;
      const wallet: Summary['wallet'] = !walletListenerAvailable
        ? { text: 'Not in this build', short: 'Unavailable', tone: 'muted' }
        : !hasNotificationAccess()
          ? { text: 'Off. Tap to switch on', short: 'Off', tone: 'warn' }
          : needs
            ? {
                text: `${plural(needs, 'payment')} need a receipt`,
                short: `${needs} pending`,
                tone: 'warn',
              }
            : { text: 'Every payment has its receipt', short: 'Active', tone: 'ok' };
      const daily = getDailyTotalSettings();
      const dailyTotal: Summary['dailyTotal'] = !dailyTotalAvailable
        ? { text: 'Not in this build', on: false }
        : daily.enabled
          ? { text: `Every day at ${formatClock(daily.hour, daily.minute)}`, on: true }
          : { text: 'Off', on: false };
      setSummary((s) => ({ ...s, photos, wallet, dailyTotal }));
      getReaderConfig()
        .then((cfg) => {
          if (cancelled) return;
          const who = providerInfo(cfg.provider).label;
          setSummary((s) => ({
            ...s,
            gemini:
              cfg.apiKey || cfg.provider === 'ollama'
                ? { text: `${who}, ${cfg.model}`, ok: true }
                : { text: `${who}, no API key yet`, ok: false },
          }));
        })
        .catch(() => undefined);
      return () => {
        cancelled = true;
      };
    }, []),
  );

  const open = (href: Href) => () => router.push(href);

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <LinearGradient
        colors={c.heroGradient}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[styles.hero, { paddingTop: insets.top + 12 }]}
      >
        <HeroBackdrop />
        <View style={styles.heroTop}>
          <View>
            <Text style={styles.heroTitle}>Settings</Text>
            <Text style={styles.heroSub}>
              {sync.signedIn && sync.email ? sync.email : 'Local on this phone'}
            </Text>
          </View>
          <View style={styles.versionPill}>
            <Text style={styles.versionPillText}>v{Constants.expoConfig?.version ?? '1.0'}</Text>
          </View>
        </View>

        <View style={styles.statusRow}>
          <StatusPill
            icon="sync"
            label={sync.signedIn ? (sync.lastError ? 'Sync issue' : 'Synced') : 'Sync off'}
            dot={sync.signedIn ? (sync.lastError ? '#FBBF24' : '#4ADE80') : undefined}
            onPress={open('/settings/sync')}
          />
          <StatusPill
            icon="contactless"
            label={`Wallet ${summary.wallet.short}`}
            dot={
              summary.wallet.tone === 'ok'
                ? '#4ADE80'
                : summary.wallet.tone === 'warn'
                  ? '#FBBF24'
                  : undefined
            }
            onPress={open('/settings/wallet')}
          />
        </View>
      </LinearGradient>

      <View style={styles.body}>
        <View style={styles.sectionHeader}>
          <Text style={[styles.sectionLabel, { color: c.muted }]}>APPEARANCE</Text>
          <Pressable
            accessibilityRole="button"
            onPress={open('/settings/appearance' as Href)}
            hitSlop={8}
          >
            <Text style={{ color: c.link, fontSize: 12, fontWeight: '600' }}>All previews</Text>
          </Pressable>
        </View>

        <View style={styles.themeStrip}>
          {APP_THEMES.map((t) => {
            const active = themeId === t.id;
            return (
              <View key={t.id} style={{ flex: 1 }}>
                <ScalePressable
                  accessibilityRole="radio"
                  accessibilityState={{ selected: active }}
                  accessibilityLabel={`${t.name} theme`}
                  onPress={() => {
                    setAppTheme(t.id);
                    showToast(`Switched to ${t.name}`, 'ok');
                  }}
                  style={[
                    styles.themeChip,
                    cardSurface(c),
                    active && { borderWidth: 2, borderColor: c.primary },
                  ]}
                >
                  <LinearGradient
                    colors={t.previewHero}
                    start={{ x: 0, y: 0 }}
                    end={{ x: 1, y: 1 }}
                    style={styles.swatch}
                  >
                    <View style={[styles.swatchDot, { backgroundColor: t.previewAccent }]} />
                  </LinearGradient>
                  <Text style={styles.themeName} numberOfLines={1}>
                    {t.name}
                  </Text>
                </ScalePressable>
              </View>
            );
          })}
        </View>

        <View style={[styles.modeWrap, cardSurface(c)]}>
          <Segmented
            options={['system', 'light', 'dark'] as const}
            value={colorMode}
            labels={{ system: 'System', light: 'Light', dark: 'Dark' }}
            onChange={(m) => {
              setColorMode(m);
              showToast(`${m.charAt(0).toUpperCase() + m.slice(1)} mode`, 'ok');
            }}
          />
        </View>

        <Text style={[styles.sectionLabel, { color: c.muted, marginTop: 4 }]}>SMART FEATURES</Text>
        <View style={styles.grid}>
          <FeatureTile
            icon="neurology"
            title="LLM API"
            subtitle={summary.gemini?.text ?? 'Loading…'}
            tone={summary.gemini ? (summary.gemini.ok ? 'ok' : 'warn') : 'muted'}
            onPress={open('/settings/llm')}
            c={c}
          />
          <FeatureTile
            icon="sync"
            title="Cloud sync"
            subtitle={syncSummary}
            tone={syncTone}
            onPress={open('/settings/sync')}
            c={c}
          />
          <FeatureTile
            icon="contactless"
            title="Google Wallet"
            subtitle={summary.wallet.text || 'Loading…'}
            tone={summary.wallet.tone}
            onPress={open('/settings/wallet')}
            c={c}
          />
          <FeatureTile
            icon="notifications"
            title="Daily total"
            subtitle={summary.dailyTotal.text || 'Off'}
            tone={summary.dailyTotal.on ? 'ok' : 'muted'}
            onPress={open('/settings/dailyTotal')}
            c={c}
          />
        </View>

        <SettingsGroup title="Organize">
          <SettingsRow
            icon="category"
            title="Categories"
            subtitle={plural(categories.length, 'category', 'categories')}
            onPress={open('/settings/categories')}
          />
          <SettingsRow
            icon="storefront"
            title="Store names"
            subtitle={plural(aliases.length, 'store name')}
            onPress={open('/settings/stores')}
          />
        </SettingsGroup>

        <SettingsGroup title="Data & Storage">
          <SettingsRow
            icon="photo_library"
            title="Receipt photos"
            subtitle={summary.photos}
            onPress={open('/settings/photos')}
          />
          <SettingsRow
            icon="backup"
            title="Backup & export"
            subtitle="Excel export, JSON backup and import"
            onPress={open('/settings/backup')}
          />
        </SettingsGroup>

        {__DEV__ && (
          <SettingsGroup title="Developer">
            <SettingsRow
              icon="code"
              title="Developer tools"
              subtitle="Sample data (development builds only)"
              onPress={open('/settings/developer')}
            />
          </SettingsGroup>
        )}
      </View>
    </ScrollView>
  );
}

function StatusPill({
  icon,
  label,
  dot,
  onPress,
}: {
  icon: string;
  label: string;
  dot?: string;
  onPress: () => void;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      onPress={onPress}
      style={({ pressed }) => [styles.statusPill, pressed && { opacity: 0.75 }]}
    >
      <SymbolView
        name={{ android: icon, ios: icon, web: icon } as never}
        tintColor={WHITE}
        size={15}
      />
      <Text style={styles.statusPillText} numberOfLines={1}>
        {label}
      </Text>
      {dot ? <View style={[styles.statusDot, { backgroundColor: dot }]} /> : null}
    </Pressable>
  );
}

function FeatureTile({
  icon,
  title,
  subtitle,
  tone,
  onPress,
  c,
}: {
  icon: string;
  title: string;
  subtitle: string;
  tone: 'ok' | 'warn' | 'muted';
  onPress: () => void;
  c: Palette;
}) {
  const iconColor = tone === 'warn' ? c.warn : tone === 'ok' ? c.ok : c.onPrimarySoft;
  const iconBg = tone === 'warn' ? c.warnBg : tone === 'ok' ? c.okBg : c.primarySoft;
  const subColor = tone === 'warn' ? c.warn : c.muted;

  return (
    <View style={styles.tileWrap}>
      <ScalePressable
        accessibilityLabel={`${title}. ${subtitle}`}
        onPress={onPress}
        haptic
        style={[styles.tile, cardSurface(c)]}
      >
        <View style={[styles.tileIcon, { backgroundColor: iconBg }]}>
          <SymbolView
            name={{ android: icon, ios: icon, web: icon } as never}
            tintColor={iconColor}
            size={19}
          />
        </View>
        <Text style={styles.tileTitle} numberOfLines={1}>
          {title}
        </Text>
        <Text style={[styles.tileSub, { color: subColor }]} numberOfLines={2}>
          {subtitle}
        </Text>
      </ScalePressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { paddingBottom: 36 },
  hero: {
    paddingHorizontal: 16,
    paddingBottom: 16,
    borderBottomLeftRadius: 24,
    borderBottomRightRadius: 24,
    gap: 12,
    overflow: 'hidden',
  },
  heroTop: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  heroTitle: { color: WHITE, fontSize: 22, fontWeight: '700' },
  heroSub: { color: SOFT, fontSize: 12, marginTop: 1 },
  versionPill: {
    backgroundColor: GLASS,
    paddingHorizontal: 10,
    paddingVertical: 4,
    borderRadius: 999,
  },
  versionPillText: { color: WHITE, fontSize: 11, fontWeight: '600' },
  statusRow: { flexDirection: 'row', gap: 8 },
  statusPill: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    minHeight: 36,
    paddingHorizontal: 10,
    borderRadius: 999,
    backgroundColor: GLASS,
  },
  statusPillText: { color: WHITE, fontSize: 12, fontWeight: '600', flexShrink: 1 },
  statusDot: { width: 7, height: 7, borderRadius: 3.5 },
  body: { padding: 12, gap: 12 },
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 4,
  },
  sectionLabel: {
    fontSize: 11,
    fontWeight: '600',
    letterSpacing: 0.6,
    marginLeft: 4,
  },
  themeStrip: { flexDirection: 'row', gap: 8 },
  themeChip: {
    flex: 1,
    borderRadius: 16,
    padding: 8,
    alignItems: 'center',
    gap: 6,
  },
  swatch: {
    width: '100%',
    height: 36,
    borderRadius: 10,
    alignItems: 'flex-end',
    justifyContent: 'flex-end',
    padding: 5,
  },
  swatchDot: { width: 12, height: 12, borderRadius: 6 },
  themeName: { fontSize: 12, fontWeight: '600' },
  modeWrap: { borderRadius: 16, padding: 6 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  tileWrap: { width: '48%', flexGrow: 1 },
  tile: {
    borderRadius: 16,
    padding: 12,
    gap: 6,
    minHeight: 108,
  },
  tileIcon: {
    width: 34,
    height: 34,
    borderRadius: 17,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: 2,
  },
  tileTitle: { fontSize: 14, fontWeight: '700' },
  tileSub: { fontSize: 12, lineHeight: 16 },
});
