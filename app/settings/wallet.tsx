/**
 * Settings → Google Wallet (D78, D94): switch on notification access, check for payments, and the
 * "Needs receipt" list of Wallet payments still waiting for their receipt.
 */
import { router, useFocusEffect } from 'expo-router';
import { useCallback, useMemo, useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { Banner } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { db } from '@/db/client';
import { listNeedsReceipt } from '@/db/wallet';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { formatLogDate } from '@/lib/format';
import { formatFt } from '@/lib/money';
import { listWalletDuplicates, reviewWalletDuplicates } from '@/wallet/walletReview';
import { importWalletNow } from '@/wallet/walletService';

import {
  hasNotificationAccess,
  openAppInfo,
  openNotificationAccessSettings,
  walletListenerAvailable,
} from '../../modules/wallet-listener/src';

export default function WalletSettingsScreen() {
  const version = useReceiptsVersion();
  const [access, setAccess] = useState(hasNotificationAccess());
  const [message, setMessage] = useState<{ tone: 'ok' | 'error'; text: string } | null>(null);

  // Coming back from Android's settings: read the switch again and pick up queued payments.
  useFocusEffect(
    useCallback(() => {
      setAccess(hasNotificationAccess());
      importWalletNow();
    }, []),
  );

  const needs = useMemo(() => {
    void version;
    return listNeedsReceipt(db);
  }, [version]);
  // Payments that look like a receipt already saved (D100); `reviewed` re-reads after a review.
  const [reviewed, setReviewed] = useState(0);
  const duplicates = useMemo(() => {
    void version;
    void reviewed;
    return listWalletDuplicates().length;
  }, [version, reviewed]);

  function checkNow() {
    const out = importWalletNow();
    const added = out.filter((o) => o.kind === 'added').length;
    const linked = out.filter((o) => o.kind === 'linked').length;
    setMessage({
      tone: 'ok',
      text:
        added || linked
          ? [
              added ? `${added} payment${added === 1 ? '' : 's'} added` : '',
              linked ? `${linked} linked to a scanned receipt` : '',
            ]
              .filter(Boolean)
              .join(', ') + '.'
          : 'No new payments.',
    });
  }

  if (!walletListenerAvailable) {
    return (
      <ScrollView contentContainerStyle={styles.container}>
        <Banner tone="error">This build of Snap Spend has no Google Wallet support.</Banner>
      </ScrollView>
    );
  }

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <SettingsGroup
        title="Payments from Google Wallet"
        footer="Each tap-to-pay payment is saved as an expense straight away (store, amount, time). Scan the receipt later and it is attached to the payment, so nothing is counted twice. Only Google Wallet notifications are read."
      >
        <SettingsRow
          icon="notifications"
          title="Notification access"
          subtitle={access ? 'On: payments are saved automatically' : 'Off: tap to switch it on'}
          subtitleTone={access ? 'ok' : 'warn'}
          onPress={openNotificationAccessSettings}
        />
        {access && (
          <SettingsRow
            icon="refresh"
            title="Check for payments now"
            chevron={false}
            onPress={checkNow}
          />
        )}
      </SettingsGroup>

      {!access && (
        <SettingsGroup footer="In the list, turn on Snap Spend. If Android says the setting is restricted, open App info, tap ⋮ (top right), choose Allow restricted settings, then try again.">
          <SettingsRow icon="info" title="Open App info" onPress={openAppInfo} />
        </SettingsGroup>
      )}

      {message && <Banner tone={message.tone}>{message.text}</Banner>}

      {duplicates > 0 && (
        <SettingsGroup
          title="Counted twice?"
          footer="A receipt for the same amount within a day was saved separately (for example on the other phone). Merge keeps the receipt and marks it paid with Google Wallet."
        >
          <SettingsRow
            icon="content_copy"
            title={`${duplicates} payment${duplicates === 1 ? '' : 's'} may be counted twice`}
            subtitle="Tap to review"
            subtitleTone="warn"
            onPress={() => reviewWalletDuplicates(() => setReviewed((n) => n + 1))}
          />
        </SettingsGroup>
      )}

      <SettingsGroup
        title="Needs receipt"
        footer={
          needs.length
            ? 'Open one to scan its receipt (Attach receipt), match a receipt you already saved, or mark it No receipt.'
            : 'Every Wallet payment has its receipt.'
        }
      >
        {needs.length === 0 && <SettingsRow icon="check_circle" title="Nothing waiting" />}
        {needs.map((w) => (
          <SettingsRow
            key={w.id}
            icon="contactless"
            title={`${w.store} · ${formatFt(w.total)}`}
            subtitle={`${formatLogDate(w.date)}${w.time ? ` ${w.time}` : ''}${
              w.walletDescriptor ? ` · ${w.walletDescriptor}` : ''
            }`}
            onPress={() => router.push({ pathname: '/receipt/[id]', params: { id: w.id } })}
          />
        ))}
      </SettingsGroup>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 24 },
});
