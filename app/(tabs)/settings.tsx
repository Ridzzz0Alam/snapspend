/**
 * Settings (SPEC §2.8, D76): a grouped list; each row opens its own page.
 * LLM API (receipt reading), Lists (categories, store names), Data (photos, backup & export),
 * Developer (dev builds only), and the app version.
 */
import Constants from 'expo-constants';
import { router, useFocusEffect, type Href } from 'expo-router';
import { useCallback, useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { listNeedsReceipt } from '@/db/wallet';
import { useAppTheme } from '@/hooks/useAppTheme';
import { getReaderConfig } from '@/hooks/useLlmSettings';
import { formatClock } from '@/lib/calendar';
import { providerInfo } from '@/lib/llmProviders';
import { APP_THEMES } from '@/lib/themes';
import { useCategories, useStoreAliases } from '@/hooks/useLists';
import { useNow } from '@/hooks/useNow';
import { formatBytes, RETENTION_LABELS } from '@/lib/retention';
import { formatLastSynced } from '@/lib/syncApi';
import { getRetention, photoStorageBytes } from '@/media/photoRetention';
import { useSyncState } from '@/sync/syncService';

import { dailyTotalAvailable, getDailyTotalSettings } from '../../modules/daily-total/src';
import { hasNotificationAccess, walletListenerAvailable } from '../../modules/wallet-listener/src';

type Summary = {
  gemini: { text: string; ok: boolean } | null;
  photos: string;
  wallet: { text: string; tone: 'ok' | 'warn' | 'muted' };
  dailyTotal: string;
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

export default function SettingsScreen() {
  const c = usePalette();
  const themeId = useAppTheme();
  const themeName = APP_THEMES.find((t) => t.id === themeId)?.name ?? 'Revolut';
  const categories = useCategories();
  const aliases = useStoreAliases();
  const [summary, setSummary] = useState<Summary>({
    gemini: null,
    photos: '',
    wallet: { text: '', tone: 'muted' },
    dailyTotal: '',
  });
  const sync = useSyncState();
  const now = useNow();
  const syncSummary = !sync.signedIn
    ? 'Off. Sign in to sync both phones'
    : sync.running
      ? 'Syncing…'
      : sync.lastError
        ? `Problem. ${sync.lastError}`
        : formatLastSynced(sync.lastSyncedAt, now);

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
        ? { text: 'Not in this build', tone: 'muted' }
        : !hasNotificationAccess()
          ? { text: 'Off. Tap to switch on', tone: 'warn' }
          : needs
            ? { text: `On, ${plural(needs, 'payment')} need a receipt`, tone: 'warn' }
            : { text: 'On, every payment has its receipt', tone: 'ok' };
      const daily = getDailyTotalSettings();
      const dailyTotal = !dailyTotalAvailable
        ? 'Not in this build'
        : daily.enabled
          ? `On, every day at ${formatClock(daily.hour, daily.minute)}`
          : 'Off';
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
                : { text: `${who} has no API key yet. Needed to scan receipts`, ok: false },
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
      <SettingsGroup title="Appearance">
        <SettingsRow
          icon="palette"
          title="Theme"
          subtitle={`${themeName} style`}
          onPress={open('/settings/appearance' as Href)}
        />
      </SettingsGroup>

      <SettingsGroup title="Receipt reading">
        <SettingsRow
          icon="neurology"
          title="LLM API"
          subtitle={summary.gemini?.text ?? ' '}
          subtitleTone={summary.gemini && !summary.gemini.ok ? 'warn' : 'muted'}
          onPress={open('/settings/llm')}
        />
      </SettingsGroup>

      <SettingsGroup title="Lists">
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

      <SettingsGroup title="Sync">
        <SettingsRow
          icon="sync"
          title="Sync between phones"
          subtitle={syncSummary}
          subtitleTone={
            !sync.signedIn ? 'muted' : sync.lastError ? 'warn' : sync.running ? 'muted' : 'ok'
          }
          onPress={open('/settings/sync')}
        />
      </SettingsGroup>

      <SettingsGroup title="Payments">
        <SettingsRow
          icon="contactless"
          title="Google Wallet"
          subtitle={summary.wallet.text || ' '}
          subtitleTone={summary.wallet.tone}
          onPress={open('/settings/wallet')}
        />
      </SettingsGroup>

      <SettingsGroup title="Notifications">
        <SettingsRow
          icon="notifications"
          title="Daily total"
          subtitle={summary.dailyTotal || ' '}
          onPress={open('/settings/dailyTotal')}
        />
      </SettingsGroup>

      <SettingsGroup title="Data">
        <SettingsRow
          icon="photo_library"
          title="Receipt photos"
          subtitle={summary.photos}
          onPress={open('/settings/photos')}
        />
        <SettingsRow
          icon="backup"
          title="Backup & export"
          subtitle="Excel export, backup and import"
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

      <Text style={[styles.version, { color: c.muted }]}>
        Snap Spend {Constants.expoConfig?.version ?? ''}
      </Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 12, gap: 16, paddingBottom: 32 },
  version: { textAlign: 'center', fontSize: 12, marginTop: 4 },
});
