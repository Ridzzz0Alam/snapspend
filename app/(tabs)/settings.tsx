/**
 * Settings (SPEC §2.8, D76, D107): redesigned as a modern fintech hub — compact gradient header
 * with live Sync/Wallet status pills, one-tap Theme switcher strip, 2x2 quick-access tiles for
 * core services, and clean grouped cards for Lists & Data.
 */
import Constants from 'expo-constants';
import { router, useFocusEffect, type Href } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useCallback, useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';

import { Segmented } from '@/components/form';
import { ScalePressable } from '@/components/ScalePressable';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { cardSurface, TopBar, usePalette, type Palette } from '@/components/ui';
import { db } from '@/db/client';
import { listNeedsReceipt } from '@/db/wallet';
import { setColorMode, useColorMode } from '@/hooks/useAppTheme';
import { useCategories, useStoreAliases } from '@/hooks/useLists';
import { getReaderConfig } from '@/hooks/useLlmSettings';
import { useNow } from '@/hooks/useNow';
import { formatClock } from '@/lib/calendar';
import { providerInfo } from '@/lib/llmProviders';
import { formatBytes, RETENTION_LABELS } from '@/lib/retention';
import { formatLastSynced } from '@/lib/syncApi';
import { getRetention, photoStorageBytes } from '@/media/photoRetention';
import { useSyncState } from '@/sync/syncService';

import { dailyTotalAvailable, getDailyTotalSettings } from '../../modules/daily-total/src';
import { hasNotificationAccess, walletListenerAvailable } from '../../modules/wallet-listener/src';

type Summary = {
  gemini: { text: string; ok: boolean } | null;
  photos: string;
  wallet: { text: string; short: string; tone: 'ok' | 'warn' | 'muted' };
  dailyTotal: { text: string; on: boolean };
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

export default function SettingsScreen() {
  const c = usePalette();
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
    <View style={{ flex: 1, backgroundColor: c.canvas }}>
      <TopBar
        title="Settings"
        right={
          <View style={[styles.versionPill, { backgroundColor: c.field }]}>
            <Text style={[styles.versionPillText, { color: c.muted }]}>
              v{Constants.expoConfig?.version ?? '1.0'}
            </Text>
          </View>
        }
      />

      <ScrollView contentContainerStyle={styles.body}>
        <Text style={[styles.sectionLabel, { color: c.muted }]}>APPEARANCE</Text>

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
      </ScrollView>
    </View>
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
  versionPill: {
    paddingHorizontal: 10,
    paddingVertical: 4,
    borderRadius: 999,
  },
  versionPillText: { fontSize: 12, fontWeight: '600' },
  body: { padding: 16, gap: 14, paddingBottom: 60 },
  sectionLabel: {
    fontSize: 11,
    fontWeight: '600',
    letterSpacing: 0.6,
    marginLeft: 4,
  },
  modeWrap: { borderRadius: 16, padding: 6 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  tileWrap: { width: '48%', flexGrow: 1 },
  tile: {
    borderRadius: 18,
    padding: 14,
    gap: 6,
    minHeight: 110,
  },
  tileIcon: {
    width: 36,
    height: 36,
    borderRadius: 12,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: 2,
  },
  tileTitle: { fontSize: 14, fontWeight: '700' },
  tileSub: { fontSize: 12, lineHeight: 16 },
});
